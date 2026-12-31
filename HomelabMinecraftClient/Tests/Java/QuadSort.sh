#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/../.."
dir=$(mktemp -d /private/tmp/HomelabQuadSort.XXXXXX)
trap 'rm -rf "$dir"' EXIT
app=${1:?Provide the staged HomelabMinecraftClient.app path}
sodium=${2:-build/session/sodium.jar}
cp="$sodium:$app/libs/lwjgl.jar:$(find "$app/libraries" -name '*.jar' | paste -sd: -)"
"${JAVA_HOME:?Set JAVA_HOME to JDK 21}/bin/javac" --release 21 -proc:none -cp "$cp" -d "$dir" \
    Java/Bridge/QuadSort.java Java/Performance/Rendering/{QuadSort*,HudBatch,SegmentUse}.java Tests/Java/QuadSortCheck.java
clang -O3 -dynamiclib -ISources/Runtime -I"$JAVA_HOME/include" -I"$JAVA_HOME/include/darwin" -x c - -o "$dir/sort.dylib" <<'C'
#include "QuadSort.h"
JNIEXPORT jboolean JNICALL Java_QuadSort_sort(JNIEnv *env, jclass cls, jobject input, jint count,
        jint stride, jint width, jboolean ortho, jobject output) {
    return quadSort(env, cls, input, count, stride, width, ortho, output);
}
C
"$JAVA_HOME/bin/java" -Xcheck:jni -cp "$dir:$cp" QuadSortCheck "$dir/sort.dylib"
