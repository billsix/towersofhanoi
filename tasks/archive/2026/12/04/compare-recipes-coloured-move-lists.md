# Compare recipes: colour the peg numbers in the two move lists again

**Status:** done 2026-12-04

**Created:** 2026-12-04 (William Emerison Six <billsix@gmail.com>)

## What was done

`tasks/archive/2026/12/04/compare-recipes-table-and-linked-lists.md` made the two
recipes' move lists plain text (a `wx.ListBox` row is one plain string), and the peg
numbers lost their colours. The maintainer looked at the wxPython dialog and wanted them
back ("that's very important", William Emerison Six <billsix@gmail.com>, 2026-12-04).
Each engine gained `comparison_list_segments(comparison, second)`: a row per step with
each peg number its own segment, coloured by `Comparison.colour_of`, and a plain `  *`
on a differing step; `comparison_list` joins its texts. Every front-end draws the move
cells from it, and §4.12 of `tasks/reference/feature-spec.md` says the move lists are
coloured.

## Decisions

1. **Scope: all front-ends**: wxPython, Python GL, Rust wxDragon, egui, Tauri, C++
   ImGui, C++ wx, Android (William Emerison Six <billsix@gmail.com>, 2026-12-04).
2. **wx widget: (a) `wx.html.SimpleHtmlListBox`** (William Emerison Six
   <billsix@gmail.com>, 2026-12-04): rows as HTML with coloured peg numbers, keeping the
   two linked lists. Where a binding lacks it (check wxDragon first), fall back to (c),
   one rich text view with the selected step highlighted, and record why.

## Per front-end

- Python (`python/src/hanoigame/`): wxPython's lists are `wx.html.SimpleHtmlListBox`,
  each row HTML from `segments_html`, and `_link_lists` takes either list kind;
  `tools/gui_smoke.py` checks the HTML rows. Python GL draws the coloured cells over an
  empty selectable that spans both columns. Gates: 159 passed, both smokes OK.
- Rust: **wxDragon 0.9.23 has no `HtmlListBox` or `VListBox`** (its `widgets/`, checked
  2026-12-04), so per decision 2 its two move columns are one rich `TextCtrl`: a click
  on a line selects that step, drawn on the highlight colour. egui draws a coloured
  `LayoutJob` in each selectable cell; Tauri receives the cells as segments; uniffi's
  `first_moves`/`second_moves` are segment rows. `rust-gates.sh` exit 0.
- C++: ImGui draws the coloured cells over an empty selectable; wx's lists are
  `wxSimpleHtmlListBox`, and `link_lists` is a template over both list kinds
  (`top_row`/`set_top_row` overloads), so the rebinding view keeps its `wxListBox`.
  `cpp-gates.sh` exit 0.
- Android (commit `829d43b`, with the table port): `comparisonListSegments` in the
  Kotlin engine, the API's `firstMoves`/`secondMoves` as segment rows, the Rust mapping,
  the contract test, and table cells coloured by `coloured()`. `make test` (307 tests)
  and `make lint` pass.

No GUI has been looked at on a display; that check is the maintainer's (every wx dialog,
egui, Tauri, both ImGui front-ends, Android). The gate scripts moved to
`tasks/adhoc/compare-recipes-pegs-as-variables-i-t-g/` for the next compare task.
