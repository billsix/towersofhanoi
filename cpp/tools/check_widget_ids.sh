#!/usr/bin/env bash
# Copyright (c) 2026 William Emerison Six -- GNU GPL v2 or later.
#
# Build and run hanoi-widget-ids (tools/widget_id_check.hpp) in the project's image
# against an Xvfb display, and fail when the Dear ImGui window draws two widgets with
# one ID.  The Wayland socket is not mounted, so no window opens on a real desktop.
#
# Usage, from anywhere in the repo (needs: Xvfb :99 -screen 0 1280x800x24):
#   cpp/tools/check_widget_ids.sh
# With HANOI_WIDGET_IDS_LIST=1 it also lists each widget the first time it is drawn.
set -uo pipefail

cpp="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
image="${CONTAINER_NAME:-localhost/hanoi-cpp}"
display="${PROBE_DISPLAY:-:99}"

# Only where the cgroup tree is read-only does a nested run need its cgroup turned off.
cgroup_flag=()
if [ "${NESTED_PODMAN:-0}" = 1 ] && [ ! -w /sys/fs/cgroup/cgroup.subtree_control ]; then
    cgroup_flag=(--cgroups=disabled)
fi

podman run --rm "${cgroup_flag[@]}" \
    -e "DISPLAY=${display}" -e SDL_VIDEODRIVER=x11 -e HANOI_WIDGET_IDS_LIST \
    -v /tmp/.X11-unix:/tmp/.X11-unix \
    -v "${cpp}":/hanoi-cpp:Z \
    --entrypoint /bin/bash "${image}" -c \
    'cd /hanoi-cpp &&
     cmake -S . -B build -G Ninja -DCMAKE_EXPORT_COMPILE_COMMANDS=ON > /dev/null &&
     cmake --build build --target hanoi-widget-ids | tail -n 3 &&
     cd /tmp && /hanoi-cpp/build/hanoi-widget-ids'
