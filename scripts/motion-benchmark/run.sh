#!/bin/sh
# No APKs. Run native executables on the host or one named disposable arm64 AVD.
set -eu
cd "$(dirname "$0")/../.."
root=$PWD
mode=${1:-host}
: "${BLOOD:=blood}"
: "${ANDROID_HOME:=$HOME/Library/Android/sdk}"
: "${ANDROID_NDK_HOME:=$ANDROID_HOME/ndk/27.1.12297006}"
export ANDROID_HOME ANDROID_NDK_HOME
case "$(uname -s)" in
    Darwin) prebuilt=darwin-x86_64; ext=dylib ;;
    Linux) prebuilt=linux-x86_64; ext=so ;;
    *) echo 'Requires macOS or Linux' >&2; exit 2 ;;
esac
case "$mode" in
    host) platform=host ;;
    build-android|emulator-[0-9]*) platform=android; ext=so ;;
    *) echo 'Usage: run.sh host | build-android | emulator-PORT' >&2; exit 2 ;;
esac
out="$root/build/android-smoothness/spring/$platform"
mkdir -p "$out"
cd scripts/motion-benchmark
compile() {
    (
        cd blood
        "$BLOOD" --db "$out/db" build rune_spring --release "$@" --emit cdylib \
            --emit-header "$out/spring.h" -o "$out/librune_spring.$ext"
    )
    grep -Fq 'int32_t ld_blood_spring_v1(rune_spring_State *s, int32_t action, float target, float speed, double seconds, double response, float *out_ptr, size_t out_len)' "$out/spring.h"
    grep -Fq 'sizeof(rune_spring_State) == 24' "$out/spring.h"
}
rust() {
    rustc --edition 2024 -D warnings -C opt-level=3 -C strip=symbols "$@"
}
if [ "$mode" = host ] || [ "$mode" = build-android ]; then
    case "$BLOOD" in
        /*) ;;
        *) BLOOD=$(command -v "$BLOOD") || { echo 'Set BLOOD to an absolute compiler path' >&2; exit 2; } ;;
    esac
    "$BLOOD" --version
    rustc --version
    if [ "$platform" = android ]; then
        compile --target android-arm64
        clang="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/$prebuilt/bin/aarch64-linux-android28-clang"
        set -- --target=aarch64-linux-android -C linker="$clang"
    else
        compile
        set --
    fi
    rust "$@" --crate-type cdylib --cfg rust_abi engine.rs -o "$out/librune_reference.$ext"
    rust "$@" -L native="$out" -l dylib=rune_reference -l dylib=rune_spring compare.rs -o "$out/compare"
    if [ "$platform" = android ]; then exit 0; fi
    DYLD_LIBRARY_PATH="$out" LD_LIBRARY_PATH="$out" "$out/compare" > "$out/samples.txt"
else
    serial="$mode"
    adb="$ANDROID_HOME/platform-tools/adb"
    device() { "$adb" -s "$serial" "$@"; }
    test "$("$adb" devices | awk '/^emulator-/{print $1}')" = "$serial" || {
        echo "Require exactly one emulator, $serial" >&2; exit 2;
    }
    test "$(device emu avd name | tr -d '\r' | head -1)" = LiquidDroid_Smooth35
    test "$(device shell getprop ro.kernel.qemu | tr -d '\r')" = 1
    test "$(device shell getprop ro.product.cpu.abi | tr -d '\r')" = arm64-v8a
    test "$(device shell getprop sys.boot_completed | tr -d '\r')" = 1
    for name in compare librune_reference.so librune_spring.so; do
        test -f "$out/$name" || { echo 'Run build-android first' >&2; exit 2; }
    done
    remote=$(device shell mktemp -d /data/local/tmp/ld-spring-XXXXXXXX | tr -d '\r')
    case "$remote" in /data/local/tmp/ld-spring-????????) ;; *) exit 2 ;; esac
    cleanup() {
        device shell "cd '$remote' && { rm -f compare librune_reference.so librune_spring.so; cd .. && rmdir '$remote'; }"
    }
    trap cleanup EXIT
    device push "$out/compare" "$out/librune_reference.so" "$out/librune_spring.so" "$remote/"
    device shell "cd '$remote' && chmod 700 compare && LD_LIBRARY_PATH=. ./compare" > "$out/samples.txt"
fi
grep -E '^(platform=|trace |summary,)' "$out/samples.txt"
