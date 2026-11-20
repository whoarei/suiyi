"""Check unified Suiyi release versions against a previous published tag."""

import argparse
import json
import re
import subprocess
import sys
import tomllib
from pathlib import Path


VERSION = re.compile(r"(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)")
GRADLE = "android/app/build.gradle"


def git(*arguments):
    return subprocess.check_output(["git", *arguments], encoding="utf-8").strip()


def commit(ref):
    return git("rev-parse", "--verify", "--end-of-options", f"{ref}^{{commit}}")


def read(path, revision=None):
    if revision:
        return git("show", f"{revision}:{path}").lstrip("\ufeff")
    return Path(path).read_text(encoding="utf-8-sig")


def version_tuple(value):
    if not VERSION.fullmatch(value):
        raise ValueError(f"expected a three-part release version, got {value!r}")
    return tuple(map(int, value.split(".")))


def android_version(revision):
    source = read(GRADLE, revision)
    versions = re.findall(r"^\s*versionName\s+['\"]([^'\"]+)['\"]\s*$", source, re.MULTILINE)
    codes = re.findall(r"^\s*versionCode\s+([1-9][0-9]*)\s*$", source, re.MULTILINE)
    if len(versions) != 1 or len(codes) != 1:
        raise ValueError(f"expected one versionName and positive versionCode in {GRADLE}")
    return versions[0], int(codes[0])


def check(version, previous, candidate):
    expected = version_tuple(version)
    if not previous.startswith("v"):
        raise ValueError("--previous must be a published vX.Y.Z tag")
    previous_desktop = version_tuple(previous[1:])
    previous_android, previous_code = android_version(commit(f"refs/tags/{previous}"))
    revision = commit(candidate) if candidate else None

    package = json.loads(read("package.json", revision))
    package_lock = json.loads(read("package-lock.json", revision))
    cargo = tomllib.loads(read("src-tauri/Cargo.toml", revision))
    cargo_lock = tomllib.loads(read("src-tauri/Cargo.lock", revision))
    tauri = json.loads(read("src-tauri/tauri.conf.json", revision))
    lock_app = [entry["version"] for entry in cargo_lock["package"] if entry["name"] == "suiyi"]
    if cargo["package"]["name"] != "suiyi" or len(lock_app) != 1:
        raise ValueError("expected one suiyi package in the Cargo manifest and lockfile")
    android, code = android_version(revision)
    values = {
        "package.json": package["version"],
        "package-lock.json": package_lock["version"],
        'package-lock.json packages[""]': package_lock["packages"][""]["version"],
        "src-tauri/Cargo.toml": cargo["package"]["version"],
        "src-tauri/Cargo.lock (suiyi)": lock_app[0],
        "src-tauri/tauri.conf.json": tauri["version"],
        f"{GRADLE} versionName": android,
    }
    issues = [f"{path} has {actual!r}, expected {version}" for path, actual in values.items() if actual != version]
    if expected <= max(previous_desktop, version_tuple(previous_android)):
        issues.append(f"{version} must exceed Windows {previous[1:]} and Android {previous_android}")
    if code <= previous_code:
        issues.append(f"Android versionCode {code} must exceed {previous_code}")
    if issues:
        raise ValueError("\n".join(issues))
    print(f"v{version} matches Windows and Android (versionCode {code}), ahead of {previous} on both platforms.")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("version", help="target X.Y.Z version")
    parser.add_argument("--previous", required=True, help="previous published vX.Y.Z Git tag")
    parser.add_argument("--candidate", help="candidate Git ref, defaults to checking the working tree")
    args = parser.parse_args()
    try:
        check(args.version, args.previous, args.candidate)
    except (OSError, ValueError, KeyError, TypeError, subprocess.CalledProcessError) as error:
        print(error, file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
