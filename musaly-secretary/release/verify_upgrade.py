#!/usr/bin/env python3
"""Fail-closed verification of normal Android updates; never handles private keys."""
import argparse
import pathlib
import re
import subprocess
import sys
from dataclasses import dataclass

@dataclass(frozen=True)
class APK:
    package: str
    version: int
    cert: str

def read_apk(path, tools):
    path = pathlib.Path(path).resolve(strict=True)
    signed = subprocess.check_output([str(tools / "apksigner"), "verify", "--verbose", "--print-certs", str(path)], text=True)
    certs = re.findall(r"^Signer #\d+ certificate SHA-256 digest: ([a-fA-F0-9]{64})\s*$", signed, re.M)
    if len(certs) != 1:
        raise ValueError("Exactly one verified signing certificate is required. Rotation/multiple signers need separate review.")
    if not re.search(r"Verified using v(?:2|3|3\.1) scheme[^\n]*: true", signed):
        raise ValueError("APK must have verified modern signing (v2/v3).")
    badging = subprocess.check_output([str(tools / "aapt2"), "dump", "badging", str(path)], text=True)
    identity = re.findall(r"^package: name='([^']+)' versionCode='([0-9]+)'", badging, re.M)
    if len(identity) != 1:
        raise ValueError("Cannot determine one APK identity.")
    package, version = identity[0]
    return APK(package, int(version), certs[0].lower())

def check_upgrade(old, candidate, expected_package, expected_cert):
    if not re.fullmatch(r"[a-fA-F0-9]{64}", expected_cert):
        raise ValueError("Set the owner-approved SHA-256 certificate pin before signing.")
    if old.package != expected_package or candidate.package != expected_package:
        raise ValueError("Application ID differs; this is not an upgrade.")
    if old.cert != expected_cert.lower() or candidate.cert != expected_cert.lower():
        raise ValueError("Signing certificate differs; do not uninstall or clear the earlier app.")
    if candidate.version <= old.version:
        raise ValueError("Candidate versionCode must increase.")
    return True

def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("prior_apk")
    p.add_argument("candidate_apk")
    p.add_argument("--tools", type=pathlib.Path, required=True)
    p.add_argument("--package", required=True)
    p.add_argument("--certificate-sha256", required=True)
    args = p.parse_args()
    try:
        old = read_apk(args.prior_apk, args.tools)
        new = read_apk(args.candidate_apk, args.tools)
        check_upgrade(old, new, args.package, args.certificate_sha256)
        print("PASS identity, signing certificate, verified signatures, increasing versionCode.")
        print("This is a necessary gate only; actual data migration and physical-device tests are required.")
        return 0
    except (ValueError, OSError, subprocess.CalledProcessError) as e:
        print(f"HOLD: {e}", file=sys.stderr)
        return 1

if __name__ == "__main__":
    sys.exit(main())
