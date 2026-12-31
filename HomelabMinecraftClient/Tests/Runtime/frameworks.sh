#!/bin/bash
# Exercise the same interpreter, bridge and launch profile without a player or server.
set -euo pipefail
cd "$(dirname "$0")/../.."
app=$(cd "${1:?Pass a simulator .app in Xcode Build/Products}" && pwd)
build=$(cd "$app/../../.." && pwd)
config=$(basename "$(dirname "$app")")
[[ $config == *-iphonesimulator ]] || exit 2
vm="$build/Intermediates.noindex/HomelabMinecraftClient.build/$config/HomelabMinecraftClient.build/DerivedSources"
jdk=${JAVA_HOME:?Set JAVA_HOME to JDK 21}
dir=$(mktemp -d /private/tmp/HomelabFrameworks.XXXXXX)
trap 'rm -rf "$dir"' EXIT
# Native library lookup uses canonical paths, so clone the actual files.
for f in Frameworks libs lib libraries bridge.jar launch.json; do
    cp -cR "$app/$f" "$dir/"
done
"$jdk/bin/javac" --release 21 -proc:none -cp "$dir/libs/lwjgl.jar:$dir/bridge.jar" -d "$dir" Tests/Runtime/{FrameworkCheck,ConveyorCheck}.java
probe=--framework-check
if [[ ${3:-} == --fluids ]]; then
    probe=--fluid-check
    create=("$app"/mods/create-1*.jar)
    unzip -p "${create[0]}" 'META-INF/jarjar/ponder-*.jar' > "$dir/ponder.jar"
    cp -c "$app/homelabclientperf.jar" "$dir/"
    cp=$(find "$dir/libraries" -name '*.jar' | paste -sd: -)
    "$jdk/bin/javac" --release 21 -proc:none -cp "$dir/bridge.jar:$dir/ponder.jar:$dir/homelabclientperf.jar:$cp" \
        -d "$dir" Tests/Java/TextureAtlasSprite.java Tests/Runtime/{FluidCheck,MachinePoseCheck,MatrixCopyCheck,PaletteReadCheck}.java
    python3 - "$dir" <<'PYTHON'
from pathlib import Path
import json,sys
root=Path(sys.argv[1])
p=root/'launch.json'
config=json.loads(p.read_text())
jars=['@APP', '@APP/ponder.jar','@APP/homelabclientperf.jar']
for pattern in ('net/neoforged/neoforge/*/*-client.jar','net/neoforged/neoforge/*/*-universal.jar','net/minecraft/client/*/*-srg.jar'):
    jars.append('@APP/'+str(next((root/'libraries').glob(pattern)).relative_to(root)))
key='-Djava.class.path='
config[0]=[a.replace(key,key+':'.join(jars)+':') if a.startswith(key) else a for a in config[0]]
p.write_text(json.dumps(config))
PYTHON
fi
xcrun --sdk iphonesimulator clang -target arm64-apple-ios18.2-simulator -fobjc-arc -I"$vm" \
    -framework Foundation -framework UIKit -framework Security -framework CoreGraphics \
    -framework CoreFoundation -framework SystemConfiguration Tests/Runtime/Launcher.m \
    Sources/Runtime/JavaRuntime.c Sources/Input/KeyboardPrompt.m -Wl,-force_load,"$vm/libMinecraftVM.a" \
    "$vm/libffi.a" -lz -lc++ -Wl,-export_dynamic -Wl,-rpath,@executable_path/Frameworks -o "$dir/Probe"
if ! xcrun simctl spawn "${2:-booted}" "$dir/Probe" "$dir" "$dir" "$probe" >"$dir/output" 2>&1; then
    tail -20 "$dir/output" >&2
    exit 1
fi
grep -E '^(PASS|Java home)' "$dir/output"
if [[ $probe == --fluid-check ]]; then
    grep -q '^PASS Zero 16384 palette reads' "$dir/output"
    grep -q '^PASS 1024 matrix pairs' "$dir/output"
    grep -q '^PASS Zero 320 poses' "$dir/output"
    grep -q '^PASS Zero fluid' "$dir/output"
    exit
fi
grep -q '^PASS GLFW framework' "$dir/output"
grep -q '^PASS Zero 4096 conveyor vertices' "$dir/output"
