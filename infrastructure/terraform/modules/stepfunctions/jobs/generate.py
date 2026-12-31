"""Generate the shared ASL job pattern and the 12 in-scope job networks.

Run with --check to verify committed artifacts match the source. No AWS calls.
"""
import json
from pathlib import Path
import sys

HERE = Path(__file__).parent
# ID: (minutes, abnormal retry). BT0017/BT0021 are explicitly next phase.
JOBS = {
    "BT0001": (70, True), "BT0002": (30, True), "BT0003": (70, True),
    "BT0004": (20, False), "BT0005": (55, True), "BT0006": (15, False),
    "BT0007": (12, False), "BT0008": (8, False), "BT0009": (50, False),
    "BT0010": (60, True), "BT0011": (50, False), "BT0012": (40, False),
    "BT0013": (15, True), "BT0014": (4, False), "BT0015": (60, True),
    "BT0016": (30, False), "BT0018": (90, True), "BT0019": (30, True),
    "BT0020": (90, True),
}
# cron, maximum execution (minutes). A job can start late: the overall deadline
# watchdog is separate from this relative execution timeout.
NETS = {
    "01": ("cron(30 0 * * ? *)", 180),
    "02": ("cron(0 1 * * ? *)", 270),
    "03": ("cron(10 0 * * ? *)", 80),
    "04": ("cron(0 3 * * ? *)", 150),
    "05": ("cron(0 4 * * ? *)", 90),
    "06": ("cron(0 6 * * ? *)", 150),
    "07": ("cron(0 21 * * ? *)", 90),
    "08": ("cron(30 4 1 * ? *)", 150),
    "09": ("cron(10 * * * ? *)", 50),
    "10": ("cron(40 * * * ? *)", 45),
    "11": ("cron(0/10 * * * ? *)", 40),
    "12": ("cron(0/5 * * * ? *)", 35),
}
SUBNETS_JSON = "${subnets_json}"


def expr(s):
    return "{% " + s + " %}"

def transition(state, next_state):
    state.update({"Next": next_state} if next_state else {"End": True})
    return state

def notification(job, code, next_state):
    return transition({
        "Type": "Task", "Resource": "arn:aws:states:::sns:publish",
        "Arguments": {"TopicArn": "${alert_topic}", "Message": expr(
            f'$string({"{"}"job":"{job}","exitCode":{code},"execution":$states.context.Execution.Id{"}"})'
        )},
        "Output": {"code": code, "job": job},
    }, next_state)

