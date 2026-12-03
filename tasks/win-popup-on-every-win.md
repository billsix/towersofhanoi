# A win pop-up on every win, in every GUI

**Status:** ready — question answered 2026-12-03

**Priority:** 2

**Difficulty:** 5

**Created:** 2026-12-03 (William Emerison Six <billsix@gmail.com>)

## BLUF

The maintainer won a game in the Tauri app and got a pop-up; he started a New Game (a
different start and goal peg), won again, and got **no** pop-up. He wants a pop-up on
**every** win, in every UI, so the player always knows they finished what they set out
to do. This is a change of design, not a Tauri bug: the spec makes the pop-up a
first-win-only thing on purpose. Done = the spec and the UX doc (both reference docs,
updated as part of this task) say "a pop-up on every win", every GUI shows one on every
win (including after New Game, with any start/goal peg), and the text UIs are confirmed
to announce every win.

## Context

- **Why it happens (verified in code, 2026-12-03):** `rust/tauri/frontend/main.js`
  `render()` keeps a session latch `wonOnce`; the modal (`showWinTeaching`) opens only
  when `firstWin` is true. Later wins only change the status line ("later wins are the
  status line below, and the save is offered at New Game").
- **That is the documented design:**
  `tasks/reference/win-celebration-and-recipe-discovery-ux.md`, "Graphical UIs": "First
  win → a teaching modal", "Later wins → a lightweight status line only, no window". The
  reason given: a winning **relabelled** move or recipe **apply** opens the rebinding
  view (spec §4.8), and a celebration modal at the same moment gave two windows
  competing for attention. The spec repeats it in `tasks/reference/feature-spec.md`
  §4.9.
- **Which UIs are affected:** the UX doc lists the GUIs that follow the first-win-only
  rule: wx (Python `hanoigui.py` `_won_once`, Rust `hanoi-gui`, C++ `hanoiwx.cpp`),
  Python `hanoigl.py` (`won_once`), egui, the C++ ImGui app, the Tauri webview, and
  presumably Android (check). The text UIs (Python `hanoicli.py`, `hanoigame.py` curses,
  Rust cli/tui) already print the celebration on every win (`won_before` only gates the
  recipe teaching); confirm each.
- The maintainer only checked Tauri; check every GUI rather than assume.
- What stays: the **recipe teaching** text appears on the first win only (its point is
  to teach once); the **save offer** stays at the New Game boundary (GUIs) and inline
  (text UIs). Only the "you solved it" pop-up becomes every-win. Wording comes from the
  shared `presenter.format_win_celebration` (and its ports) with `first_win=False` for
  later wins.

## Plan

1. Spec §4.9 and the UX doc: every win shows a pop-up; record the reversal and the
   reason (the maintainer, 2026-12-03: "It always should do that, to let me know I
   completed what I was trying to do").
2. Python oracle GUIs (wx, gl), then Rust (wx, egui, Tauri), C++ (wx, ImGui), Android.
3. Per GUI, check by hand or under Xvfb with a screenshot: win, New Game with another
   start/goal, win again → pop-up both times; a relabelled winning move → the rebinding
   view and the pop-up do not fight (see question 1).
4. Each language's tests and format gate.

## Decisions

1. **In sequence** (William Emerison Six <billsix@gmail.com>, 2026-12-03): on a win from
   a relabelled move or a recipe apply, the rebinding view shows first and the win
   pop-up opens when it closes, as the text UIs show them in order.
2. **Update the reference docs on completion** (William Emerison Six
   <billsix@gmail.com>, 2026-12-03): before archiving, rewrite
   `tasks/reference/win-celebration-and-recipe-discovery-ux.md` to the new design (a
   pop-up on every win, the in-sequence rule for relabelled/apply wins, the recipe
   teaching still first-win-only, the reversal and its reason) and keep
   `tasks/reference/feature-spec.md` §4.9 in step with it. Part of "done".
