#!/bin/bash
set -euo pipefail
dir=$(mktemp -d /private/tmp/SableVerify.XXXXXX)
trap 'rm -rf "$dir"' EXIT
ditto -x -k "${1:?Pass an iPhone IPA}" "$dir"
app="$dir/Payload/SableGame.app"
codesign --verify --deep --strict --verbose=2 "$app"
test "$(plutil -extract CFBundleIdentifier raw "$app/Info.plist")" = "${2:?Pass the expected bundle ID}"
python3 - "$app" <<'PY'
import json, pathlib, subprocess, sys
app = pathlib.Path(sys.argv[1])
launch = json.loads((app / 'launch.json').read_text())
for flag in ('--accessToken', '--username', '--uuid'):
    if flag in launch[2]:
        raise ValueError(f'Unexpected embedded account flag {flag}')
for binary in ["SableGame", "AngelAuraAmethyst", "java-21-openjdk/lib/server/libjvm.dylib"]:
    if not (app / binary).is_file():
        raise ValueError(f"Missing required binary: {binary}")

checked = 0
for path in app.rglob("*"):
    if not path.is_file() or path.is_symlink():
        continue
    with path.open("rb") as stream:
        magic = stream.read(4)
    if magic not in (bytes.fromhex("cffaedfe"), bytes.fromhex("cafebabe")):
        continue
    if magic == bytes.fromhex("cafebabe") and subprocess.run(
        ["lipo", "-info", path], capture_output=True
    ).returncode:
        continue  # Compiled Java classes share this magic.
    build = subprocess.check_output(["xcrun", "vtool", "-arch", "arm64", "-show-build", path], text=True)
    if "IOSSIMULATOR" in build or not ("platform IOS" in build or "LC_VERSION_MIN_IPHONEOS" in build):
        raise ValueError(f"Expected iPhoneOS binary: {path.name}")
    checked += 1
if checked < 3:
    raise ValueError("Expected native launcher, bridge and JVM")
print(f"Verified {checked} iPhoneOS Mach-O files")
PY
plutil -extract CFBundleShortVersionString raw "$app/Info.plist"
plutil -extract CFBundleVersion raw "$app/Info.plist"
