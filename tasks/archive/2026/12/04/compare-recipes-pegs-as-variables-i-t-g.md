# Compare recipes: teach the pegs as variables I, T, G bound to peg numbers

**Created:** 2026-12-04 (William Emerison Six <billsix@gmail.com>)

**Done:** 2026-12-04, in the overnight batch, on branch `wx-resize-and-compare-table`.

**Built on:** `tasks/archive/2026/12/04/compare-recipes-coloured-move-lists.md` (the
coloured move lists).

**Follow-up:** `tasks/variables-i-t-g-in-recipe-and-rebinding-views.md` (the recipe and
rebinding views; proposed, three open questions).

## What was done

The comparison now shows the roles of the pegs as variables: **I** (initial, the start
peg), **T** (temporary, the third peg) and **G** (goal). A Variables table to the right
of everything gives each recipe's peg for each role (`I = 1` beside `I = 2`), under the
legend `I = initial, T = temporary, G = goal`. Every peg number in the comparison is
coloured by its role in its own recipe (I colour 1, T colour 2, G colour 3), so the
colours are the variables. The behaviour is specified in
`tasks/reference/feature-spec.md` §4.12 ("The variables", "Colour follows the role").

- **Python oracle** (`python/src/hanoigame/recipe.py`): `ROLES`, `ROLE_LEGEND`,
  `role_pegs(recipe)`, `binding_rows(comparison)`, and `Comparison.colour_of` by role;
  `format_comparison` prints the Variables table, so the CLI and TUI show it. wxPython
  and GL draw the table to the right of the dialog. `tools/gui_smoke.py` checks the
  bindings.
- **Rust** (`rust/hanoigame/src/recipe.rs`): the same functions; wxDragon, egui and
  Tauri draw the table on the right; the uniffi `Compared` result carries
  `binding_rows`.
- **C++** (`cpp/src/recipe.hpp`): the same functions with doctest cases; ImGui (two
  child windows side by side) and wx draw the table on the right. The wx renaming cells
  took their colour from their position; they now take it from their segment.
- **Android**: the Kotlin engine mirrors the oracle; `CompareResult.Compared` gained
  `bindingRows` (both engines); the dialog shows the table to the right of the renaming
  table, not of the whole dialog, so on a phone the move columns keep the full width
  (the agent's judgment call, recorded in the layout's comment and §4.12). The
  `compare-recipes` golden transcript was regenerated from the oracle.
- **Book**: `docs/source/byhand2.rst` already taught the variables ("From I to G"). A
  section "The Variables in the Game" was added, pointing at the Variables table and its
  colours.

## Decisions

All eight questions were answered by the maintainer (William Emerison Six
<billsix@gmail.com>, 2026-12-04):

1. The symbols appear once, in a table to the right of everything, each in its colour,
   with each recipe's value; the move lists keep their coloured peg numbers.
2. The letters are I, T, G.
3. Beside the numbers, not replacing them, and no toggle.
4. Compare Recipes only; the recipe and rebinding views are the follow-up task.
5. Roles are only ever letters, never digits, with the one-line legend, so they are not
   confused with the board labellings (§4.3).
6. The book teaches the framing too (the agent's discretion: one section in byhand2).
7. The text front-ends print the Variables table; the letters are their own marker.
8. Colour follows the role. For the second recipe this is the old rule (the colour of
   the first-recipe peg that renames to it); for the first recipe it differs only when
   that recipe does not go from peg 1 to peg 3.

## Verification

- Python: `ruff`, `ty`, 162 tests with the doctests, `gui_smoke.py` and `gl_smoke.py`
  under Xvfb, run by an ad-hoc gate script per language (removed at archive; they are in
  git history under `tasks/adhoc/compare-recipes-pegs-as-variables-i-t-g/`).
- Rust: format, `cargo check --workspace --all-targets`, `cargo test --workspace`, the
  egui, Tauri and uniffi crates, and the Tauri frontend's Deno gate.
- C++: clang-format, a fresh build of the ImGui, wx and test targets, and the doctest
  runner.
- Android: `make test` (205 JVM tests, both engines, the goldens included), `make lint`
  and `make build`.
- Not checked: any dialog on a real display or device (the display checks are listed for
  the maintainer in the batch report).
