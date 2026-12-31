#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/../.."
app=$(cd "${1:?Pass a built simulator app}" && pwd)
dir=$(mktemp -d /private/tmp/HomelabHudBar.XXXXXX)
trap 'rm -rf "$dir"' EXIT
client=("$app"/libraries/net/minecraft/client/*/*-srg.jar)
patched=("$app"/libraries/net/neoforged/neoforge/*/*-client.jar)
cp="$app/homelabclientperf.jar:${patched[0]}:${client[0]}:$(find "$app/libraries/org/ow2/asm" -name '*.jar' | paste -sd: -)"
"${JAVA_HOME:?Set JAVA_HOME to JDK 21}/bin/javac" --release 21 -proc:none -cp "$cp" -d "$dir" Tests/Java/HudBarCheck.java
"$JAVA_HOME/bin/java" -cp "$dir:$cp" HudBarCheck
