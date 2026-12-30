import importlib.util
import json
import os
import sys
from unittest.mock import Mock, patch
import unittest
from datetime import datetime, timedelta
from pathlib import Path
from zoneinfo import ZoneInfo

ROOT = Path(__file__).resolve().parents[1] / "modules"
def load(name, path):
    spec = importlib.util.spec_from_file_location(name, ROOT / path)
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    return mod

watch = load("watch", "lambda/lambda/job_watch.py")
approval = load("approval", "lambda/lambda/accounting_approval.py")
rotation = load("rotation", "lambda-data/lambda/db_rotation.py")
JST = ZoneInfo("Asia/Tokyo")

class JobWatch(unittest.TestCase):
    def test_warning(self):
        now = datetime(2026, 12, 30, 2, 55, tzinfo=JST)
        self.assertEqual([x[2] for x in watch.occurrences("01", now)], ["Warning"])
    def test_missed_deadline(self):
        now = datetime(2026, 12, 30, 3, 5, tzinfo=JST)
        due, deadline, kind = next(watch.occurrences("01", now))
        self.assertEqual(kind, "Exceeded")
        self.assertTrue(watch.completed([{"startDate": due, "stopDate": deadline}], due, deadline, now))
        self.assertFalse(watch.completed([{"startDate": due}], due, deadline, now))
        self.assertFalse(watch.completed([{"startDate": due, "stopDate": deadline+timedelta(minutes=1)}], due, deadline, now))
    def test_monthly(self):
        self.assertEqual(list(watch.occurrences("08", datetime(2026, 12, 30, 6, 30, tzinfo=JST))), [])
        self.assertTrue(list(watch.occurrences("08", datetime(2027, 1, 1, 6, 30, tzinfo=JST))))
    def test_midnight(self):
        self.assertTrue(any(x[1].hour == 0 and x[1].minute == 0 for x in watch.occurrences("12", datetime(2027, 1, 1, 0, 2, tzinfo=JST))))

class Approval(unittest.TestCase):
    def test_identity_from_gateway(self):
        event = {"requestContext":{"authorizer":{"iam":{"userArn":"arn:aws:sts::123456789012:assumed-role/AWSReservedSSO_confirm_abc/NAO"}}}}
        self.assertEqual(approval.identity(event), "nao")
        with self.assertRaises(ValueError):
            approval.identity({"body":"fake"})
    def test_non_sso_rejected(self):
        with self.assertRaises(ValueError):
            approval.identity({"requestContext":{"authorizer":{"iam":{"userArn":"arn:aws:sts::123456789012:assumed-role/arbitrary/NAO"}}}})


    def test_confirm_requires_explicit_confirmation(self):
        table = Mock()
        for body in ("{}", "[]", "not-json", '{"notImported": false}'):
            self.assertEqual(approval.confirm({"body": body}, table, "key", "user", 100)["statusCode"], 400)
        table.update_item.assert_not_called()
        response = approval.confirm({"body": '{"notImported": true}'}, table, "key", "user", 100)
        self.assertEqual(response["statusCode"], 200)
        self.assertEqual(table.update_item.call_args.kwargs["ExpressionAttributeValues"][":old"], "PENDING")

    def test_same_user_cannot_approve(self):
        table, sf = Mock(), Mock()
        response = approval.approve(table, sf, "key", {"confirmedBy": "user"}, "user", 100)
        self.assertEqual(response["statusCode"], 403)
        table.update_item.assert_not_called()
        sf.send_task_success.assert_not_called()


operator = load("operator", "lambda/lambda/operator_control.py")

class Operator(unittest.TestCase):
    config = {
        "services": {"api": [2, 10]},
        "schedules": {"01": {}},
        "manual": "test-manual",
    }

    def test_scale_bounds(self):
        self.assertEqual(operator.validate({"action": "scale", "service": "api", "count": 5}, self.config), "scale")
        for count in [0, 11, True, "2"]:
            with self.assertRaises(ValueError):
                operator.validate({"action": "scale", "service": "api", "count": count}, self.config)

    def test_schedule_fields(self):
        self.assertEqual(operator.validate({"action": "schedule", "jobnet": "01", "enabled": False}, self.config), "schedule")
        with self.assertRaises(ValueError):
            operator.validate({"action": "schedule", "jobnet": "01", "enabled": False, "target": "other"}, self.config)

    def test_maintenance(self):
        cfg = dict(self.config, maintenance={"api": {}, "www": {}})
        self.assertEqual(operator.validate({"action": "maintenance", "enabled": True}, cfg), "maintenance")
        with self.assertRaises(ValueError):
            operator.validate({"action": "maintenance", "enabled": True, "host": "other"}, cfg)

    def test_schedule_preserves_target(self):
        cfg = dict(self.config, schedules={"01":{"name":"test-jn-01","arn":"machine"}},
                   schedule_group="jobs", schedule_role="role")
        client = Mock()
        target = {"Arn":"machine", "RoleArn":"role", "Input":"fixed"}
        client.get_schedule.return_value = {"Name":"test-jn-01","GroupName":"jobs",
                                            "ScheduleExpression":"cron(fixed)",
                                            "FlexibleTimeWindow":{"Mode":"OFF"}, "Target":target,
                                            "State":"ENABLED"}
        sdk = Mock()
        sdk.client.return_value = client
        with patch.dict(sys.modules, {"boto3": sdk}), patch.dict(os.environ, {"CONFIG":json.dumps(cfg)}):
            operator.handler({"action":"schedule","jobnet":"01","enabled":False}, None)
            request = client.update_schedule.call_args.kwargs
            self.assertEqual(request["Target"], target)
            self.assertEqual(request["State"], "DISABLED")
            client.update_schedule.reset_mock()
            target["Arn"] = "unapproved"
            with self.assertRaises(ValueError):
                operator.handler({"action":"schedule","jobnet":"01","enabled":True}, None)
            client.update_schedule.assert_not_called()

    def test_maintenance_preserves_rules_and_order(self):
        cfg = dict(self.config, maintenance={"api":{"arn":"api","host":"api.example.com"},
                                             "www":{"arn":"www","host":"www.example.com"}})
        sdk = Mock()
        client = sdk.client.return_value
        with patch.dict(sys.modules, {"boto3":sdk}), patch.dict(os.environ, {"CONFIG":json.dumps(cfg)}):
            operator.handler({"action":"maintenance","enabled":True}, None)
            self.assertEqual([c.kwargs["RuleArn"] for c in client.modify_rule.call_args_list], ["api","www"])
            client.modify_rule.reset_mock()
            operator.handler({"action":"maintenance","enabled":False}, None)
            self.assertEqual([c.kwargs["RuleArn"] for c in client.modify_rule.call_args_list], ["www","api"])
            self.assertEqual(client.modify_rule.call_args.kwargs["Conditions"][0]["HostHeaderConfig"]["Values"], ["maintenance-disabled.invalid"])

    def test_retry(self):
        req = {"action": "retry", "jobs": ["BT0016"], "target_date": "2026-01-05",
               "request_id": "12345678-1234-1234-1234-123456789012"}
        self.assertEqual(operator.validate(req, self.config), "retry")
        for jobs in [["BT0017"], ["BT0016", "BT0016"], []]:
            with self.assertRaises(ValueError):
                operator.validate(dict(req, jobs=jobs), self.config)

if __name__ == "__main__":
    unittest.main()
