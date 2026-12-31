#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/../.."
app=$(cd "${1:?Provide HomelabMinecraftClient.app}" && pwd)
dir=$(mktemp -d /private/tmp/HomelabBeltVisibility.XXXXXX)
trap 'rm -rf "$dir"' EXIT
java=${JAVA_HOME:?Set JAVA_HOME to JDK 21}/bin
create=("$app"/mods/create-1*.jar)
for lib in ponder flywheel; do
    unzip -p "${create[0]}" "META-INF/jarjar/$lib-*.jar" > "$dir/$lib.jar"
done
patched=("$app"/libraries/net/neoforged/neoforge/*/*-client.jar)
cp="${patched[0]}:$dir/ponder.jar:$dir/flywheel.jar:${create[0]}:$app/homelabclientperf.jar:$app/libs/lwjgl.jar:$(find "$app/libraries" -name '*.jar' | paste -sd: -)"
"$java/javac" --release 21 -proc:none -cp "$cp" -d "$dir" \
    Java/Performance/Rendering/CompactMachines.java Tests/Java/BeltVisibilityCheck.java
cd "$dir"
"$java/java" -Xint -Xverify:all -cp "$dir:$cp" BeltVisibilityCheck
