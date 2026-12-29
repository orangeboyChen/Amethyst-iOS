#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."
dir=$(mktemp -d /private/tmp/SableGrab.XXXXXX)
trap 'rm -rf "$dir"' EXIT
target=arm64-apple-ios17.0-simulator
bash ios/bridge.sh "$dir" iphonesimulator "$target"
xcrun --sdk iphonesimulator clang -target "$target" -fobjc-arc -framework UIKit -framework Foundation \
    tests/grab.m ios/Touch.m -o "$dir/Grab"
xcrun simctl spawn "${1:-booted}" "$dir/Grab" "$dir/AngelAuraAmethyst"
