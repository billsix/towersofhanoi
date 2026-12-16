#!/bin/bash
# Run measure_window.py in the hanoi-python container on Wayland: a headless
# weston compositor, GDK_BACKEND=wayland (make shell-exec SCRIPT=…).
dnf install -y -q weston >/dev/null 2>&1
cd /hanoi-python || exit 1
pip install -e . --no-index --no-deps -q >/dev/null 2>&1
export XDG_RUNTIME_DIR=/tmp/xdg
mkdir -m 0700 "$XDG_RUNTIME_DIR"
weston --backend=headless --socket=wayland-test --width=1920 --height=1080 \
    >/tmp/weston.log 2>&1 &
weston_pid=$!
for _ in $(seq 50); do
    [[ -S $XDG_RUNTIME_DIR/wayland-test ]] && break
    sleep 0.1
done
unset DISPLAY
export WAYLAND_DISPLAY=wayland-test GDK_BACKEND=wayland
echo "== weston headless (Wayland)"
python /adhoc/measure_window.py
status=$?
kill "$weston_pid"
exit $status
