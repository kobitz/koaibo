#!/usr/bin/env bash
# Same ABI as build-llm.ps1. Build only the Koaibo bridge against pinned upstream headers.
set -euo pipefail
cd "$(dirname "$0")/.."
rev=7dcd1aff83d2f34f4187b7c38f5e3c84554e5ee4
work=$(mktemp -d)
out=$PWD/target/llm
mkdir -p "$out" "$work/source"
curl --retry 3 -fsSL "https://github.com/ggml-org/llama.cpp/releases/download/b13408/llama-b13408-bin-ubuntu-vulkan-x64.tar.gz" -o "$work/runtime.tgz"
echo "46eeb65fcd2a9285d50a67f3631cd7249dbc940444a1e1f94f6281e8a0d568a4  $work/runtime.tgz" | sha256sum -c -
tar -xzf "$work/runtime.tgz" -C "$work"
lib=$work/llama-b13408
curl --retry 3 -fsSL "https://codeload.github.com/ggml-org/llama.cpp/tar.gz/$rev" | tar -xz --strip-components=1 -C "$work/source"
src=$work/source
cc -shared -fPIC -O2 -I"$src/include" -I"$src/ggml/include" -I"$src/tools/mtmd" \
    native/koaibo_llm.c -L"$lib" -Wl,-z,defs -Wl,-rpath,'$ORIGIN' -lmtmd -lllama -lggml -lggml-base \
    -o "$out/libkoaibo_llm.so"
cp -L "$lib"/lib{ggml-base,ggml,llama,mtmd}.so.1 "$lib"/libggml-cpu-*.so "$lib/libggml-vulkan.so" "$out/"
cp "$src/LICENSE" "$out/LICENSE-llama.cpp.txt"
ldd "$out/libkoaibo_llm.so"
