#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/../.."
dir=$(mktemp -d /private/tmp/HomelabWheel.XXXXXX)
trap 'rm -rf "$dir"' EXIT
app=$(cd "${1:?Provide HomelabMinecraftClient.app}" && pwd)
cp=$(find "$app/libraries" -name '*.jar' | paste -sd: -)
java=${JAVA_HOME:?Set JAVA_HOME to JDK 21}/bin
create=("$app"/mods/create-1*.jar)
sodium=("$app"/mods/sodium-*.jar)
unzip -p "${create[0]}" 'META-INF/jarjar/ponder-*.jar' > "$dir/ponder.jar"
unzip -p "${create[0]}" 'META-INF/jarjar/flywheel-*.jar' > "$dir/flywheel.jar"
unzip -p "${sodium[0]}" 'META-INF/jarjar/net.caffeinemc.sodium-*-mod.jar' > "$dir/sodium.jar"
"$java/javac" --release 21 -proc:none -cp "$cp:$app/libs/lwjgl.jar:$app/homelabclientperf.jar:$dir/ponder.jar:$dir/flywheel.jar:$dir/sodium.jar" \
    -d "$dir" Java/Bridge/MeshBatch.java Java/Performance/Rendering/{BeltScroll,StaticSpriteMesh,CreateMeshState,CreatePreparedMeshMixin,MetalGeometry}.java Tests/Java/WheelCheck.java
clang -O3 -dynamiclib -ISources/Runtime -I"$JAVA_HOME/include" -I"$JAVA_HOME/include/darwin" -x c - -o "$dir/wheel.dylib" <<'C'
#include "GeometryBatch.h"
JNIEXPORT jboolean JNICALL Java_MeshBatch_geometry(JNIEnv *env, jclass cls, jintArray jobs, jint count,
        jfloatArray state, jint floats, jintArray data, jint words, jobject output) {
    return geometryBatch(env, cls, jobs, count, state, floats, data, words, output);
}
C
# Supply only the atlas coordinates so the desktop test needs no iOS LWJGL
# native image. Catnip's shift callback comes from the bundled Ponder jar.
belt="$dir:$cp:$app/libs/lwjgl.jar:$dir/ponder.jar:$dir/flywheel.jar"
"$java/javac" --release 21 -proc:none -cp "$belt" -d "$dir" Tests/Java/TextureAtlasSprite.java Tests/Java/BeltCheck.java
cd "$dir"
"$java/java" -Xint -Xcheck:jni -cp "$dir:$cp" WheelCheck "$dir/wheel.dylib"
"$java/java" -Xint -Xcheck:jni -Xverify:all -cp "$belt" BeltCheck "$dir/wheel.dylib"
