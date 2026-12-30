#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/../.."
dir=$(mktemp -d /private/tmp/HomelabFactory.XXXXXX)
trap 'rm -rf "$dir"' EXIT
app=$(cd "${1:?Provide HomelabMinecraftClient.app}" && pwd)
# Load NeoForge's patched client classes ahead of vanilla duplicates.
patched=("$app"/libraries/net/neoforged/neoforge/*/*-client.jar)
cp="${patched[0]}:$(find "$app/libraries" -name '*.jar' | paste -sd: -)"
java=${JAVA_HOME:?Set JAVA_HOME to JDK 21}/bin
create=("$app"/mods/create-1*.jar)
for lib in ponder flywheel; do
    unzip -p "${create[0]}" "META-INF/jarjar/$lib-*.jar" > "$dir/$lib.jar"
done
cp="$cp:$app/homelabclientperf.jar:$app/libs/lwjgl.jar:$dir/ponder.jar:$dir/flywheel.jar:${create[0]}"
"$java/javac" --release 21 -proc:none -cp "$cp" -d "$dir" \
    Java/Performance/Rendering/{Factory*,HudBatch}.java Tests/Java/{FactoryCheck,FrameWindowCheck}.java
cd "$dir"
"$java/java" -Xint -Xverify:all -cp "$dir:$cp" FactoryCheck
"$java/java" -Xint -cp "$dir:$cp" FrameWindowCheck
