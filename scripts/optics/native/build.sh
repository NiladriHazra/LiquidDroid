#!/usr/bin/env bash
# SPDX-License-Identifier: Apache-2.0
# Accept a jniLibs root. The build never downloads a toolchain or touches a Cargo workspace.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
out="${1:-$here/build/jni}"
sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Library/Android/sdk}}"
ndk="${ANDROID_NDK_HOME:-$sdk/ndk/27.1.12297006}"
bins=("$ndk"/toolchains/llvm/prebuilt/*/bin)
clang="${bins[0]}/aarch64-linux-android31-clang"
test -x "$clang" || { echo "Missing Android 31 arm64 compiler in $ndk" >&2; exit 1; }
mkdir -p "$out/arm64-v8a"
out="$(cd "$out" && pwd)"
scratch="$(mktemp -d "$out/arm64-v8a/.optics.XXXXXXXX")"
trap 'rm -rf "$scratch"' EXIT
export TMPDIR="$scratch"
"$clang" -std=c11 -Wall -Wextra -Werror -fPIC -fvisibility=hidden -O2 \
    -c "$here/jni.c" -o "$scratch/jni.o"
rustc --edition=2024 --crate-type=cdylib --crate-name liquiddroid_optics \
    --target aarch64-linux-android -C linker="$clang" -C panic=abort \
    -C opt-level=3 -C lto=fat -C codegen-units=1 -C strip=symbols -C link-arg="$scratch/jni.o" \
    -C link-arg=-Wl,-z,max-page-size=16384 -C link-arg=-Wl,-z,defs \
    -C link-arg=-Wl,-soname,libliquiddroid_optics.so \
    "$here/readback.rs" -o "$scratch/libliquiddroid_optics.so"
"${bins[0]}/llvm-nm" -D --defined-only "$scratch/libliquiddroid_optics.so" | \
    grep -q 'Java_io_github_neoruaa_glasmio_glass_render_LiquidDroidNativeReadback_readNative$'
mv -f "$scratch/libliquiddroid_optics.so" "$out/arm64-v8a/"
