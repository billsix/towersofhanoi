#!/usr/bin/env bash
# The base toolchain of the Android build image: the JDK the Android Gradle Plugin needs
# (17, its minimum, from Adoptium's repository, which the Dockerfile mounts for this RUN)
# and the tools the SDK installer and the entry scripts call. Host-runnable as root on a
# bare Fedora with /etc/yum.repos.d/adoptium.repo in place.
set -euo pipefail
dnf upgrade -y
dnf install -y \
    ca-certificates \
    findutils \
    git \
    temurin-17-jdk \
    unzip \
    wget \
    which
