#!/bin/bash
# 앱에 넣을 libitdaoffice.so를 만든다. ANDROID_NDK에 NDK r28 폴더를 적고 부른다. 메모리를 5GB쯤 쓰고 15분쯤 걸린다
set -e
cd "$(dirname "$0")"
N=${ANDROID_NDK:?NDK 폴더를 적어 주세요}/toolchains/llvm/prebuilt/linux-x86_64/bin
export CC_aarch64_linux_android=$N/aarch64-linux-android26-clang AR_aarch64_linux_android=$N/llvm-ar CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER=$N/aarch64-linux-android26-clang
# 16KB 쪽을 쓰는 새 기기에서도 열리게 한다
export RUSTFLAGS="-C link-arg=-Wl,-z,max-page-size=16384"
cargo build --release --locked -j "${JOBS:-3}" --lib --target aarch64-linux-android
mkdir -p ../note/src/main/jniLibs/arm64-v8a
cp "${CARGO_TARGET_DIR:-target}/aarch64-linux-android/release/libitdaoffice.so" ../note/src/main/jniLibs/arm64-v8a/
