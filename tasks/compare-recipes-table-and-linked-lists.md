# Compare recipes: drop the middle column, show the renaming as a table, linked lists in every GUI

**Status:** in progress (Python, Rust and C++ done; Android in progress)

**Priority:** 3

**Difficulty:** 6

**Created:** 2026-12-04 (William Emerison Six <billsix@gmail.com>)

## BLUF

The Compare Recipes view (`tasks/reference/feature-spec.md` §4.12) shows a renaming line
and then three columns: first recipe | renamed | second recipe. The maintainer wants the
middle "renamed" column gone (the renaming above it is enough), the renaming's three peg
mappings shown as a small table, and, in every GUI, the two recipes shown as two lists
that select and scroll together, the same widgets and behaviour as the rebinding view.

## Context

- Today: `recipe.comparison_segments` / `recipe.format_comparison`
  (`python/src/hanoigame/recipe.py`, from line 752) build the text every front-end
  draws: a heading, `Renaming: peg 1 -> peg 2, peg 2 -> peg 3, peg 3 -> peg 1`, then the
  three aligned columns with `*` on a differing row and a summary line. Colours come
  with the segments (labels 1, 2, 3 blue, yellow, red). The Rust
  (`rust/hanoigame/src/recipe.rs`), C++ and Kotlin engines carry the same function.
- The linked-list pattern to copy: the rebinding dialog (§4.8). In wxPython it is
  `_show_rebinding_dialog` (`python/src/hanoigame/hanoigui.py`, from line 846): two
  `wx.ListBox`es, a `_sync` handler that mirrors a selection from one to the other, and
  a scroll watcher that copies `GetTopItem()` across with `SetFirstItem`.
  `cpp/hanoiwx.cpp` has the same (around line 1498). Each other front-end has its own
  version of the rebinding view.
- The compare views to change, one per GUI: wxPython `_show_compare_dialog`
  (`hanoigui.py:1094`, a read-only rich `TextCtrl`); Python GL `_compare_view`
  (`python/src/hanoigame/hanoigl.py:1813`); C++ ImGui `draw_compare_modal`
  (`cpp/main.cpp:819`); C++ wx `show_compare_dialog` (`cpp/hanoiwx.cpp:1233`); Rust wx
  `show_compare_dialog` (`rust/hanoi-gui/src/main.rs:1043`); egui
  (`rust/hanoi-egui/src/main.rs`); Tauri (`compare_recipes` in
  `rust/tauri/src-tauri/src/main.rs:456`, the frontend in
  `rust/tauri/frontend/main.js`); Android
  (`android/app/src/main/res/layout/dialog_compare_recipes.xml`).
- Text front-ends (CLI, TUI): no lists to link; they print the same content as text
  (§4.12 "A text UI without colour shows the same text").
- Update §4.12 of the feature spec with the new layout before the front-ends, since it
  is the contract the parity checks use.

## Decisions

1. A row whose moves differ under the renaming keeps its `*`, and the selected row's
   renamed move is shown under the two lists (William Emerison Six <billsix@gmail.com>,
   2026-12-04).
2. The text front-ends drop the middle column too, so every front-end keeps sharing one
   `format_comparison` (William Emerison Six <billsix@gmail.com>, 2026-12-04).
3. "All GUIs" includes the Python GL front-end and Android (William Emerison Six
   <billsix@gmail.com>, 2026-12-04).

## Progress

- [x] Feature spec §4.12 rewritten for the table and the linked lists (the move lists
  are plain text, like the rebinding lists; colour stays in the table and the
  selected-step line).
- [x] Python oracle (`python/src/hanoigame/recipe.py`): `comparison_segments` is
  replaced by `comparison_heading`, `renaming_rows`, `comparison_list`,
  `renamed_step_segments` and `comparison_summary`; `format_comparison` prints the
  heading, the renaming table, two move columns and the summary. Doctests on each.
- [x] wxPython (`hanoigui.py`): the compare dialog is a renaming grid, two linked
  `wx.ListBox`es and the selected-step line; the select-and-scroll linking is the shared
  `_link_lists`, which the rebinding dialog now uses too. `tools/gui_smoke.py` checks
  the table, the lists, the step line and the summary: SMOKE OK.
- [x] Python GL (`hanoigl.py`): a renaming table and one two-column table whose rows
  select across both columns (so they scroll together), as its rebinding view does.
  `tools/gl_smoke.py`: GL SMOKE OK in the full `hanoi-python` image, with
  `PYGLFW_LIBRARY=/usr/lib64/libglfw.so.3` as `make gl` sets it (without it the import
  of `imgui_bundle` fails on its bundled glfw, which lacks X11; the smoke's header
  recipe now sets it).
- [x] Python text (CLI, TUI): through `format_comparison`; `tests/test_hanoicli.py`
  updated. Gates: `format.sh`, `type-check.sh` clean; pytest 157 passed.
- [x] Rust: `rust/hanoigame/src/recipe.rs` has the same five functions and the same
  `format_comparison` (doctests); `hanoi-cli`'s test follows. wxDragon `hanoi-gui`: the
  moves are ONE two-column `ListBox`, as its rebinding view is, because wxDragon's
  `ListBox` cannot read or set a scroll position, so two lists cannot be linked; the
  renaming table sits above it and the step line below. `hanoi-egui`: a renaming grid
  and one selectable two-column grid. Tauri: `compare_recipes` returns the pieces and
  the dialog draws two tables and the step line. `hanoigame-uniffi`:
  `CompareResult.Compared` carries the pieces (`heading`, `renaming_rows`,
  `first_moves`, `second_moves`, `steps`, `summary`) instead of `segments`. Gates
  (`tasks/adhoc/compare-recipes-table-and-linked-lists/rust-gates.sh`): format, the
  workspace check and test, the egui, Tauri and uniffi crates, the Deno type-check:
  exit 0. Not run on a display.
- [x] C++: `cpp/src/recipe.hpp` has the same five functions (plus `without_mark`) and
  the same `format_comparison` (doctest). ImGui: a renaming table, one selectable
  two-column table and the step line. wx `hanoiwx.cpp`: a coloured renaming grid, two
  linked list boxes and the step line; the linking is the member `link_lists`, shared
  with the rebinding view. Gates (`cpp-gates.sh` in the same folder, in the full
  image): format, a fresh build of every target including `hanoi-wx`, ctest: exit 0.
  Not run on a display.
- [x] Re-verification (2026-12-04): the first Python smoke, GL smoke and C++ gate runs
  passed `CONTAINER_NAME=<image id>`, which also moves `REPO_MOUNT` to `/<id>`, so the
  scripts' `cd /hanoi-python` / `cd /hanoi-cpp` ran the copy baked into the image, not
  the checkout. Re-run with `REPO_MOUNT` set, each script proving it saw the edit: the
  Python gates (159 passed, gui_smoke OK), GL SMOKE OK, the C++ gates and a build of
  every target including `hanoi-wx` (no errors or warnings), all on the real code. The
  Rust gates used the default image name and were never affected.
- [ ] Android: `engine-kotlin` `Compare.kt`, the testkit contract and its golden
  `compare-recipes.transcript`, the app's compare dialog.
