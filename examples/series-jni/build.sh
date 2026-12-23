#!/usr/bin/env bash
# Build the optional JNI plugin. No network, Cargo dependencies or Gradle steps.
set -euo pipefail
src="$(cd "$(dirname "$0")" && pwd)/src"
out="${2:-$(dirname "$src")/build}"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
rust=(rustc --edition 2021 -O -C panic=abort -C relocation-model=pic --crate-type staticlib "$src/lib.rs" -o "$tmp/core.a")
flags=(-std=c11 -Wall -Wextra -Werror -O2 -fPIC)
case "${1:-arm64-v8a}" in
    host)
        : "${JAVA_HOME:?Set JAVA_HOME to your JDK}"
        case "$(uname -s)" in
            Darwin) platform=darwin; ext=dylib ;;
            Linux) platform=linux; ext=so ;;
            *) echo 'Supported host systems are macOS and Linux' >&2; exit 2 ;;
        esac
        mkdir -p "$out"
        "${rust[@]}"
        cc "${flags[@]}" -I"$JAVA_HOME/include" -I"$JAVA_HOME/include/$platform" \
            -shared "$src/bridge.c" "$tmp/core.a" -lpthread -ldl -lm -o "$out/libliquiddroid_series.$ext"
        ;;
    arm64-v8a)
        : "${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME to an installed NDK}"
        bins=("$ANDROID_NDK_HOME"/toolchains/llvm/prebuilt/*/bin)
        cc="${bins[0]}/aarch64-linux-android${ANDROID_API:-31}-clang"
        [[ -x "$cc" ]] || { echo "Cannot locate $cc" >&2; exit 2; }
        mkdir -p "$out/arm64-v8a"
        "${rust[@]}" --target aarch64-linux-android
        "$cc" "${flags[@]}" -shared "$src/bridge.c" "$tmp/core.a" \
            -Wl,--strip-all,--exclude-libs,ALL,-z,max-page-size=16384,--gc-sections,-z,defs \
            -llog -ldl -lm -o "$out/arm64-v8a/libliquiddroid_series.so"
        ;;
    *) echo "Usage: $0 [arm64-v8a|host] [output-directory]" >&2; exit 2 ;;
esac
