#!/bin/bash
# Run the wxPython and GL smoke tests under Xvfb in the hanoi-python image:
#   cd python; A=$(realpath ../tasks/adhoc/compare-recipes-pegs-as-variables-i-t-g)
#   make shell-exec PODMAN_RUN_FLAGS="--cgroups=disabled -v $A:/adhoc:z" SCRIPT=/adhoc/smoke.sh
dnf install -y -q xorg-x11-server-Xvfb xorg-x11-xauth >/dev/null 2>&1
cd /hanoi-python || exit 1
pip install -e . --no-index --no-deps -q >/dev/null 2>&1
unset WAYLAND_DISPLAY
export GDK_BACKEND=x11
# Fedora's glfw, as make gl uses: imgui_bundle's bundled one lacks X11.
export PYGLFW_LIBRARY=/usr/lib64/libglfw.so.3
status=0
xvfb-run -a -s "-screen 0 1920x1080x24" python tools/gui_smoke.py || status=1
xvfb-run -a -s "-screen 0 1920x1080x24" python tools/gl_smoke.py || status=1
exit $status
