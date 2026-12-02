# The rust image's `COPY . /hanoi-rust` ships the egui build cache

**Status:** proposed — needs go-ahead (open question 1)
**Priority:** 3
**Difficulty:** 1
**Created:** 2026-12-02 (William Emerison Six <billsix@gmail.com>)

## BLUF

`make image` in `rust/` spends a long time on `STEP 15/16: COPY . /hanoi-rust` because the copy ships
`hanoi-egui/.container-target/`, the egui crate's cargo build cache (7.3 GB in 13,149 files on
2026-12-02), which `rust/.dockerignore` does not exclude. Everything else the step copies is under 1 MB.
Done means the egui build output is excluded, the step copies only source, and the image still builds.

## Context

- Request (William Emerison Six <billsix@gmail.com>, 2026-12-02): "make a task in hanoi to understand
  why in the Dockerfile STEP 15/16: COPY . /hanoi-rust takes so long. it's fine if there's a good
  reason, but it seems to be too long. perhaps something needs to be added to .dockerignore"
- `rust/Dockerfile` bakes the source tree with `COPY . /hanoi-rust` (the crates themselves build at
  runtime, cached on the bind mount, `rust/CLAUDE.md`). `rust/.dockerignore` excludes `target/`,
  `.container-target/`, `.container-cargo/`, `tauri/src-tauri/target/`, `tauri/.container-target/`,
  `*.tar` and the vendored emacs `elpa/` and `eln-cache/`.
- The egui app (`rust/hanoi-egui/`) is its own workspace with its own target directory: `EGUI_SETUP` in
  `rust/Makefile` sets `CARGO_TARGET_DIR=$(REPO_MOUNT)/hanoi-egui/.container-target`, and
  `make egui-web` writes trunk's output to `hanoi-egui/dist/`. Both are gitignored
  (`rust/hanoi-egui/.gitignore`) but neither is in `.dockerignore`. `.dockerignore` patterns are
  relative to the context root, so the root `.container-target/` line does not cover
  `hanoi-egui/.container-target/`.

## Findings (2026-12-02)

Sizes in `rust/` (apparent size, `du --apparent-size`):

| Path | Size | Excluded by `.dockerignore` |
|---|---|---|
| `.container-target/` | 18 GB | yes |
| `tauri/.container-target/` | 15 GB | yes |
| `target/` | 8.6 GB | yes |
| **`hanoi-egui/.container-target/`** | **7.3 GB, 13,149 files** | **no** |
| `tauri/src-tauri/target/` | 2.7 GB | yes |
| `.container-cargo/` | 638 MB | yes |
| `hanoi-egui/dist/` | 8 MB | no |
| everything else (sources, `Cargo.lock`, `entrypoint/` without `elpa/`) | under 1 MB | — |

So the step's time is the egui cache: podman packs and sends it as build context, then writes it into
a new image layer, and the cache changes after every `make egui`, so the layer is never reused. There
is no good reason for it: the image never builds egui at image time, and the runtime mounts the tree
anyway. The cache grew when the egui app was added (`hanoi-egui` came after the `.dockerignore`
was written, `git log -- rust/.dockerignore`).

## Open questions

1. **Add the egui build output to `rust/.dockerignore`?** Proposed lines, with a comment like the
   Tauri ones: `hanoi-egui/.container-target/` and `hanoi-egui/dist/`. Recommendation: yes. Then rebuild
   the image to confirm the step takes seconds and `make egui` still works (it builds at runtime on the
   mount, so nothing it needs is in the copied tree).

## Plan

1. Add the two lines to `rust/.dockerignore`.
2. `make image` in `rust/`: time the COPY step before and after.
3. Optional: check the other subprojects' `.dockerignore` (python, cpp, android, root) against their
   gitignored build directories the same way.
