#!/bin/bash
cd /hanoi-python || exit 1
s=0
bash /format.sh || s=1
bash /type-check.sh || s=1
python -m pytest -q --ignore=src/hanoigame/hanoigl.py 2>&1 | tail -3
python -m pytest -q --ignore=src/hanoigame/hanoigl.py >/dev/null 2>&1 || s=1
dnf install -y -q xorg-x11-server-Xvfb xorg-x11-xauth >/dev/null 2>&1
pip install -e . --no-index --no-deps -q >/dev/null 2>&1
unset WAYLAND_DISPLAY; export GDK_BACKEND=x11 PYGLFW_LIBRARY=/usr/lib64/libglfw.so.3
xvfb-run -a -s "-screen 0 1920x1080x24" python tools/gui_smoke.py 2>&1 | tail -3 || s=1
echo py gates exit=$s
