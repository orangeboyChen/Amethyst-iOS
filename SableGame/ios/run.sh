#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."
base=${1:?Pass simulator-converted Amethyst bundle}
sim=${2:-booted}
app=$(bash ios/game.sh "$base" iphonesimulator)
xcrun simctl install "$sim" "$app"
data=$(xcrun simctl get_app_container "$sim" dev.local.SableGame data)
scripts="$PWD/ios"
cd "$data/Documents"
mkdir -p assets/indexes config
if [ ! -f config/fml.toml ]; then
    echo 'earlyWindowControl = false' > config/fml.toml
fi
python3 "$scripts/assets.py" assets
SIMCTL_CHILD_SABLE_SERVER="${3:-}" SIMCTL_CHILD_ALSOFT_DRIVERS=null xcrun simctl launch --terminate-running-process "$sim" dev.local.SableGame --voice-test
echo "Client log: $data/Documents/game.log"
