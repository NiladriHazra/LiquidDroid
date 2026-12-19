#!/usr/bin/env bash
# Build the Rust scene and use the Android host from the same locked dependency.
set -euo pipefail
cd "$(dirname "$0")/.."
: "${ANDROID_NDK_HOME:=$ANDROID_HOME/ndk/27.1.12297006}"
export CARGO_BUILD_JOBS="${CARGO_BUILD_JOBS:-2}"
toolchains=("$ANDROID_NDK_HOME"/toolchains/llvm/prebuilt/*/bin)
export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="${toolchains[0]}/aarch64-linux-android31-clang"
export CC_aarch64_linux_android="$CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER"
test -x "$CC_aarch64_linux_android" || { echo "Missing LLVM in $ANDROID_NDK_HOME" >&2; exit 1; }
profile=${1:-release}
case "$profile" in
    debug) set -- ;;
    release) set -- --release ;;
    *) echo "Expected debug or release" >&2; exit 2 ;;
esac
export CARGO_TARGET_DIR="$PWD/glass/target"
target=aarch64-linux-android
cargo build --locked --manifest-path glass/Cargo.toml --lib --target "$target" "$@"
host=$(cargo metadata --format-version=1 --manifest-path glass/Cargo.toml --filter-platform "$target" --locked |
    python3 -c 'import json,sys,pathlib
[p] = [p for p in json.load(sys.stdin)["packages"] if p["name"] == "rune"]
print(pathlib.Path(p["manifest_path"]).parent / "android/src/main/java/dev/rune")')
out=liquid/build/rune
mkdir -p "$out/jni/arm64-v8a" "$out/kotlin/dev/rune"
rm -f "$out/kotlin/dev/rune/"*.kt
cp "$host/"*.kt "$out/kotlin/dev/rune/"
"${toolchains[0]}/llvm-strip" --strip-unneeded -o "$out/jni/arm64-v8a/librunedroid_glass.so" \
    "$CARGO_TARGET_DIR/$target/$profile/librunedroid_glass.so"
