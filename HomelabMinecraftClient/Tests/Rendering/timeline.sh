#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/../.."
app=${1:?Pass a HomelabMinecraftClient simulator .app path}
dir=$(mktemp -d /private/tmp/HomelabTimeline.XXXXXX)
trap 'rm -rf "$dir"' EXIT
ln -s "$(cd "$app/Frameworks" && pwd)" "$dir/Frameworks"
xcrun --sdk iphonesimulator clang -target arm64-apple-ios17.0-simulator -O2 -fobjc-arc \
    -I../Natives/external/mesa -F"$dir/Frameworks" -framework libGLESv2 -framework libEGL \
    -framework UIKit -framework Metal -framework QuartzCore -framework Foundation \
    -Wl,-rpath,@executable_path/Frameworks Tests/Rendering/timeline.m -o "$dir/Timeline"
xcrun simctl spawn "${2:-booted}" "$dir/Timeline"
