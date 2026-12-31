#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/../.."
tmp=$(mktemp -d /private/tmp/HomelabEventDispatch.XXXXXX)
trap 'rm -rf "$tmp"' EXIT
java=${JAVA_HOME:?Set JAVA_HOME to JDK 21}/bin
libs=${1:-"$HOME/Library/Application Support/minecraft/libraries"}
bus="$libs/net/neoforged/bus/8.0.5/bus-8.0.5.jar"
deps=("$libs"/org/ow2/asm/{asm,asm-tree}/*/*.jar "$libs"/org/apache/logging/log4j/log4j-{api,core}/*/*.jar "$libs"/net/jodah/typetools/*/*.jar)
cp=$(IFS=:; echo "${deps[*]}")
cp "$bus" "$tmp/bus.jar"
"$java/javac" --release 21 -proc:none -cp "$bus" -d "$tmp/helpers" Scripts/Java/BoundListeners.java
"$java/java" -cp "$cp" Scripts/Java/EventDispatch.java "$tmp/bus.jar" "$tmp/helpers"
"$java/javac" --release 21 -proc:none -cp "$bus:$cp" -d "$tmp" Tests/Java/EventDispatchCheck.java
"$java/java" -Xverify:all -Xint -cp "$tmp:$bus:$cp" EventDispatchCheck > "$tmp/reference"
"$java/java" -Xverify:all -Xint -cp "$tmp:$tmp/bus.jar:$cp" EventDispatchCheck > "$tmp/patched"
diff -u "$tmp/reference" "$tmp/patched"
echo "PASS NeoForge Bus 8.0.5 event dispatch"
