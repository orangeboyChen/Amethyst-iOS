#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/../.."
dir=$(mktemp -d /private/tmp/HomelabProgress.XXXXXX)
trap 'rm -rf "$dir"' EXIT
xcrun --sdk iphonesimulator clang -target arm64-apple-ios17.0-simulator -fobjc-arc \
    -framework UIKit -framework Foundation -framework QuartzCore \
    Tests/Runtime/progress.m Sources/App/LaunchProgress.m -o "$dir/Progress"
xcrun simctl spawn "$1" "$dir/Progress"
