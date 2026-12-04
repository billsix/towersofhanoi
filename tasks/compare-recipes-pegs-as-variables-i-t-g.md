# Compare recipes: teach the pegs as variables I, T, G bound to peg numbers

**Status:** ready (questions answered 2026-12-04) the coloured-lists task is done)

**Priority:** 5

**Difficulty:** 6

**Created:** 2026-12-04 (William Emerison Six <billsix@gmail.com>)

**Depends on:** `tasks/archive/2026/12/04/compare-recipes-coloured-move-lists.md` (the
colours this builds on)

## BLUF

In the comparison, show each peg by its role as a symbol: **I** (initial), **T**
(temporary), **G** (goal). Each symbol keeps its colour, so the comparison teaches that
a recipe is written over variables and that a solve from particular pegs binds those
variables to peg numbers (for example I = 2, T = 3, G = 1). The maintainer asked for it
to be written down now and done after the coloured move lists (William Emerison Six
<billsix@gmail.com>, 2026-12-04). Done means the open questions are answered and §4.12
of `tasks/reference/feature-spec.md` says how the symbols and the bindings appear.

## Context

- **The idea as I understand it** (see Decisions 1 and 3 for what was chosen): a
  recipe's moves read the same in every solve once written in roles: `1: I -> T`,
  `2: I -> G`, `3: T -> G`. The peg numbers are values bound to I, T and G. The renaming
  table that the comparison shows today (`peg 1 -> peg 2`, ...) then becomes two binding
  tables, one per recipe (`I = 1, T = 2, G = 3` and `I = 2, T = 3, G = 1`), and the two
  recipes' moves, written in symbols, are the same list.
- The roles follow from data the comparison already has: each `Recipe` stores its
  `start_peg` and `goal_peg`, and the third peg is `6 - start - goal` (`peg_renaming` in
  `python/src/hanoigame/recipe.py`). Today's colour label of a peg
  (`Comparison.colour_of`) is already its role: colour 1 is the first recipe's start peg
  and its image, and so on, when the first recipe goes from peg 1 to peg 3.
- The project already has a different "label" idea: the six peg **labellings**
  (`presenter.py`, feature-spec §4.3), where the learner renames the physical pegs. The
  symbols here are roles of a recipe, not a labelling of the board. The two must not be
  confused in the UI or the book (question 5).
- The book (`docs/`, `byhand1..5`) teaches "solve small, relabel, replay"; the variables
  framing may belong there too (question 6).
- The comparison widgets after the parent tasks:
  `tasks/archive/2026/12/04/compare-recipes-coloured-move-lists.md` "Context" lists
  every front-end's compare view.

## Decisions

All eight questions answered (William Emerison Six <billsix@gmail.com>, 2026-12-04).

1. **Symbols appear once, to the right of everything:** one binding panel beside the
   comparison, each symbol in its colour, with each recipe's value (`I = 1` beside
   `I = 2`, and so on), so the learner sees that the colours are the variables. The move
   lists keep their (coloured) peg numbers. (The agent's reading of "just once on the
   comparison, with the colors, to the right of everything" together with answer 3.)
2. **Letters: I, T, G** (initial, temporary, goal).
3. **Beside the numbers**, not replacing them and no toggle: the panel of decision 1.
4. **Compare Recipes only for now.** When this task is done, file a follow-up task for
   the recipe view and the rebinding view.
5. **Roles vs board labels** (the agent's recommendation, accepted): roles are only ever
   letters, never digits, and the panel has a one-line legend
   (`I = initial, T = temporary, G = goal`).
6. **The book teaches the framing too**, in whatever form fits (the agent's discretion):
   a short section on reading a recipe as moves over the variables I, T, G, bound to
   pegs by each solve.
7. **Text front-ends:** `compare` (CLI, TUI, `format_comparison`) prints the binding
   panel too; the letters are their own marker where there is no colour.
8. **Colour follows the role** (the agent's recommendation, accepted): I is colour 1
   (blue), T colour 2 (yellow), G colour 3 (red) in every comparison. The move lists'
   peg colours change to match: a peg is coloured by its role in its own recipe, which
   for the second recipe is the same as today's rule (the colour of the first-recipe peg
   that renames to it) and for the first recipe differs only when it does not go from
   peg 1 to peg 3.

## Plan

To be written once the questions are answered.
