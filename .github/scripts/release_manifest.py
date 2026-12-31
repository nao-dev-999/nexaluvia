"""Strict release candidate manifest. Never infer a missing image or accept a mutable tag."""
import json
import re
import sys

CANDIDATE_SERVICES = frozenset(("api", "batch", "migration", "www"))
REQUIRED_RELEASE = CANDIDATE_SERVICES | {"admin"}
SHA = re.compile(r"[0-9a-f]{40}")
DIGEST = re.compile(r"sha256:[0-9a-f]{64}")
ACCOUNT = re.compile(r"\d{12}", re.ASCII)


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
    commit, account = sys.argv[1:]
    # The caller owns the input/output files; no file paths are accepted.
    digests = json.load(sys.stdin)
    value = manifest(commit, account, digests, complete=set(digests) == REQUIRED_RELEASE)
    json.dump(value, sys.stdout, indent=2)
    sys.stdout.write("\n")


if __name__ == "__main__":
    main()
