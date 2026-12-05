#!/bin/bash
# Run measure.py headless in the hanoi-python container (make shell-exec SCRIPT=…).
dnf install -y -q xorg-x11-server-Xvfb xorg-x11-xauth >/dev/null 2>&1
cd /hanoi-python || exit 1
pip install -e . --no-index --no-deps -q >/dev/null 2>&1
unset WAYLAND_DISPLAY
export GDK_BACKEND=x11
xvfb-run -a -s "-screen 0 1920x1080x24" \
    python /adhoc/measure.py
