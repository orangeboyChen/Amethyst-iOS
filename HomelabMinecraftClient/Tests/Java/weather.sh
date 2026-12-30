#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/../.."
app=$(cd "${1:?Pass a built HomelabMinecraftClient.app path}" && pwd)
client=("$app"/libraries/net/minecraft/client/*/*-srg.jar)
cp="$app/homelabclientperf.jar:${client[0]}:$(find "$app/libraries" -name '*.jar' -print | paste -sd ':' -)"
dir=$(mktemp -d /private/tmp/HomelabWeather.XXXXXX)
trap 'rm -rf "$dir"' EXIT
cd "$dir"
"${JAVA_HOME:?Set JAVA_HOME to JDK 21 or newer}/bin/java" -cp "$cp" "$OLDPWD/Tests/Java/WeatherCheck.java"
