# hanoi — the per-language subproject layout (a reusable template)

**Reference document** — what the repo's build/container structure IS, and the recipe
for adding a new language. Not a task; update in place. Created 2026-10-24 (William
Emerison Six <billsix@gmail.com>), harvested from
`tasks/archive/2026/10/24/split-into-per-language-containers.md`. hanoi is meant to
serve as a **reusable basis for other multi-language projects**, so this doc states the
template precisely enough to copy.

## The shape

Each language is a **self-contained subproject** — its own image, driver, and dev
tooling — and the repo root is the book + umbrella:

- **`python/`** — the **canonical** implementation (the behaviour oracle). Mounts at
  `/hanoi-python`.
- **`rust/`** — a Cargo workspace mirroring Python feature-for-feature, **including
  `rust/tauri/`** (the Tauri desktop app — just another UI, not a workspace member) and
  `rust/hanoi-egui/`. Mounts at `/hanoi-rust`.
- **`cpp/`** — a C++ subproject over the header-only engine: a Dear ImGui GUI (native +
  WebAssembly) plus a wxWidgets GUI, from one `CMakeLists.txt`. Mounts at `/hanoi-cpp`.
- **`android/`** — the Android app (Kotlin; a Gradle project of three modules). Mounts
  at `/hanoi-android`. It follows the contract below with these differences
  (2026-11-30): its third-party dependencies are a Gradle cache warmed at image build,
  so every Gradle run is `--offline`; it has no emacs set and no formatter gate yet
  (Android lint is its style gate); its run target is `local-deploy`, which installs the
  APK on a device with `adb`. Details: `android/CLAUDE.md`.
- **the root** — the Sphinx book (`docs/`), worksheets (`workbook/`), bash demos
  (`bash/`), the by-hand generator (`tools/`), and a thin **umbrella** Makefile
  (`make docs`; `format`/`type-check` delegate to `python/`). Mounts the whole repo at
  `/hanoi`.

A new language is added as a sibling subproject in exactly this shape (the `cpp/`
subproject was added this way).

## Per-subproject contract (Fedora-45 + podman family template)

- **`Dockerfile`** — `FROM registry.fedoraproject.org/fedora:45`; `ARG` feature flags
  default **0** (a bare `podman build` is lean); package installs factored into
  host-runnable `entrypoint/0N-install-*.sh` group scripts dispatched by `ARG` `if`
  blocks; the dnf cache mount + `keepcache` stay in the Dockerfile. Third-party deps are
  installed into **committed layers** (offline-rebuildable); the subproject's **own
  source is COPY'd late** at the mount path and (re)built from the **bind-mount at
  runtime**, so host edits propagate.