def job_states(job, after=None, on_failure=None, manual=False):
    """Treat 1 as warning, 9/unknown as abnormal, never retry warning."""
    minutes, retry = JOBS[job]
    result = {}
    for attempt in range(1, 3 if retry else 2):
        n = f"{job}-run-{attempt}"
        classify = f"{job}-classify-{attempt}"
        error = f"{job}-error-{attempt}"
        retry_abnormal = f"{job}-retry" if attempt == 1 and retry else f"{job}-abnormal"
        command = ["--batch-id", job, "--timeout-minutes", str(minutes)]
        if manual:
            command = expr(
                '$append($append(' + json.dumps(command) +
                ', $exists($runAt) and $runAt != null ? ["--run-at",$runAt] : []), '
                '$exists($targetDate) and $targetDate != null ? ["--target-date",$targetDate] : [])'
            )
        result[n] = {
            "Type": "Task", "Resource": "arn:aws:states:::ecs:runTask.sync",
            "TimeoutSeconds": (minutes + 2) * 60,
            "Arguments": {
                "Cluster": "${cluster_arn}", "TaskDefinition": "${batch_task}",
                "LaunchType": "FARGATE",
                "NetworkConfiguration": {"AwsvpcConfiguration": {
                    "Subnets": ["__SUBNETS__"], "SecurityGroups": ["${batch_sg}"],
                    "AssignPublicIp": "DISABLED",
                }},
                "Overrides": {"ContainerOverrides": [{"Name": "batch", "Command": command}]},
            },
            # Handle the ECS response whether the integration reports non-zero as
            # success or as a caught task failure. Never include the raw cause in SNS.
            "Output": {"code": expr(
                '($c := $states.result.Containers[Name="batch"].ExitCode; '
                '$d := $states.result.Tasks.Containers[Name="batch"].ExitCode; '
                '$exists($c) ? $c : ($exists($d) ? $d : 9))'
            )},
            "Retry": [{"ErrorEquals": ["AmazonECS.Unknown"], "IntervalSeconds": 60, "MaxAttempts": 2, "BackoffRate": 1}],
            "Catch": [{"ErrorEquals": ["States.ALL"], "Output": expr("$states.errorOutput"), "Next": error}],
            "Next": classify,
        }
        result[error] = {
            "Type": "Pass",
            "Output": {"code": expr(
                '($raw := $states.input.Cause; '
                '$v := $exists($raw) and $type($raw)="string" and $substring($trim($raw),0,1)="{" ? $parse($raw) : {}; '
                '$c := $v.Containers[Name="batch"].ExitCode; $d := $v.Tasks.Containers[Name="batch"].ExitCode; '
                '$exists($c) ? $c : ($exists($d) ? $d : 9))'
            )},
            "Next": classify,
        }
        result[classify] = {
            "Type": "Choice",
            "Choices": [
                {"Condition": expr("$states.input.code=0"), "Next": f"{job}-ok"},
                {"Condition": expr("$states.input.code=1"), "Next": f"{job}-warn"},
            ],
            "Default": retry_abnormal,
        }
    if retry:
        result[f"{job}-retry"] = {"Type": "Wait", "Seconds": 300, "Next": f"{job}-run-2"}
    result[f"{job}-ok"] = transition({"Type": "Pass", "Output": {"job": job, "code": 0}}, after)
    result[f"{job}-warn"] = notification(job, 1, after)
    result[f"{job}-abnormal"] = notification(job, 9, on_failure)
    return result

def branch(job, after=None, failure=None, wait=0, following=None):
    states = job_states(job, after, failure)
    if following:
        states.update(job_states(following))
    start = f"{job}-run-1"
    if wait:
        states["wait-until"] = {
            "Type": "Wait",
            "Timestamp": expr(f'$fromMillis($toMillis($exists($states.input.scheduled_at) ? $states.input.scheduled_at : $states.context.Execution.StartTime) + {wait * 60000})'),
            "Next": start,
        }
        start = "wait-until"
    return {"StartAt": start, "States": states}

def net(number):
    if number == "01":
        states = job_states("BT0015", "BT0016-run-1")
        states.update(job_states("BT0016"))
        return {"StartAt": "BT0015-run-1", "States": states}
    if number == "02":
        first = [branch("BT0001", "BT0002-run-1", following="BT0002"), branch("BT0003", wait=90)]
        diff = branch("BT0004")
        diff["States"]["check-inventory"] = {
            "Type": "Choice", "Choices": [{"Condition": expr("$states.input[1].code=0 or $states.input[1].code=1"), "Next": diff["StartAt"]}],
            "Default": "skip",
        }
        diff["States"]["skip"] = {"Type": "Succeed"}
        diff["StartAt"] = "check-inventory"
        return {"StartAt": "Import", "States": {
            "Import": {"Type": "Parallel", "Branches": first, "Next": "After-import"},
            "After-import": {"Type": "Parallel", "Branches": [diff, branch("BT0005")], "End": True},
        }}
    if number in ("03", "04"):
        jobs = [branch("BT0012"), branch("BT0013")] if number == "03" else [branch("BT0018"), branch("BT0019", wait=30)]
        return {"StartAt": "Parallel-jobs", "States": {"Parallel-jobs": {"Type": "Parallel", "Branches": jobs, "End": True}}}
    return branch({"05": "BT0011", "06": "BT0010", "07": "BT0009", "08": "BT0020",
                   "09": "BT0006", "10": "BT0007", "11": "BT0008", "12": "BT0014"}[number])

