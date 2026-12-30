#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/../.."
dir=$(mktemp -d /private/tmp/HomelabGrab.XXXXXX)
trap 'rm -rf "$dir"' EXIT
target=arm64-apple-ios17.0-simulator
if [[ -n ${2:-} ]]; then
    # Run against the actual packaged framework and its ANGLE dependencies.
    ln -s "$(cd "$2/Frameworks" && pwd)" "$dir/Frameworks"
else
    bash Scripts/build-bridge.sh "$dir" iphonesimulator "$target" --input-test
fi
xcrun --sdk iphonesimulator clang -target "$target" -fobjc-arc -framework UIKit -framework Foundation -Wl,-rpath,@executable_path/Frameworks \
    Tests/Input/grab.m Sources/Input/Touch.m -o "$dir/Grab"
xcrun simctl spawn "${1:-booted}" "$dir/Grab" "$dir/Frameworks/HomelabBridge.framework/HomelabBridge"
