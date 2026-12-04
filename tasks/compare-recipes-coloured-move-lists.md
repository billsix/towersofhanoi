# Compare recipes: colour the peg numbers in the two move lists again

**Status:** ready (questions answered 2026-12-04)

**Priority:** 2

**Difficulty:** 5

**Created:** 2026-12-04 (William Emerison Six <billsix@gmail.com>)

**Follows:** `tasks/compare-recipes-table-and-linked-lists.md`

## BLUF

The table-and-linked-lists comparison (`tasks/compare-recipes-table-and-linked-lists.md`)
made the two recipes' moves plain-text lists, and the peg numbers lost their colours.
The maintainer looked at the wxPython dialog and wants the colours back: "that's very
important" (William Emerison Six <billsix@gmail.com>, 2026-12-04). A text view in place
of the lists is acceptable if lists cannot carry colour. Done means every front-end's
move lists (or text) colour each peg number by its colour label again, with the
renaming table and the selected-step line as they are now.

## Context

- **What the colours mean** (`tasks/reference/feature-spec.md` §4.12): a peg number in
  the first recipe's column has its own colour; in the second recipe's column it has
  the colour of the first-recipe peg that renames to it, so a peg and its image share a
  colour. `Comparison.colour_of(peg, renamed)` in each engine computes it.
- **Before** the parent task, `comparison_segments` gave each move cell as coloured
  segments (`"3: "`, `"2"` coloured, `" -> "`, `"3"` coloured), and every GUI drew them
  in one rich text view. **Now** `comparison_list(comparison, second)` returns plain
  strings (`"3: 2 -> 3"`, `"  *"` on a differing step), because a `wx.ListBox` row is a
  single plain string. The renaming table (`renaming_rows`) and the step line
  (`renamed_step_segments`) still carry colour.
- The spec text the parent task wrote says the move lists are plain text "like the
  rebinding lists"; that sentence changes with this task.
- Where the lists are now:
  - wxPython `python/src/hanoigame/hanoigui.py` `_show_compare_dialog`: two
    `wx.ListBox`es linked by `_link_lists`.
  - Python GL `hanoigl.py`: one two-column ImGui table of `selectable` rows.
  - Rust wxDragon `rust/hanoi-gui/src/main.rs` `show_compare_dialog`: ONE two-column
    `ListBox` (wxDragon's `ListBox` cannot read or set a scroll position).
  - Rust egui `rust/hanoi-egui/src/main.rs` `show_comparison`: a selectable grid.
  - Tauri `rust/tauri/frontend/main.js` `showCompareDialog`: an HTML table.
  - C++ ImGui `cpp/main.cpp` `draw_compare_modal`; C++ wx `cpp/hanoiwx.cpp`
    `show_compare_dialog` (two linked `wxListBox`es).
  - Android `MainActivity.kt` `showComparison`: a `TableLayout`.

## Options per widget (my survey; nothing tried yet)

- **Engine:** add a segments version of each list row, e.g.
  `comparison_list_segments(comparison, second) -> list[list[Segment]]`, in all four
  engines (Python, Rust, C++, Kotlin), plus the uniffi and Android API fields. The
  plain `comparison_list` stays for `format_comparison`.
- **wx (Python and C++):** `wx.ListBox` cannot colour part of a row. Candidates:
  (a) `wx.html.SimpleHtmlListBox`: rows as HTML with `<font color>`; it is a
  `wx.VListBox`, so selection and `GetVisibleBegin`/`ScrollToRow` exist for the linking.
  (b) an owner-drawn `wx.VListBox` (`OnDrawItem` draws each segment in its colour).
  (c) back to one rich `wx.TextCtrl` with the two columns as text, and the selected
  step marked by a highlight colour (no list widgets).
- **wxDragon (Rust):** whether it binds `HtmlListBox`/`VListBox` is unchecked; if not,
  (c) is the fallback.
- **ImGui (Python GL, C++), egui, Tauri, Android:** each can colour inside a table cell
  directly (coloured text runs, `<strong style=color>` spans, `SpannableString`), so the
  table stays and only the cells change.

## Decisions

1. **Scope: all front-ends**: wxPython, Python GL, Rust wxDragon, egui, Tauri, C++
   ImGui, C++ wx, Android (William Emerison Six <billsix@gmail.com>, 2026-12-04).
2. **wx widget: (a) `wx.html.SimpleHtmlListBox`** (William Emerison Six
   <billsix@gmail.com>, 2026-12-04): rows as HTML with coloured peg numbers, keeping
   the two linked lists. Where a binding lacks it (check wxDragon first), fall back to
   (c), one rich text view with the selected step highlighted, and record why.

## Plan

1. Engine `comparison_list_segments` in Python (doctest), then Rust, C++, Kotlin, uniffi
   and the Android API; spec §4.12 updated.
2. wxPython first; the maintainer checks it on a display.
3. The other front-ends, each with its gates.

## Progress

- [x] Python: `comparison_list_segments` (doctest); wxPython lists are
  `wx.html.SimpleHtmlListBox` (`segments_html`, `_link_lists` takes either list
  kind); `gui_smoke.py` checks the HTML rows. Python GL colours the table cells over
  an empty full-row selectable. Gates: 159 passed, both smokes OK.
- [x] Rust: engine function with doctest. **wxDragon 0.9.23 has no `HtmlListBox` or
  `VListBox`** (its `widgets/` list, checked 2026-12-04), so per decision 2 the move
  columns are one rich `TextCtrl`: a click on a line selects that step, which is
  drawn on the highlight colour. egui: a coloured `LayoutJob` per selectable cell.
  Tauri: cells arrive as segments. uniffi: `first_moves`/`second_moves` are segment
  rows. `rust-gates.sh` exit 0.
- [x] C++: engine function plus doctest; ImGui cells drawn over an empty selectable;
  wx lists are `wxSimpleHtmlListBox`, `link_lists` a template over both list kinds.
  `cpp-gates.sh` exit 0.
- [ ] Android: Kotlin `comparisonListSegments`, the API field types, the Rust mapping,
  the contract test, and coloured table cells (edits made; image build and
  `make test`/`lint` pending).
- [x] Spec §4.12 and checklist row 23 updated.
- [ ] On-display checks (maintainer): every wx dialog, egui, Tauri, ImGui, Android.
