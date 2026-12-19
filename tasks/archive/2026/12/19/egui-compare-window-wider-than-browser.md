# egui: the Compare recipes window was wider than the browser

**Done:** 2026-12-19, on the branch `egui-compare-window-wider-than-browser` (overnight
batch, commits unsigned; William Emerison Six <billsix@gmail.com> authorized it and
reported the problem the same day).

## The request (2026-12-19, the maintainer's words)

> For egui at least in the webpage, when comparing recipes, the subwindow that opens up
> is way too wide; it takes up wider than the web browser is. Make a task to fix that

## What was wrong

The Compare window (`rust/hanoi-egui/src/main.rs`) laid the comparison and the Variables
part side by side with nothing limiting its width, and its long lines (the heading and
the renamed step) did not wrap. With two recipes of three discs it needed about 850
points. In a 700-point window the right edge, the Variables part and the close button
were off screen; this was reproduced in the native build under Xvfb.

## What changed

All in `rust/hanoi-egui/src/main.rs`:

- The window's content is limited to the screen's size less `COMPARE_WINDOW_CHROME`
  (margins, frame, title bar, chooser row, scroll bars), never below
  `COMPARE_CONTENT_MIN`, and sits in a scroll area in both directions.
- `show_comparison` returns the width its two parts need side by side. When that is more
  than the limit, the next frame draws Variables under the comparison (`stacked`). The
  width is measured from text laid out without wrapping and from the grids, the same in
  both layouts, so the choice cannot alternate at a width near the limit.
- The Variables part is its own function, `show_comparison_variables`.
- The renamed-step line is one text layout and wraps. The two rules inside the scrolled
  content became gaps, because a separator takes all the width a scroll area offers.
- The chooser row wraps.

`tasks/reference/feature-spec.md` §4.12 states the rule: a GUI's Compare view never
extends past the screen or the browser page.

## Decisions (made by the agent; the maintainer was away)

1. **Change the layout, with scrolling as the last resort.** A scroll bar alone would
   have hidden the Variables part, which the comparison is read against, at every
   ordinary page width.
2. **Only the Compare window.** The other egui windows hold short wrapped text; How to
   Play fits a 420-point screen in the screenshots.
3. **Stack by measured width, not a fixed breakpoint.** Recipe names set the width, so
   no fixed number is right.
4. **The other front-ends were not changed.** The report was about egui; the wx Compare
   dialog (`rust/hanoi-gui/src/main.rs`) and the other ports were not examined.

## Gates (2026-12-19)

- Native build under Xvfb, with a temporary hook that saved two recipes and opened
  Compare (not committed): screenshots at 420, 700, 860 and 1100 points wide. The window
  was inside the screen in all four, stacked in the first three and side by side at
  1100\. The build ran in the sandbox, outside the project container, because the
  `hanoi-rust` image did not exist yet.
- In the `hanoi-rust` image, built that night: `make check-egui` exit 0, `make format`
  exit 0 with no file changed, `make egui-web` exit 0.
- The web build loaded and drew the game in headless Chromium at 700 by 700.

Not verified: the Compare window in a browser. Opening it needs two saved recipes and a
menu click on the canvas, which the headless run did not drive; the layout code is the
same in both builds.
