# wx: Down onto the last move in the history list jumped back to the first

**Done:** 2026-12-17 (asked for by William Emerison Six <billsix@gmail.com>)

## What was asked

> when replaying the list, at least in wx, pressing up and down works except for
> pressing down to the last element, it skips back to the first. investigate why, and
> fix it.

## Cause

Selecting a row of the move-history list reviews the board after that move; the last row
means the live game, so it ends review. The handler then refreshes the frame, and the
history refresh refilled the list (`Set` in Python, `Clear` and `Append` in C++, `clear`
and `append` in Rust), which drops the selection, and put a selection back only while
reviewing. With no row selected, the next Down started again from the first row. All
three wx GUIs had the same shape: `python/src/hanoigame/hanoigui.py` `_update_history`,
`cpp/hanoiwx.cpp` `update_history`, `rust/hanoi-gui/src/main.rs` `update_history`.

## What changed

The history refresh now always selects the move the board shows: the reviewed move, or
the last move in the live game (decision below), so Up and Down step on from it and the
newest move is in view after each move. The ImGui (Python and C++), egui and Tauri GUIs
step through the history by click only, with no arrow keys, so they never had the jump.

## Decisions

1. While the board shows the live game, the history list keeps its last move selected,
   so the selected row always names the move the board shows (the maintainer took the
   recommendation, William Emerison Six <billsix@gmail.com>, 2026-12-17).

## Checks

- Reproduced in the Python wx GUI under Xvfb with
  `tasks/adhoc/wx-history-down-arrow-wraps-to-first-move/arrow_through_history.py`
  (removed at archive; it is in this task's work commit). After three moves it selects
  rows 0, 1 and 2 as Down does, sending the list's selection event. Before the fix the
  third choice left the selection at -1 (none); after it, row 2 stays selected, and the
  live game shows row 2 selected from the start. Keys sent with `xdotool` never reached
  the list under Xvfb, so the script sends the event a key produces.
- Python gates (format, `ty`, pytest), the C++ build of `hanoi-wx` (wxWidgets 3.2) and
  `cargo check -p hanoi-gui` pass.
