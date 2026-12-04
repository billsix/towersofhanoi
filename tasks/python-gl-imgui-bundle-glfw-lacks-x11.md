# Python GL: imgui_bundle's bundled glfw lacks X11, so hanoi-gl may not start

**Status:** ready

**Priority:** 3

**Difficulty:** 4

**Created:** 2026-12-04 (William Emerison Six <billsix@gmail.com>)

## BLUF

`hanoi-gl` (`python/src/hanoigame/hanoigl.py`) imports `imgui_bundle`, and in both
`hanoi-python` images in the sandbox that import fails:
`_imgui_bundle...so: undefined symbol: glfwGetX11Window`. Find out whether `make gl`
fails on the maintainer's host too, find the cause, and fix the image so `make gl` and
`tools/gl_smoke.py` run. Done means `tools/gl_smoke.py` passes in the image (under Xvfb)
and `make gl` opens on the host.

## Context

- Found 2026-12-04 while running `tools/gl_smoke.py` for
  `tasks/compare-recipes-table-and-linked-lists.md` (the attempts are recorded in that
  task's Progress list, Python GL item).
- What was seen, in the full image (`localhost/hanoi-python`, 2.48 GB, id
  `2a6f04ecad65`) and the lean one that `make ci-local` built:
  - `imgui-bundle` 1.93.0 is installed in `/usr/local/lib64/python3.15/site-packages`
    (by the system pip, not `/venv`; question for this task: is that how the image is
    meant to install it?).
  - `ldd` on `_imgui_bundle.cpython-315-x86_64-linux-gnu.so` resolves `libglfw.so.3`
    to the copy bundled in `imgui_bundle/` (the wheel's own), and that copy does not
    export `glfwGetX11Window`.
  - Fedora's `glfw-3.4-8.fc45` (`/usr/lib64/libglfw.so.3`) exports it.
  - With `LD_PRELOAD=/usr/lib64/libglfw.so.3` the import works, but under `xvfb-run`
    glfw reports `(65539) Invalid context creation API 0x00000000` and
    `tools/gl_smoke.py` gets no OpenGL 3.3 core window (`libdecor-gtk.so` also fails to
    load). Whether that second error is Xvfb's or the preload's is unknown.
- The pip pinning rules (venv copy wins, `--force-reinstall`, `constraints.txt`) are in
  the runClaudeInContainer `python-coding-standard.md` reference doc, "Pin direct
  dependencies"; the image layout is in `python/Dockerfile` and `python/entrypoint/`.

## Plan

1. On the host: does `cd python && make gl` start? (The maintainer's check; a host
   result decides whether this is an image-only problem.)
2. In the image: which pip step installs `imgui-bundle`, from which wheel, and does a
   wheel or version exist whose bundled glfw has X11 (or that links the system glfw)?
3. Fix the image (pin, build flag, or install change), then run `tools/gl_smoke.py`
   under Xvfb with `GDK_BACKEND=x11` and no `WAYLAND_DISPLAY`.
