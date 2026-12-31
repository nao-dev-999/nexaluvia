"""Guard the service-module layout and state migration targets."""
import re
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


class ModuleLayoutTest(unittest.TestCase):
    def test_roots(self):
        roots = {p.parent.relative_to(ROOT / "envs").as_posix()
                 for p in (ROOT / "envs").glob("*/*/backend.hcl.example")}
        self.assertEqual(roots, {
            f"{env}/{layer}" for env in ("dev", "test", "stg", "prod")
            for layer in ("base", "data", "app")
        })

    def test_service_layout(self):
        for module in (ROOT / "modules").iterdir():
            if not module.is_dir():
                continue
            with self.subTest(module=module.name):
                for name in ("main", "variables", "outputs", "locals", "versions"):
                    self.assertTrue((module / f"{name}.tf").is_file())
                self.assertNotRegex((module / "main.tf").read_text(),
                                    r"(?m)^(variable|output|locals|terraform|data)\b")
        for main in (ROOT / "envs").rglob("main.tf"):
            self.assertNotRegex(main.read_text(), r"(?m)^(variable|output|locals)\b")

    def test_moved_targets_exist(self):
        count = 0
        for wrapper in (ROOT / "envs" / "_shared").iterdir():
            main = (wrapper / "main.tf").read_text()
            modules = dict(re.findall(r'module "([^"]+)"\s*\{\s*source\s*=\s*"([^"]+)"', main))
            moved = (wrapper / "moved.tf").read_text()
            targets = re.findall(r"to\s*=\s*module\.([\w]+)\.([\w]+)\.([\w]+)", moved)
            self.assertEqual(len(targets), len(set(targets)))
            count += len(targets)
            for module, kind, name in targets:
                service = wrapper / modules[module]
                self.assertIn(f'resource "{kind}" "{name}"', (service / "main.tf").read_text())
        self.assertGreaterEqual(count, 292)
