#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."
base=${1:?Pass simulator-converted Amethyst bundle}
sim=${2:-booted}
app=$(bash Scripts/build-app.sh "$base" iphonesimulator)
xcrun simctl install "$sim" "$app"
id=$(plutil -extract CFBundleIdentifier raw -o - "$app/Info.plist")
data=$(xcrun simctl get_app_container "$sim" "$id" data)
cd "$data/Documents"
mkdir -p assets/indexes config
if [ ! -f config/fml.toml ]; then
    echo 'earlyWindowControl = false' > config/fml.toml
fi
SIMCTL_CHILD_ALSOFT_DRIVERS=null xcrun simctl launch --terminate-running-process "$sim" "$id" --voice-test
echo "Client log: $data/Documents/game.log"
