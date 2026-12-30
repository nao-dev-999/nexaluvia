#!/usr/bin/env bash
set -euo pipefail
: "${ENVIRONMENT_NAME:?}" "${GH_TOKEN:?}"
[[ "$ENVIRONMENT_NAME" =~ ^(test|stg|prod)-app-release$|^(dev|test|stg|prod)-infra-(plan|apply)$ ]] || exit 1
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
gh api "repos/$GITHUB_REPOSITORY/environments/$ENVIRONMENT_NAME" > "$work/environment.json"
gh api "repos/$GITHUB_REPOSITORY/environments/$ENVIRONMENT_NAME/deployment-branch-policies" > "$work/branches.json"
python3 - "$work" <<'PY'
import json
import os
from pathlib import Path
import sys

work = Path(sys.argv[1])
env = json.loads((work / "environment.json").read_text())
branches = json.loads((work / "branches.json").read_text())
policy = env.get("deployment_branch_policy") or {}
items = branches.get("branch_policies", [])
if not policy.get("custom_branch_policies") or policy.get("protected_branches"):
    raise SystemExit("Environment must use explicit main-only deployment branch policy")
if len(items) != 1 or branches.get("total_count") != 1 or items[0].get("name") != "main" or items[0].get("type") != "branch":
    raise SystemExit("Environment must permit only the main branch")
if os.environ["ENVIRONMENT_NAME"] in {"prod-app-release", "prod-infra-apply"}:
    reviewers = [r for r in env.get("protection_rules", []) if r.get("type") == "required_reviewers"]
    if len(reviewers) != 1 or not reviewers[0].get("reviewers") or not reviewers[0].get("prevent_self_review"):
        raise SystemExit("Independent production approver is required")
    if env.get("can_admins_bypass") is not False:
        raise SystemExit("Production approval bypass must be disabled")
PY
