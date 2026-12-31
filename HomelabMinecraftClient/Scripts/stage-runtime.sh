#!/bin/bash
# Run by the HomelabMinecraftClient target before compiling its native sources.
set -euo pipefail
cd "$SRCROOT/HomelabMinecraftClient"
sdk=${PLATFORM_NAME:?Run this script from Xcode}
base=${AMETHYST_APP:-"$PWD/build/runtime/$sdk"}
target="arm64-apple-ios$IPHONEOS_DEPLOYMENT_TARGET"
if [[ $sdk == iphonesimulator ]]; then target="$target-simulator"; fi
if [[ ! -f "$base/java_runtimes/java-21-openjdk/lib/security/cacerts" ]]; then
    echo "error: Missing $sdk runtime at $base. Set AMETHYST_APP or follow HomelabMinecraftClient/README.md." >&2
    exit 1
fi
mc="$HOME/Library/Application Support/minecraft"
game="$mc/versions/1.21.1-NeoForge-21.1.267"
if [ -n "${JAVA_HOME:-}" ]; then
    java=$JAVA_HOME
else
    homes=( "$HOME"/.gradle/jdks/eclipse_adoptium-21*/jdk*/Contents/Home )
    java=${homes[0]}
fi
test -x "$java/bin/javac" || { echo 'Set JAVA_HOME to a JDK 21 installation' >&2; exit 1; }
work=$(mktemp -d "$TEMP_DIR/MinecraftRuntime.XXXXXX")
trap 'rm -rf "$work"' EXIT
out="$work/payload"
mkdir -p "$work/classes" "$out/lib" "$DERIVED_FILE_DIR"
cp "$java/include/jni.h" "$java/include/darwin/jni_md.h" "$DERIVED_FILE_DIR/"
zero="${ZERO_ROOT:-$PWD/build/zero}"
image=${HOMELAB_ZERO_MODULES:-"$zero/modules.new"}
if [[ $sdk == iphoneos ]]; then
    runtime=${HOMELAB_DEVICE_ZERO_HOME:-"$zero/physical"}
    support="$runtime"
    ffi="$zero/libffi.a"
    objects=("$runtime/verify.o")
else
    runtime=${HOMELAB_SIM_ZERO_HOME:-"$zero/simstage"}
    support="$runtime/verify"
    ffi="$runtime/libffi.a"
    objects=("$runtime/verify.o" "$runtime/storage.o")
