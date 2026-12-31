"""Compare planned JST job occurrences with Step Functions execution history."""
import json
import os
from datetime import datetime, timedelta, timezone
from zoneinfo import ZoneInfo

JST = ZoneInfo("Asia/Tokyo")
# minute of day, finish minute, day-of-month (0 = every day)
DAILY = {"01": (30, 180, 0), "02": (60, 300, 0), "03": (10, 60, 0),
         "04": (180, 300, 0), "05": (240, 300, 0), "06": (360, 480, 0),
         "07": (1260, 1320, 0), "08": (270, 390, 1)}


def plans_for_day(number, day, custom):
    if custom is not None or number in DAILY:
        start, end, monthday = custom if custom is not None else DAILY[number]
        return [] if monthday and day.day != monthday else [(start, end, True)]
    if number == "09":
        return [(h * 60 + 10, h * 60 + 30, False) for h in range(24)]
    if number == "10":
        return [(h * 60 + 40, h * 60 + 55, False) for h in range(24)]
    interval = 10 if number == "11" else 5
    return [(m, m + interval, False) for m in range(0, 1440, interval)]


def occurrences(number, now, custom=None):
    """Return deadlines within the 15-minute observation window; catch one missed poll."""
    today = now.astimezone(JST).replace(hour=0, minute=0, second=0, microsecond=0)
    window_start = now - timedelta(minutes=15)
    for offset in (-1, 0):
        day = today + timedelta(days=offset)
        for start, end, warn in plans_for_day(number, day, custom):
            due = day + timedelta(minutes=start)
            deadline = day + timedelta(minutes=end if end > start else end + 1440)
            if window_start <= deadline <= now:
                yield due, deadline, "Exceeded"
            if warn and deadline - timedelta(minutes=10) <= now < deadline:
                yield due, deadline, "Warning"


def completed(executions, due, deadline, now):
    return any(due <= x["startDate"] < deadline and
               x.get("stopDate") is not None and x["stopDate"] <= min(now, deadline)
               for x in executions)


def recent_executions(sf, arn, oldest):
    executions = []
    for page in sf.get_paginator("list_executions").paginate(stateMachineArn=arn):
        rows = page["executions"]
        executions.extend(x for x in rows if x["startDate"] >= oldest)
        if any(x["startDate"] < oldest for x in rows):
            break
    return executions


def report_deadline(table, cw, ns, number, due, deadline, kind, now):
    key = f"{number}/{due.isoformat()}/{kind}"
    try:
        table.put_item(Item={"id": key, "expires": int((now + timedelta(days=3)).timestamp())},
                       ConditionExpression="attribute_not_exists(id)")
    except table.meta.client.exceptions.ConditionalCheckFailedException:
        return
    try:
        cw.put_metric_data(Namespace=ns, MetricData=[{
            "MetricName": "JobDeadline" + kind + "Count", "Value": 1, "Unit": "Count"
        }])
        print(json.dumps({"jobnet": "JN00" + number, "deadline": deadline.isoformat(), "state": kind}))
    except Exception:
        table.delete_item(Key={"id": key})
        raise


def approved_checks(scheduler, number, spec, now):
    schedule = scheduler.get_schedule(Name=spec["name"], GroupName=spec["group"])
    if schedule["State"] != "ENABLED":
        return []
    # A changed schedule must not silently cause false alerts.
    if schedule["ScheduleExpression"] != spec["cron"]:
        raise RuntimeError("Schedule differs from approved deadline configuration: " + number)
    return list(occurrences(number, now, spec.get("deadline")))


def handler(event, context):
    import boto3
    sf = boto3.client("stepfunctions")
    scheduler = boto3.client("scheduler")
    cw = boto3.client("cloudwatch")
    table = boto3.resource("dynamodb").Table(os.environ["TABLE"])
    cfg = json.loads(os.environ["CONFIG"])
    now = datetime.now(timezone.utc)
    ns = os.environ["NAMESPACE"]
    for number, spec in cfg.items():
        checks = approved_checks(scheduler, number, spec, now)
        if not checks:
            continue
        executions = recent_executions(sf, spec["arn"], min(due for due, _, _ in checks))
        for due, deadline, kind in checks:
            if not completed(executions, due, deadline, now):
                report_deadline(table, cw, ns, number, due, deadline, kind, now)
    cw.put_metric_data(Namespace=ns, MetricData=[{"MetricName": "JobWatchHeartbeat", "Value": 1, "Unit": "Count"}])
