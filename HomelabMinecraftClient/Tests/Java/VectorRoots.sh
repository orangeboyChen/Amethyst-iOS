#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/../.."
dir=$(mktemp -d /private/tmp/HomelabRoots.XXXXXX)
trap 'rm -rf "$dir"' EXIT
app=${1:?Pass a built app}
lib=("$app"/libraries/org/joml/joml/*/*.jar)
java=${JAVA_HOME:?Set JAVA_HOME to JDK 21}
"$java/bin/javac" -proc:none --release 21 -cp "${lib[0]}" -d "$dir" Java/Bridge/VectorMath.java Tests/Java/VectorRootsCheck.java
clang -O3 -dynamiclib -I"$java/include" -I"$java/include/darwin" -x c - -o "$dir/roots.dylib" <<'C'
#include <math.h>
#include <jni.h>
JNIEXPORT jdouble JNICALL Java_VectorMath_sqrt(JNIEnv *e,jclass c,jdouble x) {
    return sqrt(x);
}
C
export HOMELAB_PROFILE=1
"$java/bin/java" -Xverify:all -Xcheck:jni -cp "$dir:${lib[0]}" VectorRootsCheck "$dir/roots.dylib" 2>"$dir/trace" || { cat "$dir/trace"; exit 1; }
grep -F '[VectorMath] native square root active' "$dir/trace"
"$java/bin/java" -Xverify:all -cp "$dir:${lib[0]}" VectorRootsCheck
patched=("$app"/libraries/net/neoforged/neoforge/*/*-client.jar)
cp="$dir:${lib[0]}:${patched[0]}:$(find "$app/libraries" -name '*.jar' | paste -sd: -)"
"$java/bin/javac" -proc:none --release 21 -cp "$cp" -d "$dir" Tests/Java/AnimationLengthCheck.java
"$java/bin/java" -Xint -Xcheck:jni -cp "$cp" AnimationLengthCheck "$dir/roots.dylib"
"$java/bin/java" -Xint -cp "$cp" AnimationLengthCheck
