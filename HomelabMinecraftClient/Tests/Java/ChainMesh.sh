#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/../.."
app=$(cd "${1:?Provide HomelabMinecraftClient.app}" && pwd)
dir=$(mktemp -d /private/tmp/HomelabChain.XXXXXX)
trap 'rm -rf "$dir"' EXIT
java=${JAVA_HOME:?Set JAVA_HOME to JDK 21}/bin
create=("$app"/mods/create-1*.jar)
for lib in ponder flywheel; do
    unzip -p "${create[0]}" "META-INF/jarjar/$lib-*.jar" > "$dir/$lib.jar"
done
patched=("$app"/libraries/net/neoforged/neoforge/*/*-client.jar)
cp="${patched[0]}:$dir/ponder.jar:$dir/flywheel.jar:${create[0]}:$app/homelabclientperf.jar:$app/libs/lwjgl.jar:$(find "$app/libraries" -name '*.jar' | paste -sd: -)"
"$java/javac" --release 21 -proc:none -cp "$cp" -d "$dir" \
    Java/Bridge/MeshBatch.java Java/Performance/Rendering/ChainMesh*.java Tests/Java/ChainMeshCheck.java
clang -O3 -dynamiclib -ISources/Runtime -I"$JAVA_HOME/include" -I"$JAVA_HOME/include/darwin" -x c - -o "$dir/chain.dylib" <<'C'
#include "GeometryBatch.h"
JNIEXPORT jboolean JNICALL Java_MeshBatch_geometry(JNIEnv *env, jclass cls, jintArray jobs, jint count,
        jfloatArray state, jint floats, jintArray data, jint words, jobject output) {
    return geometryBatch(env, cls, jobs, count, state, floats, data, words, output);
}
C
cd "$dir"
"$java/java" -Xint -Xverify:all -Xcheck:jni -cp "$dir:$cp" ChainMeshCheck "$dir/chain.dylib"
