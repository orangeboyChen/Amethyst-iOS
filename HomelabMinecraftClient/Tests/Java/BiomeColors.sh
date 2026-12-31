#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/../.."
dir=$(mktemp -d /private/tmp/HomelabBiomeColors.XXXXXX)
trap 'rm -rf "$dir"' EXIT
java=${JAVA_HOME:?Set JAVA_HOME to JDK 21}
"$java/bin/javac" --release 21 -d "$dir" Java/Bridge/BiomeCorner.java Tests/Java/BiomeColorsCheck.java
clang -O3 -dynamiclib -ISources/Runtime -I"$java/include" -I"$java/include/darwin" -x c - -o "$dir/colors.dylib" <<'C'
#include "BiomeColors.h"
JNIEXPORT jboolean JNICALL Java_BiomeCorner_sample(JNIEnv *env, jclass cls, jdouble x, jdouble y, jdouble z,
        jbyteArray indices, jdoubleArray colors, jint count, jdoubleArray output) {
    return biomeColors(env,cls,x,y,z,indices,colors,count,output);
}
C
"$java/bin/java" -Xcheck:jni -cp "$dir" BiomeColorsCheck "$dir/colors.dylib"