fi
# Both SDKs require the complete interpreter. A java.base-only image cannot run NeoForge.
objects+=("$support"/management/*.o "$support"/ext/*.o "$runtime/bundlejni.o" "$runtime/ui.a")
for part in "$ffi" "$image" "${objects[@]}"; do
    if [[ ! -s $part ]]; then echo "error: Missing OpenJDK Mobile input: $part" >&2; exit 1; fi
done
# Zero can already contain libffi symbols. Link the extra archive on demand.
cp "$ffi" "$DERIVED_FILE_DIR/libffi.a"
xcrun --sdk "$sdk" libtool -static -o "$DERIVED_FILE_DIR/libMinecraftVM.a" "${objects[@]}"
# This static Zero build resolves java.home to <executable directory>/lib
# before parsing -D options. Boot modules and cacerts are relative to that home.
resources="${HOMELAB_JAVA_RESOURCES:-$zero/resources}"
for file in lib/tzdb.dat lib/jrt-fs.jar lib/security/{blocked.certs,public_suffix_list.dat} \
            conf/{logging,net,jaxp,sound}.properties conf/security/java.security; do
    test -s "$resources/$file" || { echo "error: Missing Java runtime data: $resources/$file" >&2; exit 1; }
    mkdir -p "$out/lib/$(dirname "$file")"
    cp "$resources/$file" "$out/lib/$file"
done
cp -R "$resources/conf/security/policy" "$out/lib/conf/security/"
cp "$image" "$out/lib/lib/modules"
# Zero resolves the default Java trust store under java.home/lib/security.
cp "$base/java_runtimes/java-21-openjdk/lib/security/cacerts" "$out/lib/lib/security/cacerts"

# Only stage the standalone ANGLE client, not the launcher's alternate
# renderers, AWT window system, or legacy account and networking SDKs.
mkdir -p "$out/Frameworks"
for name in libEGL libGLESv2; do
    cp -R "$base/Frameworks/$name.framework" "$out/Frameworks/"
done
for name in liblwjgl liblwjgl_{nanovg,opengl,stb,tinyfd,vma} libopenal; do
    framework="$out/Frameworks/$name.framework"
    mkdir -p "$framework"
    library="$base/Frameworks/$name.dylib"
    # The nightly's device TinyFD requires iOS 26.5. The checkout includes
    # an arm64 iOS 14 build with the same JNI entry points.
    if [[ $sdk == iphoneos && $name == liblwjgl_tinyfd ]]; then
        library="../Natives/resources/Frameworks/liblwjgl_tinyfd.dylib"
    fi
    cp "$library" "$framework/$name"
    xcrun install_name_tool -id "@rpath/$name.framework/$name" "$framework/$name"
done
# clang runs dsymutil automatically for single-step compile/link commands.
# Stage those bundles outside the app before signing. FreeType links from
# individual objects and runs dsymutil before deleting its build directory.
export HOMELAB_FRAMEWORK_DEBUG=
if [[ $sdk == iphoneos && ${DEBUG_INFORMATION_FORMAT:-} == dwarf-with-dsym && -n ${DWARF_DSYM_FOLDER_PATH:-} ]]; then
    export HOMELAB_FRAMEWORK_DEBUG=-g
fi
bash Scripts/build-freetype.sh "$sdk" "$target" "$out/Frameworks/libfreetype.framework"
mkdir -p "$out/Frameworks/libtinygl4angle.framework"
# Compile the GL adapter from this checkout so it matches the bundled ANGLE frameworks.
gl=../Natives/external/gl4es
xcrun --sdk "$sdk" clang -target "$target" -x objective-c -DHOMELAB_STANDALONE ${HOMELAB_FRAMEWORK_DEBUG} -O2 -dynamiclib -fcommon \
    -I../Natives/external/mesa -F"$out/Frameworks" -framework libGLESv2 -framework libEGL \
    -framework Foundation -Wl,-install_name,@rpath/libtinygl4angle.framework/libtinygl4angle \
    "$gl/tinygl4angle.c" "$gl/string_utils.c" -o "$out/Frameworks/libtinygl4angle.framework/libtinygl4angle"
cp -R "$base/libs" "$out/"
cp Resources/voicechat-client.properties "$out/"
cp "$game/mods/voicechat-neoforge-1.21.1-2.6.22.jar" "$out/voice.jar"
"$java/bin/javac" --release 21 -cp "$out/voice.jar" -d "$work/classes" Java/Bridge/*.java
# A loose Java class shares the CAFEBABE header of a universal Mach-O.
# Keep class files inside a JAR so Xcode distribution can inspect the bundle.
"$java/bin/jar" cf "$out/bridge.jar" -C "$work/classes" .
"$java/bin/jar" cf "$out/voicecheck.jar" -C "$work/classes" VoiceCheck.class
# Ship an SDK-specific Metal library. No MSL source compilation at game time.
xcrun --sdk "$sdk" metal -target "${target/arm64/air64}" -c Sources/Rendering/Present.metal -o "$(dirname "$out")/Present.air"
xcrun --sdk "$sdk" metallib "$(dirname "$out")/Present.air" -o "$out/Present.metallib"
bash Scripts/build-bridge.sh "$out" "$sdk" "$target"
if [[ $HOMELAB_FRAMEWORK_DEBUG == -g ]]; then
    mkdir -p "$DWARF_DSYM_FOLDER_PATH"
    for name in HomelabBridge libtinygl4angle libfreetype; do
        binary="$out/Frameworks/$name.framework/$name"
        symbols="$DWARF_DSYM_FOLDER_PATH/$name.framework.dSYM"
        # Replace only our generated bundle on incremental builds.
        if [[ -d $symbols ]]; then mv "$symbols" "$work/$name.previous.dSYM"; fi
        mv "$binary.dSYM" "$symbols"
        uuid=$(xcrun dwarfdump --uuid "$binary" | awk '{print $2}')
        test -n "$uuid" && test "$uuid" = "$(xcrun dwarfdump --uuid "$symbols" | awk '{print $2}')" || {
            echo "error: No matching debug symbols for $name" >&2
            exit 1
        }
    done
fi
mkdir -p "$out/assets/indexes"
python3 Scripts/pack.py "$out"
stage=$(dirname "$out")
loader=("$out"/libraries/net/neoforged/fancymodloader/loader/*/loader-*.jar)
[[ ${#loader[@]} -eq 1 && -f ${loader[0]} ]] || exit 1
# CommonLaunchHandler reads this resource directly from fml_loader when
# switching module layers, overriding the bootstrap Log4j configuration.
if [[ ${HOMELAB_DEBUG_LOGS:-0} != 1 && ${HOMELAB_TRACE_CLASSES:-0} != 1 ]]; then
    cp Resources/log4j2-client.xml "$stage/log4j2.xml"
    "$java/bin/jar" uf "${loader[0]}" -C "$stage" log4j2.xml
fi
# Build the client-only Mixin against the exact Mixin library in this NeoForge profile.
perf="$(dirname "$out")/performance"
mkdir -p "$perf"
# Bind the data cache to the pinned mod pack and shape implementation.
leaf_id=$(shasum -a 256 Resources/mods.sha256 Java/Performance/Blocks/*Leaf*.java | shasum -a 256 | cut -c1-64)
echo "package com.nowcent.homelab.minecraftclient.performance; final class LeafVersion { static final String ID = \"$leaf_id\"; }" > "$perf/LeafVersion.java"
mixin=("$out"/libraries/net/fabricmc/sponge-mixin/*/*.jar)
# Precompute the lookup in the app's private copy only.
asm=("$out"/libraries/org/ow2/asm/*/*/*.jar)
hostcp=$(IFS=:; echo "${asm[*]}:${mixin[0]}")
"$java/bin/java" -cp "$hostcp" Scripts/Java/BridgePaths.java "$out/libs"
"$java/bin/java" -cp "$hostcp" Scripts/Java/PrecomputeOpcodes.java "${mixin[0]}"
"$java/bin/javac" --release 21 -proc:none -cp "${loader[0]}" -d "$stage/tasks" Scripts/Java/HomelabProgress.java
"$java/bin/java" -cp "$hostcp" Scripts/Java/InstallProgress.java "${loader[0]}" "$stage/tasks"
bus="$out/libraries/net/neoforged/bus/8.0.5/bus-8.0.5.jar"
"$java/bin/javac" --release 21 -proc:none -cp "$bus" -d "$stage/tasks" Scripts/Java/BoundListeners.java
"$java/bin/java" -cp "$hostcp" Scripts/Java/EventDispatch.java "$bus" "$stage/tasks"
if [[ ${HOMELAB_CLIENT_LEAVES:-1} == 1 ]]; then
    launcher="$out/libraries/cpw/mods/modlauncher/11.0.5/modlauncher-11.0.5.jar"
    "$java/bin/javac" --release 21 -proc:none -cp "$hostcp" -d "$stage/tasks" Scripts/Java/ClientLeaves.java
    "$java/bin/java" -cp "$hostcp" Scripts/Java/InstallLeaves.java "$launcher" "$stage/tasks"
fi
if [[ $sdk == iphonesimulator && ${HOMELAB_TRACE_TRANSFORMS:-0} == 1 ]]; then
    launcher="$out/libraries/cpw/mods/modlauncher/11.0.5/modlauncher-11.0.5.jar"
    "$java/bin/javac" --release 21 -proc:none -cp "$launcher" -d "$stage/tasks" Scripts/Java/TransformTrace.java
    "$java/bin/java" -cp "$hostcp" Scripts/Java/InstallTrace.java "$launcher" "$stage/tasks"
fi
sjh="$out/libraries/cpw/mods/securejarhandler/3.0.8/securejarhandler-3.0.8.jar"
guava=("$out"/libraries/com/google/guava/guava/*/*.jar)
scancp="$hostcp:${loader[0]}:$sjh:${guava[0]}"
"$java/bin/javac" --release 21 -proc:none -cp "$scancp" -d "$stage/scantasks" Scripts/Java/ModScan{Source,Cache,Index}.java
"$java/bin/java" -cp "$stage/scantasks:$scancp" ModScanIndex "$out/mods" "${loader[0]}" "$sjh" "$stage/scantasks"
joml=("$out"/libraries/org/joml/joml/*/*.jar)
"$java/bin/javac" --release 21 -proc:none -d "$stage/tasks" Scripts/Java/VectorRoots.java
"$java/bin/java" -cp "$hostcp" Scripts/Java/InstallVectorRoots.java "${joml[0]}" "$stage/tasks"
if [[ ${HOMELAB_MATRIX_COPIES:-1} == 1 ]]; then
    "$java/bin/java" -cp "$hostcp" Scripts/Java/MatrixCopies.java "${joml[0]}"
fi
if [[ ${HOMELAB_ENTITY_READS:-1} == 1 ]]; then
    "$java/bin/java" -cp "$hostcp" Scripts/Java/EntityReads.java "$out"/libraries/net/minecraft/client/*/*-srg.jar "$out"/libraries/net/neoforged/neoforge/*/*-client.jar
fi
# Index only the packaged classpath, after all other private JAR edits.
if [[ ${HOMELAB_INDEX_PACKAGES:-1} == 1 ]]; then
    pkgclasses="$(dirname "$out")/pkgclasses"
    "$java/bin/javac" --release 21 -cp "$sjh" -d "$pkgclasses" Scripts/Java/HomelabPackages.java
    "$java/bin/java" -cp "$hostcp" Scripts/Java/IndexPackages.java "$out/libraries" "$sjh" "$pkgclasses"
fi
client=("$out"/libraries/net/minecraft/client/*/*-srg.jar)
# Compile against the renderer nested in the pinned Sodium mod.
iris=("$out"/mods/iris-*.jar)
sodium=("$out"/mods/sodium-*.jar)
unzip -p "${sodium[0]}" 'META-INF/jarjar/net.caffeinemc.sodium-*-mod.jar' > "$(dirname "$out")/sodium.jar"
# Compile against the same mesh and shader interfaces that Create loads.
create=("$out"/mods/create-1*.jar)
sublevels=("$out"/mods/sable-neoforge-*.jar)
for dep in ponder flywheel; do
    unzip -p "${create[0]}" "META-INF/jarjar/$dep-*.jar" > "$stage/$dep.jar"
done
dist=("$out"/libraries/net/neoforged/mergetool/*/*-api.jar)
patched=("$out"/libraries/net/neoforged/neoforge/*/*-client.jar)
universal=("$out"/libraries/net/neoforged/neoforge/*/*-universal.jar)
quad_id=$(shasum -a 256 Resources/mods.sha256 Java/Performance/Models/QuadCache.java "${patched[0]}" "${universal[0]}" "${client[0]}" | cut -c1-64 | shasum -a 256 | cut -c1-64)
echo "package com.nowcent.homelab.minecraftclient.performance; final class QuadVersion { static final String ID = \"$quad_id\"; }" > "$perf/QuadVersion.java"
unzip -p "${universal[0]}" 'META-INF/jarjar/mixinextras-neoforge-0.5.5.jar' > "$stage/mixinextras.jar"
brigadier=("$out"/libraries/com/mojang/brigadier/*/*.jar)
commons=("$out"/libraries/org/apache/commons/commons-lang3/*/*.jar)
dfu=("$out"/libraries/com/mojang/datafixerupper/*/*.jar)
jei=("$out"/mods/jei-*-neoforge-*.jar)
fastutil=("$out"/libraries/it/unimi/dsi/fastutil/*/*.jar)
"$java/bin/java" -cp "$hostcp" Scripts/Java/PaletteClasspath.java "${patched[0]}" "$stage/palette"
"$java/bin/javac" --release 21 -proc:none -cp "$stage/mixinextras.jar:$stage/palette:${mixin[0]}:${patched[0]}:${universal[0]}:${client[0]}:${joml[0]}:${brigadier[0]}:${fastutil[0]}:${guava[0]}:${jei[0]}:${dfu[0]}:${commons[0]}:${dist[0]}:${create[0]}:${sublevels[0]}:${iris[0]}:$stage/sodium.jar:$stage/ponder.jar:$stage/flywheel.jar:$out/libs/lwjgl.jar" \
    -d "$perf" Java/Performance/*/*.java "$perf/LeafVersion.java" "$perf/QuadVersion.java"
"$java/bin/jar" cf "$out/homelabclientperf.jar" -C "$perf" . \
    -C Java/Performance/Resources META-INF -C Java/Performance/Resources homelabclientperf.mixins.json
python3 Scripts/assets.py "$out/assets"

# Supply framework metadata before signing the staged copies. The upstream
# ANGLE binaries use CFBundleVersion as their only version field.
python3 - "$out/Frameworks" "$IPHONEOS_DEPLOYMENT_TARGET" "$sdk" <<'PLISTS'
from pathlib import Path
import plistlib, sys
frameworks = Path(sys.argv[1])
for framework in frameworks.glob('*.framework'):
    name = framework.stem
    path = framework / 'Info.plist'
    if path.exists():
        info = plistlib.loads(path.read_bytes())
        if info.get('CFBundleShortVersionString'):
            continue
        info['CFBundleShortVersionString'] = info['CFBundleVersion']
    else:
        info = dict(CFBundleExecutable=name,
                    CFBundleIdentifier='com.nowcent.homelab.minecraftclient.' + name.replace('_', '-'),
                    CFBundleInfoDictionaryVersion='6.0', CFBundleName=name,
                    CFBundlePackageType='FMWK', CFBundleShortVersionString='1.0',
                    CFBundleVersion='1', MinimumOSVersion=sys.argv[2],
                    CFBundleSupportedPlatforms=['iPhoneSimulator' if sys.argv[3]=='iphonesimulator' else 'iPhoneOS'])
    if name == 'libfreetype':
        info['CFBundleShortVersionString'] = '2.15.0'
    path.write_bytes(plistlib.dumps(info, fmt=plistlib.FMT_BINARY))
PLISTS

# Sign the embedded code before Xcode signs the application itself.
identity=${EXPANDED_CODE_SIGN_IDENTITY:--}
for binary in "$out/Frameworks/"*.framework; do
    codesign --force --sign "$identity" --timestamp=none "$binary"
done
dst="$TARGET_BUILD_DIR/$WRAPPER_NAME"
mkdir -p "$dst"
# Remove obsolete bridge output left by incremental builds.
if [[ -f "$dst/AngelAuraAmethyst" ]]; then
    mv "$dst/AngelAuraAmethyst" "$work/previous-bridge"
fi
if [[ -d "$dst/classes" ]]; then
    mv "$dst/classes" "$work/previous-classes"
fi
# Only replace runtime-owned directories. Xcode owns the executable, assets
# catalog, Info.plist, provisioning profile and signing metadata.
for entry in "$out"/*; do
    if [[ -d $entry ]]; then
        /usr/bin/rsync -a --delete "$entry/" "$dst/${entry##*/}/"
    else
        cp "$entry" "$dst/"
    fi
done
