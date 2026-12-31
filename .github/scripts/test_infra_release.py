import base64
import hashlib
import os
from pathlib import Path
import tempfile
import unittest
from unittest.mock import Mock, patch
from infra_release import PlanTarget, apply_plan, plan_review, validate_scope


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


    def test_apply_requires_matching_scope_before_download(self):
        target = PlanTarget("123456789012", "state", "plans", "kms", "infra/prod/app/sha/1/", "expected")
        with patch.dict(os.environ, {"PLAN_SCOPE": "other"}), patch("infra_release.aws") as aws:
            with self.assertRaises(ValueError):
                apply_plan(Mock(), Path("saved.plan"), target)
            aws.assert_not_called()

    def test_apply_checks_exact_saved_plan_before_mutation(self):
        data = b"verified plan bytes"
        digest = hashlib.sha256(data).digest()
        target = PlanTarget("123456789012", "state", "plans", "kms", "infra/prod/app/sha/1/", "expected")
        env = {"PLAN_SCOPE": "expected", "PLAN_OBJECT_KEY": target.prefix + "1/saved.plan",
               "PLAN_VERSION": "version", "PLAN_DIGEST": digest.hex()}
        response = {"VersionId": "version", "ServerSideEncryption": "aws:kms",
                    "SSEKMSKeyId": "kms", "ChecksumSHA256": base64.b64encode(digest).decode()}
        with tempfile.TemporaryDirectory() as directory, patch.dict(os.environ, env):
            path = Path(directory) / "saved.plan"
            path.write_bytes(data)
            terraform = Mock()
            with patch("infra_release.aws", return_value=response):
                apply_plan(terraform, path, target)
            terraform.tf.assert_called_once_with("apply", "-input=false", "-lock-timeout=5m", str(path))
            terraform.reset_mock()
            with patch("infra_release.aws", return_value=response | {"VersionId": "wrong"}):
                with self.assertRaises(ValueError):
                    apply_plan(terraform, path, target)
            terraform.tf.assert_not_called()


if __name__ == "__main__":
    unittest.main()
