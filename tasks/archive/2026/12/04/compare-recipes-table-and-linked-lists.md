# Compare recipes: drop the middle column, show the renaming as a table, linked lists in every GUI

**Status:** done 2026-12-04

**Created:** 2026-12-04 (William Emerison Six <billsix@gmail.com>)

## What was done

The Compare Recipes view (`tasks/reference/feature-spec.md` §4.12) showed a renaming
line and three columns (first recipe | renamed | second recipe). At the maintainer's
request the middle column went, the renaming became a small table headed by the two
recipe names, and every GUI shows the two recipes' moves as two lists (or one two-column
table) that select and scroll together, like the rebinding view, with the selected step
renamed underneath. The engine's `comparison_segments` became five functions shared by
all four engines (`comparison_heading`, `renaming_rows`, `comparison_list`,
`renamed_step_segments`, `comparison_summary`), and `format_comparison` prints the same
layout for the text front-ends.

## Decisions

1. A row whose moves differ under the renaming keeps its `*`, and the selected row's
   renamed move is shown under the two lists (William Emerison Six <billsix@gmail.com>,
   2026-12-04).
2. The text front-ends drop the middle column too, so every front-end keeps sharing one
   `format_comparison` (William Emerison Six <billsix@gmail.com>, 2026-12-04).
3. "All GUIs" includes the Python GL front-end and Android (William Emerison Six
   <billsix@gmail.com>, 2026-12-04).

## Per front-end

- Feature spec §4.12 rewritten for the table and the linked lists (the move lists are
  plain text, like the rebinding lists; colour stays in the table and the selected-step
  line).
- Python oracle (`python/src/hanoigame/recipe.py`): `comparison_segments` is replaced by
  `comparison_heading`, `renaming_rows`, `comparison_list`, `renamed_step_segments` and
  `comparison_summary`; `format_comparison` prints the heading, the renaming table, two
  move columns and the summary. Doctests on each.
- wxPython (`hanoigui.py`): the compare dialog is a renaming grid, two linked
  `wx.ListBox`es and the selected-step line; the select-and-scroll linking is the shared
  `_link_lists`, which the rebinding dialog now uses too. `tools/gui_smoke.py` checks
  the table, the lists, the step line and the summary: SMOKE OK.
- Python GL (`hanoigl.py`): a renaming table and one two-column table whose rows select
  across both columns (so they scroll together), as its rebinding view does.
  `tools/gl_smoke.py`: GL SMOKE OK in the full `hanoi-python` image, with
  `PYGLFW_LIBRARY=/usr/lib64/libglfw.so.3` as `make gl` sets it (without it the import
  of `imgui_bundle` fails on its bundled glfw, which lacks X11; the smoke's header
  recipe now sets it).
- Python text (CLI, TUI): through `format_comparison`; `tests/test_hanoicli.py` updated.
  Gates: `format.sh`, `type-check.sh` clean; pytest 157 passed.
- Rust: `rust/hanoigame/src/recipe.rs` has the same five functions and the same
  `format_comparison` (doctests); `hanoi-cli`'s test follows. wxDragon `hanoi-gui`: the
  moves are ONE two-column `ListBox`, as its rebinding view is, because wxDragon's
  `ListBox` cannot read or set a scroll position, so two lists cannot be linked; the
  renaming table sits above it and the step line below. `hanoi-egui`: a renaming grid
  and one selectable two-column grid. Tauri: `compare_recipes` returns the pieces and
  the dialog draws two tables and the step line. `hanoigame-uniffi`:
  `CompareResult.Compared` carries the pieces (`heading`, `renaming_rows`,
  `first_moves`, `second_moves`, `steps`, `summary`) instead of `segments`. Gates
  (`tasks/adhoc/compare-recipes-table-and-linked-lists/rust-gates.sh`): format, the
  workspace check and test, the egui, Tauri and uniffi crates, the Deno type-check: exit
  0\. Not run on a display.
- C++: `cpp/src/recipe.hpp` has the same five functions (plus `without_mark`) and the
  same `format_comparison` (doctest). ImGui: a renaming table, one selectable two-column
  table and the step line. wx `hanoiwx.cpp`: a coloured renaming grid, two linked list
  boxes and the step line; the linking is the member `link_lists`, shared with the
  rebinding view. Gates (`cpp-gates.sh` in the same folder, in the full image): format,
  a fresh build of every target including `hanoi-wx`, ctest: exit 0. Not run on a
  display.
- Re-verification (2026-12-04): the first Python smoke, GL smoke and C++ gate runs
  passed `CONTAINER_NAME=<image id>`, which also moves `REPO_MOUNT` to `/<id>`, so the
  scripts' `cd /hanoi-python` / `cd /hanoi-cpp` ran the copy baked into the image, not
  the checkout. Re-run with `REPO_MOUNT` set, each script proving it saw the edit: the
  Python gates (159 passed, gui_smoke OK), GL SMOKE OK, the C++ gates and a build of
  every target including `hanoi-wx` (no errors or warnings), all on the real code. The
  Rust gates used the default image name and were never affected.
- Android (commit `829d43b`, together with the coloured move lists of
  `tasks/archive/2026/12/04/compare-recipes-coloured-move-lists.md`, because both edit
  the same lines): `CompareResult.Compared` carries the pieces; the Kotlin engine gains
  the same functions; the Rust engine maps the uniffi fields; the golden
  `compare-recipes.transcript` regenerated from the Python oracle; the dialog is a
  renaming `TableLayout` over one two-column move table (a tap selects the step in both)
  and the step line. `make test` (307 tests) and `make lint` pass. Not run on a device.

The move lists here were plain text; the follow-up
`tasks/archive/2026/12/04/compare-recipes-coloured-move-lists.md` coloured them again.
Display checks of every GUI are the maintainer's.
