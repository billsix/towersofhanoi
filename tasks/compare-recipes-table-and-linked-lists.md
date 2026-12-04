# Compare recipes: drop the middle column, show the renaming as a table, linked lists in every GUI

**Status:** in progress (Python done; Rust, C++, Android to follow)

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
  `tools/gl_smoke.py` not run yet: the lean `hanoi-python` image `make ci-local` built
  cannot import `imgui_bundle`; run it in the full image
  (`tasks/adhoc/compare-recipes-table-and-linked-lists/smoke.sh` runs both smokes).
- [x] Python text (CLI, TUI): through `format_comparison`; `tests/test_hanoicli.py`
  updated. Gates: `format.sh`, `type-check.sh` clean; pytest 157 passed.
- [ ] Rust: `rust/hanoigame/src/recipe.rs`, `hanoi-cli`, `hanoi-gui` (wxDragon),
  `hanoi-egui`, Tauri, `hanoigame-uniffi`.
- [ ] C++: `cpp/src/recipe.hpp`, ImGui `main.cpp`, wx `hanoiwx.cpp`.
- [ ] Android: `engine-kotlin` `Compare.kt`, the testkit contract and its golden
  `compare-recipes.transcript`, the app's compare dialog.
