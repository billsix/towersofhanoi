# Compare two recipes side by side, with the peg renaming shown

**Created:** 2026-12-03 (William Emerison Six <billsix@gmail.com>) — **done**
2026-12-03.

**Depends on:** `tasks/archive/2026/12/03/save-recipes-from-any-start-and-goal.md`
(recipes record their start and goal pegs). **Parked follow-on:**
`tasks/compare-recipes-of-n-and-n-plus-1.md`.

## What changed and why

The maintainer asked for a way to set two saved recipes side by side, because two solves
of the same tower from different pegs are one recipe with the pegs renamed, and seeing
that renaming is the teaching point of the game (`tasks/reference/feature-spec.md` §1).
Decision (William Emerison Six <billsix@gmail.com>, 2026-12-03): same disc count only; N
against N+1 is the parked task above. The behaviour, the renaming rule and the colour
rule are in `tasks/reference/feature-spec.md` §4.12 and checklist row 23.

## What was done

- **The comparison:** the renaming σ follows from the start and goal pegs alone (start
  to start, goal to goal, third peg to third peg). The output is a heading, the renaming
  line, three columns (the first recipe, its moves renamed, the second recipe) with a
  `*` on each step that differs, and a summary line. Recipes of different disc counts
  are refused. Every implementation builds it as lines of `(text, colour label)`
  segments: a peg number in the first column takes its own colour label, and in the
  renamed and second columns the label of the first-recipe peg it came from, so a peg
  and its image share a colour. A front-end without colour joins the texts.
- **Text UIs** (Python CLI and curses TUI, Rust CLI and TUI): a `compare <a> <b>`
  command that tries every split of the words, since names may hold spaces, plus a help
  line and completion of recipe names. They print plain text with no ANSI colour; the
  column layout already lines the renamed moves up with the second recipe's.
- **GUIs:** a Compare item in the Recipe menu (enabled once two recipes are saved) opens
  a window with two recipe choosers over the coloured comparison. This covers wx
  (Python, Rust, C++), Python gl, egui, C++ ImGui and the Tauri webview (a
  `compare_recipes` command plus a dialog). On Android it is a Compare recipes… button
  in the recipes pane opening a dialog.
- **Engines and ports:** the Rust `hanoigame` crate, the C++ `recipe.hpp`, the Kotlin
  engine (`Compare.kt`), the UniFFI wrapper (`compare_recipes`, `CompareResult`) and
  `HanoiEngine.compareRecipes` for the app.
- **Tests:** doctests in Python, Rust and C++; CLI tests in Python and Rust; two
  contract tests in the Android test kit, run against both engines; a `compare-recipes`
  golden transcript generated from the Python oracle; an app session test. The help text
  grew a line, so the goldens were regenerated and the help-size assertions became 12.

Commits on branch `overnight-2026-12-03`: `6837a89` (spec, Python, Rust), `bd4cf44`
(C++), `9d208ee` (Android, UniFFI), `13a43be` (Android compliance row).

## Verification

- Python: 168 tests, type-check, ruff, `gui_smoke.py` and `gl_smoke.py` under Xvfb (both
  drive the comparison).
- Rust: `cargo check --workspace --all-targets` and the workspace tests; egui and Tauri
  `cargo check`; the Deno gate; the UniFFI crate's tests.
- C++: format, build, and the doctests (the new compare cases included).
- Android, on a `USE_RUST_ENGINE=1` image: `make test` (both engines and the app over
  each), `make lint` (both flavours) and `make check-rust`.
- Not run on a display or a device: the windows themselves are untested beyond the
  Python smokes.
