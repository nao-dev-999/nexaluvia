import io
import json
import unittest
from unittest.mock import patch
from release_manifest import CANDIDATE_SERVICES, manifest, main


class ManifestTest(unittest.TestCase):
    commit = "a" * 40
    account = "123456789012"
    images = dict.fromkeys(CANDIDATE_SERVICES, "sha256:" + "a" * 64)

    def test_candidate_has_digest_references(self):
        value = manifest(self.commit, self.account, self.images)
        self.assertFalse(value["complete"])
        self.assertEqual("linux/arm64", value["architecture"])
        self.assertEqual(
            self.account + ".dkr.ecr.ap-northeast-1.amazonaws.com/ec-api@sha256:" + "a" * 64,
            value["images"]["api"],
        )

    def test_rejects_missing_or_extra_image(self):
        for changed in ({}, self.images | {"other": "sha256:" + "a" * 64}):
            with self.assertRaises(ValueError):
                manifest(self.commit, self.account, changed)

    def test_rejects_mutable_or_malformed_digest(self):
        for digest in ("latest", "sha256:short", None):
            with self.assertRaises(ValueError):
                manifest(self.commit, self.account, self.images | {"api": digest})

    def test_rejects_bad_identity(self):
        for commit, account in (("main", self.account), (self.commit, "invalid")):
            with self.assertRaises(ValueError):
                manifest(commit, account, self.images)

    def test_candidate_cannot_be_promoted_as_complete(self):
        with self.assertRaises(ValueError):
            manifest(self.commit, self.account, self.images, complete=True)

    def test_complete_requires_admin(self):
        result = manifest(self.commit, self.account,
                          self.images | {"admin": "sha256:" + "b" * 64}, complete=True)
        self.assertTrue(result["complete"])


    def test_cli_uses_streams_not_file_paths(self):
        stdout = io.StringIO()
        with patch("sys.argv", ["release_manifest.py", self.commit, self.account]), \
                patch("sys.stdin", io.StringIO(json.dumps(self.images))), patch("sys.stdout", stdout):
            main()
        self.assertEqual(json.loads(stdout.getvalue()), manifest(self.commit, self.account, self.images))
        with patch("sys.argv", ["release_manifest.py", self.commit, self.account, "input", "output"]):
            with self.assertRaises(ValueError):
                main()


if __name__ == "__main__":
    unittest.main()
