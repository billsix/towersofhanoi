# A role and label palette without blue, readable on a selected row

**Status:** proposed — needs go-ahead

**Priority:** 4

**Difficulty:** 5

**Created:** 2026-12-17 (William Emerison Six <billsix@gmail.com>)

## BLUF

The three colours that mark the roles I, T, G in Compare Recipes, and the peg labels 1,
2, 3 on the board, are blue, yellow and red. In the wx GUIs a selected list row is drawn
on the system's blue highlight, so a blue peg number on a selected row nearly vanishes.
Choose a palette with no blue in which every colour stays readable whether its row is
selected or not. Done means the spec names the new palette and every front-end draws it.

## Context

- The request (William Emerison Six <billsix@gmail.com>, 2026-12-17): "in the wx guis,
  when there is a list, the item selected is blue. so, for the ITF blue red yellow, come
  up with a different color scheme, but specifically get rid of the blue. I want it to
  be that even if a row is highlighted, that it's easy to see."
- The palette is one palette used twice, by design: colour 1, 2, 3 mark labels 1, 2, 3
  on the board (`tasks/reference/feature-spec.md` §3, "Colour follows the label") and
  the roles I, T, G in a comparison (§4.12, "Colour follows the role"); the text UIs use
  it too (§6.1).
- Where it is defined, one place per front-end: Python `presenter`
  (`_PEG_COLOR_BY_LABEL`, `peg_color`), `board_renderers.py` (the wx board's label
  colours), `hanoigl.py` (`LABEL_COLOURS`), `hanoicli.py` (`ANSI_BY_COLOUR`) and the
  curses pairs in `hanoigame.py`; Rust `hanoigame` presenter, `hanoi-cli`, `hanoi`
  (`peg_fg`), `hanoi-gui`, `tauri/frontend/` and `hanoi-egui`; C++ `main.cpp` and
  `hanoiwx.cpp`; the Android app's resources. `git grep` for the current RGB values
  finds them all.
- The selected rows that matter are the comparison's linked move lists
  (`wx.html.SimpleHtmlListBox` in Python and C++, one rich text view in Rust/wxDragon).
  GTK's default selection is blue (about `#3584e4`) with white text; macOS and Windows
  use their own accent colour.
- Text alone can't satisfy both backgrounds: a colour dark enough to read on the white
  list is too dark on the blue highlight, and the reverse. Question 2 is about that.
- Colour blindness: dropping blue removes the safest hue; a green beside a red is the
  most common confusion. The Okabe–Ito palette, designed for colour-blind readers,
  without its two blues leaves orange `#E69F00`, bluish green `#009E73`, vermillion
  `#D55E00` and reddish purple `#CC79A7`, a starting point to measure. The letters I, T,
  G stay beside every coloured role, so colour is never the only marker.

## Plan

1. Measure candidate palettes for contrast (WCAG ratio) against the white list
   background, the board's dark background and each platform's selection colour; choose
   three, no blue, distinct for colour-blind readers.
2. Change the palette in the Python oracle and the spec (§3, §4.12, §6.1), then in every
   other front-end. A terminal has fixed ANSI colours; pick the nearest codes.
3. Check by screenshot: a comparison with a selected row in each wx GUI (Xvfb), the
   board, and the text UIs under tmux.

## Open questions

1. Should the new palette replace blue, yellow, red everywhere: the board's peg labels
   and the comparison's roles, in every front-end of all four languages? Recommended:
   yes, since one palette serves both by design, and changing only the comparison would
   make colour 1 mean two things.
2. Should the coloured lists in the wx GUIs also draw their selected row on a pale
   neutral background (say light grey, with a border), instead of the system's blue
   highlight? Recommended: yes, since no three colours read well on both white and a
   saturated blue; other lists keep the system highlight.
