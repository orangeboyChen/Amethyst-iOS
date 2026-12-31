#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/../.."
dir=$(mktemp -d /private/tmp/HomelabModScan.XXXXXX)
trap 'rm -rf "$dir"' EXIT
app=$(cd "${1:?Provide HomelabMinecraftClient.app}" && pwd)
libs=${2:-"$HOME/Library/Application Support/minecraft/libraries"}
java=${JAVA_HOME:?Set JAVA_HOME to JDK 21}/bin
cp "$libs/net/neoforged/fancymodloader/loader/4.0.45/loader-4.0.45.jar" "$dir/loader.jar"
cp "$libs/cpw/mods/securejarhandler/3.0.8/securejarhandler-3.0.8.jar" "$dir/sjh.jar"
cp -R "$app/mods" "$dir/mods"
cp="$dir/loader.jar:$dir/sjh.jar:$(find "$app/libraries" -name '*.jar' | paste -sd: -)"
"$java/javac" --release 21 -proc:none -cp "$cp" -d "$dir/helpers" Scripts/Java/ModScan*.java
"$java/java" -cp "$dir/helpers:$cp" ModScanIndex "$app/mods" "$dir/loader.jar" "$dir/sjh.jar" "$dir/helpers"
"$java/javac" --release 21 -proc:none -cp "$cp" -d "$dir/test" Java/Bridge/ModScanCompare.java Tests/Java/ModScanCheck.java
clang -O3 -dynamiclib -ISources/Runtime -I"$JAVA_HOME/include" -I"$JAVA_HOME/include/darwin" -x c - -o "$dir/scan.dylib" <<'C'
#include "ModScanCompare.h"
JNIEXPORT jboolean JNICALL Java_ModScanCompare_equal(JNIEnv *env, jclass cls, jobject a, jobject b) {
    return modScanEqual(env, cls, a, b);
}
C
cd "$dir"
export HOMELAB_PROFILE=1
opts=(-Xverify:all --add-opens java.base/java.lang.invoke=ALL-UNNAMED "-DlibraryDirectory=$app/libraries" -cp "$dir/test:$cp" ModScanCheck)
"$java/java" -Xint -Xcheck:jni "${opts[@]}" "$dir/mods" "$dir/scan.dylib" 2> native.log || { cat native.log; exit 1; }
hits=$(awk '/^Mod scan hits:/ {sum += $NF} END {print sum + 0}' native.log)
test "$hits" -gt 0
echo "Confirmed $hits cache hits"
"$java/java" "${opts[@]}" "$dir/mods" 2> fallback.log || { cat fallback.log; exit 1; }
grep -q '^Mod scan hits:' fallback.log

# Same name and length, but an altered ZIP local-header timestamp.
mkdir "$dir/changed"
python3 - "$dir" <<'PYTHON'
from pathlib import Path
import sys
root = Path(sys.argv[1])
name = next(line.split(": ",1)[1].rsplit(" ",1)[0] for line in
            (root/"native.log").read_text().splitlines() if line.startswith("Mod scan hits:"))
data = bytearray((root/"mods"/name).read_bytes())
assert data[:4] == b"PK\x03\x04"
data[10] ^= 1
(root/"changed"/name).write_bytes(data)
PYTHON
"$java/java" "${opts[@]}" "$dir/changed" "$dir/scan.dylib" 2> changed.log || { cat changed.log; exit 1; }
if grep -q '^Indexed mod classes:' changed.log; then echo "Accepted a modified jar"; exit 1; fi
echo "PASS modified jar fallback"
