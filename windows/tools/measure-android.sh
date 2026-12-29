#!/bin/sh
# Optional portable A/B lab. This is a Rust/Blood CPU comparison. It never
# installs an app, changes settings, drives input or reads personal files.
set -eu
case "${1-}" in
    emulator-[0-9]*) serial=$1 ;;
    *) echo 'Supply a named arm64 Android emulator serial' >&2; exit 2 ;;
esac
: "${ANDROID_HOME:=$HOME/Library/Android/sdk}"
: "${ANDROID_NDK_HOME:=$ANDROID_HOME/ndk/27.1.12297006}"
: "${BLOOD:=blood}"
export ANDROID_HOME ANDROID_NDK_HOME
cd "$(dirname "$0")/.."
root=$(pwd)
out=$root/target/phone-motion
mkdir -p "$out"
device() { "$ANDROID_HOME/platform-tools/adb" -s "$serial" "$@"; }
test "$(device shell getprop ro.kernel.qemu | tr -d '\r')" = "1"
test "$(device shell getprop ro.product.cpu.abi | tr -d '\r')" = arm64-v8a
case "$(uname -s)" in
   Darwin) prebuilt=darwin-x86_64 ;;
   Linux) prebuilt=linux-x86_64 ;;
   *) echo 'Use the Android NDK from a macOS or Linux host' >&2; exit 2 ;;
esac
clang=$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/$prebuilt/bin/aarch64-linux-android28-clang
(
    cd blood/motion
    "$BLOOD" --db "$out/db" build liquid_motion --release --target android-arm64 \
        --emit cdylib --emit-header "$out/android-motion.h" -o "$out/libliquid_motion.so"
)
grep -Fq 'int32_t liquid_sheen_v1(float cursor, float *out_ptr, size_t out_len)' "$out/android-motion.h"
rustc --target=aarch64-linux-android -C linker="$clang" --edition 2024 \
    --cfg 'feature="blood"' -C opt-level=3 -C strip=symbols -L native="$out" \
    -l dylib=liquid_motion -o "$out/compare" tools/measure-android.rs
remote=$(device shell mktemp -d /data/local/tmp/ld-measure-XXXXXXXX | tr -d '\r')
case "$remote" in
   /data/local/tmp/ld-measure-????????) ;;
   *) echo 'Cannot create isolated scratch folder' >&2; exit 1 ;;
esac
cleanup() {
    device shell "cd '$remote' && { rm compare libliquid_motion.so; cd .. && rmdir '$remote'; }" || true
}
trap cleanup EXIT
device push "$out/compare" "$out/libliquid_motion.so" "$remote/"
device shell "cd '$remote' && chmod 700 compare && LD_LIBRARY_PATH=. ./compare" > "$out/samples.txt"
cat "$out/samples.txt"
