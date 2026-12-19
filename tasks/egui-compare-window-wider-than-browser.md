# egui: the Compare recipes window is wider than the browser

**Status:** in progress (overnight batch, authorized to commit unsigned on the branch
`egui-compare-window-wider-than-browser`; William Emerison Six <billsix@gmail.com>,
2026-12-19)

**Priority:** 3

**Difficulty:** 3

**Created:** 2026-12-19 (William Emerison Six <billsix@gmail.com>)

## BLUF

In the egui front-end, at least in the web build, Recipes → "Compare recipes…" opens a
window wider than the browser's page, so part of it cannot be seen. Done = the window
never extends past the area egui draws in, at any page width, with every part of the
comparison still reachable, and the egui gates (`make check-egui`, `make format`) pass.

## The request (2026-12-19, the maintainer's words)

> For egui at least in the webpage, when comparing recipes, the subwindow that opens up
> is way too wide; it takes up wider than the web browser is. Make a task to fix that

## Context

- Read first: `CLAUDE.md` (the Rust section), `tasks/reference/ui-design-principles.md`,
  `tasks/reference/feature-spec.md` §4.12 (Compare), and the Rust standard, the
  rust-coding-standard.md reference doc of github.com/billsix/runClaudeInContainer.
- The code is all in `rust/hanoi-egui/src/main.rs` (egui and eframe pinned at 0.29.1):
  - the window: the block commented "Compare (feature-spec §4.12)" in the app's
    `update`, an `egui::Window::new("Compare recipes")` with no width limit, no anchor
    and no horizontal scroll;
  - `show_comparison`: a `horizontal_top` holding the comparison body and, to its right,
    the "Variables" column (the binding grid, the role legend and the rebinding);
  - `show_comparison_body`: the heading, the renaming grid, the two move lists as one
    grid in a vertical `ScrollArea` (`max_height(240.0)`), the renamed step and the
    summary.
- Why it is too wide, as read from the code and not yet measured: an egui window grows
  to fit its content. Labels inside a horizontal layout do not wrap, each grid is as
  wide as its widest cell (a move-list cell is a whole line of coloured text), and the
  two columns sit side by side, so the window's width is the sum of both columns'
  longest lines. Nothing ties that to the screen.
- The wx front-end's Compare dialog (`rust/hanoi-gui/src/main.rs`) and the other ports
  are not part of this report.
- Gates: `cd rust && make check-egui` (the egui crate is its own workspace),
  `make format`; the web build is `make egui-web` (needs a `USE_WASM` image).

## Plan

1. Reproduce: run the native egui app under Xvfb in a small window (the size of a narrow
   browser page) with two saved recipes, open Compare, and take a screenshot.
2. Limit the window to the screen: a maximum width from `ctx.screen_rect()`, and content
   that wraps or scrolls inside it.
3. When the page is too narrow for the two columns side by side, put the Variables
   column under the body.
4. Screenshot again at a narrow and a wide size; run the gates.

## Open questions

1. Should a narrow page get a horizontal scroll bar, or should the layout change so that
   no scroll bar is needed?
2. Should the other egui windows (How to Play, the win window, New Game, the rebinding
   detail) get the same limit in this task?
3. Is a screenshot of the native build under Xvfb at a browser-sized window enough
   evidence, given that no browser is available in the sandbox?
