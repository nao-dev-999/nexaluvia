"""Strict release candidate manifest. Never infer a missing image or accept a mutable tag."""
import json
import re
import sys
from pathlib import Path

CANDIDATE_SERVICES = frozenset(("api", "batch", "migration", "www"))
REQUIRED_RELEASE = CANDIDATE_SERVICES | {"admin"}
SHA = re.compile(r"[0-9a-f]{40}")
DIGEST = re.compile(r"sha256:[0-9a-f]{64}")
ACCOUNT = re.compile(r"[0-9]{12}")


def manifest(commit, account, images, complete=False):
    expected = REQUIRED_RELEASE if complete else CANDIDATE_SERVICES
    if not isinstance(commit, str) or not SHA.fullmatch(commit):
        raise ValueError("Invalid commit SHA")
    if not isinstance(account, str) or not ACCOUNT.fullmatch(account):
        raise ValueError("Invalid AWS account")
    if not isinstance(images, dict) or set(images) != expected:
        raise ValueError("Image set does not match release scope")
    result = {}
    for name, digest in sorted(images.items()):
        if not isinstance(digest, str) or not DIGEST.fullmatch(digest):
            raise ValueError("Invalid image digest")
        result[name] = f"{account}.dkr.ecr.ap-northeast-1.amazonaws.com/ec-{name}@{digest}"
    return {"schema": 1, "commit": commit, "complete": complete,
            "architecture": "linux/arm64", "images": result}


def main():
    commit, account, input_path, output_path = sys.argv[1:]
    digests = json.loads(Path(input_path).read_text())
    Path(output_path).write_text(json.dumps(manifest(commit, account, digests, complete=set(digests) == REQUIRED_RELEASE), indent=2) + "\n")


if __name__ == "__main__":
    main()
