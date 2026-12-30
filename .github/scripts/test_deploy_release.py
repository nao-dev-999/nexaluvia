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
            path = Path(tmp) / "manifest.json"
            path.write_text(json.dumps(RELEASE))
            if migration_error:
                with self.assertRaises(RuntimeError):
                    deploy.release(path, Path.cwd(), "test", operation, Path(tmp))
            else:
                deploy.release(path, Path.cwd(), "test", operation, Path(tmp))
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


if __name__ == "__main__":
    unittest.main()