- **`Makefile`** — `CONTAINER_NAME = hanoi-<lang>`, `REPO_MOUNT = /$(CONTAINER_NAME)`,
  feature flags default **1** (mirror of the Dockerfile's 0), optional-feature flags a
  lean image drops use the `MINIMAL_IMAGE` idiom
  (`?= $(if $(filter 1,$(MINIMAL_IMAGE)),0,1)`), `PODMAN_RUN_FLAGS`
  (`?= $(if $(filter 1,$(NESTED_PODMAN)),--cgroups=disabled)`) is threaded into every
  `run` line, never `build`, and **`CONTAINER_CMD` auto-detects podman→docker**
  (`?= $(shell command -v podman … || echo docker)`) so the gates run unchanged on a
  Docker CI runner. Targets: `help` (default), `image`, `shell` + `shell-exec` (sharing
  **one** `SHELL_RUN_FLAGS` so they can't drift), the run targets (`cli`/`tui`/`wx`/…),
  `image-export`/`image-import`, `update-emacs-packages`, and the **gates**:
  - **`format`** + **`check-format`** — `check-format: format` then
    `git diff --exit-code` (run the formatter, then fail if it changed a tracked file).
    `check-format` is the CI enforcement — never a reformat-and-push — so `format`
    carries **no `-it`** (a TTY-less runner would die on it).
  - **`test`** — the test gate, **doctests by default**
    (`~/.claude/reference/doctests-by-default.md`): Python `pytest` with
    `--doctest-modules`; Rust `cargo test --workspace` (`--doc` doctests) plus a
    CI-scoped **`test-lib`** (`cargo test -p hanoigame`, library-only, so CI skips the
    wxDragon wxWidgets-from-source build); C++ `ctest` over the inline doctest
    `TEST_CASE`s (`make test` builds the `hanoi-tests` runner).
  - the **type/compile gate** (per language): Python **`type-check`** (`ty` over src +
    tests); Rust **`check`** (`cargo check --workspace --all-targets` — compiles every
    crate incl. the GUI + all test targets) and **`type-check`** (Deno over the Tauri JS
    frontend); C++ **`build`** (`cmake --build` all native targets — the compiler is the
    C++ type check). These are standalone, like `format` — no run/shell target depends
    on them.
- **`entrypoint/`** — `shell.sh` (`set -e` setup, then `exec bash "$@"` — the `"$@"` is
  what powers `shell-exec`), `entrypoint.sh` (the default gate: tests), `format.sh`, the
  `0N-install-*.sh` group scripts, `.bashrc`, and `dotfiles/.emacs.d/` (see Emacs
  below). **`.bashrc` is bind-mounted** by `make shell` so prompt/alias edits are live
  without a rebuild; it carries a real prompt, `alias ls='ls --color=auto'`, and the
  exit-runs-`/format.sh` hook. Committed scripts stay `+x` (a `Write` rewrite drops the
  bit — restore with `git add --chmod=+x`).

## Emacs + LSP recipe — do ALL of this for every language

Each subproject vendors its own `entrypoint/dotfiles/.emacs.d/` (`init.el`, `helm.el`,
`preferences.el`, `install-melpa-packages.el`, and a vendored, source-only `elpa/` tree)
in the cross-project layout (github.com/billsix/runClaudeInContainer
`tasks/reference/emacs-container-contract.md`): `helm.el` and `preferences.el` are
byte-identical copies of the shared files, `init.el` loads them, then the theme block
(`material` active), then the language block below. The image installs only the emacs
**binary** (+ the language server) under `USE_EMACS=1` and **bakes `init.el`/`helm.el`/
`preferences.el`** (COPY'd late so editing them doesn't bust earlier layers; a config
edit needs `make image`). `make shell` bind-mounts only the vendored `elpa/` over
`/root/.emacs.d/elpa` (`ELPA_MOUNT`, `:U,z`). Refresh the packages with
`make update-emacs-packages` (network): it mounts `elpa/` plus
`install-melpa-packages.el` read-only, reinstalls from MELPA, strips `*.elc`/`*.eln`,
and force-stages the tree. The package list is the contract's shared set plus the
language's packages.

`init.el` must do four things, or the LSP experience is broken:

1. **Pin the LSP project root to `REPO_MOUNT`** — the subproject always mounts at a
   fixed path, so pin it rather than letting lsp prompt "Import project root?" or guess:
   ```elisp
   (setq lsp-auto-guess-root nil)
   (defun hanoi-<lang>-lsp-root (&rest _) "/hanoi-<lang>")
   (advice-add 'lsp--calculate-root :override #'hanoi-<lang>-lsp-root)
   ```
   The pinned path must equal `REPO_MOUNT` (where the project markers —
   `pyproject.toml`, `Cargo.toml`, … — live), so the server treats the real project as
   the root.
2. **Ignore the build + cache dirs under the mount** — the cargo
   `target`/`.container-*`, Python `__pycache__`/`.ruff_cache`/`.pytest_cache`, and the
   vendored `elpa`/`eln-cache` are tens of thousands of files; without this lsp prompts
   "watch N files?" on startup and then churns watching artifacts. Append them to
   `lsp-file-watch-ignored-directories` (the language server watches the real source
   itself).
3. **Enable yasnippet** (`(use-package yasnippet :config (yas-global-mode 1))`) — lsp
   only expands completion snippets (the `${1:arg}$0` tab-stops the server returns) into
   interactive placeholders when yasnippet is active; without it the raw template text
   is inserted. yasnippet ships in each `install-melpa-packages.el`.
4. **Show inlay hints** (parameter names at call sites; the cross-project rule in
   github.com/billsix/runClaudeInContainer
   `tasks/reference/emacs-container-contract.md`):
   ```elisp
   (setq lsp-inlay-hint-enable t)
   (setq lsp-rust-analyzer-display-parameter-hints t)
   ```
   rust-analyzer and clangd send parameter names; npm `pyright` sends no inlay hints, so
   the Python subproject's config sets the lines for uniformity but shows none.

The language server itself: Python → `lsp-pyright` (pyright via npm, installed under
`USE_EMACS`); Rust → `rust-mode` + `lsp-mode` with `rust-analyzer` (dnf, on PATH); C++ →
`lsp-mode` + `clangd` (reads `compile_commands.json` from the cmake `build/`).

## CI — a thin wrapper over the gates

`.github/workflows/checks.yml` (push + PR) runs **one job per (subproject × gate)**,
each just `checkout` → `working-directory: <sub>` → `make <target> <lean flags>`. All
logic stays in the Makefiles, so the identical command runs locally, and
`CONTAINER_CMD`'s podman→docker auto-detect means the same target runs on the GitHub
Docker runner and the maintainer's podman host. CI is **check-only** — `check-format` is
the enforcement (formatter + `git diff`, never reformat-and-push). The lean flags drop
heavy OPTIONAL image layers CI doesn't need (emacs, wasm toolchains) but keep layers a
gate needs (python keeps `USE_X_WINDOWS` for the jobs that import wxPython under
`--doctest-modules`; cpp's `build` keeps `USE_WX` so `hanoi-wx` compiles). A new
language adds its jobs here.

## Adding a new language — the recipe

1. Create `<lang>/` with `Dockerfile`, `Makefile`, `entrypoint/`
   (shell/entrypoint/format + the `0N-install-*.sh` group scripts), `.dockerignore`,
   `.gitignore`, `CLAUDE.md`, mounting at `/hanoi-<lang>`.
2. Reproduce the shared core from the Python canonical source and keep the front-ends
   thin.
3. Add `entrypoint/dotfiles/.emacs.d/`: copy `helm.el` and `preferences.el` from a
   sibling subproject, write `init.el` with the language's LSP block and the four
   must-dos above, and extend the shared package list in `install-melpa-packages.el`.
4. Verify nested: `make image` builds, the test gate passes, the GUI/build targets
   compile; then run `make update-emacs-packages` once to vendor `elpa/`.
5. Add the subproject's **CI jobs** to `.github/workflows/checks.yml` (one per gate) and
   confirm the lean flags keep each gate's needed layers.

## Cross-links

- `tasks/archive/2026/10/24/split-into-per-language-containers.md` — the work record of
  the split that produced this layout.
- `tasks/reference/architecture-overview.md` — the game-code architecture (dispatch, the
  recipe invariant, the module map), shared by all language ports.
- The container-per-project template + the "Self-contained images + live source" rule
  live in the maintainer's cross-project conventions.
