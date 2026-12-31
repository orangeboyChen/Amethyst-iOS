#!/bin/bash
set -euo pipefail
dir=$(mktemp -d /private/tmp/HomelabVerify.XXXXXX)
trap 'rm -rf "$dir"' EXIT
input=${1:?Pass an iPhone IPA or archived app}
if [[ -d $input && $input == *.app ]]; then
    app="$input"
else
    ditto -x -k "$input" "$dir"
    app="$dir/Payload/HomelabMinecraftClient.app"
fi
codesign --verify --deep --strict "$app"
test "$(plutil -extract CFBundleIdentifier raw "$app/Info.plist")" = "${2:?Pass the expected bundle ID}"
test "$(plutil -extract CFBundleDisplayName raw "$app/Info.plist")" = "Homelab Minecraft"
python3 - "$app" <<'PY'
import json, pathlib, plistlib, subprocess, sys, zipfile
app = pathlib.Path(sys.argv[1])
info = plistlib.loads((app / 'Info.plist').read_bytes())

def os_version(value):
    parts = tuple(map(int, value.split(".")))
    return parts + (0,) * (3 - len(parts))

minimum = os_version(info["MinimumOSVersion"])
if minimum != (18, 0, 0):
    raise ValueError(f"Expected iOS 18.0, found {info['MinimumOSVersion']}")
if info.get("LSApplicationCategoryType") != "public.app-category.games" or any(
        info.get(key) is not True for key in ("LSSupportsGameMode", "GCSupportsGameMode")):
    raise ValueError("Missing Game Mode declarations")
if info.get("ITSAppUsesNonExemptEncryption") is not False:
    raise ValueError("Review TestFlight export compliance for this distribution")

launch = json.loads((app / 'launch.json').read_text())
if any(app.rglob('*.class')):
    raise ValueError("Loose Java classes interfere with Xcode distribution")
classpath = next(flag.split('=', 1)[1] for flag in launch[0] if flag.startswith('-Djava.class.path='))
if '@APP/bridge.jar' not in classpath.split(':'):
    raise ValueError("Java bridge missing from classpath")
with zipfile.ZipFile(app / 'bridge.jar') as bridge:
    for name in ('MetalFrame', 'KeyboardPrompt', 'VoiceLoader', 'IngredientSearch', 'QuadLookup', 'MeshBatch', 'RemoteMotion', 'CollisionScan', 'QuadSort', 'ModScanCompare', 'LightGrid', 'VectorMath', 'BiomeCorner'):
        bridge.getinfo(name + '.class')
for flag in ('--accessToken', '--username', '--uuid'):
    if flag in launch[2]:
        raise ValueError(f'Unexpected embedded account flag {flag}')
# Apple distribution rejects standalone root binaries (90171) and
# frameworks without a marketing version (90057).
bridge_path = "Frameworks/HomelabBridge.framework/HomelabBridge"
frameworks = app / "Frameworks"
for library in frameworks.glob("*.dylib"):
    if not library.name.startswith("libswift"):
        raise ValueError(f"Non-Swift dylib outside framework: {library.name}")
for name in ("liblwjgl", "liblwjgl_opengl", "liblwjgl_stb", "liblwjgl_tinyfd",
             "libopenal", "libfreetype", "libtinygl4angle", "HomelabBridge"):
    executable = frameworks / (name + ".framework") / name
    paths = subprocess.check_output(["otool", "-D", executable], text=True).splitlines()
    if f"@rpath/{name}.framework/{name}" not in paths:
        raise ValueError(f"Invalid install name: {name}")
for framework in frameworks.glob("*.framework"):
    info = plistlib.loads((framework / "Info.plist").read_bytes())
    if os_version(info["MinimumOSVersion"]) > minimum:
        raise ValueError(f"{framework.name} requires iOS {info['MinimumOSVersion']}")
    if not info.get("CFBundleShortVersionString") or not info.get("CFBundleVersion"):
        raise ValueError(f"Missing framework version: {framework.name}")
    if info.get("CFBundleExecutable") != framework.stem or not (framework / framework.stem).is_file():
        raise ValueError(f"Missing framework executable: {framework.name}")
