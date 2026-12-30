import unittest
from infra_release import plan_review, validate_scope


class InfraPlanTest(unittest.TestCase):
    def test_review_rejects_destruction_without_opt_in(self):
        plan = {"resource_changes": [{"address": "module.app.module.ecs.aws_ecs_task_definition.main[\"api\"]",
                                     "change": {"actions": ["delete", "create"]}}]}
        with self.assertRaises(ValueError):
            plan_review(plan, False)
        self.assertEqual(1, len(plan_review(plan, True)))

    def test_review_redacts_values(self):
        plan = {"resource_changes": [{"address": "module.main.resource", "change":
                                     {"actions": ["update"], "before": {"secret": "do-not-print"}}}]}
        self.assertEqual([("module.main.resource", "update")], plan_review(plan, False))

    def test_rejects_same_state_and_plan_bucket(self):
        with self.assertRaises(ValueError):
            validate_scope("prod", "app", "123456789012", "bucket", "bucket",
                           "arn:aws:kms:ap-northeast-1:123456789012:key/abc-def")

    def test_rejects_other_account_kms(self):
        with self.assertRaises(ValueError):
            validate_scope("prod", "app", "123456789012", "state-bucket", "plan-bucket",
                           "arn:aws:kms:ap-northeast-1:000000000000:key/abc-def")


if __name__ == "__main__":
    unittest.main()
