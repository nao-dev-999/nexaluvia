#!/usr/bin/env bash
set -euo pipefail
: "${CANDIDATE_RUN_ID:?}" "${RELEASE_SOURCE_ACCOUNT:?}" "${GH_TOKEN:?}"
[[ "$CANDIDATE_RUN_ID" =~ ^[0-9]+$ ]] || exit 1
[[ "$RELEASE_SOURCE_ACCOUNT" =~ ^[0-9]{12}$ ]] || exit 1
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
gh api "repos/$GITHUB_REPOSITORY/actions/runs/$CANDIDATE_RUN_ID" > "$work/run.json"
python3 - "$work/run.json" <<'PY'
import json
import os
import sys

with open(sys.argv[1]) as handle:
    run = json.load(handle)
if (run.get("path", "").split("@")[0] != ".github/workflows/release-candidate.yml"
        or run.get("event") != "workflow_run" or run.get("head_branch") != "main"
        or run.get("conclusion") != "success" or run.get("head_repository", {}).get("full_name") != os.environ["GITHUB_REPOSITORY"]):
    raise SystemExit("Not a successful trusted main release candidate run")
PY
gh run download "$CANDIDATE_RUN_ID" --repo "$GITHUB_REPOSITORY" --name release-manifest --dir "$work"
python3 - "$work/release-candidate.json" <<'PY'
import json
import os
import pathlib
import sys

sys.path.insert(0, ".github/scripts")
from release_ops import decode_manifest

value = json.loads(pathlib.Path(sys.argv[1]).read_text())
decode_manifest(value, os.environ["RELEASE_SOURCE_ACCOUNT"], require_complete=False)
if not value["complete"] and os.environ.get("REQUIRE_COMPLETE") == "true":
    raise SystemExit("Candidate is incomplete")
if os.environ.get("GITHUB_OUTPUT"):
    with open(os.environ["GITHUB_OUTPUT"], "a") as output:
        print("complete=" + str(value["complete"]).lower(), file=output)
pathlib.Path("release-candidate.json").write_text(json.dumps(value))
PY
