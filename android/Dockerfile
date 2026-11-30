# The Android subproject's build image: Fedora 45 + a pinned JDK + the Android SDK + the
# Gradle dependency cache, all in committed layers, so `./gradlew --offline` builds the
# APK with the network cut. The recipe follows the Fossify carrier of
# github.com/billsix/imps (android/fossify/): Temurin 17 from Adoptium's dnf repository,
# the Android command-line tools at a pinned build, `sdkmanager` for a pinned platform
# and build-tools, and a warm step that runs the same Gradle tasks the runtime runs.
#
# The app's own source is COPY'd only for the warm step and discarded in the same
# layer; at runtime the source is the bind mount (`make build`), so host edits propagate.
FROM registry.fedoraproject.org/fedora:45

# Pins. ANDROID_PLATFORM / ANDROID_BUILD_TOOLS must match gradle/libs.versions.toml.
ARG CMDLINE_TOOLS_VERSION=11076708
ARG ANDROID_PLATFORM="platforms;android-36"
ARG ANDROID_BUILD_TOOLS="build-tools;36.0.0"

ENV LANG=C.UTF-8 \
    ANDROID_SDK_ROOT=/opt/android-sdk \
    ANDROID_HOME=/opt/android-sdk \
    ANDROID_USER_HOME=/opt/android-user \
    GRADLE_USER_HOME=/opt/gradle-cache \
    JAVA_HOME=/usr/lib/jvm/temurin-17-jdk

# The JDK and the few tools the SDK installer and the scripts need.
RUN --mount=type=bind,source=entrypoint/adoptium.repo,target=/etc/yum.repos.d/adoptium.repo \
    --mount=type=bind,source=entrypoint/01-install-base.sh,target=/tmp/01-install-base.sh \
    --mount=type=cache,target=/var/cache/libdnf5 \
    --mount=type=cache,target=/var/lib/dnf \
    echo 'keepcache=True' >> /etc/dnf/dnf.conf \
 && bash /tmp/01-install-base.sh

ENV PATH="/opt/android-sdk/cmdline-tools/latest/bin:/opt/android-sdk/platform-tools:${PATH}"

# The Android SDK: command-line tools, platform-tools (adb), one platform, one build-tools.
RUN --mount=type=bind,source=entrypoint/02-install-android-sdk.sh,target=/tmp/02-install-android-sdk.sh \
    CMDLINE_TOOLS_VERSION="${CMDLINE_TOOLS_VERSION}" \
    ANDROID_PLATFORM="${ANDROID_PLATFORM}" \
    ANDROID_BUILD_TOOLS="${ANDROID_BUILD_TOOLS}" \
    bash /tmp/02-install-android-sdk.sh

# Warm the Gradle cache: copy the project, run the tasks `make build`/`make test`/`make
# lint` run, and throw the copy away. Only GRADLE_USER_HOME and ANDROID_USER_HOME persist.
ARG GRADLE_TASKS=""
COPY . /tmp/warm
RUN mkdir -p "${GRADLE_USER_HOME}" "${ANDROID_USER_HOME}" \
 && GRADLE_TASKS="${GRADLE_TASKS}" bash /tmp/warm/entrypoint/warm-gradle-cache.sh /tmp/warm \
 && rm -rf /tmp/warm \
 && chmod -R a+rwX "${GRADLE_USER_HOME}" "${ANDROID_USER_HOME}"

COPY entrypoint/shell.sh /shell.sh
WORKDIR /hanoi-android
