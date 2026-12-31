"""Save and apply an exact reviewed Terraform plan via private, versioned SSE-KMS storage."""
from dataclasses import dataclass
import base64
import hashlib
import json
import os
from pathlib import Path
import re
import sys
import tempfile

from deploy_release import TF_NONINTERACTIVE, assume_role, aws, invoke
from release_manifest import ACCOUNT, SHA
from release_ops import ENVIRONMENTS


def validate_scope(environment, layer, account, state_bucket, bucket, kms):
    if environment not in ENVIRONMENTS or layer not in {"base", "data", "app"} or not ACCOUNT.fullmatch(account):
        raise ValueError("Invalid infrastructure scope")
    if any(not re.fullmatch(r"[a-z0-9][a-z0-9.-]{1,61}[a-z0-9]", x) for x in (state_bucket, bucket)):
        raise ValueError("Invalid bucket")
    if state_bucket == bucket or not re.fullmatch(f"arn:aws:kms:ap-northeast-1:{account}:key/[a-f0-9-]+", kms):
        raise ValueError("Plan storage must be separate and use account KMS")


def plan_review(plan, allow_destructive):
    if plan.get("errored") or plan.get("complete") is False or plan.get("applyable") is False:
        raise ValueError("Plan is incomplete")
    changes = []
    for resource in plan.get("resource_changes", []):
        actions = resource["change"]["actions"]
        if actions in (["no-op"], ["read"]):
            continue
        address = resource["address"]
        if not re.fullmatch(r'[a-zA-Z0-9_."\[\]:-]+', address):
            raise ValueError("Unexpected resource address")
        if "delete" in actions and not allow_destructive:
            raise ValueError("Deletion/replacement was not explicitly permitted")
        changes.append((address, "/".join(actions)))
    return changes


def output(**values):
    with open(os.environ["GITHUB_OUTPUT"], "a") as handle:
        for key, value in values.items():
            if "\n" in str(value) or "\r" in str(value):
                raise ValueError("Invalid workflow output")
            print(f"{key}={value}", file=handle)


class InfraPlan:
    def __init__(self, root, work, env, layer, state_bucket):
        self.root, self.work = root, work
        backend = work / "backend.hcl"
        backend.write_text(f'bucket = "{state_bucket}"\nkey = "{env}/{layer}/terraform.tfstate"\n')
        self.tf("init", TF_NONINTERACTIVE, f"-backend-config={backend}")

    def tf(self, *args, accepted=(0,)):
        return invoke(["terraform", *args], cwd=self.root, accepted=accepted,
                      timeout=4800 if args[0] == "apply" else 1800)

    def preserve_images(self, cfg, layer):
        if layer != "app":
            return cfg
        # Keep images managed by the application release pipeline after initial bootstrap.
        outputs = json.loads(self.tf("output", "-json").stdout)
        if "release_context" in outputs:
            cfg["images"] = outputs["release_context"]["value"]["images"]
        return cfg


def run(phase, work):
    environment, layer = os.environ["TARGET_ENV"], os.environ["TARGET_LAYER"]
    account, state_bucket = os.environ["AWS_ACCOUNT_ID"], os.environ["STATE_BUCKET"]
    bucket, kms = os.environ["PLAN_BUCKET"], os.environ["PLAN_KMS_KEY_ARN"]
    validate_scope(environment, layer, account, state_bucket, bucket, kms)
    if phase not in {"plan", "apply"}:
        raise ValueError("Unexpected phase")
    role = f"arn:aws:iam::{account}:role/ec-{environment}-github-infra-{phase}"
    if os.environ["INFRA_ROLE_ARN"] != role:
        raise ValueError("Unexpected infrastructure role")
    sha = os.environ["GITHUB_SHA"]
    run_id, attempt = os.environ["GITHUB_RUN_ID"], os.environ["GITHUB_RUN_ATTEMPT"]
    if not SHA.fullmatch(sha) or not run_id.isdecimal() or not attempt.isdecimal():
        raise ValueError("Invalid workflow identity")
    os.environ.update(AWS_REGION="ap-northeast-1", AWS_DEFAULT_REGION="ap-northeast-1", AWS_PAGER="",
                      TF_IN_AUTOMATION="1", TF_INPUT="0", TF_DATA_DIR=str(work / "tf-data"))
    assume_role(role, work)
    if aws("sts", "get-caller-identity")["Account"] != account:
        raise ValueError("AWS account mismatch")
    terraform = InfraPlan(Path.cwd() / f"infrastructure/terraform/envs/{environment}/{layer}",
                          work, environment, layer, state_bucket)
    path = work / "saved.plan"
    prefix = f"infra/{environment}/{layer}/{sha}/{run_id}/"
    scope = hashlib.sha256(json.dumps([account, state_bucket, bucket, kms, prefix]).encode()).hexdigest()
    target = PlanTarget(account, state_bucket, bucket, kms, prefix, scope)
    if phase == "plan":
        save_plan(terraform, work, path, target, environment, layer, sha, attempt)
    else:
        apply_plan(terraform, path, target)


