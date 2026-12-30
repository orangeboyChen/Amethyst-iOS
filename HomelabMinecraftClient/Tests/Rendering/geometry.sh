#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/../.."
library=${1:?Pass a simulator .app directory or .metallib file}
if [[ -d "$library" ]]; then library="$library/Present.metallib"; fi
test -f "$library"
library="$(cd "$(dirname "$library")" && pwd)/$(basename "$library")"
dir=$(mktemp -d /private/tmp/HomelabGeometry.XXXXXX)
trap 'rm -rf "$dir"' EXIT
xcrun --sdk iphonesimulator clang -target arm64-apple-ios17.0-simulator -O2 -fobjc-arc \
    -framework Metal -framework Foundation Tests/Rendering/geometry.m -o "$dir/Geometry"
SIMCTL_CHILD_HOMELAB_METALLIB="$library" xcrun simctl spawn "${2:-booted}" "$dir/Geometry"
