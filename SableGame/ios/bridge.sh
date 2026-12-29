#!/bin/bash
set -euo pipefail
native="$(cd ../Natives && pwd)"
out=${1:?Pass the destination bundle}
sdk=${2:-iphoneos}
target=${3:-arm64-apple-ios17.0}
build=$(mktemp -d /private/tmp/SableBridge.XXXXXX)
trap 'rm -rf "$build"' EXIT
# The PoC has no launcher URL handler or launcher-specific input initialization.
sed -e '/^void hackFix18LWJGL(/,/^}/d' -e '/registerOpenHandler(env);/d' -e '/hackFix18LWJGL(GLFW_invoke_FramebufferSize);/d' \
    "$native/input_bridge_v3.m" > "$build/input.m"
# The simulator GPU exposes a window config without pbuffer support.
sed -e 's/EGL_WINDOW_BIT|EGL_PBUFFER_BIT/EGL_WINDOW_BIT/' \
    -e 's/assert(bundle->config);/if (!num_configs || !bundle->config) { free(bundle); return NULL; }/' \
    "$native/ctxbridges/gl_bridge.m" > "$build/gl.m"
surface="$PWD/ios/surface.m"
cd "$native"
xcrun --sdk "$sdk" clang -DSABLE_STANDALONE -dynamiclib -target "$target" -fcommon -fobjc-arc \
    -I. -Ictxbridges -Iexternal/mesa -Iexternal/Apple -Iexternal/fishhook \
    -Iexternal/AltKit -Iexternal/DBNumberedSlider/Classes \
    -framework UIKit -framework Foundation -framework QuartzCore \
    -framework CoreGraphics -Wl,-install_name,@rpath/AngelAuraAmethyst \
    egl_bridge.m "$build/input.m" "$surface" "$build/gl.m" ctxbridges/osm_bridge.m \
    -o "$out/AngelAuraAmethyst"
