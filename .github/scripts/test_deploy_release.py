import json
import os
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch, MagicMock

import deploy_release as deploy
from release_manifest import manifest, REQUIRED_RELEASE

ACCOUNT = "123456789012"
IMAGES = dict.fromkeys(REQUIRED_RELEASE, "sha256:" + "a" * 64)
RELEASE = manifest("b" * 40, ACCOUNT, IMAGES, True)
CFG = {"account_id": ACCOUNT, "state_bucket": "test-state-bucket"}
ENV = {"TFVARS_JSON": json.dumps(CFG), "RELEASE_SOURCE_ACCOUNT": ACCOUNT,
       "APP_RELEASE_ROLE_ARN": f"arn:aws:iam::{ACCOUNT}:role/ec-test-github-app-release"}


class OrchestrationTest(unittest.TestCase):
    def run_release(self, operation="deploy", migration_error=None):
        calls = []
        base = {"cluster": "ec-test", "service_tasks": {s: s for s in ("api", "www", "admin")},
                "images": {name: ref[:-1] + "c" for name, ref in RELEASE["images"].items()}}
        terraform = MagicMock()
        terraform.context.return_value = base

        def stage(name, ref):
            calls.append(name)
            context = base | {"images": base["images"] | {name: ref}}
            return context

        def migration(*args):
            calls.append("run-migration")
            if migration_error:
                raise RuntimeError("migration failed")

        terraform.stage.side_effect = stage
        with tempfile.TemporaryDirectory() as tmp, patch.dict(os.environ, ENV), \
                patch.object(deploy, "assume_role"), patch.object(deploy, "aws", return_value={"Account": ACCOUNT}), \
                patch.object(deploy, "TerraformRelease", return_value=terraform), \
                patch.object(deploy, "deployments", return_value=[]), \
                patch.object(deploy, "promote", side_effect=lambda *a: calls.append("promote")), \
                patch.object(deploy, "migrate", side_effect=migration), \
                patch.object(deploy, "publish_static", side_effect=lambda *a: calls.append("static")), \
                patch.object(deploy, "wait_service", side_effect=lambda *a: calls.append("wait-" + a[1])), \
                patch.object(deploy, "smoke", side_effect=lambda *a: calls.append("smoke")):
            if migration_error:
                with self.assertRaises(RuntimeError):
                    deploy.release(RELEASE, Path.cwd(), "test", operation, Path(tmp))
            else:
                deploy.release(RELEASE, Path.cwd(), "test", operation, Path(tmp))
        return calls

    def test_forward_order(self):
        self.assertEqual(self.run_release(), ["promote", "migration", "run-migration", "static", "api",
                         "wait-api", "www", "wait-www", "admin", "wait-admin", "batch", "smoke"])

    def test_migration_failure_stops_release(self):
        self.assertEqual(self.run_release(migration_error=True), ["promote", "migration", "run-migration"])

    def test_rollback_does_not_downgrade_database(self):
        calls = self.run_release(operation="rollback")
        self.assertNotIn("migration", calls)
        self.assertNotIn("run-migration", calls)
        self.assertIn("batch", calls)


class BoundaryTest(unittest.TestCase):
    def test_rejects_invalid_promotion_identity_before_command(self):
        for commit in ("--privileged", "a" * 39, "a" * 39 + ";"):
            with self.subTest(commit=commit), patch.object(deploy, "identify_digest") as identify:
                with self.assertRaises(ValueError):
                    deploy.promote(IMAGES, ACCOUNT, ACCOUNT, commit, Path("."))
                identify.assert_not_called()

    def test_rejects_option_like_scanner_image(self):
        with patch.dict(os.environ, {"SKOPEO_IMAGE": "--privileged@sha256:" + "a" * 64}), \
                patch.object(deploy, "identify_digest", return_value=next(iter(IMAGES.values()))), \
                patch.object(deploy, "login") as login:
            with self.assertRaises(ValueError):
                deploy.promote(IMAGES, ACCOUNT, "123456789013", "a" * 40, Path("."))
            login.assert_not_called()

    def test_rejects_unapproved_executable(self):
        with patch.object(deploy.subprocess, "run") as run:
            with self.assertRaises(ValueError):
                deploy.invoke(["sh", "-c", "true"])
            run.assert_not_called()

    def test_wait_status_for_requested_task_only(self):
        latest = {"createdAt": "2026-12-30", "targetServiceRevisionArn": "revision", "status": "SUCCESSFUL"}
        with patch.object(deploy, "deployments", return_value=[latest]), \
                patch.object(deploy, "aws", return_value={"serviceRevisions": [{"taskDefinition": "other"}]}):
            self.assertIsNone(deploy.deployment_status("cluster", "api", "task"))
        with patch.object(deploy, "deployments", return_value=[latest]), \
                patch.object(deploy, "aws", return_value={"serviceRevisions": [{"taskDefinition": "task"}]}):
            self.assertEqual(deploy.deployment_status("cluster", "api", "task"), "SUCCESSFUL")


if __name__ == "__main__":
    unittest.main()
