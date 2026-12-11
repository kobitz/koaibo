#!/bin/sh
# Cross-compiles the GPU weather renderer (needs g++-mingw-w64-x86-64). The DLL is committed and packed into the jar.
cd "$(dirname "$0")" && x86_64-w64-mingw32-g++-win32 -O2 -shared -static -s -Wall -o bin/koaibo_gpu.dll koaibo_gpu.cpp \
    -ld2d1 -ld3d11 -ldxgi -ldcomp -ldxguid -luuid -luser32
