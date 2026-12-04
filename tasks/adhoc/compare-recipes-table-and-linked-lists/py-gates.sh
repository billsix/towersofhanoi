#!/bin/bash
# The Python subproject's gates plus both smoke tests, in the full image:
#   cd python; make shell-exec CONTAINER_NAME=<full image id> REPO_MOUNT=/hanoi-python \
#     PODMAN_RUN_FLAGS="--cgroups=disabled -v <this dir>:/adhoc:z" SCRIPT=/adhoc/py-gates.sh
# REPO_MOUNT is required with an image id, or /hanoi-python is the image's
# baked copy. The grep line proves the checkout is the one mounted.
cd /hanoi-python || exit 1
s=0
bash /format.sh || s=1
bash /type-check.sh || s=1
python -m pytest -q --ignore=src/hanoigame/hanoigl.py 2>&1 | tail -3
python -m pytest -q --ignore=src/hanoigame/hanoigl.py >/dev/null 2>&1 || s=1
dnf install -y -q xorg-x11-server-Xvfb xorg-x11-xauth >/dev/null 2>&1
pip install -e . --no-index --no-deps -q >/dev/null 2>&1
unset WAYLAND_DISPLAY; export GDK_BACKEND=x11
xvfb-run -a -s "-screen 0 1920x1080x24" python tools/gui_smoke.py > /tmp/gui.log 2>&1 || s=1
tail -1 /tmp/gui.log
export PYGLFW_LIBRARY=/usr/lib64/libglfw.so.3
grep -c "allow_overlap" src/hanoigame/hanoigl.py
xvfb-run -a -s "-screen 0 1280x800x24" python tools/gl_smoke.py > /tmp/gl.log 2>&1 || s=1
tail -1 /tmp/gl.log
echo py gates exit=$s
