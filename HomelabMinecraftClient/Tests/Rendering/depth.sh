#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/../.."
app=${1:?Pass a HomelabMinecraftClient simulator .app path}
dir=$(mktemp -d /private/tmp/HomelabDepth.XXXXXX)
trap 'rm -rf "$dir"' EXIT
ln -s "$(cd "$app/Frameworks" && pwd)" "$dir/Frameworks"
xcrun --sdk iphonesimulator clang -target arm64-apple-ios17.0-simulator -I../Natives/external/mesa \
    -F"$dir/Frameworks" -framework libGLESv2 -framework libEGL -Wl,-rpath,@executable_path/Frameworks \
    Tests/Rendering/depth.c -o "$dir/Depth"
xcrun simctl spawn "${2:-booted}" "$dir/Depth" "$dir/Frameworks/libtinygl4angle.framework/libtinygl4angle"
