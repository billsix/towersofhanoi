# Colour the text front-ends the way the GUIs do

**Status:** in progress (go-ahead 2026-12-16)

**Priority:** 3

**Difficulty:** 4

**Created:** 2026-12-16 (William Emerison Six <billsix@gmail.com>)

## What was asked

> also, for hanoi, take a look at all the command line applications - they need to have
> the color coding like the GUI ones do, especially for comparing recipes. make a task,
> commit unsigned, do the work, commit unsigned, archive, commit unsigned. I noticed it
> on the rust one CLI, look at all of them and fix them

## BLUF

The GUIs colour the board's peg labels by label and every peg number in a recipe
comparison by its role (I blue, T yellow, G red; `tasks/reference/feature-spec.md` §3
and §4.12). The text front-ends do less: the two CLIs (Python `hanoi-cli`, Rust
`hanoi-cli`) colour nothing, and the two TUIs (Python curses `hanoi`, Rust ratatui
`hanoi`) colour only the board's label rows. Done means all four colour the board labels
and the comparison as the GUIs do, from shared segment helpers in each language's
library, with plain text when the output is not a terminal.

## Context

- The comparison's coloured pieces already exist: `recipe.renaming_rows`,
  `recipe.binding_rows` and `recipe.comparison_list_segments` (Python
  `python/src/hanoigame/recipe.py`, Rust `rust/hanoigame/src/recipe.rs`) return segments
  `(text, colour)`, colour 0 plain and 1–3 the label palette. `recipe.format_comparison`
  joins them into plain lines, which is all a text UI gets from `engine.dispatch` today.
- The board: `presenter.render` returns plain lines; the TUIs rebuild the label rows to
  colour them (`presenter.peg_color`).
- The feature spec (§4.12) says a text UI prints `format_comparison` and "there the
  letters are their own marker"; this task changes that.
- Text front-ends: Python `python/src/hanoigame/hanoicli.py` and `hanoigame.py`; Rust
  `rust/hanoi-cli/src/main.rs` and `rust/hanoi/src/main.rs`. C++ has no text front-end;
  the bash demos are scripts, not the game.

## Decisions

The maintainer asked for the work to be done without further questions; the agent made
these choices, for him to review here.

1. **One coloured form per output, in the library.** `recipe.format_comparison_segments`
   returns the comparison's lines as segments and `format_comparison` joins them, so the
   plain and coloured texts cannot drift. `presenter.render_segments` does the same for
   the board, colouring each label digit by its label (the reference `1 2 3` row by the
   default label).
2. **`DispatchResult` carries the coloured lines** beside the plain ones (`segments`,
   empty unless a command has a coloured form, today only `compare`), so a front-end
   never calls `compare` itself.
3. **The palette is the GUIs': colour 1 blue, 2 yellow, 3 red.** In a terminal those are
   the ANSI colours 34, 33 and 31, bold, so they read on light and dark backgrounds.
4. **A CLI colours only a terminal:** ANSI codes only when its output is a TTY, `TERM`
   is not `dumb` and `NO_COLOR` is unset (https://no-color.org). Piped output and the
   tests stay plain text.
5. **The TUIs colour the comparison in their message area** with the colour pairs they
   already use for the labels.
6. **What the GUIs do not colour stays plain** (the recipe view, the rebinding table,
   the move history), so the text front-ends match the GUIs, not exceed them.
