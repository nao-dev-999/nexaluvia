"""Narrow operator API. IAM invocation is the authentication boundary."""
import json
import os
import re
from datetime import date, datetime
from zoneinfo import ZoneInfo
from uuid import UUID


ALLOWED_JOBS = frozenset(f"BT{i:04d}" for i in range(1, 21)) - {"BT0017"}


def validate(event, config):
    if not isinstance(event, dict):
        raise ValueError("Request must be an object")
    action = event.get("action")
    schemas = {
        "scale": {"action", "service", "count"},
        "schedule": {"action", "jobnet", "enabled"},
        "retry": {"action", "jobs", "target_date", "request_id"},
        "maintenance": {"action", "enabled"},
    }
    if action not in schemas or set(event) != schemas[action]:
        raise ValueError("Unknown action or unexpected fields")
    if action == "scale":
        validate_scale(event, config)
    elif action == "schedule":
        if event["jobnet"] not in config["schedules"] or type(event["enabled"]) is not bool:
            raise ValueError("Invalid jobnet or state")
    elif action == "maintenance":
        if not config.get("maintenance") or type(event["enabled"]) is not bool:
            raise ValueError("Invalid maintenance state")
    else:
        validate_retry(event, config)
    return action


def validate_scale(event, config):
    limits = config["services"].get(event["service"])
    count = event["count"]
    if limits is None or type(count) is not int or not limits[0] <= count <= limits[1]:
        raise ValueError("Service or count outside approved bounds")


def validate_retry(event, config):
    jobs = event["jobs"]
    if not config.get("manual") or not isinstance(jobs, list) or not jobs:
        raise ValueError("Manual jobnet unavailable or jobs missing")
    if any(not isinstance(j, str) or j not in ALLOWED_JOBS for j in jobs) or len(set(jobs)) != len(jobs):
        raise ValueError("Invalid or duplicate job")
    if not isinstance(event["target_date"], str) or not re.fullmatch(r"\d{4}-\d{2}-\d{2}", event["target_date"]):
        raise ValueError("Expected target date in YYYY-MM-DD")
    if date.fromisoformat(event["target_date"]) > datetime.now(ZoneInfo("Asia/Tokyo")).date():
        raise ValueError("Future target date")
    if str(UUID(event["request_id"])) != event["request_id"]:
        raise ValueError("Expected canonical UUID request id")


def update_schedule(client, event, config):
    spec = config["schedules"][event["jobnet"]]
    state = client.get_schedule(Name=spec["name"], GroupName=config["schedule_group"])
    # Refuse to act if someone modified the deployed target or role.
    if state["Target"]["Arn"] != spec["arn"] or state["Target"]["RoleArn"] != config["schedule_role"]:
        raise ValueError("Unexpected schedule target")
    fields = {"Name", "GroupName", "ScheduleExpression", "ScheduleExpressionTimezone",
              "FlexibleTimeWindow", "Target", "Description", "StartDate", "EndDate",
              "KmsKeyArn", "ActionAfterCompletion"}
    request = {k: v for k, v in state.items() if k in fields}
    request["State"] = "ENABLED" if event["enabled"] else "DISABLED"
    client.update_schedule(**request)


def update_maintenance(client, event, config):
    # API first when enabling; front first when disabling. A partial failure is
    # safely retryable with the same desired value. The payment webhook is untouched.
    order = ("api", "www") if event["enabled"] else ("www", "api")
    for service in order:
        rule = config["maintenance"][service]
        host = rule["host"] if event["enabled"] else "maintenance-disabled.invalid"
        client.modify_rule(RuleArn=rule["arn"], Conditions=[{
            "Field": "host-header", "HostHeaderConfig": {"Values": [host]}
        }])


def handler(event, _context):
    import boto3

    config = json.loads(os.environ["CONFIG"])
    action = validate(event, config)
    if action == "scale":
        boto3.client("ecs").update_service(
            cluster=config["cluster"], service=event["service"], desiredCount=event["count"]
        )
    elif action == "schedule":
        update_schedule(boto3.client("scheduler"), event, config)
    elif action == "maintenance":
        update_maintenance(boto3.client("elbv2"), event, config)
    else:
        # The manual state machine still enforces distinct approvers for BT0016.
        response = boto3.client("stepfunctions").start_execution(
            stateMachineArn=config["manual"],
            name="ops-" + event["request_id"],
            input=json.dumps({"jobs": event["jobs"], "target_date": event["target_date"]},
                             separators=(",", ":")),
        )
        return {"executionArn": response["executionArn"]}
    return {"status": "ok", "action": action}
