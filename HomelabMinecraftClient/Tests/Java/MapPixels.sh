#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/../.."
dir=$(mktemp -d /private/tmp/HomelabMap.XXXXXX)
trap 'rm -rf "$dir"' EXIT
app=$(cd "${1:?Pass a built app}" && pwd)
java=${JAVA_HOME:?Set JAVA_HOME to JDK 21}
cp=$(find "$app/libraries" -name '*.jar' | paste -sd: -)
"$java/bin/javac" --release 21 -proc:none -cp "$cp" -d "$dir" Java/Bridge/LightGrid.java Tests/Java/MapPixelsCheck.java
clang -O3 -dynamiclib -ISources/Runtime -I"$java/include" -I"$java/include/darwin" -x c - -o "$dir/map.dylib" <<'C'
#include "MapPixels.h"
JNIEXPORT jboolean JNICALL Java_LightGrid_map(JNIEnv *e,jclass c,jbyteArray ids,jintArray p,jobject out) {
    return mapPixels(e,c,ids,p,out);
}
C
cd "$dir"
"$java/bin/java" -Xint -Xcheck:jni -cp ".:$cp" MapPixelsCheck "$dir/map.dylib"
