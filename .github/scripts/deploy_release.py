"""Protected runner for an image-only release. No infrastructure changes outside app root."""
import base64
import hashlib
import json
import mimetypes
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile
import time
import urllib.request

from release_manifest import ACCOUNT, DIGEST, REQUIRED_RELEASE, SHA
from release_ops import (ACTIVE, FAILED, STAGES, decode_manifest, migration_succeeded,
                         target_refs, validate_context, validate_plan)

TF_NONINTERACTIVE = "-input=false"


def invoke(args, *, cwd=None, accepted=(0,), input_bytes=None, timeout=900):
    if len(args) < 2 or args[0] not in {"aws", "docker", "terraform"}:
        raise ValueError("Unexpected executable")
    # Fixed executable, argument vector only; never interpret shell fragments.
    result = subprocess.run(args, cwd=cwd, input=input_bytes, capture_output=True,
                            timeout=timeout, check=False, shell=False)
    if result.returncode not in accepted:
        # Provider diagnostics may contain state/configuration secrets.
        raise RuntimeError(f"{args[0]} {args[1]} failed ({result.returncode})")
    return result


def aws(*args):
    result = invoke(["aws", *args, "--output", "json", "--no-cli-pager"])
    return json.loads(result.stdout) if result.stdout.strip() else {}


def identify_digest(account, service, commit):
    result = subprocess.run(["aws", "ecr", "describe-images", "--registry-id", account,
                             "--repository-name", f"ec-{service}", "--image-ids", f"imageTag={commit}",
                             "--output", "json", "--no-cli-pager"], capture_output=True, timeout=60, check=False)
    if result.returncode:
        if b"ImageNotFoundException" in result.stderr:
            return None
        raise RuntimeError("Unable to verify ECR image")
    details = json.loads(result.stdout)["imageDetails"]
    if len(details) != 1:
        raise RuntimeError("Unexpected image metadata")
    return details[0]["imageDigest"]


def login(account):
    registry = f"{account}.dkr.ecr.ap-northeast-1.amazonaws.com"
    password = invoke(["aws", "ecr", "get-login-password"]).stdout
    invoke(["docker", "login", "--username", "AWS", "--password-stdin", registry], input_bytes=password)
    return registry


def validate_promotion(digests, source_account, account, commit):
    # Validate at the command boundary as well as at manifest decoding.
    if not SHA.fullmatch(commit) or not ACCOUNT.fullmatch(source_account) or not ACCOUNT.fullmatch(account):
        raise ValueError("Invalid promotion identity")
    if set(digests) != REQUIRED_RELEASE or any(not DIGEST.fullmatch(digest) for digest in digests.values()):
        raise ValueError("Invalid promotion image set")
    # Canonical hexadecimal tag, not an arbitrary string supplied by the manifest.
    return bytes.fromhex(commit).hex()


def promote(digests, source_account, account, commit, work):
    commit = validate_promotion(digests, source_account, account, commit)
    # The source tag must still match the scanned manifest. Never rebuild images.
    for service, digest in digests.items():
        if identify_digest(source_account, service, commit) != digest:
            raise RuntimeError("Source image digest mismatch")
        existing = identify_digest(account, service, commit)
        if existing is not None and existing != digest:
            raise RuntimeError("Target image tag conflict")
    if account == source_account:
        return
    scanner = os.environ.get("SKOPEO_IMAGE", "")
    if not re.fullmatch(r"[a-zA-Z0-9][a-zA-Z0-9./:_-]*@sha256:[a-f0-9]{64}", scanner):
        raise ValueError("Provide approved digest-pinned Skopeo image")
    source, target = login(source_account), login(account)
    for service, digest in sorted(digests.items()):
        if identify_digest(account, service, commit) is None:
            invoke(["docker", "run", "--rm", "--mount",
                    f"type=bind,src={work / 'docker'},dst=/auth,readonly",
                    "--", scanner, "copy", "--all", "--preserve-digests", "--authfile", "/auth/config.json",
                    f"docker://{source}/ec-{service}@{digest}", f"docker://{target}/ec-{service}:{commit}"])
        if identify_digest(account, service, commit) != digest:
            raise RuntimeError("Target image digest mismatch")


