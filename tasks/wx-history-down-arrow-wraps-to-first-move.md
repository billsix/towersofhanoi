# wx: Down onto the last move in the history list jumps back to the first

**Status:** proposed — needs go-ahead

**Priority:** 3

**Difficulty:** 2

**Created:** 2026-12-17 (William Emerison Six <billsix@gmail.com>)

## BLUF

In the wx GUIs, Up and Down step through the move-history list, each step showing the
board after that move, but Down onto the last move puts the selection back at the first
move. Find out why, fix it in every front-end that has it, and add a check. Done means
Down reaches the last move and stays there, in each wx GUI.

## Context

- The request (William Emerison Six <billsix@gmail.com>, 2026-12-17): "when replaying
  the list, at least in wx, pressing up and down works except for pressing down to the
  last element, it skips back to the first. investigate why, and fix it."
- The list is the always-visible move history (`tasks/reference/feature-spec.md`, the
  history panel; `python/src/hanoigame/hanoigui.py` `_build_history_panel`). Selecting a
  row reviews the board after that move; selecting the last row means the live game.
- The likely cause, read from the code and not yet reproduced: in
  `python/src/hanoigame/hanoigui.py` `_on_history_select`, the last row sets
  `_review_count = None` (live), then `_refresh` calls `_update_history`, which refills
  the list with `Set(...)`, clearing the selection, and reselects a row only while
  reviewing. With no selection the next Down starts again from the first row. The C++
  (`cpp/hanoiwx.cpp`, `update_history`: `Clear()` then `SetSelection` only when
  `review_count_ > 0`) and Rust (`rust/hanoi-gui/src/main.rs`: `clear()` then
  `set_selection` only in review) wx GUIs have the same shape.

## Plan

1. Reproduce under Xvfb with `xdotool` (Python, then C++ and Rust wx): a three-disc
   game, focus the history list, press Down to the end, read the selection.
2. Fix it: when the board shows the live game, keep the last row selected (question 1).
   Refill the list only when its moves changed, or reselect after refilling.
3. Check the other GUIs' history lists (ImGui, egui, Tauri, Android) for the same jump.
4. Add a test of the selection rule where the code allows one without a display.

## Open questions

1. When the board shows the live game, should the history list keep its last move
   selected? Recommended: yes, so the selected row always names the move the board
   shows. The alternative is to keep the selection only when the student arrowed onto
   the last row, and show no selection after a new move.
