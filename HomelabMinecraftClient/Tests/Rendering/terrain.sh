#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/../.."
app=$(cd "${1:?Pass a HomelabMinecraftClient simulator .app path}" && pwd)
dir=$(mktemp -d /private/tmp/HomelabTerrain.XXXXXX)
trap 'rm -rf "$dir"' EXIT
xcrun --sdk iphonesimulator clang -target arm64-apple-ios17.0-simulator -fobjc-arc \
    -framework Metal -framework Foundation Tests/Rendering/terrain.m -o "$dir/Terrain"
xcrun simctl spawn "${2:-booted}" "$dir/Terrain" "$app/Present.metallib"
