# wx: the window grows a little on the first moves, then stops

**Status:** proposed — needs go-ahead

**Priority:** 3

**Difficulty:** 4

**Created:** 2026-12-04 (William Emerison Six <billsix@gmail.com>)

## BLUF

In the Python wx front-end, starting a three-disc game and moving the first two discs
makes the main window resize slightly; after a few moves it stops. The maintainer
expects the same in every wx front-end (Python wxPython, C++ `hanoiwx.cpp`, Rust
wxDragon `hanoi-gui`) and wants all of them fixed. Done means the window keeps the size
it opened at (or the size the user gave it) through a whole game in each wx front-end,
checked by measuring the frame size after each move.

## Context

- Every command ends in `_refresh` (`python/src/hanoigame/hanoigui.py`, near line 1385),
  which updates the board, the status bar's move count, the move-history list and its
  header, and the goal line, then calls `self.panel.Layout()` and `self.Layout()`. The
  feedback line under the board is set by `_set_status`; the how-to-move line by
  `_show_move_hint`.
- What changes width in the first moves: the history header (`"0 moves"` → `"1 move"` →
  `"2 moves" · optimal 7 (default 1-2-3 labels)`), the history list's lines
  (`format_move_tally`, `python/src/hanoigame/presenter.py`), the feedback line, and the
  move hint (`"From peg 1: type the to-peg number"` against the longer default).
  Hypothesis, not verified: the main frame's minimum size follows its sizer (the frame
  is built from the shared `ui/hanoi.xrc`, whose loader fits a top-level window to its
  sizer and sets its size hints), so when a label's best width grows past the current
  client width, wxGTK enlarges the window; once the widest text stops changing, so does
  the window.
- Measure before changing anything: under Xvfb, drive moves the way
  `python/tools/gui_smoke.py` drives the app and print `frame.GetSize()` and each
  control's `GetBestSize()` after every move, to see which control's best size moves.
  The same in the C++ and Rust front-ends (`cpp/hanoiwx.cpp`,
  `rust/hanoi-gui/src/main.rs`), which share `ui/hanoi.xrc`.
- Likely fixes, per the measurement: give the growing label a fixed or ellipsizing width
  (`wx.ST_NO_AUTORESIZE` / `wx.ST_ELLIPSIZE_END`), give the history list a fixed min
  width it does not exceed, or stop the frame's min size following its contents.
- Display checks only the maintainer can do (a real wxGTK window under Wayland): note
  them in the done-record.
