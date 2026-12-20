#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
export CARGO_TARGET_DIR="$PWD/target"
ndk=${ANDROID_NDK_HOME:-$(find "$ANDROID_HOME/ndk" -mindepth 1 -maxdepth 1 -type d | sort -V | tail -1)}
bin="$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin"
for abi in arm64-v8a x86_64; do
    arch=${abi/arm64-v8a/aarch64}
    triple=$arch-linux-android
    linker="$bin/${triple}26-clang"
    test -x "$linker"
    RUSTFLAGS="-C linker=$linker -C link-arg=-Wl,-z,max-page-size=16384" \
        cargo build --locked --release --target "$triple"
    install -Dm644 "target/$triple/release/libclma_retrieval.so" "target/android/$abi/libclma_retrieval.so"
done
