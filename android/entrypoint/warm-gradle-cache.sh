#!/usr/bin/env bash
# Fill GRADLE_USER_HOME at image build, with the network on, by running in a copy of the
# project the same Gradle tasks the Makefile runs at runtime with `--offline`: the
# wrapper's Gradle distribution, every plugin and every dependency then sit in a
# committed image layer. A task added to the Makefile must be added to GRADLE_TASKS in
# the Makefile, which passes the list here; a dependency added to the project needs
# `make image`.
#
# usage: warm-gradle-cache.sh <project copy>   (GRADLE_TASKS in the environment, or the default)
set -euo pipefail
project="${1:?usage: warm-gradle-cache.sh <project copy>}"
tasks="${GRADLE_TASKS:-:engine-kotlin:test :app:testKotlinEngineDebugUnitTest :app:assembleKotlinEngineDebug :app:lintKotlinEngineDebug :app:assembleKotlinEngineRelease}"
cd "$project"
# --no-daemon: leave no daemon behind in the layer, and match the runtime invocation
# shellcheck disable=SC2086  # the task list is meant to split into words
./gradlew --no-daemon --stacktrace $tasks
