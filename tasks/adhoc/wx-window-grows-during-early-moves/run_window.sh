#!/bin/bash
# Run measure_window.py in the hanoi-python container under Xvfb, once with no
# window manager and once under openbox (make shell-exec SCRIPT=…).
dnf install -y -q xorg-x11-server-Xvfb xorg-x11-xauth xwininfo openbox >/dev/null 2>&1
cd /hanoi-python || exit 1
pip install -e . --no-index --no-deps -q >/dev/null 2>&1
unset WAYLAND_DISPLAY
export GDK_BACKEND=x11
echo "== Xvfb, no window manager"
xvfb-run -a -s "-screen 0 1920x1080x24" python /adhoc/measure_window.py
echo "== Xvfb + openbox"
xvfb-run -a -s "-screen 0 1920x1080x24" \
    bash -c 'openbox & sleep 1; python /adhoc/measure_window.py'
