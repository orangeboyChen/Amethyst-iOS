#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/../.."
dir=$(mktemp -d /private/tmp/HomelabShaderTypes.XXXXXX)
trap 'rm -rf "$dir"' EXIT
clang -Wall -Wextra -Werror -fsanitize=address,undefined -I../Natives/external/gl4es \
    Tests/Rendering/shader-types.c -o "$dir/types"
"$dir/types"