@dataclass(frozen=True)
class PlanTarget:
    account: str
    state_bucket: str
    bucket: str
    kms: str
    prefix: str
    scope: str


def save_plan(terraform, work, path, target, environment, layer, sha, attempt):
    account, state_bucket, bucket, kms, prefix, scope = (
        target.account, target.state_bucket, target.bucket, target.kms, target.prefix, target.scope
    )
    cfg = json.loads(os.environ.pop("TFVARS_JSON"))
    if cfg["account_id"] != account or cfg["state_bucket"] != state_bucket:
        raise ValueError("Configuration account/backend mismatch")
    cfg = terraform.preserve_images(cfg, layer)
    inputs = work / "inputs.json"
    inputs.write_text(json.dumps(cfg))
    rc = terraform.tf("plan", TF_NONINTERACTIVE, "-lock-timeout=5m", "-detailed-exitcode",
                      f"-var-file={inputs}", f"-out={path}", accepted=(0, 2)).returncode
    if rc == 0:
        output(has_changes="false")
        return
    changes = plan_review(json.loads(terraform.tf("show", "-json", str(path)).stdout),
                          os.environ["ALLOW_DESTRUCTIVE"] == "true")
    key = prefix + attempt + "/saved.plan"
    digest = hashlib.sha256(path.read_bytes()).digest()
    checksum = base64.b64encode(digest).decode()
    result = aws("s3api", "put-object", "--bucket", bucket, "--key", key, "--body", str(path),
                 "--expected-bucket-owner", account, "--server-side-encryption", "aws:kms",
                 "--ssekms-key-id", kms, "--checksum-sha256", checksum, "--if-none-match", "*")
    version = result.get("VersionId")
    if not version or version == "null" or result.get("ChecksumSHA256") != checksum:
        raise RuntimeError("Plan bucket must be versioned and verify the checksum")
    with open(os.environ["GITHUB_STEP_SUMMARY"], "a") as summary:
        print("## Terraform plan (resource addresses and actions only)", file=summary)
        print(f"Commit: `{sha}`; scope: `{environment}/{layer}`", file=summary)
        for address, action in changes:
            print(f"- `{address}`: {action}", file=summary)
        print(f"Exact encrypted plan: `s3://{bucket}/{key}` version `{version}` SHA256 `{digest.hex()}`", file=summary)
        print("Authorized reviewer: inspect the exact stored plan privately before approval.", file=summary)
    output(has_changes="true", key=key, version=version, digest=digest.hex(), scope=scope)


def apply_plan(terraform, path, target):
    account, bucket, kms, prefix, scope = target.account, target.bucket, target.kms, target.prefix, target.scope
    if os.environ["PLAN_SCOPE"] != scope:
        raise ValueError("Saved plan scope differs from apply environment")
    key, version, hex_digest = os.environ["PLAN_OBJECT_KEY"], os.environ["PLAN_VERSION"], os.environ["PLAN_DIGEST"]
    if not re.fullmatch(re.escape(prefix) + r"[0-9]+/saved\.plan", key) or not version or version == "null" or not re.fullmatch(r"[a-f0-9]{64}", hex_digest):
        raise ValueError("Plan identity mismatch")
    response = aws("s3api", "get-object", "--bucket", bucket, "--key", key,
                   "--version-id", version, "--expected-bucket-owner", account,
                   "--checksum-mode", "ENABLED", str(path))
    digest = hashlib.sha256(path.read_bytes()).digest()
    if (response.get("VersionId") != version or response.get("ServerSideEncryption") != "aws:kms"
            or response.get("SSEKMSKeyId") != kms or response.get("ChecksumSHA256") != base64.b64encode(digest).decode()
            or digest.hex() != hex_digest):
        raise ValueError("Saved plan authenticity check failed")
    # Same commit, backend, provider versions, plan bytes. Stale state is rejected by Terraform.
    terraform.tf("apply", TF_NONINTERACTIVE, "-lock-timeout=5m", str(path))


if __name__ == "__main__":
    try:
        with tempfile.TemporaryDirectory() as directory:
            run(sys.argv[1], Path(directory))
    except Exception:
        # Do not expose provider diagnostics or plan/state values.
        print("::error::Infrastructure operation stopped. Review authorized plan storage and workflow configuration.")
        sys.exit(1)
