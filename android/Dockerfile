# The Android subproject's build image: Fedora 45 + a pinned JDK + the Android SDK + the
# Gradle dependency cache, all in committed layers, so `./gradlew --offline` builds the
# APK with the network cut. The recipe follows the Fossify carrier of
# github.com/billsix/imps (android/fossify/): Temurin 17 from Adoptium's dnf repository,
# the Android command-line tools at a pinned build, `sdkmanager` for a pinned platform
# and build-tools, and a warm step that runs the same Gradle tasks the runtime runs.
#
# The app's own source is COPY'd only for the warm step and discarded in the same
# layer; at runtime the source is the bind mount (`make build`), so host edits propagate.
#
# The build context is android/. The Rust engine's source lives beside it in rust/, which
# the Makefile passes as the additional build context `rust` (`--build-context`); it is
# only ever bind-mounted into a RUN, never copied into a layer.
FROM registry.fedoraproject.org/fedora:45

# Pins. ANDROID_PLATFORM / ANDROID_BUILD_TOOLS must match gradle/libs.versions.toml.
ARG CMDLINE_TOOLS_VERSION=11076708
ARG ANDROID_PLATFORM="platforms;android-36"
ARG ANDROID_BUILD_TOOLS="build-tools;36.0.0"

# The Rust engine (the `rustEngine` flavour): 1 adds the NDK, a Rust toolchain with the
# Android targets, cargo-ndk and the crates of rust/hanoigame-uniffi. The Makefile passes
# 1 unless MINIMAL_IMAGE=1. ANDROID_NDK_VERSION must match ANDROID_NDK_HOME below.
ARG USE_RUST_ENGINE=0
ARG ANDROID_NDK_VERSION=29.0.14206865
ARG RUSTUP_VERSION=1.29.3
ARG RUST_VERSION=1.100.1
ARG CARGO_NDK_VERSION=4.1.2

# HANOI_RUST_DIR is where the repository's rust/ directory is mounted, at image build and
# at runtime; engine-rust/build.gradle.kts reads it.
ENV LANG=C.UTF-8 \
    ANDROID_SDK_ROOT=/opt/android-sdk \
    ANDROID_HOME=/opt/android-sdk \
    ANDROID_USER_HOME=/opt/android-user \
    GRADLE_USER_HOME=/opt/gradle-cache \
    JAVA_HOME=/usr/lib/jvm/temurin-17-jdk \
    ANDROID_NDK_HOME=/opt/android-sdk/ndk/29.0.14206865 \
    RUSTUP_HOME=/opt/rustup \
    CARGO_HOME=/opt/cargo \
    HANOI_RUST_DIR=/hanoi-rust

# The JDK and the few tools the SDK installer and the scripts need.
RUN --mount=type=bind,source=entrypoint/adoptium.repo,target=/etc/yum.repos.d/adoptium.repo \
    --mount=type=bind,source=entrypoint/01-install-base.sh,target=/tmp/01-install-base.sh \
    --mount=type=cache,target=/var/cache/libdnf5 \
    --mount=type=cache,target=/var/lib/dnf \
    echo 'keepcache=True' >> /etc/dnf/dnf.conf \
 && bash /tmp/01-install-base.sh

ENV PATH="/opt/android-sdk/cmdline-tools/latest/bin:/opt/android-sdk/platform-tools:/opt/cargo/bin:${PATH}"

# The Android SDK: command-line tools, platform-tools (adb), one platform, one build-tools.
RUN --mount=type=bind,source=entrypoint/02-install-android-sdk.sh,target=/tmp/02-install-android-sdk.sh \
    CMDLINE_TOOLS_VERSION="${CMDLINE_TOOLS_VERSION}" \
    ANDROID_PLATFORM="${ANDROID_PLATFORM}" \
    ANDROID_BUILD_TOOLS="${ANDROID_BUILD_TOOLS}" \
    bash /tmp/02-install-android-sdk.sh

# The Rust engine's toolchain: the NDK, gcc, rustup with a pinned toolchain and the two
# Android targets, cargo-ndk.
RUN --mount=type=bind,source=entrypoint/03-install-rust-android.sh,target=/tmp/03-install-rust-android.sh \
    --mount=type=cache,target=/var/cache/libdnf5 \
    --mount=type=cache,target=/var/lib/dnf \
    if [ "${USE_RUST_ENGINE}" = 1 ]; then \
        ANDROID_NDK_VERSION="${ANDROID_NDK_VERSION}" \
        RUSTUP_VERSION="${RUSTUP_VERSION}" \
        RUST_VERSION="${RUST_VERSION}" \
        CARGO_NDK_VERSION="${CARGO_NDK_VERSION}" \
        bash /tmp/03-install-rust-android.sh; \
    fi

# The crates the wrapper crate needs, so the cargo builds at runtime are offline.
RUN --mount=type=bind,source=entrypoint/04-fetch-rust-crates.sh,target=/tmp/04-fetch-rust-crates.sh \
    --mount=type=bind,from=rust,target=/hanoi-rust \
    if [ "${USE_RUST_ENGINE}" = 1 ]; then \
        bash /tmp/04-fetch-rust-crates.sh /hanoi-rust; \
    fi

# Warm the Gradle cache: copy the project, run the tasks `make build`/`make test`/`make
# lint` run, and throw the copy away. Only GRADLE_USER_HOME and ANDROID_USER_HOME persist.
# The Rust engine's tasks run cargo, offline, on the Rust source mounted where the
# runtime mounts it.
ARG GRADLE_TASKS=""
COPY . /tmp/warm
RUN --mount=type=bind,from=rust,target=/hanoi-rust \
    mkdir -p "${GRADLE_USER_HOME}" "${ANDROID_USER_HOME}" \
 && GRADLE_TASKS="${GRADLE_TASKS}" bash /tmp/warm/entrypoint/warm-gradle-cache.sh /tmp/warm \
 && rm -rf /tmp/warm \
 && chmod -R a+rwX "${GRADLE_USER_HOME}" "${ANDROID_USER_HOME}"

COPY entrypoint/shell.sh /shell.sh
WORKDIR /hanoi-android
