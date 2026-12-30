import importlib.util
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

watch = load("watch", "app/lambda/job_watch.py")
approval = load("approval", "app/lambda/accounting_approval.py")
rotation = load("rotation", "data/lambda/db_rotation.py")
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

if __name__ == "__main__":
    unittest.main()
