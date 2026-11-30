#!/usr/bin/env bash
# Install the Android SDK into ANDROID_SDK_ROOT: the command-line tools at a pinned
# build, then platform-tools (adb, for `make local-deploy`), one platform and one
# build-tools through sdkmanager, with the licences accepted. The pins arrive in the
# environment from the Dockerfile's ARGs.
set -euo pipefail
: "${ANDROID_SDK_ROOT:?}" "${CMDLINE_TOOLS_VERSION:?}" "${ANDROID_PLATFORM:?}" "${ANDROID_BUILD_TOOLS:?}"

mkdir -p "${ANDROID_SDK_ROOT}/cmdline-tools"
wget -q "https://dl.google.com/android/repository/commandlinetools-linux-${CMDLINE_TOOLS_VERSION}_latest.zip" \
    -O /tmp/cmdline-tools.zip
unzip -q /tmp/cmdline-tools.zip -d "${ANDROID_SDK_ROOT}/cmdline-tools"
mv "${ANDROID_SDK_ROOT}/cmdline-tools/cmdline-tools" "${ANDROID_SDK_ROOT}/cmdline-tools/latest"
rm /tmp/cmdline-tools.zip

# `yes` exits with SIGPIPE when sdkmanager stops reading, which pipefail would report
set +o pipefail
yes | sdkmanager --licenses > /dev/null
set -o pipefail
sdkmanager --install "platform-tools" "${ANDROID_PLATFORM}" "${ANDROID_BUILD_TOOLS}"
chmod -R a+rwX "${ANDROID_SDK_ROOT}"
