#!/usr/bin/env python3
"""Publish signed provider metadata only after an independent compatibility verifier passes."""
import argparse
import base64
import json
import os
from pathlib import Path
import re
import subprocess
from tempfile import TemporaryDirectory
from urllib.parse import urlsplit
from urllib.request import HTTPRedirectHandler, Request, build_opener

from check import PROVIDERS, ROOT, inspect, version_tuple

MAGIC = "CLMA-PROVIDER-COMPAT/1"
BRANCH = "provider-compat"
FILE = "v1.txt"
CHECKS = {"auth", "models", "stream", "tool_calls"}
VERSION = re.compile(r"(?:0|[1-9][0-9]{0,4})(?:\.(?:0|[1-9][0-9]{0,4})){2}")


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        raise ValueError("Verifier redirects are not allowed")


def candidate():
    versions = {}
    for name, provider in PROVIDERS.items():
        row = inspect(provider, ROOT)
        if row["error"]:
            raise ValueError(f"Could not check upstream metadata: {name}")
        versions[name] = max((row["current"], row["latest"]), key=version_tuple)
    return versions


def verifier_passed(report, request):
    if not isinstance(report, dict) or report.get("request") != request:
        return False
    observed = report.get("checks")
    if not isinstance(observed, dict) or set(observed) != set(PROVIDERS):
        return False
    return all(isinstance(value, dict) and set(value) == CHECKS and
               all(result is True for result in value.values()) for value in observed.values())


def check_live(url, token, request):
    parts = urlsplit(url)
    if parts.scheme != "https" or not parts.hostname or parts.username or parts.password or parts.fragment:
        raise ValueError("A trusted HTTPS compatibility verifier is required")
    if not token:
        raise ValueError("Compatibility verifier token is missing")
    body = json.dumps(request).encode("utf-8")
    req = Request(url, data=body, headers={"Content-Type": "application/json",
                                          "Authorization": f"Bearer {token}"}, method="POST")
    with build_opener(NoRedirect()).open(req, timeout=90) as resp:
        result = resp.read(16385)
    if len(result) > 16384 or not verifier_passed(json.loads(result), request):
        raise ValueError("Compatibility verifier did not pass every required check")


def payload(revision, versions):
    if not 0 < revision < 10**18 or set(versions) != set(PROVIDERS):
        raise ValueError("Invalid manifest revision or providers")
    items = [versions[name] for name in PROVIDERS]
    if not all(isinstance(item, str) and VERSION.fullmatch(item) for item in items):
        raise ValueError("Invalid version metadata")
    return ("\n".join([MAGIC, str(revision), *items]) + "\n").encode("ascii")


def sign(data, signing_pem, pinned_spki):
    with TemporaryDirectory() as directory:
        key = Path(directory) / "signing.pem"
        key.touch(mode=0o600)
        key.write_text(signing_pem, encoding="ascii")
        actual = subprocess.check_output(["openssl", "ec", "-in", str(key), "-pubout", "-outform", "DER"],
                                         stderr=subprocess.DEVNULL)
        if base64.b64encode(actual).decode("ascii") != pinned_spki:
            raise ValueError("The signing key does not match the configured public key")
        signature = subprocess.check_output(["openssl", "dgst", "-sha256", "-sign", str(key)], input=data)
    return data + base64.b64encode(signature) + b"\n"


def publish(repo, revision, verified, signing_pem, pin):
    if repo != "C2CWL/CLmA":
        raise ValueError("Refusing to publish outside the production repository")
    endpoint = f"repos/{repo}/contents/{FILE}"
    # Require an initialized branch and manifest. Do not mistake a failed read for a missing file.
    record = json.loads(subprocess.check_output(["gh", "api", f"{endpoint}?ref={BRANCH}"]))
    previous = base64.b64decode(record["content"]).decode("ascii").splitlines()
    if len(previous) == 6 and previous[0] == MAGIC:
        prior_revision = int(previous[1])
        if not revision > prior_revision:
            raise ValueError("Revision must advance")
        if [verified[name] for name in PROVIDERS] == previous[2:5]:
            print("No provider version changes; nothing published.")
            return
        if any(version_tuple(verified[name]) < version_tuple(previous[i + 2])
               for i, name in enumerate(PROVIDERS)):
            raise ValueError("Automatic publication cannot downgrade a provider")
    elif previous != ["CLMA-PROVIDER-COMPAT/UNINITIALIZED"]:
        raise ValueError("Unrecognized previous manifest")
    signed = sign(payload(revision, verified), signing_pem, pin)
    request = {"branch": BRANCH, "sha": record["sha"], "message": "Update verified provider compatibility",
               "content": base64.b64encode(signed).decode("ascii")}
    subprocess.run(["gh", "api", "--method", "PUT", endpoint, "--input", "-"],
                   input=json.dumps(request).encode("utf-8"), stdout=subprocess.DEVNULL, check=True)
    print("Published verified provider compatibility metadata.")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--repository", required=True)
    parser.add_argument("--revision", required=True, type=int)
    parser.add_argument("--adapter-commit", required=True)
    args = parser.parse_args()
    if not re.fullmatch(r"[a-f0-9]{40}", args.adapter_commit):
        raise ValueError("A released adapter commit is required")
    versions = candidate()
    request = {"protocol": MAGIC, "adapter_commit": args.adapter_commit,
               "revision": args.revision, "versions": versions}
    check_live(os.environ["CLMA_COMPAT_VERIFIER_URL"], os.environ["CLMA_COMPAT_VERIFIER_TOKEN"], request)
    publish(args.repository, args.revision, versions, os.environ["CLMA_COMPAT_SIGNING_KEY"],
            os.environ["CLMA_PROVIDER_COMPAT_PUBLIC_KEY"])


if __name__ == "__main__":
    try:
        main()
    except Exception as error:
        # Do not print exception bodies that may contain credentials or verifier response data.
        raise SystemExit(f"Provider config not published ({type(error).__name__}).") from None
