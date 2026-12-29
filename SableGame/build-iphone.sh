#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
runtime=${1:?Pass the unmodified Amethyst iPhone app directory from the IPA}
out="$PWD/build"
mkdir -p "$out"
app=$(bash ios/game.sh "$runtime" iphoneos)
base=$(dirname "$app")
mkdir "$base/Payload"
mv "$app" "$base/Payload/"
cd "$base"
ditto -c -k --keepParent Payload "$out/SableGame-iphoneos.ipa"
echo "$out/SableGame-iphoneos.ipa"