def manual():
    # BT0016 is routed exclusively through the independent IAM-authenticated callback.
    allowed = sorted(JOBS)
    choices = [{"Condition": expr(f'$states.input.id="{j}"'), "Next": "Approval-enabled" if j == "BT0016" else j+"-run-1"} for j in allowed]
    states = {"Select-job": {"Type": "Choice", "Choices": choices, "Default": "Invalid"},
              "Invalid": {"Type": "Fail", "Error": "InvalidJob"}}
    for j in allowed:
        states.update(job_states(j, on_failure="Manual-failed", manual=True))
    states["Manual-failed"] = {"Type": "Fail", "Error": "ManualJobFailed"}
    states["Approval-enabled"] = {"Type": "Choice", "Choices": [{
        "Condition": expr("${approval_enabled}"), "Next": "Accounting-approval"
    }], "Default": "Approval-required"}
    states["Approval-required"] = {"Type": "Fail", "Error": "AccountingApprovalDisabled"}
    states["Accounting-approval"] = {
        "Type": "Task", "Resource": "arn:aws:states:::lambda:invoke.waitForTaskToken",
        "Arguments": {"FunctionName": "${approval_lambda_arn}", "Payload": {
            "token": expr("$states.context.Task.Token"),
            "execution": expr("$states.context.Execution.Id"),
            "entered": expr("$states.context.State.EnteredTime")
        }},
        "TimeoutSeconds": 14400,
        "Next": "BT0016-run-1"
    }
    return {"StartAt": "Validate", "States": {
        "Validate": {"Type": "Choice", "Choices": [{"Condition": expr(
            '$type($states.input.jobs)="array" and $count($states.input.jobs)>0 and '
            '$count($states.input.jobs)<=19 and $count($filter($states.input.jobs,function($v){$v in '
            + json.dumps(allowed) + '}))=$count($states.input.jobs)'
        ), "Next": "Remember"}], "Default": "Invalid-input"},
        "Invalid-input": {"Type": "Fail", "Error": "InvalidOrApprovalRequired"},
        "Remember": {"Type": "Pass", "Assign": {
            "runAt": expr("$exists($states.input.run_at) ? $states.input.run_at : null"),
            "targetDate": expr("$exists($states.input.target_date) ? $states.input.target_date : null")
        }, "Next": "Jobs"},
        "Jobs": {"Type": "Map", "Items": expr("$states.input.jobs"), "MaxConcurrency": 1,
                 "ItemSelector": {"id": expr("$states.context.Map.Item.Value")},
                 "ItemProcessor": {"ProcessorConfig": {"Mode": "INLINE"}, "StartAt": "Select-job", "States": states},
                 "End": True},
    }}

def check_graph(graph):
    states = graph["States"]
    assert graph["StartAt"] in states
    for name, state in states.items():
        for destination in [state.get("Next"), state.get("Default")] + [c["Next"] for c in state.get("Choices", [])] + [c["Next"] for c in state.get("Catch", [])]:
            assert destination is None or destination in states, (name, destination)
        for b in state.get("Branches", []):
            check_graph(b)
        if "ItemProcessor" in state:
            check_graph(state["ItemProcessor"])

def main():
    artifacts = {}
    for n in [*NETS, "90"]:
        graph = manual() if n == "90" else net(n)
        check_graph(graph)
        graph = {"QueryLanguage": "JSONata", "TimeoutSeconds": 86400 if n == "90" else NETS[n][1]*60, **graph}
        artifacts[f"jn-{n}.json.tftpl"] = json.dumps(graph, indent=2, ensure_ascii=False).replace('["__SUBNETS__"]', SUBNETS_JSON).replace('[\n              "__SUBNETS__"\n            ]', SUBNETS_JSON)
        # JSON indentation differs by nesting; replace the single marker array.
        import re
        artifacts[f"jn-{n}.json.tftpl"] = re.sub(r'\[\s*"__SUBNETS__"\s*\]', SUBNETS_JSON, artifacts[f"jn-{n}.json.tftpl"]) + "\n"
    artifacts["schedules.json"] = json.dumps({n: v[0] for n, v in NETS.items()}, indent=2) + "\n"
    for name, value in artifacts.items():
        target = HERE / name
        if "--check" in sys.argv:
            assert target.read_text() == value, f"stale: {name}"
        else:
            target.write_text(value)
if __name__ == "__main__":
    main()
