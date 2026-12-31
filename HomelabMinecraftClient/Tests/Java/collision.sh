#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/../.."
dir=$(mktemp -d /private/tmp/HomelabCollision.XXXXXX)
trap 'rm -rf "$dir"' EXIT
app=$(cd "$1" && pwd)
cp=$(find "$app/libraries" -name '*.jar' | paste -sd: -)
"$JAVA_HOME/bin/javac" --release 21 -proc:none -cp "$cp" -d "$dir" Java/Bridge/CollisionScan.java Java/Performance/Rendering/DepthBudget.java Tests/Java/CollisionScanCheck.java
clang -O3 -dynamiclib -ISources/Runtime -I"$JAVA_HOME/include" -I"$JAVA_HOME/include/darwin" -x c - -o "$dir/collision.dylib" <<'C'
#include "CollisionScan.h"
JNIEXPORT jint JNICALL Java_CollisionScan_first(JNIEnv *env, jclass cls, jlongArray raw, jint bits,
        jbyteArray flags, jint x, jint y, jint z, jint w, jint h, jint d, jint start) {
    return collisionFirst(env, cls, raw, bits, flags, x,y,z,w,h,d,start);
}
JNIEXPORT jboolean JNICALL Java_CollisionScan_floor(JNIEnv *env, jclass cls, jlongArray raw, jint bits,
        jbyteArray flags, jint x, jint y, jint z, jint w, jint d) {
    return collisionFloor(env, cls, raw, bits, flags, x,y,z,w,d);
}
JNIEXPORT jint JNICALL Java_CollisionScan_contact(JNIEnv *env, jclass cls, jlongArray raw, jint bits,
        jlongArray table, jint x, jint y, jint z, jint w, jint h, jint d, jdouble left, jdouble feet, jdouble back) {
    return collisionContact(env,cls,raw,bits,table,x,y,z,w,h,d,left,feet,back);
}
JNIEXPORT jboolean JNICALL Java_CollisionScan_dry(JNIEnv *env, jclass cls, jlongArray raw, jint bits,
        jbyteArray flags, jint x, jint y, jint z, jint w, jint h, jint d) {
    return collisionDry(env, cls, raw, bits, flags, x,y,z,w,h,d);
}
C
cd "$dir"
"$JAVA_HOME/bin/java" -Xcheck:jni -cp "$dir:$cp" CollisionScanCheck "$dir/collision.dylib"
