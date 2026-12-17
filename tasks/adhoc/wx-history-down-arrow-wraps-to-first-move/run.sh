#!/bin/bash
# Run arrow_through_history.py under Xvfb, inside the hanoi-python image.
dnf install -y -q xorg-x11-server-Xvfb xorg-x11-xauth >/dev/null 2>&1
cd /hanoi-python || exit 1
pip install -e . --no-index --no-deps -q >/dev/null 2>&1
unset WAYLAND_DISPLAY
export GDK_BACKEND=x11
timeout 120 xvfb-run -a -s "-screen 0 1920x1080x24" python /adhoc/arrow_through_history.py
