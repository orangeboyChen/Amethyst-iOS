#!/bin/bash
# CLI builds use the same native application target as Xcode Run and Archive.
set -euo pipefail
cd "$(dirname "$0")/.."
runtime=$(cd "${1:?Pass the platform-specific Amethyst runtime}" && pwd)
sdk=${2:-iphoneos}
case "$sdk" in
    iphoneos) destination='generic/platform=iOS' ;;
    iphonesimulator) destination='generic/platform=iOS Simulator' ;;
    *) echo 'Expected iphoneos or iphonesimulator' >&2; exit 2 ;;
esac
dir=$(mktemp -d /private/tmp/HomelabMinecraftClient.XXXXXX)
settings=("AMETHYST_APP=$runtime" "CONFIGURATION_BUILD_DIR=$dir"
          "MARKETING_VERSION=${VERSION_NUMBER:-1.0.0}" "CURRENT_PROJECT_VERSION=${BUILD_NUMBER:-1}")
for name in JAVA_HOME ZERO_ROOT HOMELAB_ZERO_MODULES HOMELAB_DEVICE_ZERO_HOME HOMELAB_SIM_ZERO_HOME \
            HOMELAB_METAL_TERRAIN HOMELAB_DEBUG_LOGS HOMELAB_TRACE_CLASSES HOMELAB_INDEX_PACKAGES; do
    if [[ -n ${!name:-} ]]; then settings+=("$name=${!name}"); fi
done
xcodebuild -project ../HomelabMinecraftClient.xcodeproj -scheme HomelabMinecraftClient -configuration Release \
    -destination "$destination" -derivedDataPath "$PWD/build/DerivedData" CODE_SIGNING_ALLOWED=NO \
    "${settings[@]}" build >&2
app="$dir/HomelabMinecraftClient.app"
codesign --force --deep -s - "$app"
echo "$app"
