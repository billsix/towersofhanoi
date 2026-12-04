# Compare recipes: teach the pegs as variables I, T, G bound to peg numbers

**Status:** proposed — needs go-ahead (open questions for the maintainer; not before
the coloured-lists task is done)

**Priority:** 5

**Difficulty:** 6

**Created:** 2026-12-04 (William Emerison Six <billsix@gmail.com>)

**Depends on:** `tasks/compare-recipes-coloured-move-lists.md` (the colours this builds
on)

## BLUF

In the comparison, show each peg by its role as a symbol: **I** (initial), **T**
(temporary), **G** (goal). Each symbol keeps its colour, so the comparison teaches that a
recipe is written over variables and that a solve from particular pegs binds those
variables to peg numbers (for example I = 2, T = 3, G = 1). The maintainer asked for it
to be written down now and done after the coloured move lists (William Emerison Six
<billsix@gmail.com>, 2026-12-04). Done means the open questions are answered and §4.12
of `tasks/reference/feature-spec.md` says how the symbols and the bindings appear.

## Context

- **The idea as I understand it** (to be confirmed, question 1): a recipe's moves read
  the same in every solve once written in roles: `1: I -> T`, `2: I -> G`,
  `3: T -> G`. The peg numbers are values bound to I, T and G. The renaming table that
  the comparison shows today (`peg 1 -> peg 2`, ...) then becomes two binding tables,
  one per recipe (`I = 1, T = 2, G = 3` and `I = 2, T = 3, G = 1`), and the two
  recipes' moves, written in symbols, are the same list.
- The roles follow from data the comparison already has: each `Recipe` stores its
  `start_peg` and `goal_peg`, and the third peg is `6 - start - goal`
  (`peg_renaming` in `python/src/hanoigame/recipe.py`). Today's colour label of a peg
  (`Comparison.colour_of`) is already its role: colour 1 is the first recipe's start
  peg and its image, and so on, when the first recipe goes from peg 1 to peg 3.
- The project already has a different "label" idea: the six peg **labellings**
  (`presenter.py`, feature-spec §4.3), where the learner renames the physical pegs. The
  symbols here are roles of a recipe, not a labelling of the board. The two must not be
  confused in the UI or the book (question 5).
- The book (`docs/`, `byhand1..5`) teaches "solve small, relabel, replay"; the
  variables framing may belong there too (question 6).
- The comparison widgets after the parent tasks: `tasks/compare-recipes-coloured-move-lists.md`
  "Context" lists every front-end's compare view.

## Open questions

1. Is the reading in "Context" right: the moves are shown in symbols, and the peg
   numbers appear only as each recipe's bindings?
2. Which letters: I, T, G (initial, temporary, goal) as you wrote, or another set (S, A,
   G; source, auxiliary, goal)?
3. Do the symbols replace the numbers in the compare view, or sit beside them (for
   example `1: I -> T  (2 -> 3)`), or is there a toggle between numbers and symbols?
4. Where else should symbols appear: only Compare Recipes, or also the recipe view and
   the rebinding view (§4.8)?
5. How should the UI tell roles (I, T, G) apart from the board labels (1, 2, 3 under a
   relabelling), so a learner does not mix them up?
6. Should the book or the workbook teach the variables framing too, or is this a GUI
   feature only?
7. Text front-ends (CLI, TUI): should `compare` print the symbol form, and with which
   colours or markers where there is no colour?
8. Colours: does I keep today's colour 1 (blue), T colour 2 (yellow), G colour 3 (red),
   in every comparison, whatever the first recipe's start and goal pegs are?

## Plan

To be written once the questions are answered.
