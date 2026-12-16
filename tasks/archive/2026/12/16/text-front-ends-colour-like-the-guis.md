# Colour the text front-ends the way the GUIs do

**Done:** 2026-12-16 (asked for by William Emerison Six <billsix@gmail.com>)

## What was asked

> also, for hanoi, take a look at all the command line applications - they need to have
> the color coding like the GUI ones do, especially for comparing recipes. make a task,
> commit unsigned, do the work, commit unsigned, archive, commit unsigned. I noticed it
> on the rust one CLI, look at all of them and fix them

## What was found

The GUIs colour the board's peg labels by label and every peg number in a recipe
comparison by its role (I blue, T yellow, G red; `tasks/reference/feature-spec.md` §3
and §4.12). Of the four text front-ends, the two CLIs (Python `hanoi-cli`, Rust
`hanoi-cli`) coloured nothing, and the two TUIs (Python curses `hanoi`, Rust ratatui
`hanoi`) coloured only the board's label rows. A comparison reached every text front-end
as plain lines from `engine.dispatch`. C++ has no text front-end.

## What changed

- **Library, both languages** (`python/src/hanoigame/`, `rust/hanoigame/src/`):
  - `presenter.Segment` (moved from `recipe`, which re-exports it),
    `presenter.colour_label_digits` and `presenter.render_segments`: the board's lines
    with each label digit in its label's colour.
  - `recipe.format_comparison_segments`: the comparison's lines as segments, peg numbers
    coloured by `Comparison.colour_of`; `format_comparison` now joins them, so the plain
    and coloured texts cannot drift.
  - `DispatchResult.segments`: a `compare` command's coloured lines (empty for every
    other command), beside the plain `lines`.
- **CLIs:** `wants_colour` decides once per run: a terminal, `TERM` not `dumb`,
  `NO_COLOR` unset (https://no-color.org). `ansi_line` writes bold ANSI 34, 33, 31 for
  colours 1, 2, 3. The board and a comparison are coloured; piped output and the tests
  are unchanged. The Rust CLI gains `run_with_colour`; `run` stays plain for the tests.
- **TUIs:** the message area and the pager take coloured lines; a coloured line draws
  its peg numbers bold in the label colour and the rest white, so colour 2 (yellow)
  stands apart from the yellow message text.
- **Feature spec:** §4.12 and §6.1 now say a text UI colours the comparison and the
  board labels on a colour terminal.

## Decisions

The maintainer asked for the work without further questions; the agent made these
choices, for him to review.

1. One coloured form per output, in the library, with the plain form derived from it.
2. `DispatchResult` carries the coloured lines, so no front-end calls `compare` itself.
3. The GUIs' palette: blue, yellow, red, bold in a terminal.
4. A CLI colours only a terminal, honouring `TERM=dumb` and `NO_COLOR`.
5. The TUIs colour the comparison with the pairs they already use for the labels.
6. What the GUIs leave plain stays plain (the recipe view, the rebinding table, the move
   history).

## Checks

- Python: `format.sh` and `type-check.sh` clean; `pytest` 168 passed, 2 skipped (with
  `--ignore=src/hanoigame/hanoigl.py`, whose `imgui_bundle` import fails in the current
  image, unrelated). New: doctests for the segment helpers and `ansi_line`, and
  `test_terminal_output_colours_labels_and_compare` (a fake terminal, with and without
  `NO_COLOR`).
- Rust: `cargo fmt`, `cargo check --workspace --all-targets` with no warnings, and
  `cargo test` for `hanoigame`, `hanoi-cli` and `hanoi`: 115 passed. New: doctests for
  the segment helpers and `colour_marks_labels_and_compare_pegs`.
- On a real terminal (tmux, `capture-pane -e`): both CLIs print the board's label row in
  blue, yellow and red; both TUIs show a two-recipe comparison with every peg number in
  its role's colour, in the renaming table, the Variables table and both move columns.
