# Compare recipes: drop the middle column, show the renaming as a table, linked lists in every GUI

**Status:** proposed — needs go-ahead (open questions)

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

## Open questions

1. With the middle column gone, a row compares the second recipe's move with the first
   recipe's move under the renaming, but shows the first recipe's move unrenamed. Should
   the `*` stay (marking rows that differ under the renaming), and should the selected
   row show its renamed form somewhere (a tooltip, or a line under the lists)?
   Recommendation: keep the `*`, and show the selected row's renamed move under the
   lists.
2. Text front-ends: drop the middle column there too, keeping one shared
   `format_comparison`? Recommendation: yes.
3. "All GUIs" includes the Python GL front-end and Android? Recommendation: yes, both
   carry a compare view today.
