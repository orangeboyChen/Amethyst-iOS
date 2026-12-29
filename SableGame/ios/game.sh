#!/bin/bash
set -eu
cd "$(dirname "$0")/.."
base=${1:?Pass the Amethyst runtime bundle}
sdk=${2:-iphoneos}
case "$sdk" in
    iphoneos) target=arm64-apple-ios17.0 ;;
    iphonesimulator) target=arm64-apple-ios17.0-simulator ;;
    *) echo "Expected iphoneos or iphonesimulator" >&2; exit 2 ;;
esac
mc="$HOME/Library/Application Support/minecraft"
game="$mc/versions/1.21.1-NeoForge-21.1.267"
if [ -n "${JAVA_HOME:-}" ]; then
    java=$JAVA_HOME
else
    homes=( "$HOME"/.gradle/jdks/eclipse_adoptium-21*/jdk*/Contents/Home )
    java=${homes[0]}
fi
test -x "$java/bin/javac" || { echo 'Set JAVA_HOME to a JDK 21 installation' >&2; exit 1; }
out=$(mktemp -d /private/tmp/SableGame.XXXXXX)/SableGame.app
mkdir -p "$out/classes"
cp -R "$base/java_runtimes/java-21-openjdk" "$out/"
cp -R "$base/Frameworks" "$out/"
cp -R "$base/libs" "$out/"
cp ios/voicechat-client.properties "$out/"
cp "$game/mods/voicechat-neoforge-1.21.1-2.6.22.jar" "$out/voice.jar"
"$java/bin/javac" --release 21 -cp "$out/voice.jar" -d "$out/classes" ios/VoiceCheck.java ios/VoiceLoader.java
"$java/bin/jar" cf "$out/voicecheck.jar" -C "$out/classes" VoiceCheck.class
bash ios/bridge.sh "$out" "$sdk" "$target"
codesign -f -s - "$out/AngelAuraAmethyst"
if [ "$sdk" = iphoneos ]; then mkdir -p "$out/assets/indexes"; fi
python3 ios/pack.py "$out"
sdkroot=$(xcrun --sdk "$sdk" --show-sdk-path)
obj=$(dirname "$out")
xcrun --sdk "$sdk" clang -target "$target" -fobjc-arc -c ios/Touch.m -o "$obj/touch.o"
xcrun --sdk "$sdk" clang -target "$target" -fobjc-arc -c ios/game.m -o "$obj/scene.o"
xcrun --sdk "$sdk" clang -target "$target" -I"$java/include" -I"$java/include/darwin" \
    -c ios/game.c -o "$obj/game.o"
xcrun --sdk "$sdk" swiftc -target "$target" -sdk "$sdkroot" -parse-as-library -swift-version 5 \
    -enable-bare-slash-regex -Xlinker -rpath -Xlinker @executable_path/Frameworks \
    -framework QuartzCore -framework UIKit -framework Foundation -framework AuthenticationServices -framework Security \
    ios/MinecraftAccount.swift ios/LoginView.swift "$obj/scene.o" "$obj/touch.o" "$obj/game.o" -o "$out/SableGame"
cat > "$out/Info.plist" <<'PLIST'
<?xml version="1.0" encoding="UTF-8"?>
<plist version="1.0"><dict>
<key>NSLocalNetworkUsageDescription</key><string>连接你指定的局域网 Minecraft 服务器。</string>
<key>CFBundleIdentifier</key><string>dev.local.SableGame</string>
<key>CFBundleURLTypes</key><array><dict>
<key>CFBundleURLSchemes</key><array><string>dev.local.sablegame</string></array>
</dict></array>
<key>CFBundleExecutable</key><string>SableGame</string>
<key>CFBundleName</key><string>SableGame</string>
<key>CFBundlePackageType</key><string>APPL</string>
<key>CFBundleVersion</key><string>1</string>
<key>CFBundleShortVersionString</key><string>1.0</string>
<key>UIApplicationSceneManifest</key><dict>
<key>UISceneConfigurations</key><dict>
<key>UIWindowSceneSessionRoleApplication</key><array><dict>
<key>UISceneDelegateClassName</key><string>Scene</string>
</dict></array></dict></dict>
<key>UISupportedInterfaceOrientations</key><array>
<string>UIInterfaceOrientationLandscapeRight</string>
<string>UIInterfaceOrientationLandscapeLeft</string></array>
<key>UILaunchScreen</key><dict/>
<key>UIDeviceFamily</key><array><integer>1</integer></array>
<key>MinimumOSVersion</key><string>17.0</string>
</dict></plist>
PLIST
if [ "$sdk" = iphoneos ]; then
    /usr/libexec/PlistBuddy -c 'Add :CFBundleSupportedPlatforms array' "$out/Info.plist"
    /usr/libexec/PlistBuddy -c 'Add :CFBundleSupportedPlatforms:0 string iPhoneOS' "$out/Info.plist"
    /usr/libexec/PlistBuddy -c 'Set :MinimumOSVersion 26.5' "$out/Info.plist"
    python3 ios/assets.py "$out/assets"
fi
if [ "$sdk" = iphoneos ]; then
    cp "$base/Assets.car" "$out/"
    cp "$base"/AppIcon*.png "$out/"
    python3 - "$base/Info.plist" "$out/Info.plist" <<'PYINFO'
import os, plistlib, sys
from pathlib import Path
base, target = map(Path, sys.argv[1:])
src = plistlib.loads(base.read_bytes())
info = plistlib.loads(target.read_bytes())
info['CFBundleIcons'] = {'CFBundlePrimaryIcon': src['CFBundleIcons']['CFBundlePrimaryIcon']}
info['CFBundleIdentifier'] = os.environ.get('APP_IDENTIFIER') or info['CFBundleIdentifier']
info['CFBundleVersion'] = os.environ.get('BUILD_NUMBER') or info['CFBundleVersion']
info['CFBundleShortVersionString'] = os.environ.get('VERSION_NUMBER') or info['CFBundleShortVersionString']
target.write_bytes(plistlib.dumps(info))
PYINFO
fi
if [ -n "${SABLE_SERVER:-}" ]; then
    [[ "$SABLE_SERVER" =~ ^[a-zA-Z0-9.:-]+$ ]] || { echo 'Invalid server address' >&2; exit 2; }
    plutil -insert SableServer -string "$SABLE_SERVER" "$out/Info.plist"
fi
if [ -n "${SABLE_MS_CLIENT_ID:-}" ]; then
    [[ "$SABLE_MS_CLIENT_ID" =~ ^[0-9a-fA-F-]{36}$ ]] || { echo 'Expected a public client UUID' >&2; exit 2; }
    /usr/libexec/PlistBuddy -c "Add :MicrosoftClientID string $SABLE_MS_CLIENT_ID" "$out/Info.plist"
fi
codesign --force --deep -s - "$out"
echo "$out"
