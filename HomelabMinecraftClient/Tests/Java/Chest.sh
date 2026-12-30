#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/../.."
root=$PWD
app=$(cd "${1:?Pass a built HomelabMinecraftClient.app path}" && pwd)
client=("$app"/libraries/net/minecraft/client/*/*-srg.jar)
patched=("$app"/libraries/net/neoforged/neoforge/*/*-client.jar)
cp="${patched[0]}:${client[0]}:$app/libs/lwjgl.jar:$app/homelabclientperf.jar:$(find "$app/libraries" -name '*.jar' -print | paste -sd ':' -)"
dir=$(mktemp -d /private/tmp/HomelabChest.XXXXXX)
trap 'rm -rf "$dir"' EXIT
cd "$dir"
"${JAVA_HOME:?Set JAVA_HOME to JDK 21 or newer}/bin/javac" --release 21 -proc:none -cp "$cp" -d . \
    "$root"/Java/Performance/Rendering/ChestGeometry.java "$root/Tests/Java/ChestCheck.java"
"$JAVA_HOME/bin/java" -cp ".:$cp" ChestCheck
