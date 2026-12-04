#!/bin/bash
# The C++ subproject's gates, run inside its full image (with wx) by
#   make -C cpp shell-exec CONTAINER_NAME=<full image id> REPO_MOUNT=/hanoi-cpp \
#     PODMAN_RUN_FLAGS="--cgroups=disabled -v <this dir>:/adhoc:z" \
#     SCRIPT=/adhoc/cpp-gates.sh
# clang-format, then a fresh build of every native target (ImGui, wx, the
# doctest runner), then the tests. Every step runs; the exit status is 1 if
# any failed.
status=0
cd /hanoi-cpp || exit 1
bash /format.sh || status=1
build=/tmp/hanoi-cpp-gates
rm -rf "$build"
cmake -S . -B "$build" -DCMAKE_BUILD_TYPE=Debug >/dev/null || status=1
cmake --build "$build" -j"$(nproc)" 2>&1 | grep -E "error|warning" | head -40
cmake --build "$build" -j"$(nproc)" >/dev/null 2>&1 || status=1
(cd "$build" && ctest --output-on-failure 2>&1 | tail -5) || status=1
"$build"/hanoi-tests 2>&1 | tail -3 | grep -q "Status: SUCCESS" || status=1
echo "cpp gates exit=$status"
exit $status
