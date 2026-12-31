#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/../.."
dir=$(mktemp -d /private/tmp/HomelabMesh.XXXXXX)
trap 'rm -rf "$dir"' EXIT
"${JAVA_HOME:?Set JAVA_HOME to JDK 21}/bin/javac" --release 21 -d "$dir" Java/Bridge/{MeshBatch,RemoteMotion}.java Tests/Java/{MeshCheck,MotionCheck,GeometryCheck}.java
clang -O3 -dynamiclib -ISources/Runtime -I"$JAVA_HOME/include" -I"$JAVA_HOME/include/darwin" -x c - -o "$dir/mesh.dylib" <<'C'
#include "MeshBatch.h"
#include "RemoteMotion.h"
#include "GeometryBatch.h"
JNIEXPORT jint JNICALL Java_MeshBatch_retainTemplate(JNIEnv *env, jclass cls, jintArray vertices) {
    allocateGeometry = malloc;
    return geometryRetainTemplate(env, cls, vertices);
}
JNIEXPORT jboolean JNICALL Java_MeshBatch_geometry(JNIEnv *env, jclass cls, jintArray jobs, jint count,
        jfloatArray state, jint floats, jintArray data, jint words, jobject output) {
    return geometryBatch(env, cls, jobs, count, state, floats, data, words, output);
}
JNIEXPORT jboolean JNICALL Java_RemoteMotion_step(JNIEnv *env, jclass cls, jdoubleArray pose,
        jint steps, jint headSteps) {
    return remoteMotion(env, cls, pose, steps, headSteps);
}
JNIEXPORT jboolean JNICALL Java_MeshBatch_transform(JNIEnv *env, jclass cls, jintArray data,
        jfloatArray params, jint light, jint overlay, jint stride, jobject output) {
    return meshBatch(env, cls, data, params, light, overlay, stride, output);
}
C
"$JAVA_HOME/bin/java" -Xcheck:jni -cp "$dir" MeshCheck "$dir/mesh.dylib"
"$JAVA_HOME/bin/java" -Xcheck:jni -cp "$dir" MotionCheck "$dir/mesh.dylib"
"$JAVA_HOME/bin/java" -Xcheck:jni -cp "$dir" GeometryCheck "$dir/mesh.dylib"
if [[ -n ${2:-} ]]; then
    joml=("$2"/libraries/org/joml/joml/*/joml-*.jar)
    "$JAVA_HOME/bin/javac" --release 21 -proc:none -cp "$dir:${joml[0]}" -d "$dir" Tests/Java/NativePoseCheck.java
    "$JAVA_HOME/bin/java" -Xcheck:jni -Xint -cp "$dir:${joml[0]}" NativePoseCheck "$dir/mesh.dylib"
fi
if [[ -n ${1:-} ]]; then
    "$JAVA_HOME/bin/javac" --release 21 -proc:none -cp "$dir:$1" -d "$dir" Tests/Java/ItemTintCheck.java
    "$JAVA_HOME/bin/java" -Xcheck:jni -cp "$dir:$1" ItemTintCheck "$dir/mesh.dylib"
fi
