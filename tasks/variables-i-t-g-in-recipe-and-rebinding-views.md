# Show the variables I, T, G in the recipe view and the rebinding view

**Status:** proposed — needs go-ahead

**Priority:** 6

**Difficulty:** 6

**Created:** 2026-12-04 (William Emerison Six <billsix@gmail.com>)

**Source:** decision 4 of
`tasks/archive/2026/12/04/compare-recipes-pegs-as-variables-i-t-g.md` ("Compare Recipes
only for now; when this task is done, file a follow-up task for the recipe view and the
rebinding view").

## BLUF

Compare Recipes now shows the roles of the pegs as variables: a Variables table to the
right of the comparison gives each recipe's peg for **I** (initial), **T** (temporary)
and **G** (goal), and every peg number is coloured by its role. This task decides
whether the **recipe view** (§4.7, Recipe → View) and the **three-panel rebinding view**
(§4.8, on apply) show the same variables, and how. Done means the open questions are
answered, §4.7 and §4.8 of `tasks/reference/feature-spec.md` say what appears, and every
front-end shows it.

## Context

- What Compare Recipes does now: `tasks/reference/feature-spec.md` §4.12, "The
  variables" and "Colour follows the role". The pieces are in the Python oracle,
  `python/src/hanoigame/recipe.py`: `ROLES`, `ROLE_LEGEND`, `role_pegs(recipe)` (start,
  third, goal), `binding_rows(comparison)` and `Comparison.colour_of`. The Rust, C++ and
  Kotlin engines mirror them (`rust/hanoigame/src/recipe.rs`, `cpp/src/recipe.hpp`,
  `android/engine-kotlin/.../Compare.kt`).
- A recipe stores its `start_peg` and `goal_peg`, so its own binding of I, T and G is
  known in the recipe view without a second recipe.
- The rebinding view (§4.8) is a different idea: the learner's **labelling** of the
  board (`presenter.py`, §4.3), a label-to-peg key over the middle column. The roles are
  letters only, never digits, so the two do not look alike; whether the rebinding view
  should show roles at all is open (question 2).
- The book teaches the variables in `docs/source/byhand2.rst` ("From I to G" and "The
  Variables in the Game").

## Open questions

1. Recipe view: show the recipe's own binding (`I = 1, T = 2, G = 3`) beside its steps,
   with the legend (yes/no)?
2. Rebinding view: (a) show nothing new (the labelling key is already there), or (b) add
   the recipe's binding of I, T, G beside the key?
3. Colours in the recipe view: §4.7 gives the steps no colour today. Should each peg
   number there be coloured by its role, as in the comparison (yes/no)?

## Plan

To be written once the questions are answered.
