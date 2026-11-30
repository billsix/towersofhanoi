#!/usr/bin/env bash
# The toolchain of the Rust engine (the `rustEngine` flavour), installed only when the
# image is built with USE_RUST_ENGINE=1:
#
#   - the Android NDK, through sdkmanager, for the linker and the C runtime of each ABI;
#   - gcc, the linker of the build machine's own target (build scripts, proc macros, and
#     the library the JVM tests load);
#   - rustup at a pinned version (checked against a pinned SHA-256), a pinned Rust
#     toolchain with rustfmt and clippy, and the standard library for the two Android
#     targets the app packages;
#   - cargo-ndk, which points cargo at the NDK and lays the libraries out as jniLibs.
#
# The pins arrive in the environment from the Dockerfile's ARGs and ENV. Host-runnable as
# root on a Fedora that already has the Android command-line tools on PATH.
set -euo pipefail
: "${ANDROID_SDK_ROOT:?}" "${ANDROID_NDK_VERSION:?}" "${RUSTUP_VERSION:?}" "${RUST_VERSION:?}"
: "${CARGO_NDK_VERSION:?}" "${RUSTUP_HOME:?}" "${CARGO_HOME:?}"

dnf install -y gcc

sdkmanager --install "ndk;${ANDROID_NDK_VERSION}"
chmod -R a+rwX "${ANDROID_SDK_ROOT}/ndk"

machine="$(uname -m)"
case "${machine}" in
    x86_64) rustup_sha256=b1c8cb14e30889e7e2999e6b69e62d9e9b9ffc0f4df8180564d306d9680e6c55 ;;
    aarch64) rustup_sha256=9f608c142e0e38a78957d0661ba1dfaf0b6fb37184cfaa4b9a0aa57af6184282 ;;
    *)
        echo "03-install-rust-android.sh: no pinned rustup-init for ${machine}" >&2
        exit 1
        ;;
esac
wget -q "https://static.rust-lang.org/rustup/archive/${RUSTUP_VERSION}/${machine}-unknown-linux-gnu/rustup-init" \
    -O /tmp/rustup-init
echo "${rustup_sha256}  /tmp/rustup-init" | sha256sum --check --quiet
chmod +x /tmp/rustup-init
/tmp/rustup-init -y --no-modify-path --profile minimal \
    --default-toolchain "${RUST_VERSION}" \
    --component rustfmt --component clippy \
    --target aarch64-linux-android --target x86_64-linux-android
rm /tmp/rustup-init

"${CARGO_HOME}/bin/cargo" install --locked cargo-ndk --version "${CARGO_NDK_VERSION}"

chmod -R a+rwX "${RUSTUP_HOME}" "${CARGO_HOME}"
