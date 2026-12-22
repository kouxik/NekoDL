#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
bin="${ANDROID_HOME:?Set ANDROID_HOME}/ndk/28.2.13676358/toolchains/llvm/prebuilt/linux-x86_64/bin"
for abi in "$@"; do
    case "$abi" in
        arm64-v8a) target=aarch64-linux-android; compiler=aarch64-linux-android ;;
        armeabi-v7a) target=armv7-linux-androideabi; compiler=armv7a-linux-androideabi ;;
        *) echo "Unsupported ABI $abi" >&2; exit 1 ;;
    esac
    tag=${target//-/_}
    linker="$bin/${compiler}29-clang"
    export "CC_$tag=$linker" "AR_$tag=$bin/llvm-ar"
    export "CARGO_TARGET_${tag^^}_LINKER=$linker"
    export "CARGO_TARGET_${tag^^}_RUSTFLAGS=-C link-arg=-Wl,-z,max-page-size=16384"
    cargo build --locked --release --target "$target" --package nekodl
    install -Dm644 "target/$target/release/libnekodl.so" "app/build/rustJni/$abi/libnekodl.so"
done
