# Add a local-only `make ci-local` target that runs every CI job

**Archived:** 2026-12-01

**Part of:** github.com/billsix/runClaudeInContainer
`tasks/archive/2026/12/01/run-ci-jobs-locally-before-merge.md` (the rule and the tool)

`make ci-local` (root `Makefile`) runs every `make` line in
`.github/workflows/checks.yml` the way CI runs it, with each image built without the
layer cache (`BUILDAH_LAYERS=false`; `CACHED=1` reuses the cache), and prints a
PASS/FAIL line per job. No workflow calls it. Each step's `working-directory` picks the
subproject (`python/`, `rust/`, `cpp/`), so one target and one `tools/ci_local.py` at
the root cover all thirteen jobs. The tool is vendored byte-identical from
github.com/billsix/runClaudeInContainer `tasks/reference/ci_local.py` and reads the
workflow each run, so a new CI job needs no change to the target. `CLAUDE.md`'s CI
paragraph names it.

## What the first run found: GitHub's CDN answers HTTP 618 now and then

The first run failed `rust-check-format` and `rust-check-tauri`, both while building the
rust image, at the Deno download in `rust/entrypoint/02-install-deno.sh`
(`curl: (22) The requested URL returned error: 618`). `rust-type-check` built the same
image between them and passed. Rerunning the two failed jobs failed `rust-check-format`
again and passed `rust-check-tauri`.

Ten fetches of the two Deno assets from the sandbox gave 19 × 200 and 1 × 618. The 618
came from `release-assets.githubusercontent.com`, the redirect target, on a signed URL.
CI downloads from the same CDN. `curl --retry` retries only 408, 429 and 5xx, so the fix
(commit "rust: retry the deno and wasm-bindgen downloads on any error") adds
`--retry 5 --retry-all-errors` to the two Deno downloads and to the wasm-bindgen
download in `rust/entrypoint/03-install-wasm.sh`, which uses the same CDN. No other repo
in this batch downloads GitHub release assets during an image build.

## Full run after the fix (2026-12-01, nested in the sandbox, no layer cache)

| job | command (in its subproject) | time | result |
| -- | -- | -- | -- |
| `python-check-format` | `make check-format USE_EMACS=0 USE_X_WINDOWS=0` | 0.7 min | PASS |
| `python-type-check` | `make type-check USE_EMACS=0` | 0.7 min | PASS |
| `python-test` | `make test USE_EMACS=0` | 0.7 min | PASS |
| `rust-check-format` | `make check-format USE_EMACS=0 USE_WASM=0` | 5.4 min | PASS |
| `rust-type-check` | `make type-check USE_EMACS=0 USE_WASM=0` | 8.3 min | PASS |
| `rust-check` | `make check USE_EMACS=0 USE_WASM=0` | 4.3 min | PASS |
| `rust-test` | `make test-lib USE_EMACS=0 USE_WASM=0` | 8.2 min | PASS |
| `rust-check-egui` | `make check-egui USE_EMACS=0 USE_WASM=0` | 10.4 min | PASS |
| `rust-check-tauri` | `make check-tauri USE_EMACS=0 USE_WASM=0` | 8.5 min | PASS |
| `cpp-check-format` | `make check-format USE_EMACS=0 USE_WASM=0 USE_WX=0` | 0.8 min | PASS |
| `cpp-build` | `make build USE_EMACS=0 USE_WASM=0` | 1.1 min | PASS |
| `cpp-test` | `make test USE_EMACS=0 USE_WASM=0 USE_WX=0` | 0.9 min | PASS |
| `cpp-check-no-network` | `make check-no-network` | 0.0 min | PASS |

About 50 minutes, exit 0. The Python and C++ images build in under a minute each without
the layer cache because the dnf cache mount keeps the packages. The work commits were
made before the format gate ran; the three `check-format` jobs above are that gate on
the committed tree, and they passed.
