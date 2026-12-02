# The rust image's `COPY . /hanoi-rust` shipped the egui build cache

**Done:** 2026-12-02 (William Emerison Six <billsix@gmail.com>)

`STEP 15/16: COPY . /hanoi-rust` in `rust/Dockerfile` was slow because it copied
`rust/hanoi-egui/.container-target/`, the egui workspace's cargo build cache (7.3 GB in
13,149 files on 2026-12-02), which `rust/.dockerignore` did not exclude. Both egui build
outputs are now excluded.

## Request and decision

- Request (William Emerison Six <billsix@gmail.com>, 2026-12-02): "make a task in hanoi
  to understand why in the Dockerfile STEP 15/16: COPY . /hanoi-rust takes so long. it's
  fine if there's a good reason, but it seems to be too long. perhaps something needs to
  be added to .dockerignore"
- Decision (William Emerison Six <billsix@gmail.com>, 2026-12-02): "yes, add them to the
  .dockerignore".

## Findings

Sizes in `rust/` (apparent size, `du --apparent-size`):

| Path | Size | Excluded before the fix |
| -- | -- | -- |
| `.container-target/` | 18 GB | yes |
| `tauri/.container-target/` | 15 GB | yes |
| `target/` | 8.6 GB | yes |
| **`hanoi-egui/.container-target/`** | **7.3 GB, 13,149 files** | **no** |
| `tauri/src-tauri/target/` | 2.7 GB | yes |
| `.container-cargo/` | 638 MB | yes |
| `hanoi-egui/dist/` | 8 MB | no |
| everything else (sources, `Cargo.lock`, `entrypoint/` without `elpa/`) | under 1 MB | — |

podman sent the egui cache as build context and wrote it into a layer that changed after
every `make egui`, so the layer was never reused. There was no reason for it: the image
builds no crate at image time, and the runtime mounts the tree. The egui app
(`EGUI_SETUP` in `rust/Makefile` sets its own
`CARGO_TARGET_DIR=$(REPO_MOUNT)/hanoi-egui/.container-target`; `make egui-web` writes
trunk's output to `hanoi-egui/dist/`) came after `rust/.dockerignore` was written, and
`.dockerignore` patterns are relative to the context root, so the root
`.container-target/` line never covered it.

## What changed

`rust/.dockerignore` gained `hanoi-egui/.container-target/` and `hanoi-egui/dist/`, with
a comment.

## Verification

`make ci-local` (2026-12-02) rebuilt the rust image without the layer cache, and all 13
jobs passed. In the new image `/hanoi-rust` is 1.3 MB and `hanoi-egui/` holds only
`Cargo.lock`, `Cargo.toml`, `Trunk.toml`, `index.html` and `src`; the image is 3.34 GB
against 11.9 GB for the one built before (ci-local builds with the CI job's flags, so
not all of that difference is the cache). The other subprojects' `.dockerignore` files
were not audited.