def assume_role(role, work):
    token_path = work / "oidc"
    request = urllib.request.Request(
        os.environ["ACTIONS_ID_TOKEN_REQUEST_URL"] + "&audience=sts.amazonaws.com",
        headers={"Authorization": "Bearer " + os.environ["ACTIONS_ID_TOKEN_REQUEST_TOKEN"]})
    with urllib.request.urlopen(request, timeout=15) as response:
        token_path.write_text(json.load(response)["value"])
    # Explicit duration covers sequential native canary/bake windows. No token output.
    response = aws("sts", "assume-role-with-web-identity", "--role-arn", role,
                   "--role-session-name", "app-release-" + os.environ["GITHUB_RUN_ID"],
                   "--web-identity-token", "file://" + str(token_path), "--duration-seconds", "14400")
    token_path.unlink()
    credentials = response["Credentials"]
    os.environ.update(AWS_ACCESS_KEY_ID=credentials["AccessKeyId"],
                      AWS_SECRET_ACCESS_KEY=credentials["SecretAccessKey"],
                      AWS_SESSION_TOKEN=credentials["SessionToken"])


class TerraformRelease:
    def __init__(self, root, work, cfg, environment, account):
        self.root, self.work, self.cfg = root, work, cfg
        self.environment, self.account = environment, account
        backend = work / "backend.hcl"
        backend.write_text(f'bucket = "{cfg["state_bucket"]}"\nkey = "{environment}/app/terraform.tfstate"\n')
        self.tf("init", TF_NONINTERACTIVE, f"-backend-config={backend}")

    def tf(self, *args, accepted=(0,)):
        return invoke(["terraform", *args], cwd=self.root, accepted=accepted, timeout=1800)

    def context(self):
        value = json.loads(self.tf("output", "-json", "release_context").stdout)
        return validate_context(value, self.account, self.environment)

    def plan(self, images):
        inputs, plan = self.work / "inputs.json", self.work / "release.plan"
        inputs.write_text(json.dumps(self.cfg | {"images": images}))
        result = self.tf("plan", TF_NONINTERACTIVE, "-lock-timeout=5m", "-detailed-exitcode",
                         f"-var-file={inputs}", f"-out={plan}", accepted=(0, 2))
        return result.returncode, plan

    def preflight(self, context):
        code, _ = self.plan(context["images"])
        if code != 0:
            raise RuntimeError("Resolve infrastructure differences before an application release")
        for service, task in context["service_tasks"].items():
            if not service_stable(context["cluster"], service, task):
                raise RuntimeError("Service is not stable on its expected task revision")

    def stage(self, stage, ref):
        context = self.context()
        old = context["images"][stage]
        if old == ref:
            return context
        code, plan = self.plan(context["images"] | {stage: ref})
        if code != 2:
            raise RuntimeError("Expected image change")
        value = json.loads(self.tf("show", "-json", str(plan)).stdout)
        validate_plan(value, stage, old, ref)
        # Apply the exact inspected plan, not a freshly calculated plan.
        self.tf("apply", TF_NONINTERACTIVE, "-lock-timeout=5m", str(plan))
        updated = self.context()
        if updated["images"][stage] != ref:
            raise RuntimeError("Unexpected image after Terraform apply")
        return updated


def service_stable(cluster, service, task):
    response = aws("ecs", "describe-services", "--cluster", cluster, "--services", service)
    services = response["services"]
    if response.get("failures") or len(services) != 1:
        return False
    data = services[0]
    return (data.get("status") == "ACTIVE" and data.get("taskDefinition") == task
            and data.get("desiredCount", 0) > 0 and data.get("runningCount") == data.get("desiredCount")
            and data.get("pendingCount") == 0)


def deployments(cluster, service):
    result = aws("ecs", "list-service-deployments", "--cluster", cluster, "--service", service)
    return result.get("serviceDeployments", [])


def deployment_status(cluster, service, task):
    latest = max(deployments(cluster, service), key=lambda x: x["createdAt"], default=None)
    if latest is None:
        return None
    revision = aws("ecs", "describe-service-revisions",
                   "--service-revision-arns", latest["targetServiceRevisionArn"])
    versions = revision.get("serviceRevisions", [])
    if len(versions) != 1 or versions[0].get("taskDefinition") != task:
        return None
    return latest["status"]


