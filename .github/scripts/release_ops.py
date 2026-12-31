"""Release policy and offline-verifiable Terraform plan guard."""
import json
import re

from release_manifest import ACCOUNT, DIGEST, REQUIRED_RELEASE, SHA, manifest

STAGES = ("migration", "api", "www", "admin", "batch")
ACTIVE = {"PENDING", "IN_PROGRESS", "STOP_REQUESTED", "ROLLBACK_REQUESTED", "ROLLBACK_IN_PROGRESS"}
FAILED = {"STOPPED", "ROLLBACK_SUCCESSFUL", "ROLLBACK_FAILED"}
ENVIRONMENTS = {"dev", "test", "stg", "prod"}
IMAGE = re.compile(r"(\d{12})\.dkr\.ecr\.ap-northeast-1\.amazonaws\.com/ec-([a-z-]+)@(sha256:[0-9a-f]{64})", re.ASCII)


def decode_manifest(value, source_account, *, require_complete=True):
    if not isinstance(value, dict) or not ACCOUNT.fullmatch(source_account):
        raise ValueError("Invalid release identity")
    if type(value.get("complete")) is not bool:
        raise ValueError("Invalid completion flag")
    complete = value["complete"]
    if require_complete and not complete:
        raise ValueError("Candidate is incomplete")
    images = value.get("images")
    if not isinstance(images, dict):
        raise ValueError("Missing image map")
    digests = {}
    for service, image in images.items():
        match = IMAGE.fullmatch(image) if isinstance(image, str) else None
        if not match or match.group(1) != source_account or match.group(2) != service:
            raise ValueError("Untrusted image reference")
        digests[service] = match.group(3)
    if manifest(value.get("commit"), source_account, digests, complete) != value:
        raise ValueError("Unexpected manifest fields")
    return digests


def target_refs(digests, target_account):
    if not ACCOUNT.fullmatch(target_account) or set(digests) != REQUIRED_RELEASE:
        raise ValueError("Incomplete target release")
    if any(not DIGEST.fullmatch(digest) for digest in digests.values()):
        raise ValueError("Invalid target digest")
    return {name: f"{target_account}.dkr.ecr.ap-northeast-1.amazonaws.com/ec-{name}@{digest}"
            for name, digest in digests.items()}


def task_address(stage):
    group = "job" if stage in {"migration", "batch"} else "main"
    return f'module.app.module.ecs.aws_ecs_task_definition.{group}["{stage}"]'


def service_address(stage):
    return f'module.app.module.ecs.aws_ecs_service.main["{stage}"]'


def batch_address(address):
    return re.fullmatch(r'module\.app\.module\.stepfunctions\.aws_sfn_state_machine\.jobnet\["(?:0[1-9]|1[0-2]|90)"\]', address)


def changed_fields(change):
    before, after = change.get("before"), change.get("after")
    if not isinstance(before, dict) or not isinstance(after, dict):
        raise ValueError("Unexpected resource creation/deletion")
    return {key for key in before.keys() | after.keys() if before.get(key) != after.get(key)}


def has_unknown(value):
    if isinstance(value, dict):
        return any(has_unknown(item) for item in value.values())
    if isinstance(value, list):
        return any(has_unknown(item) for item in value)
    return value is True


def only_unknown(change, allowed):
    unknown = change.get("after_unknown", {})
    if not isinstance(unknown, dict):
        return False
    return all(not has_unknown(value) or key in allowed for key, value in unknown.items())


def validate_task(change, stage, old, new):
    if change["actions"] not in (["delete", "create"], ["create", "delete"]):
        raise ValueError("Expected task definition replacement")
    computed = {"arn", "arn_without_revision", "revision", "id", "tags_all"}
    allowed = computed | {"container_definitions"}
    if not changed_fields(change).issubset(allowed) or not only_unknown(change, computed):
        raise ValueError("Task replacement changes unrelated configuration")
    if change.get("replace_paths") != [["container_definitions"]]:
        raise ValueError("Task replacement not caused solely by containers")
    before = json.loads(change["before"]["container_definitions"])
    after = json.loads(change["after"]["container_definitions"])
    # Preserve every other container setting, including sidecars, roles and environment.
    matches = [c for c in before if c.get("name") == stage]
    if len(matches) != 1 or matches[0].get("image") != old:
        raise ValueError("Prior task image does not match state")
    matches[0]["image"] = new
    if before != after:
        raise ValueError("Task containers changed beyond image")


