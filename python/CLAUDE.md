# hanoi — Python subproject

The **Python** implementation of hanoi (github.com/billsix/towersofhanoi) and the
**canonical source** the Rust and C++ ports mirror. Self-contained: own `Dockerfile`,
`Makefile`, `entrypoint/`, and emacs set — no dependency on the sibling language
folders. The Sphinx book (`../docs/`) and workbook (`../workbook/`) stay at the repo
root.

## Status

- `src/hanoigame/` (setuptools package) — one shared model + command grammar +
  dispatcher with four thin front-ends over it:
  - `hanoi` / `hanoigame` — ncurses TUI (`make tui`)
  - `hanoi-cli` — plain stdin/stdout, readline completion (`make cli`)
  - `hanoi-gui` — wxPython, organized in the learning-flow tiers (board + status-bar
    goal line + always-visible move history + a dismissible first-run How-to-Play panel
    reopenable from Help Tier 1; relabel/recipes gated until the first win Tier 2;
    recipes as View/Apply submenus in a Recipe menu Tier 3 — see
    `../tasks/reference/ui-design-principles.md`). Moves: drag a disc on the 2D-graphics
    board, and the keyboard move (type the from- and to-peg numbers); text board under
    View. (`make wx`)
  - `hanoi-gl` — OpenGL 3.3 core 3D board (`hanoigl.py`) with a **Dear ImGui** interface
    (imgui-bundle, as modelviewprojection uses it) at full feature parity: menu bar with
    the learning-flow tiers, a Game panel (goal, valid moves, the keyboard-move hint,
    history with review, the three-panel rebinding view), and the dialogs. The board:
    generated washer discs and cylinder pegs, a turntable camera (right or middle
    button; the wheel zooms), and **colour-ID picking** through an offscreen
    framebuffer; a picked disc slides up its peg, follows the cursor and drops with
    collision checks. Uses glfw, PyOpenGL, imgui-bundle and gacalc's matrix stack.
    Design: `../tasks/reference/opengl-color-id-picking.md`. (`make gl`)
- `tests/` — pytest suite, run by `make test`; `pytest.ini` also collects the library
  **doctests** (`--doctest-modules --import-mode=importlib`, `testpaths = tests src`).
  All front-ends route through `engine.dispatch` + `commands.parse` +
  `presenter.render`; keep them thin.

## Build / container workflow

Fedora-45 + podman template. Third-party deps are baked into the image at build time and
the package is rebuilt editable from the bind-mount at runtime (host edits propagate;
offline-rebuildable). Mounts at `/hanoi-python`.

- `make image` — build; full by default. `MINIMAL_IMAGE=1` drops emacs + X11 for a lean
  export image. `USE_X_WINDOWS` (default 1) installs the GTK/X11/Wayland libs the
  wxPython GUI needs (`03-install-xwindows.sh`) and the GL stack for `hanoi-gl`
  (`05-install-gl.sh`: glfw + Mesa, software llvmpipe when no GPU is passed through).
  `USE_EMACS` (default 1) installs emacs + the vendored Python dev set. The pip set
  (`requirements.txt`) includes numpy, sympy, gacalc, glfw, PyOpenGL, imgui-bundle and
  the gates' pinned ruff and ty, installed by pip under `/usr/local`, which ty does not
  search on its own: `entrypoint/type-check.sh` passes the interpreter's site-packages.
- `make shell` / `make shell-exec SCRIPT=… | CMD='…'` — dev shell (share one
  invocation).
- `make cli` / `make tui` / `make wx` / `make gl` — run a front-end (X11 + Wayland
  passthrough; `gl` also passes `/dev/dri` when present and sets `PYGLFW_LIBRARY`).
- `make format` (ruff) / `make type-check` (ty over src + tests) / `make test` (pytest,
  collecting the library doctests via `--doctest-modules`) — the gates.
- `tools/gui_smoke.py` — a manual headless smoke of the wxPython GUI wiring (menus,
  panels, drag-drop, win-unlock, rebinding view, history review) run under Xvfb; **not a
  gate** (needs a display). Run recipe in its header. `tools/gl_smoke.py` — the same for
  `hanoi-gl` (imgui frames, picking, a legal and an illegal drag, history review, a
  recipe save + relabeled apply) under Xvfb + Mesa; with a file argument it writes the
  last frame as a PPM.
- `tools/check_widget_ids.py` — a manual check that no two Dear ImGui widgets of
  `hanoi-gl` share an ID (of two with one ID, only the first takes clicks). It runs
  `tools/gl_smoke.py` with every menu, combo box and dialog drawn; run recipe in its
  header. Run it after adding a widget to `src/hanoigame/hanoigl.py`.
- `make image-export` / `make image-import FILE=…` — OCI tar save/load.
- `make update-emacs-packages` — refresh the vendored
  `entrypoint/dotfiles/.emacs.d/elpa` (needs network).

## Emacs

`entrypoint/dotfiles/.emacs.d/` — `init.el` hooks `python-mode` to **lsp-mode** +
**basedpyright** (lsp-pyright, `basic` type checking; basedpyright pip-installed into
its own venv by `entrypoint/install-basedpyright.sh` under `USE_EMACS`, no npm), with
`company` completion, on top of helm (`helm.el`: `C-x C-f`/`M-x`/`C-x b`; `C-x C-f` on a
repo-root-relative doc path opens it), the shared `preferences.el`, and the `material`
theme, as in geometricalgebra/modelviewprojection. The config is baked into the image (a
config edit needs `make image`); only the vendored `elpa/` is bind-mounted at
`make shell`, refreshed by `make update-emacs-packages`. Package list:
`install-melpa-packages.el`. `init.el` **pins the lsp project root to `/hanoi-python`**
(this subproject's `REPO_MOUNT`) so basedpyright roots there without prompting — the
per-language root-pin convention in the repo-root `CLAUDE.md`.

## Conventions

Python, ruff (line-length 80, from `[tool.ruff] line-length` in `pyproject.toml` — the
single source of truth, so `format.sh` passes no flag). Fully typed + Google docstrings;
`make type-check` runs `ty` and must stay green. This package is the behavior oracle for
the Rust/C++ ports — never remove it to satisfy a port. **Tests are doctests by
default** — a test documenting an API lives in that item's docstring (collected by
`--doctest-modules`), typed bindings in the example; parametrized / stateful /
integration tests stay pytest. Keep modules import-safe (`if __name__ == "__main__":`
for any runnable entry) so `--doctest-modules` collects the whole package. See
`~/.claude/reference/doctests-by-default.md`.
