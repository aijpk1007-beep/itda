#!/bin/bash
# 앱에 넣을 libitdaoffice.so를 만든다. ANDROID_NDK에 NDK r28 폴더를 적고 부른다. 메모리를 5GB쯤 쓰고 10분쯤 걸린다
set -e
cd "$(dirname "$0")"
V=0.12.1; SUM=496b59a67f7cc5b09772c9326aeb45c0ddff071ee541df5edaf75c973cf77a66
# office2pdf 원본에 한글 글꼴과 도형 글 자리 고친 것을 입힌다. patches를 고쳤으면 vendor를 지우고 다시 부른다
if [ ! -d vendor/office2pdf ]; then
  mkdir -p vendor; curl -sSfL https://static.crates.io/crates/office2pdf/office2pdf-$V.crate -o vendor/o.tgz; echo "$SUM  vendor/o.tgz" | sha256sum -c --quiet
  tar xzf vendor/o.tgz -C vendor; patch -s -p1 -d vendor/office2pdf-$V < patches/office2pdf.patch; mv vendor/office2pdf-$V vendor/office2pdf; rm vendor/o.tgz
fi
[ "$1" = try ] && exec cargo build --release --locked -j "${JOBS:-3}" --bin office2pdf-try
N=${ANDROID_NDK:?NDK 폴더를 적어 주세요}/toolchains/llvm/prebuilt/linux-x86_64/bin
export CC_aarch64_linux_android=$N/aarch64-linux-android26-clang AR_aarch64_linux_android=$N/llvm-ar CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER=$N/aarch64-linux-android26-clang
# 16KB 쪽을 쓰는 새 기기에서도 열리게 한다
export RUSTFLAGS="-C link-arg=-Wl,-z,max-page-size=16384"
cargo build --release --locked -j "${JOBS:-3}" --lib --target aarch64-linux-android
mkdir -p ../note/src/main/jniLibs/arm64-v8a
cp "${CARGO_TARGET_DIR:-target}/aarch64-linux-android/release/libitdaoffice.so" ../note/src/main/jniLibs/arm64-v8a/
