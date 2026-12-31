#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/../.."
dir=$(mktemp -d /private/tmp/HomelabLight.XXXXXX)
trap 'rm -rf "$dir"' EXIT
app=${1:?Pass a built app}
lib=("$app"/libraries/org/joml/joml/*/*.jar)
java=${JAVA_HOME:?Set JAVA_HOME to JDK 21}
"$java/bin/javac" -proc:none --release 21 -cp "${lib[0]}" -d "$dir" Java/Bridge/LightGrid.java Tests/Java/LightGridCheck.java
clang -O3 -dynamiclib -ISources/Runtime -I"$java/include" -I"$java/include/darwin" -x c - -o "$dir/grid.dylib" <<'C'
#include "LightGrid.h"
JNIEXPORT jboolean JNICALL Java_LightGrid_section(JNIEnv *e,jclass c,jbyteArray sky,jint sd,
        jbyteArray block,jint bd,jintArray out) {
    return sectionLights(e,c,sky,sd,block,bd,out);
}
JNIEXPORT jboolean JNICALL Java_LightGrid_fill(JNIEnv *e,jclass c,jfloatArray p,jobject out) {
    return fillLightGrid(e,c,p,out);
}
C
for mode in true false; do
    "$java/bin/java" -Xcheck:jni -Djoml.useMathFma=$mode -cp "$dir:${lib[0]}" LightGridCheck "$dir/grid.dylib"
done
