#!/usr/bin/env bash
set -euo pipefail

# Build nova_embed_ffi for Android. NDK and Rust toolchains are prerequisites;
# this script intentionally does not download or install either one.
SCRIPT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
JNI_DIR="$(cd -- "$SCRIPT_DIR/.." && pwd)"
NOVA_ROOT="$JNI_DIR/twidget/nova"
CRATE_NAME=nova_embed_ffi
API=24

usage() {
    echo "Usage: $0 [all|arm64-v8a|armeabi-v7a|x86|x86_64]" >&2
}

selection="${1:-all}"
if [[ $# -gt 1 ]]; then usage; exit 2; fi
case "$selection" in
    all|arm64-v8a|armeabi-v7a|x86|x86_64) ;;
    *) usage; echo "Unsupported ABI: $selection" >&2; exit 2 ;;
esac

# Honor explicit NDK settings first, then common SDK layouts (including the
# side-by-side NDK r27 package used by CI). Pick the newest installed NDK.
ndk="${ANDROID_NDK_HOME:-${ANDROID_NDK_ROOT:-${NDK_HOME:-}}}"
if [[ -z "$ndk" && -n "${ANDROID_HOME:-}" ]]; then
    ndk="$(printf '%s\n' "$ANDROID_HOME"/ndk/* | grep -v '\*' | sort -V | tail -n 1 || true)"
fi
if [[ -z "$ndk" && -n "${ANDROID_SDK_ROOT:-}" ]]; then
    ndk="$(printf '%s\n' "$ANDROID_SDK_ROOT"/ndk/* | grep -v '\*' | sort -V | tail -n 1 || true)"
fi
if [[ -z "$ndk" || ! -d "$ndk" ]]; then
    echo "Android NDK not found; set ANDROID_NDK_HOME (or ANDROID_NDK_ROOT/NDK_HOME/ANDROID_HOME)." >&2
    exit 1
fi

case "$(uname -s)" in
    Linux) host_tag=linux-x86_64 ;;
    Darwin) host_tag=darwin-x86_64; [[ -d "$ndk/toolchains/llvm/prebuilt/darwin-arm64" ]] && host_tag=darwin-arm64 ;;
    MINGW*|MSYS*|CYGWIN*) host_tag=windows-x86_64 ;;
    *) echo "Unsupported host OS: $(uname -s)" >&2; exit 1 ;;
esac
toolchain="$ndk/toolchains/llvm/prebuilt/$host_tag"
bin="$toolchain/bin"
[[ -d "$bin" ]] || { echo "NDK LLVM toolchain not found: $bin" >&2; exit 1; }

# Run rustup from the Nova workspace so rust-toolchain.toml selects its pinned toolchain.
cd "$NOVA_ROOT"

abis=(arm64-v8a armeabi-v7a x86 x86_64)
if [[ "$selection" != all ]]; then abis=("$selection"); fi

# Cargo's target linker is an NDK clang driver with the Android API encoded
# in its executable name, so both target C/C++ code and Rust native links use
# API 24 (the app's supported minimum).
for abi in "${abis[@]}"; do
    case "$abi" in
        arm64-v8a)
            rust_target=aarch64-linux-android
            clang_target=aarch64-linux-android
            cargo_key=AARCH64_LINUX_ANDROID
            ;;
        armeabi-v7a)
            rust_target=armv7-linux-androideabi
            clang_target=armv7a-linux-androideabi
            cargo_key=ARMV7_LINUX_ANDROIDEABI
            ;;
        x86)
            rust_target=i686-linux-android
            clang_target=i686-linux-android
            cargo_key=I686_LINUX_ANDROID
            ;;
        x86_64)
            rust_target=x86_64-linux-android
            clang_target=x86_64-linux-android
            cargo_key=X86_64_LINUX_ANDROID
            ;;
    esac
    linker="$bin/${clang_target}${API}-clang"
    [[ -x "$linker" ]] || { echo "NDK clang linker not found: $linker" >&2; exit 1; }
    echo "==> Building Nova for $abi ($rust_target, Android API $API)"
    rustup target add "$rust_target"
    env "CARGO_TARGET_${cargo_key}_LINKER=$linker" \
        cargo build --manifest-path "$NOVA_ROOT/Cargo.toml" \
            --package "$CRATE_NAME" --lib --release --locked --target "$rust_target"
    output="$SCRIPT_DIR/lib/$abi"
    mkdir -p "$output"
    cp "$NOVA_ROOT/target/$rust_target/release/lib${CRATE_NAME}.a" "$output/"
done

mkdir -p "$SCRIPT_DIR/include/nova"
cp "$NOVA_ROOT/nova_embed_ffi/include/nova_engine.h" "$SCRIPT_DIR/include/nova/nova_engine.h"
echo "Nova Android static library build complete: $SCRIPT_DIR/lib (API $API)"
