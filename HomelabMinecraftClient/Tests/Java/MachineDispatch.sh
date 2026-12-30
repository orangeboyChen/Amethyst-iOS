#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/../.."
app=$(cd "${1:?Provide HomelabMinecraftClient.app}" && pwd)
dir=$(mktemp -d /private/tmp/HomelabDispatch.XXXXXX)
trap 'rm -rf "$dir"' EXIT
java=${JAVA_HOME:?Set JAVA_HOME to JDK 21}/bin
create=("$app"/mods/create-1*.jar)
sodium=("$app"/mods/sodium-*.jar)
unzip -p "${sodium[0]}" 'META-INF/jarjar/net.caffeinemc.sodium-*-mod.jar' > "$dir/sodium.jar"
iris=("$app"/mods/iris-*.jar)
unzip -p "${create[0]}" 'META-INF/jarjar/ponder-*.jar' > "$dir/ponder.jar"
patched=("$app"/libraries/net/neoforged/neoforge/*/*-client.jar)
cp="${patched[0]}:$dir/ponder.jar:$dir/sodium.jar:${iris[0]}:${create[0]}:$app/homelabclientperf.jar:$(find "$app/libraries" -name '*.jar' | paste -sd: -)"
"$java/javac" --release 21 -proc:none -cp "$cp" -d "$dir" \
    Java/Performance/Rendering/{PipeRangeMixin,MachineAudioMixin,MachineDispatch}.java Tests/Java/MachineDispatchCheck.java
"$java/java" -Xint -Xverify:all -cp "$dir:$cp" MachineDispatchCheck
