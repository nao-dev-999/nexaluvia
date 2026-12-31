import copy
import json
import unittest

from release_manifest import REQUIRED_RELEASE, manifest
from release_ops import decode_manifest, migration_succeeded, target_refs, validate_plan, validate_context

ACCOUNT = "123456789012"
COMMIT = "a" * 40
DIGESTS = dict.fromkeys(REQUIRED_RELEASE, "sha256:" + "b" * 64)
OLD = target_refs(DIGESTS, ACCOUNT)["api"]
NEW = OLD[:-1] + "c"


def api_plan():
    containers = [{"name": "api", "image": OLD, "environment": []}, {"name": "router", "image": "unchanged"}]
    after = copy.deepcopy(containers)
    after[0]["image"] = NEW
    return {"complete": True, "resource_changes": [
        {"address": 'module.app.module.ecs.aws_ecs_task_definition.main["api"]', "change": {
            "actions": ["delete", "create"], "replace_paths": [["container_definitions"]],
            "before": {"container_definitions": json.dumps(containers), "revision": 1, "role": "same"},
            "after": {"container_definitions": json.dumps(after), "role": "same"},
            "after_unknown": {"revision": True}}},
        {"address": 'module.app.module.ecs.aws_ecs_service.main["api"]', "change": {
            "actions": ["update"], "before": {"task_definition": "old", "role": "same"},
            "after": {"role": "same"}, "after_unknown": {"task_definition": True}}}
    ]}


class ReleaseOpsTest(unittest.TestCase):
    def test_manifest_identity_and_target_digest(self):
        value = manifest(COMMIT, ACCOUNT, DIGESTS, True)
        self.assertEqual(DIGESTS, decode_manifest(value, ACCOUNT))
        self.assertTrue(target_refs(DIGESTS, "000000000001")["api"].endswith(DIGESTS["api"]))
        with self.assertRaises(ValueError):
            decode_manifest(value, "000000000001")

    def test_incomplete_manifest(self):
        value = manifest(COMMIT, ACCOUNT, {k: v for k, v in DIGESTS.items() if k != "admin"})
        with self.assertRaises(ValueError):
            decode_manifest(value, ACCOUNT)
        self.assertEqual(4, len(decode_manifest(value, ACCOUNT, require_complete=False)))

    def test_wrong_repository_and_extra_fields(self):
        value = manifest(COMMIT, ACCOUNT, DIGESTS, True)
        value["images"]["api"] = value["images"]["admin"]
        with self.assertRaises(ValueError):
            decode_manifest(value, ACCOUNT)
        extra = manifest(COMMIT, ACCOUNT, DIGESTS, True) | {"extra": True}
        with self.assertRaises(ValueError):
            decode_manifest(extra, ACCOUNT)

    def test_image_only_plan(self):
        validate_plan(api_plan(), "api", OLD, NEW)

    def test_rejects_unrelated_resource(self):
        plan = api_plan()
        plan["resource_changes"].append({"address": "module.app.module.alb.aws_lb.main", "change": {"actions": ["delete"]}})
        with self.assertRaises(ValueError):
            validate_plan(plan, "api", OLD, NEW)

    def test_rejects_container_config_change(self):
        plan = api_plan()
        change = plan["resource_changes"][0]["change"]
        definitions = json.loads(change["after"]["container_definitions"])
        definitions[0]["environment"] = [{"name": "other", "value": "changed"}]
        change["after"]["container_definitions"] = json.dumps(definitions)
        with self.assertRaises(ValueError):
            validate_plan(plan, "api", OLD, NEW)

    def test_rejects_drift_and_missing_service(self):
        for plan in (api_plan() | {"resource_drift": [{"change": {"actions": ["update"]}}]},
                     api_plan() | {"resource_changes": api_plan()["resource_changes"][:1]}):
            with self.assertRaises(ValueError):
                validate_plan(plan, "api", OLD, NEW)

    def test_migration_success_only_exact_task_and_exit_zero(self):
        task = {"taskDefinitionArn": "expected", "lastStatus": "STOPPED",
                "stopCode": "EssentialContainerExited", "containers": [{"name": "migration", "exitCode": 0}]}
        self.assertTrue(migration_succeeded(task, "expected"))
        for changed in ({"taskDefinitionArn": "other"}, {"lastStatus": "RUNNING"},
                        {"stopCode": "UserInitiated"}, {"containers": [{"name": "migration", "exitCode": 9}]}):
            self.assertFalse(migration_succeeded(task | changed, "expected"))

    def test_context_requires_all_service_images(self):
        with self.assertRaises(ValueError):
            validate_context({"cluster": "ec-test", "images": {"api": OLD}}, ACCOUNT, "test")


if __name__ == "__main__":
    unittest.main()
