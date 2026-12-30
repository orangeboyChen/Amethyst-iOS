#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/../.."
dir=$(mktemp -d /private/tmp/HomelabSign.XXXXXX)
trap 'rm -rf "$dir"' EXIT
app=$(cd "${1:?Provide HomelabMinecraftClient.app}" && pwd)
cp=$(find "$app/libraries" -name '*.jar' | paste -sd: -)
java=${JAVA_HOME:?Set JAVA_HOME to JDK 21}/bin
"$java/javac" --release 21 -proc:none -cp "$cp:$app/libs/lwjgl.jar" -d "$dir" \
    Java/Performance/Rendering/{Sign*,HudBatch}.java Tests/Java/SignCheck.java
cd "$dir"
"$java/java" -Xverify:all -cp "$dir:$cp" SignCheck
