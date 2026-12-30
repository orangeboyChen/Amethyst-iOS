#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/../.."
dir=$(mktemp -d /private/tmp/HomelabWheelMount.XXXXXX)
trap 'rm -rf "$dir"' EXIT
app=$(cd "${1:?Provide HomelabMinecraftClient.app}" && pwd)
java=${JAVA_HOME:?Set JAVA_HOME to JDK 21}/bin
patched=("$app"/libraries/net/neoforged/neoforge/*/*-client.jar)
cp="${patched[0]}:$(find "$app/libraries" -name '*.jar' | paste -sd: -)"
"$java/javac" --release 21 -proc:none -cp "$cp" -d "$dir" Java/Performance/Rendering/WheelMount*.java Tests/Java/WheelMountCheck.java
cd "$dir"
"$java/java" -Xint -Xverify:all -cp "$dir:$cp" WheelMountCheck
