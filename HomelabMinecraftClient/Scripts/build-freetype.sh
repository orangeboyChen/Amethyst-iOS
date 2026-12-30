#!/bin/bash
# Build an iOS framework with Apple's linker for both device and simulator.
set -euo pipefail
sdk=${1:?SDK}
target=${2:?target triple}
out=${3:?absolute framework directory}
version=2.15.0
hash=93cd47eb719c325107f2d3cf087d06299e944c3b48a40b55537302304dea1dd5
cache="${HOMELAB_DEPS:-$PWD/build/deps}"
archive="$cache/freetype-$version.tar.xz"
mkdir -p "$cache" "$out"
tmp=$(mktemp -d "$cache/FreeType.XXXXXX")
trap 'rm -rf "$tmp"' EXIT
if [[ ! -f $archive ]]; then
    curl --fail --location --silent --show-error --retry 2 \
        "https://download.savannah.gnu.org/releases/freetype/freetype-$version.tar.xz" -o "$tmp/src.tar.xz" ||
    curl --fail --location --silent --show-error --retry 2 \
        "https://downloads.sourceforge.net/project/freetype/freetype2/$version/freetype-$version.tar.xz" -o "$tmp/src.tar.xz"
    echo "$hash  $tmp/src.tar.xz" | shasum -a 256 -c -
    mv "$tmp/src.tar.xz" "$archive"
fi
echo "$hash  $archive" | shasum -a 256 -c -
tar -xf "$archive" -C "$tmp"
cd "$tmp/freetype-$version"
# FreeType's single-object module list plus the portable system interface.
sources=(src/base/{ftbase,ftbbox,ftbdf,ftbitmap,ftcid,ftfstype,ftgasp,ftglyph,ftgxval,ftinit,ftmm,ftotval,ftpatent,ftpfr,ftstroke,ftsynth,fttype1,ftwinfnt,ftsystem,ftdebug}.c
         src/bzip2/ftbzip2.c src/cache/ftcache.c src/cid/type1cid.c src/gzip/ftgzip.c src/lzw/ftlzw.c src/winfonts/winfnt.c)
for module in autofit bdf cff hvf pcf pfr psaux pshinter psnames raster sdf sfnt smooth svg truetype type1 type42; do
    sources+=("src/$module/$module.c")
done
printf '%s\0' "${sources[@]}" | xargs -0 -n 1 -P 6 xcrun --sdk "$sdk" clang -target "$target" \
    ${HOMELAB_FRAMEWORK_DEBUG:-} -O2 -Iinclude -DFT2_BUILD_LIBRARY -DFT_CONFIG_OPTION_SYSTEM_ZLIB -c
xcrun --sdk "$sdk" clang -target "$target" -dynamiclib ./*.o -lz \
    -Wl,-install_name,@rpath/libfreetype.framework/libfreetype -o "$out/libfreetype"
if [[ ${HOMELAB_FRAMEWORK_DEBUG:-} == -g ]]; then
    xcrun dsymutil "$out/libfreetype" -o "$out/libfreetype.dSYM"
fi
cp docs/FTL.TXT "$out/FTL.txt"
