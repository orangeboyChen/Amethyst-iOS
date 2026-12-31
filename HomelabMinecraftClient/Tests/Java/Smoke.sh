#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/../.."
app=$(cd "${1:?Pass a built .app}" && pwd)
dir=$(mktemp -d /private/tmp/HomelabSmoke.XXXXXX)
trap 'rm -rf "$dir"' EXIT
cp="$app/homelabclientperf.jar:$(find "$app/libraries" -name '*.jar' | paste -sd: -)"
"${JAVA_HOME:?Set JAVA_HOME to JDK 21}/bin/javac" -proc:none --release 21 -cp "$cp" -d "$dir" Tests/Java/SmokeCheck.java
"$JAVA_HOME/bin/java" -Xint -cp "$dir:$cp" SmokeCheck
