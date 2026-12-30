#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/../.."
app=$(cd "${1:?Pass a built HomelabMinecraftClient.app path}" && pwd)
dir=$(mktemp -d /private/tmp/HomelabQuads.XXXXXX)
trap 'rm -rf "$dir"' EXIT
cp="$app/homelabclientperf.jar"
"${JAVA_HOME:?Set JAVA_HOME to JDK 21}/bin/javac" --release 21 -proc:none -cp "$cp" -d "$dir" Tests/Java/QuadCheck.java
clang -O3 -dynamiclib -ISources/Runtime -I"$JAVA_HOME/include" -I"$JAVA_HOME/include/darwin" -x c - -o "$dir/quad.dylib" <<'C'
#include "QuadLookup.h"
JNIEXPORT jint JNICALL Java_com_nowcent_homelab_minecraftclient_performance_QuadCheck_slot(JNIEnv *env, jclass cls,
        jintArray table, jintArray data, jfloatArray geometry, jintArray attributes) {
    return quadSlot(env, cls, table, data, geometry, attributes);
}
C
cd "$dir"
"$JAVA_HOME/bin/java" -cp "$dir:$cp" com.nowcent.homelab.minecraftclient.performance.QuadCheck "$dir/quad.dylib"
