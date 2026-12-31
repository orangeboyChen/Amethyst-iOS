#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/../.."
app=$(cd "${1:?Provide HomelabMinecraftClient.app}" && pwd)
dir=$(mktemp -d /private/tmp/HomelabRotations.XXXXXX)
trap 'rm -rf "$dir"' EXIT
jdk=${JAVA_HOME:?Set JAVA_HOME to JDK 21}/bin
joml=("$app"/libraries/org/joml/joml/*/joml-*.jar)
"$jdk/javac" --release 21 -proc:none -cp "${joml[0]}" -d "$dir" \
    Java/Performance/Rendering/{Kinetic,Limb}Rotation.java Tests/Java/{Kinetic,Limb}RotationCheck.java
for test in KineticRotationCheck LimbRotationCheck; do
    "$jdk/java" -Xint -Xverify:all -cp "$dir:${joml[0]}" "$test"
done
