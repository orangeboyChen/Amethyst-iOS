#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/../.."
root=$PWD
app=$(cd "${1:?Pass a built HomelabMinecraftClient.app path}" && pwd)
client=("$app"/libraries/net/minecraft/client/*/*-srg.jar)
patched=("$app"/libraries/net/neoforged/neoforge/*/*-client.jar)
sublevels=("$app"/mods/sable-neoforge-*.jar)
cp="${patched[0]}:${client[0]}:$app/homelabclientperf.jar:$(find "$app/libraries" -name '*.jar' -print | paste -sd ':' -):${sublevels[0]}"
dir=$(mktemp -d /private/tmp/HomelabEntityFast.XXXXXX)
trap 'rm -rf "$dir"' EXIT
"$JAVA_HOME/bin/java" -cp "$cp" Scripts/Java/PaletteClasspath.java "${patched[0]}" "$dir/palette"
cd "$dir"
"${JAVA_HOME:?Set JAVA_HOME to JDK 21 or newer}/bin/javac" --release 21 -proc:none -cp "$dir/palette:$cp" -d . \
    "$root"/Java/Performance/Rendering/{MobInterpolation,ParticleCollisionMixin,CollisionPaletteMixin,CollisionSection}.java \
    "$root"/Java/Performance/Rendering/EntityFast*.java "$root"/Tests/Java/{EntityFastCheck,EntityLightCheck,EntityReadsCheck,ItemTransformCheck,ClientLeavesCheck}.java
"$JAVA_HOME/bin/java" -cp ".:$cp" com.nowcent.homelab.minecraftclient.performance.mixin.EntityFastCheck
"$JAVA_HOME/bin/java" -cp ".:$cp" EntityLightCheck
"$JAVA_HOME/bin/java" -Xint -Xverify:all -cp ".:$cp" EntityReadsCheck
"$JAVA_HOME/bin/java" -Xint -Xverify:all -cp ".:$cp" ItemTransformCheck
"$JAVA_HOME/bin/java" -Xint -Xverify:all -cp ".:$cp" cpw.mods.modlauncher.ClientLeavesCheck