for jar_name, names in {
    "lwjgl.jar": ["org/lwjgl/glfw/GLFW"],
    "launcher.jar": ["net/kdt/pojavlaunch/uikit/UIKit", "com/mojang/text2speech/NarratorOSX"],
}.items():
    with zipfile.ZipFile(app / "libs" / jar_name) as jar:
        for name in names:
            data = jar.read(name + ".class")
            if ("/" + bridge_path).encode() not in data or b"/AngelAuraAmethyst" in data:
                raise ValueError(f"Incorrect native library path in {name}")
for binary in ["HomelabMinecraftClient", bridge_path]:
    if not (app / binary).is_file():
        raise ValueError(f"Missing required binary: {binary}")

for resource in ("lib/tzdb.dat", "lib/jrt-fs.jar", "conf/security/java.security",
                 "conf/security/policy/unlimited/default_local.policy",
                 "lib/security/blocked.certs", "lib/security/public_suffix_list.dat"):
    if not (app / "lib" / resource).stat().st_size:
        raise ValueError(f"Empty runtime file: {resource}")
if not (app / "lib/lib/modules").is_file():
    raise ValueError("Missing OpenJDK Mobile module image")
if not (app / 'lib/lib/security/cacerts').is_file() or not (app / 'lib/lib/security/cacerts').stat().st_size:
    raise ValueError("Missing Java trust store")
if any(app.rglob("libjvm.dylib")):
    raise ValueError("Dynamic JVM found in the phone client")
# A static HotSpot build can still generate code with -Xint. Require the
# interpreter VM identifier as well as the launcher option in the Mach-O.
binary = (app / "HomelabMinecraftClient").read_bytes()
if b"64-Bit Zero VM" not in binary or b"-Xint\0" not in binary:
    raise ValueError("Expected the static OpenJDK Mobile Zero interpreter with -Xint")
if any(flag in ("-Xcomp", "-Xmixed", "-XX:+UseCompiler") or
       flag.startswith("-XX:TieredStopAtLevel=") for flag in launch[0]):
    raise ValueError("Compiler flags found in the phone launch profile")
# Archive strips all exports by default. The interpreter resolves JNI by name.
exports = subprocess.check_output(["xcrun", "dyld_info", "-exports", app / "HomelabMinecraftClient"], text=True)
for symbol in ("_JNI_CreateJavaVM", "_Java_java_lang_System_mapLibraryName"):
    if symbol not in exports.split():
        raise ValueError(f"Missing runtime export: {symbol}")
checked = 0
for path in app.rglob("*"):
    if not path.is_file() or path.is_symlink():
        continue
    with path.open("rb") as stream:
        magic = stream.read(4)
    if magic not in (bytes.fromhex("cffaedfe"), bytes.fromhex("cafebabe")):
        continue
    if magic == bytes.fromhex("cafebabe") and subprocess.run(
        ["lipo", "-info", path], capture_output=True
    ).returncode:
        continue  # Compiled Java classes share this magic.
    if path.parent == app and path.name != "HomelabMinecraftClient":
        raise ValueError(f"Unexpected standalone binary: {path.name}")
    build = subprocess.check_output(["xcrun", "vtool", "-arch", "arm64", "-show-build", path], text=True)
    # Legacy arm64 device binaries use LC_VERSION_MIN_IPHONEOS rather than LC_BUILD_VERSION.
    fields = [line.strip().split() for line in build.splitlines()]
    platforms = [f[1] for f in fields if len(f) == 2 and f[0] == "platform"]
    device = platforms == ["IOS"] if platforms else ["cmd", "LC_VERSION_MIN_IPHONEOS"] in fields
    if not device:
        raise ValueError(f"Expected iPhoneOS binary: {path.name}")
    key = "minos" if platforms else "version"
    target = next(f[1] for f in fields if len(f) == 2 and f[0] == key)
    if os_version(target) > minimum or (path.parent == app and os_version(target) != minimum):
        raise ValueError(f"{path.name} targets iOS {target}, expected compatibility with iOS 18.0")
    commands = subprocess.check_output(["otool", "-l", path], text=True)
    if "cmd LC_ENCRYPTION_INFO_64" not in commands:
        raise ValueError(f"Rebuild with the Apple device linker: {path.name}")
    checked += 1
if checked < 3:
    raise ValueError("Expected native launcher, bridge and JVM")
print(f"Verified {checked} iPhoneOS Mach-O files")
PY
plutil -extract CFBundleShortVersionString raw "$app/Info.plist"
plutil -extract CFBundleVersion raw "$app/Info.plist"
