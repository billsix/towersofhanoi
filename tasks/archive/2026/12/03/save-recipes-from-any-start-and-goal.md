# Save recipes from any start and goal peg

**Created:** 2026-12-03 (William Emerison Six <billsix@gmail.com>) — **done**
2026-12-03.

**Next:** `tasks/archive/2026/12/03/compare-recipes-side-by-side.md` (it uses the pegs a
recipe now records).

## What changed and why

On 2026-12-02 (`tasks/archive/2026/12/02/choose-start-and-goal-pegs.md`) only a won game
from peg 1 to peg 3 could be saved, so that the student would relabel to reuse a recipe.
The maintainer reversed that on 2026-12-03: saving solves from other pegs lets the
student set two of them side by side and see that one is a renaming of the other.
Decisions (William Emerison Six <billsix@gmail.com>, 2026-12-03): the default name is
`solve-<N>-<start>to<goal>` for every game, peg 1 → peg 3 included (`solve-3-1to3`); and
apply is unchanged, so a recipe's pegs are shown, never used to remap. The rule and its
reason are in `tasks/reference/feature-spec.md` §4.1 and §4.5–§4.7.

## What was done

- **Every implementation:** a recipe records its 1-indexed start and goal pegs (default
  1 and 3); the refusal (`RECIPES_ONLY_ONE_TO_THREE`, `can_save_recipe`, the
  `recipe_allowed` celebration argument, UniFFI's `RecipeNotAllowed`) is gone; the
  default name comes from `default_recipe_name(N, start, goal)`; list and show print
  `peg S to peg G`; the How-to-Play text says any pegs can be saved. Covered: the Python
  oracle and its four front-ends, the Rust library and its five front-ends, the UniFFI
  wrapper, the C++ engine and both GUIs, the Kotlin engine, the Android wrapper over the
  Rust engine, and the Android app.
- **Persistence:** only the Android app stores recipes (across the end of its process).
  A recipe line is now `recipe <discs>@<start><goal> <moves> <name>`; a line without the
  pegs reads as peg 1 to peg 3, and `restoreSession` replays each recipe from its own
  pegs.
- **Docs:** the spec, `win-celebration-and-recipe-discovery-ux.md`,
  `learner-knowledge-states.md`, `architecture-overview.md` and the workbook's grown-ups
  page use the new default name. The spec checklist rows 01 and 10 were corrected with
  the Compare spec change.
- Android golden transcripts were regenerated from the Python oracle; the
  `start-and-goal-pegs` scenario now saves its recipe and records both pegs.

Commits on branch `overnight-2026-12-03`: `81ab5af` (spec, Python, Rust, C++), `1b7125d`
(Android, plus three stale remnants of the old rule), `5cbbeb8` (docs).

## Verification

- Python: 162 tests, `gui_smoke.py` and `gl_smoke.py` under Xvfb, type-check.
- Rust: `cargo check --workspace --all-targets`; the workspace tests; the UniFFI crate's
  6 tests; egui and Tauri `cargo check`; the Deno gate.
- C++: 104 doctests.
- Android: `make test` and `make lint` on a `MINIMAL_IMAGE=1` image (Kotlin engine). The
  `rustEngine` flavour was not built: that needs a `USE_RUST_ENGINE=1` image.

Under `make shell-exec`, pyGLFW loads its Wayland-only libglfw when
`XDG_SESSION_TYPE=wayland` is passed through, and importing `hanoigl` then fails during
pytest collection. `make test` does not pass that variable, so it is unaffected; unset
it (`env -u XDG_SESSION_TYPE -u WAYLAND_DISPLAY`) when running pytest through
`shell-exec`.
