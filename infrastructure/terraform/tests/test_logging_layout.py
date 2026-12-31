"""Verify intended audit configuration and protect the non-recursive S3 sink."""
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


class LoggingLayoutTest(unittest.TestCase):
    def test_sources_are_logged_and_sink_is_terminal(self):
        for relative, labels in {
            "modules/s3/main.tf": ("main", "replica"),
            "modules/s3-app/main.tf": ("singapore_canary",),
            "modules/s3-audit/main.tf": ("audit",),
            "envs/prod/base/state_replica.tf": ("state_replica",),
        }.items():
            source = (ROOT / relative).read_text()
            for label in labels:
                self.assertIn(f'resource "aws_s3_bucket_logging" "{label}"', source)
        sink = (ROOT / "modules/s3-access-logs/main.tf").read_text()
        self.assertNotIn('resource "aws_s3_bucket_logging"', sink)
        for expected in ("logging.s3.amazonaws.com", "aws:SourceAccount", "aws:SourceArn",
                         "aws:SecureTransport", "AES256", "block_public_policy"):
            self.assertIn(expected, sink)

    def test_cloudfront_v2_excludes_sensitive_fields(self):
        text = (ROOT / "modules/cloudwatch/main.tf").read_text()
        fields = next(line for line in text.splitlines() if line.strip().startswith("record_fields"))
        for excluded in ("cs-cookie", "cs-uri-query", "cs(Referer)"):
            self.assertNotIn(excluded, fields)
        self.assertNotIn("logging_config", (ROOT / "modules/cloudfront/main.tf").read_text())

    def test_search_audit_and_master_role_required(self):
        text = (ROOT / "modules/opensearch/main.tf").read_text()
        self.assertIn('"AUDIT_LOGS"', text)
        self.assertIn("master_user_arn = var.search_master_user_arn", text)
        for env in ("dev", "test", "stg", "prod"):
            variables = (ROOT / "envs" / env / "data/variables.tf").read_text()
            self.assertIn('variable "search_master_user_arn"', variables)