def wait_service(cluster, service, task):
    deadline = time.monotonic() + 65 * 60
    while time.monotonic() < deadline:
        status = deployment_status(cluster, service, task)
        if status in FAILED:
            raise RuntimeError("ECS deployment failed; inspect native rollback before further changes")
        if status == "SUCCESSFUL" and service_stable(cluster, service, task):
            return
        time.sleep(20)
    raise RuntimeError("ECS did not report successful deployment before deadline")


def migrate(context, commit, environment):
    task = context["migration_task"]
    client_token = hashlib.sha256(f"{environment}:{commit}:migration".encode()).hexdigest()
    task_info = aws("ecs", "run-task", "--cluster", context["cluster"], "--task-definition", task,
                    "--launch-type", "FARGATE", "--count", "1", "--platform-version", "1.4.0",
                    "--client-token", client_token, "--network-configuration", json.dumps(
                        {"awsvpcConfiguration": {"subnets": context["migration_subnets"],
                         "securityGroups": [context["migration_sg"]], "assignPublicIp": "DISABLED"}}))
    if task_info.get("failures") or len(task_info.get("tasks", [])) != 1:
        raise RuntimeError("Migration task could not start")
    arn = task_info["tasks"][0]["taskArn"]
    deadline = time.monotonic() + 30 * 60
    while time.monotonic() < deadline:
        info = aws("ecs", "describe-tasks", "--cluster", context["cluster"], "--tasks", arn)
        tasks = info.get("tasks", [])
        if not info.get("failures") and len(tasks) == 1 and tasks[0].get("lastStatus") == "STOPPED":
            if migration_succeeded(tasks[0], task):
                return
            raise RuntimeError("Migration did not finish with exit code 0")
        time.sleep(10)
    raise RuntimeError("Migration status is unknown; do not retry until inspected")


def immutable_upload(bucket, key, file, account):
    digest = hashlib.sha256(file.read_bytes()).digest()
    checksum = base64.b64encode(digest).decode()
    # Existing identical objects are reusable. Never overwrite old Next.js chunks.
    result = subprocess.run(["aws", "s3api", "head-object", "--bucket", bucket, "--key", key,
                             "--expected-bucket-owner", account, "--checksum-mode", "ENABLED",
                             "--output", "json", "--no-cli-pager"], capture_output=True, timeout=60, check=False)
    if result.returncode == 0:
        if json.loads(result.stdout).get("ChecksumSHA256") != checksum:
            raise RuntimeError("Static file key collision or unavailable checksum")
        return
    if not (b"(404)" in result.stderr or b"NoSuchKey" in result.stderr):
        raise RuntimeError("Unable to verify existing static file")
    content_type = mimetypes.guess_type(file.name)[0] or "application/octet-stream"
    aws("s3api", "put-object", "--bucket", bucket, "--key", key, "--body", str(file),
        "--expected-bucket-owner", account, "--if-none-match", "*", "--checksum-sha256", checksum,
        "--content-type", content_type, "--cache-control", "public,max-age=31536000,immutable")


def publish_static(context, image, account, work):
    login(account)
    invoke(["docker", "pull", "--platform", "linux/arm64", image])
    container = invoke(["docker", "create", "--platform", "linux/arm64", image]).stdout.decode().strip()
    if not re.fullmatch(r"[a-f0-9]{64}", container):
        raise RuntimeError("Unexpected container ID")
    directory = work / "static"
    directory.mkdir()
    try:
        invoke(["docker", "cp", f"{container}:/opt/nexaluvia/.next/static/.", str(directory)])
    finally:
        invoke(["docker", "rm", container])
    files = sorted(directory.rglob("*"))
    if not files:
        raise RuntimeError("Missing static assets")
    for file in files:
        if file.is_symlink():
            raise RuntimeError("Symlink in static assets")
        if file.is_file():
            relative = file.relative_to(directory).as_posix()
            if not re.fullmatch(r"[a-zA-Z0-9_./%+@~-]+", relative):
                raise RuntimeError("Unexpected static asset key")
            immutable_upload(context["static_bucket"], "www/_next/static/" + relative, file, account)


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


