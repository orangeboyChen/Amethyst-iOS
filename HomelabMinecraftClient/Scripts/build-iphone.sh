#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."
runtime=${1:?Pass the unmodified Amethyst iPhone app directory from the IPA}
out="$PWD/build"
mkdir -p "$out"
app=$(bash Scripts/build-app.sh "$runtime" iphoneos)
base=$(dirname "$app")
mkdir "$base/Payload"
mv "$app" "$base/Payload/"
cd "$base"
ditto -c -k --keepParent Payload "$base/HomelabMinecraftClient.ipa"
mv "$base/HomelabMinecraftClient.ipa" "$out/HomelabMinecraftClient-iphoneos.ipa"
echo "$out/HomelabMinecraftClient-iphoneos.ipa"
