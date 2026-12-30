#!/bin/bash
# Exercise client features independently of the player's current world.
set -euo pipefail
app=$(cd "${1:?Pass HomelabMinecraftClient.app}" && pwd)
libs=${2:-"$HOME/Library/Application Support/minecraft/libraries"}
cd "$(dirname "$0")/.."
: "${JAVA_HOME:?Set JAVA_HOME to JDK 21}"
dir=$(mktemp -d /private/tmp/HomelabPerformance.XXXXXX)
trap 'rm -rf "$dir"' EXIT
python3 - "$app/mods" <<'PYTHON'
from pathlib import Path
import hashlib, sys
mods = Path(sys.argv[1])
pinned = set()
for entry in Path('Resources/mods.sha256').read_text().splitlines():
    digest, pattern = entry.split('  ', 1)
    matches = [p for p in mods.glob(pattern) if p.is_file()
               and hashlib.sha256(p.read_bytes()).hexdigest() == digest]
    if len(matches) != 1 or matches[0] in pinned:
        raise SystemExit(f'Expected exactly one matching archive for {pattern}')
    pinned.add(matches[0])
if pinned != set(mods.glob('*.jar')):
    raise SystemExit('Found extra archives outside the pinned set')
print(f'PASS {len(pinned)} pinned mod archives')
PYTHON
sodium=("$app"/mods/sodium-*.jar)
unzip -p "${sodium[0]}" 'META-INF/jarjar/net.caffeinemc.sodium-*-mod.jar' > "$dir/sodium.jar"
# Continue on individual failures so one regression cannot mask another.
failed=()
passed=0
run() {
    local name=$1
    shift
    echo "Running $name"
    if bash "Tests/Java/$name.sh" "$@"; then
        passed=$((passed+1))
    else
        failed+=("$name")
    fi
}
for test in Rotations BeltVisibility Factory MachineDispatch ChainMesh WheelMount Wheel Parcels ModFast EntityFast collision \
            Chest Painting Sign MapPixels Smoke HudBar weather LightGrid BiomeColors VectorRoots ingredients quads; do
    run "$test" "$app"
done
run mesh "$dir/sodium.jar" "$app"
run QuadSort "$app" "$dir/sodium.jar"
run EventDispatch "$libs"
run ModScan "$app" "$libs"
echo "Passed $passed offline suites"
if (( ${#failed[@]} )); then
    echo "Failed suites: ${failed[*]}" >&2
    exit 1
fi
