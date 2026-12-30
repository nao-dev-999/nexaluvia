#!/usr/bin/env bash
set -euo pipefail
umask 077
: "${AWS_ROLE_ARN:?}" "${CANDIDATE_COMMIT:?}"
[[ "$CANDIDATE_COMMIT" =~ ^[a-f0-9]{40}$ ]] || exit 1
[[ "$(git rev-parse HEAD)" == "$CANDIDATE_COMMIT" ]] || exit 1
[[ "$AWS_ROLE_ARN" =~ ^arn:aws:iam::([0-9]{12}):role/ec-dev-github-build$ ]] || exit 1
account="${BASH_REMATCH[1]}"
export AWS_REGION=ap-northeast-1 AWS_DEFAULT_REGION=ap-northeast-1 AWS_PAGER=""
registry="$account.dkr.ecr.ap-northeast-1.amazonaws.com"
services=(api batch migration www)
if [[ -d frontend/admin ]]; then
  services+=(admin)
fi
work="$(mktemp -d)"
export DOCKER_CONFIG="$work/docker"
export AWS_WEB_IDENTITY_TOKEN_FILE="$work/token"
export AWS_ROLE_SESSION_NAME="candidate-${GITHUB_RUN_ID}"
trap 'rm -rf "$work"' EXIT
python3 - <<'PY'
import json
import os
import pathlib
import urllib.request

request = urllib.request.Request(
    os.environ["ACTIONS_ID_TOKEN_REQUEST_URL"] + "&audience=sts.amazonaws.com",
    headers={"Authorization": "Bearer " + os.environ["ACTIONS_ID_TOKEN_REQUEST_TOKEN"]},
)
with urllib.request.urlopen(request, timeout=15) as response:
    pathlib.Path(os.environ["AWS_WEB_IDENTITY_TOKEN_FILE"]).write_text(json.load(response)["value"])
PY
[[ "$(aws sts get-caller-identity --query Account --output text)" == "$account" ]] || exit 1
aws ecr get-login-password | docker login --username AWS --password-stdin "$registry"
# Immutable SHA tags. Never replace an existing image or selectively mix versions.
# If a previous attempt partially published, an operator must investigate; do not reuse its tags.
for service in "${services[@]}"; do
  err="$work/ecr-error"
  if aws ecr describe-images --repository-name "ec-$service" \
    --image-ids "imageTag=$CANDIDATE_COMMIT" > /dev/null 2>"$err"; then
    echo "::error::Candidate tag already exists; inspect the existing release."
    exit 1
  elif ! grep -q ImageNotFoundException "$err"; then
    echo "::error::Unable to verify ECR candidate tag."
    exit 1
  fi
done
for service in "${services[@]}"; do
  target="$registry/ec-$service:$CANDIDATE_COMMIT"
  docker tag "ec-$service:candidate" "$target"
  docker push "$target"
  aws ecr describe-images --repository-name "ec-$service" \
    --image-ids "imageTag=$CANDIDATE_COMMIT" --query 'imageDetails[0].imageDigest' \
    --output text > "$work/$service.digest"
done
python3 - "$work" "${services[@]}" <<'PY'
import json
import pathlib
import sys

directory = pathlib.Path(sys.argv[1])
values = {service: (directory / f"{service}.digest").read_text().strip()
          for service in sys.argv[2:]}
(directory / "digests.json").write_text(json.dumps(values))
PY
python3 .github/scripts/release_manifest.py "$CANDIDATE_COMMIT" "$account" \
  < "$work/digests.json" > release-candidate.json
