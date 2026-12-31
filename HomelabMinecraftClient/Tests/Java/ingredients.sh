#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/../.."
app=$(cd "${1:?Pass a HomelabMinecraftClient app}" && pwd)
jdk=${JAVA_HOME:?Set JAVA_HOME to JDK 21}
jei=("$app"/mods/jei-*-neoforge-*.jar)
cp="$app/bridge.jar:$app/homelabclientperf.jar:${jei[0]}:$(find "$app/libraries" -name '*.jar' -print | paste -sd ':' -)"
dir=$(mktemp -d /private/tmp/HomelabIngredients.XXXXXX)
trap 'rm -rf "$dir"' EXIT
# Bind the same JNI implementation for the desktop reference test only.
clang -O3 -dynamiclib -ISources/Runtime -I"$jdk/include" -I"$jdk/include/darwin" -x c - -o "$dir/match.dylib" <<'C'
#include "IngredientSearch.h"
JNIEXPORT jint JNICALL Java_IngredientSearch_match(JNIEnv *env, jclass owner, jcharArray text,
        jintArray ends, jint count, jstring query, jintArray hits) {
    return matchIngredients(env, owner, text, ends, count, query, hits);
}
C
"$jdk/bin/javac" --release 21 -proc:none -cp "$cp" -d "$dir" Tests/Java/IngredientCheck.java
cd "$dir"
"$jdk/bin/java" -cp "$dir:$cp" IngredientCheck "$dir/match.dylib"
