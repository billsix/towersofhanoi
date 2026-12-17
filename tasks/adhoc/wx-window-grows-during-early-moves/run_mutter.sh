#!/bin/bash
# Run measure_window.py in the hanoi-python container on Wayland under GNOME's
# compositor, mutter, headless with a virtual monitor (make shell-exec SCRIPT=…).
dnf install -y -q mutter dbus-daemon >/dev/null 2>&1
cd /hanoi-python || exit 1
pip install -e . --no-index --no-deps -q >/dev/null 2>&1
export XDG_RUNTIME_DIR=/tmp/xdg
mkdir -m 0700 "$XDG_RUNTIME_DIR"
unset DISPLAY WAYLAND_DISPLAY
# shellcheck disable=SC2016 # expanded by the inner bash, inside the session
dbus-run-session -- bash -c '
    mutter --wayland --headless --no-x11 --virtual-monitor 1920x1080 \
        --wayland-display=wayland-test >/tmp/mutter.log 2>&1 &
    for _ in $(seq 100); do
        [[ -S $XDG_RUNTIME_DIR/wayland-test ]] && break
        sleep 0.1
    done
    [[ -S $XDG_RUNTIME_DIR/wayland-test ]] || { tail /tmp/mutter.log; exit 1; }
    echo "== mutter headless (Wayland)"
    WAYLAND_DISPLAY=wayland-test GDK_BACKEND=wayland python /adhoc/${MEASURE:-measure_window.py}
'
