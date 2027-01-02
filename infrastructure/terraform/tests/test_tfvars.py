"""Check that the root-specific examples preserve the approved environment sizing."""
import json
import re
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
BASE = ("cidr", "nat_count")
DATA = ("db_class", "db_count", "backup_days", "cache_class", "cache_count",
        "search_class", "search_count", "deletion_protection")
APP = ("deletion_protection", "task_count", "www_cpu", "api_cpu", "www_max",
       "api_max", "shutdown")

# Values from the previous design, independent of the input definitions.
EXPECTED = {
    "dev": (("10.30.0.0/16", 1),
            ("db.t4g.medium", 1, 1, "cache.t4g.micro", 1, "t3.small.search", 1, False),
            (False, 1, 512, 1024, 1, 1, True)),
    "test": (("10.20.0.0/16", 1),
             ("db.t4g.medium", 2, 7, "cache.t4g.micro", 2, "t3.small.search", 2, True),
             (True, 2, 512, 1024, 2, 2, True)),
    "stg": (("10.40.0.0/16", 2),
            ("db.r8g.xlarge", 1, 1, "cache.t4g.micro", 2, "t3.small.search", 2, False),
            (False, 1, 1024, 2048, 1, 1, True)),
    "prod": (("10.10.0.0/16", 2),
             ("db.r8g.xlarge", 2, 35, "cache.t4g.small", 2, "m7g.large.search", 2, True),
             (True, 2, 1024, 2048, 6, 10, False)),
}


def sizing(path, keys):
    # Only flat scalar sizing inputs are parsed; Terraform validates configuration syntax.
    content = path.read_text()
    return tuple(json.loads(re.search(rf"(?m)^{key}\s*=\s*(.+)$", content)[1]) for key in keys)


class TfvarsTest(unittest.TestCase):
    def test_normal_sizing(self):
        for env, expected in EXPECTED.items():
            for layer, keys, values in zip(("base", "data", "app"), (BASE, DATA, APP), expected):
                with self.subTest(env=env, layer=layer):
                    root = ROOT / "envs" / env / layer
                    self.assertEqual(sizing(root / "terraform.tfvars.example", keys), values)
                    variables = (root / "variables.tf").read_text()
                    for key in keys:
                        self.assertIn(f'variable "{key}"', variables)
                    self.assertNotIn('variable "load_test"', variables)

    def test_staging_load_sizing(self):
        stg = ROOT / "envs" / "stg"
        self.assertEqual(sizing(stg / "data/load-test.tfvars.example", DATA),
                         ("db.r8g.xlarge", 2, 1, "cache.t4g.small", 2, "m7g.large.search", 2, False))
        self.assertEqual(sizing(stg / "app/load-test.tfvars.example", APP),
                         (False, 2, 1024, 2048, 6, 10, False))

    def test_no_profile_module(self):
        self.assertFalse((ROOT / "modules/profile").exists())
        for path in (ROOT / "envs").rglob("*.tf"):
            self.assertNotIn("module.profile", path.read_text())
            self.assertNotIn("modules/profile", path.read_text())

    def test_api_database_is_not_optional(self):
        for path in (ROOT / "envs").rglob("*.tf"):
            self.assertNotIn("enable_api_database", path.read_text(), str(path))
        ecs = (ROOT / "modules/ecs/main.tf").read_text()
        self.assertNotIn("enable_api_database", ecs)
        self.assertNotIn("SPRING_PROFILES_INCLUDE", ecs)
        for setting in ("DB_WRITER_URL", "DB_READER_URL", "DB_SECRET_ID"):
            self.assertIn(setting, ecs)
        self.assertNotIn('variable "enable_api_database"', (ROOT / "modules/ecs/variables.tf").read_text())
