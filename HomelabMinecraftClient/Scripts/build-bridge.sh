#!/bin/bash
set -euo pipefail
native="$(cd ../Natives && pwd)"
out=${1:?Pass the destination bundle}
sdk=${2:-iphoneos}
target=${3:-arm64-apple-ios17.0}
build=$(mktemp -d /private/tmp/HomelabBridge.XXXXXX)
trap 'rm -rf "$build"' EXIT
# The PoC has no launcher URL handler or launcher-specific input initialization.
sed -e '/^void hackFix18LWJGL(/,/^}/d' -e '/registerOpenHandler(env);/d' -e '/hackFix18LWJGL(GLFW_invoke_FramebufferSize);/d' \
    "$native/input_bridge_v3.m" > "$build/input.m"
# The simulator GPU exposes a window config without pbuffer support.
sed -e 's/EGL_WINDOW_BIT|EGL_PBUFFER_BIT/EGL_WINDOW_BIT/' \
    -e 's/assert(bundle->config);/if (!num_configs || !bundle->config) { free(bundle); return NULL; }/' \
    "$native/ctxbridges/gl_bridge.m" > "$build/gl.m"
# The native path consumes the frame in the final blit. Skip only that swap.
sed -i '' '/^void gl_swap_buffers() {/a\
    extern _Bool homelabTookFrame(void);\
    if (homelabTookFrame()) { standaloneFrameSubmitted(); return; }
' "$build/gl.m"
sed -i '' '/^    extern _Bool homelabTookFrame/i\
    extern void standaloneFrameSubmitted(void);
' "$build/gl.m"
metal="$PWD/Sources/Rendering/MetalPresent.m"
graphics=(-framework Metal -F"$out/Frameworks" -framework libEGL -framework libGLESv2)
if [[ ${4:-} == --input-test ]]; then
    # The standalone input test has no ANGLE bundle or GPU presenter.
    metal="$build/NoPresenter.m"
    echo '_Bool homelabTookFrame(void) { return 0; }' > "$metal"
    graphics=(-framework Metal)
fi
surface="$PWD/Sources/Rendering/SurfaceBridge.m"
mkdir -p "$out/Frameworks/HomelabBridge.framework"
cd "$native"
xcrun --sdk "$sdk" clang ${HOMELAB_FRAMEWORK_DEBUG:-} -O2 -DHOMELAB_STANDALONE -dynamiclib -target "$target" -fcommon -fobjc-arc \
    -I. -Ictxbridges -Iexternal/mesa -Iexternal/Apple -Iexternal/fishhook \
    -Iexternal/AltKit -Iexternal/DBNumberedSlider/Classes \
    -framework UIKit -framework Foundation -framework QuartzCore \
    "${graphics[@]}" \
    -framework CoreGraphics -Wl,-install_name,@rpath/HomelabBridge.framework/HomelabBridge \
    egl_bridge.m input/KeyboardInput.m "$build/input.m" "$surface" "$metal" "$build/gl.m" ctxbridges/osm_bridge.m \
    -o "$out/Frameworks/HomelabBridge.framework/HomelabBridge"
