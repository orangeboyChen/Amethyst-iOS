#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/../.."
dir=$(mktemp -d /private/tmp/HomelabModFast.XXXXXX)
trap 'rm -rf "$dir"' EXIT
app=$(cd "${1:?Provide HomelabMinecraftClient.app}" && pwd)
cp=$(find "$app/libraries" -name '*.jar' | paste -sd: -)
java=${JAVA_HOME:?Set JAVA_HOME to JDK 21}/bin
create=("$app"/mods/create-1*.jar)
"$java/java" -cp "$cp" Scripts/Java/PaletteClasspath.java "$app"/libraries/net/neoforged/neoforge/*/*-client.jar "$dir/palette"
"$java/javac" --release 21 -proc:none -cp "$dir/palette:$cp:$app/libs/lwjgl.jar:${create[0]}" -d "$dir" \
    Java/Bridge/CollisionScan.java Java/Performance/Rendering/{ModFast*,CollisionSection,HudBatch}.java Tests/Java/ModFastCheck.java
clang -O3 -dynamiclib -ISources/Runtime -I"$JAVA_HOME/include" -I"$JAVA_HOME/include/darwin" -x c - -o "$dir/scan.dylib" <<'C'
#include "CollisionScan.h"
JNIEXPORT jint JNICALL Java_CollisionScan_first(JNIEnv *env, jclass cls, jlongArray raw, jint bits,
        jbyteArray flags, jint x, jint y, jint z, jint w, jint h, jint d, jint start) {
    return collisionFirst(env, cls, raw, bits, flags, x, y, z, w, h, d, start);
}
C
cd "$dir"
"$java/java" -Xcheck:jni -cp "$dir:$cp" ModFastCheck "$dir/scan.dylib"