def validate_update(change, field, message):
    if (change["actions"] != ["update"] or
            not changed_fields(change).issubset({field}) or not only_unknown(change, {field})):
        raise ValueError(message)


def validate_release_change(resource, stage, old, new):
    change = resource["change"]
    actions = change["actions"]
    if actions == ["no-op"] or (resource.get("mode") == "data" and actions == ["read"]):
        return None
    address = resource["address"]
    if address == task_address(stage):
        validate_task(change, stage, old, new)
        return "task"
    if stage in {"api", "www", "admin"} and address == service_address(stage):
        validate_update(change, "task_definition", "Unrelated ECS service change")
        return "service"
    if stage == "batch" and batch_address(address):
        validate_update(change, "definition", "Unrelated jobnet change")
        return "batch"
    raise ValueError("Plan includes non-release infrastructure changes")


def validate_plan(plan, stage, old, new):
    """Only existing image-related resources may be modified by this release."""
    if stage not in STAGES or old == new or plan.get("errored") or plan.get("complete") is False:
        raise ValueError("Invalid image plan")
    # Do not overwrite drift, including unexpected ECS manual changes.
    if any(x.get("change", {}).get("actions") != ["no-op"] for x in plan.get("resource_drift", [])):
        raise ValueError("Resolve resource drift before release")
    seen = {validate_release_change(resource, stage, old, new)
            for resource in plan.get("resource_changes", [])}
    required = {"task"}
    if stage in {"api", "www", "admin"}:
        required.add("service")
    if stage == "batch":
        required.add("batch")
    if not required.issubset(seen):
        raise ValueError("Required release changes are missing")


def migration_succeeded(task, expected_arn):
    containers = [c for c in task.get("containers", []) if c.get("name") == "migration"]
    return (task.get("taskDefinitionArn") == expected_arn
            and task.get("lastStatus") == "STOPPED"
            and task.get("stopCode") == "EssentialContainerExited"
            and len(containers) == 1 and type(containers[0].get("exitCode")) is int
            and containers[0]["exitCode"] == 0)


def validate_context_tasks(context, account, environment):
    if not re.fullmatch(f"arn:aws:ecs:ap-northeast-1:{account}:task-definition/ec-{environment}-migration:[0-9]+",
                        context.get("migration_task") or ""):
        raise ValueError("Migration task is not configured")
    if set(context.get("service_tasks", {})) != {"api", "www", "admin"}:
        raise ValueError("Service tasks are not configured")
    for service, arn in context["service_tasks"].items():
        if not re.fullmatch(f"arn:aws:ecs:ap-northeast-1:{account}:task-definition/ec-{environment}-{service}:[0-9]+", arn):
            raise ValueError("Unexpected task definition")


def validate_context_network(context):
    subnets = context.get("migration_subnets", [])
    if not subnets or not all(re.fullmatch(r"subnet-[a-f0-9]+", x) for x in subnets):
        raise ValueError("Invalid migration subnets")
    if not re.fullmatch(r"sg-[a-f0-9]+", context.get("migration_sg", "")):
        raise ValueError("Invalid migration security group")
    if not re.fullmatch(r"[a-z0-9][a-z0-9.-]{1,61}[a-z0-9]", context.get("static_bucket", "")):
        raise ValueError("Invalid static bucket")


def validate_context(context, account, environment):
    if environment not in ENVIRONMENTS or not ACCOUNT.fullmatch(account):
        raise ValueError("Unexpected environment")
    if context.get("cluster") != f"ec-{environment}":
        raise ValueError("Unexpected cluster")
    images = context.get("images", {})
    for service in REQUIRED_RELEASE:
        match = IMAGE.fullmatch(images.get(service, ""))
        if not match or match.group(1) != account or match.group(2) != service:
            raise ValueError("Initialize all task images in the app root first")
    validate_context_tasks(context, account, environment)
    validate_context_network(context)
    return context