def smoke(cfg):
    opener = urllib.request.build_opener(NoRedirect())
    for service in ("www", "api"):
        host = cfg["hosts"][service]
        if not re.fullmatch(r"[A-Za-z0-9.-]+\.[A-Za-z]{2,}", host):
            raise RuntimeError("Invalid smoke host")
        with opener.open(f"https://{host}/health", timeout=15) as response:
            if response.status != 200:
                raise RuntimeError("HTTP health check failed")


def release_configuration(environment, operation):
    if environment not in {"test", "stg", "prod"} or operation not in {"deploy", "rollback"}:
        raise ValueError("Invalid release operation")
    cfg = json.loads(os.environ.pop("TFVARS_JSON"))
    account, source = cfg["account_id"], os.environ["RELEASE_SOURCE_ACCOUNT"]
    if not ACCOUNT.fullmatch(account) or not ACCOUNT.fullmatch(source):
        raise ValueError("Invalid AWS account")
    if not re.fullmatch(r"[a-z0-9][a-z0-9.-]{1,61}[a-z0-9]", cfg["state_bucket"]):
        raise ValueError("Invalid state bucket")
    role = f"arn:aws:iam::{account}:role/ec-{environment}-github-app-release"
    if os.environ["APP_RELEASE_ROLE_ARN"] != role or (environment != "prod" and account != source) or (environment == "prod" and account == source):
        raise ValueError("Unexpected account or role")
    return cfg, account, source, role


def release(value, workspace, environment, operation, work):
    cfg, account, source, role = release_configuration(environment, operation)
    digests = decode_manifest(value, source)
    refs = target_refs(digests, account)
    os.environ.update(AWS_REGION="ap-northeast-1", AWS_DEFAULT_REGION="ap-northeast-1", AWS_PAGER="",
                      TF_IN_AUTOMATION="1", TF_INPUT="0", TF_DATA_DIR=str(work / "tf-data"),
                      DOCKER_CONFIG=str(work / "docker"))
    assume_role(role, work)
    if aws("sts", "get-caller-identity")["Account"] != account:
        raise ValueError("AWS account mismatch")
    terraform = TerraformRelease(workspace / f"infrastructure/terraform/envs/{environment}/app", work,
                                 cfg, environment, account)
    context = terraform.context()
    terraform.preflight(context)
    for service in context["service_tasks"]:
        if any(x["status"] in ACTIVE for x in deployments(context["cluster"], service)):
            raise RuntimeError("Existing ECS deployment is in progress")
    # Log non-secret rollback identity before mutations.
    print(json.dumps({"environment": environment, "candidate": value["commit"],
                      "operation": operation, "previous_images": context["images"]}, sort_keys=True), flush=True)
    promote(digests, source, account, value["commit"], work)
    if operation == "deploy":
        context = terraform.stage("migration", refs["migration"])
        migrate(context, value["commit"], environment)
        print("Migration successful", flush=True)
    publish_static(context, refs["www"], account, work)
    for stage in STAGES[1:]:
        old = context["images"][stage]
        context = terraform.stage(stage, refs[stage])
        if stage != "batch" and old != refs[stage]:
            wait_service(context["cluster"], stage, context["service_tasks"][stage])
        print(f"{stage}: applied and verified", flush=True)
    smoke(cfg)
    print("Public health checks passed", flush=True)


def main():
    try:
        environment, operation = sys.argv[1:]
        # The workflow verifies this artifact before invoking the release script.
        # No user-controlled path is accepted by the command-line interface.
        manifest_path = Path("release-candidate.json")
        if manifest_path.is_symlink() or not manifest_path.is_file():
            raise ValueError("Missing or invalid release manifest")
        value = json.loads(manifest_path.read_text(encoding="utf-8"))
        with tempfile.TemporaryDirectory() as directory:
            release(value, Path.cwd(), environment, operation, Path(directory))
    except (ValueError, RuntimeError, KeyError, OSError, subprocess.TimeoutExpired):
        # Never print raw provider errors, configuration secrets or credentials.
        print("::error::Release halted. Inspect the last successful stage and native deployment status before recovery.")
        sys.exit(1)


if __name__ == "__main__":
    main()
