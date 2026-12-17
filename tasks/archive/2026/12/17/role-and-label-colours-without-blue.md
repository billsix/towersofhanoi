# A role and label palette without blue, readable on a selected row

**Done:** 2026-12-17 (asked for by William Emerison Six <billsix@gmail.com>)

## What was asked

> in the wx guis, when there is a list, the item selected is blue. so, for the ITF blue
> red yellow, come up with a different color scheme, but specifically get rid of the
> blue. I want it to be that even if a row is highlighted, that it's easy to see.

## The palette

Labels 1, 2, 3 (and the roles I, T, G) are now green `#008662`, orange `#AD7700` and
purple `#A36186`, darker shades of the Okabe–Ito colour-blind-safe set. They replaced
blue, yellow and red. Contrast, measured by WCAG ratio with the task's `contrast.py`:

| Colour | On white | On the selected row `#E4E4E4` | On the board, top / bottom |
| -- | -- | -- | -- |
| green | 4.58 | 3.60 | 2.72 / 3.80 |
| orange | 3.88 | 3.05 | 3.21 / 4.49 |
| purple | 4.55 | 3.58 | 2.73 / 3.83 |

No three hues stay readable on GTK's blue highlight (`#3584e4`): the old blue and red
measured about 1.0 there. So the lists that carry these colours draw their selected row
pale (`#E4E4E4`) with dark plain text, and the peg numbers keep their colours on it.
Terminals use their nearest colours: green, yellow and magenta (bold ANSI 32, 33, 35).

## What changed

- Python: `board_renderers.LABEL_COLOURS` (with `SELECTED_ROW_BACKGROUND` and
  `SELECTED_ROW_TEXT`), `hanoigl.LABEL_COLOURS`, the curses pairs (`COLOR_GREEN`,
  `COLOR_MAGENTA`, `PAIR_GREEN`, `PAIR_MAGENTA`) and `hanoicli.ANSI_BY_COLOUR`. The wx
  compare lists are a `ColouredHtmlListBox`, whose `GetSelectedTextColour` keeps a label
  colour and turns plain text dark.
- C++: `kLabelColours` and a `ColouredHtmlListBox` in `cpp/hanoiwx.cpp`; `kLabelColors`
  in `cpp/main.cpp`.
- Rust: the crate's curses colour constants, the TUI's `peg_fg`, the CLI's ANSI codes,
  the wx, egui and Tauri label colours. The wx compare view's selected line is pale with
  dark plain text; so is the Tauri compare table's selected row.
- Android: `label_1..3` in `values/colors.xml`; the night-theme override was removed, as
  one palette reads in both themes. The compare rows use `bg_compare_row` and
  `compare_row_text`, pale with dark text when selected.
- `tasks/reference/feature-spec.md` §3 names the palette; §4.12 and §6.1 follow it.

## Decisions

The maintainer took the recommendations (William Emerison Six <billsix@gmail.com>,
2026-12-17).

1. The new palette replaces blue, yellow, red everywhere: the board's peg labels and the
   comparison's roles, in every front-end of all four languages, since one palette
   serves both by design.
2. The coloured lists in the wx GUIs draw their selected row on a pale neutral
   background instead of the system's blue highlight; other lists keep the system
   highlight.

## Checks

This task's work shares its commit with
`tasks/archive/2026/12/17/compare-recipes-show-the-variable-rebinding.md`: both change
the same Compare dialogs, often the same lines.

- The Python wx Compare dialog under Xvfb, before and after, with the task's
  `shoot_compare.py` (removed at archive; it is in the work commit): before, the
  selected row was blue and its blue and red numbers vanished; after, the row is pale
  and all three colours read.
- Python: format, `ty`, pytest (169 passed). Rust: format, check, tests, egui and Tauri
  checks, Deno. C++: format, build of all three targets, tests (30 passed).
- Android: `make test` (both engines' JVM tests and the shared golden transcripts),
  `make build` (both flavours' APKs), `make lint` and `make check-rust` (the UniFFI
  wrapper: rustfmt, clippy, tests) pass.
- Not seen: the C++ and Rust wx dialogs, the ImGui and egui GUIs and the Android app
  were built but not screenshotted.
