#!/bin/bash
# Fetch the matching OpenJDK Mobile device snapshot and its static libffi dependency.
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p build/zero
cd build/zero
fetch() {
    local tag=$1 archive=$2 digest=$3
    if [[ ! -f "$archive" ]]; then
        curl --fail --location --retry 3 --proto '=https' \
            "https://github.com/openjdk-mobile/ios-tools/releases/download/$tag/$archive" -o "$archive.part"
        mv "$archive.part" "$archive"
    fi
    echo "$digest  $archive" | shasum -a 256 -c - >&2
    unzip -qo "$archive"
}
fetch snapshot OpenJDK.xcframework.zip ae8e22142e45e5c1e9e8e3541829f3cc00584658eb21eeeb0d3612e3fbaf7c9f
fetch snapshot java_bundle-device.zip 37387a48bdd7f1ce1d3a38e88356e61288673c91b42ef27cf1b71d27e05cc54a
fetch libffi-build libffi-ios.zip 4f39fd1d53fbd69d1bdbd915413077d130daa3f6792d1b3a03a690a9cbd4dea3
