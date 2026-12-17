# Compare Recipes: show the rebinding of the variables I, T, G

**Status:** proposed — needs go-ahead

**Priority:** 5

**Difficulty:** 4

**Created:** 2026-12-17 (William Emerison Six <billsix@gmail.com>)

## BLUF

Compare Recipes shows, to the right of the comparison, a Variables table giving each
recipe's peg for I, T and G. The maintainer also wants to see how the variables are
rebound, written like `I -> I, T -> G, G -> T`. Done means the meaning is settled
(question 1), the spec's §4.12 says what is shown, and every front-end shows it.

## Context

- The request (William Emerison Six <billsix@gmail.com>, 2026-12-17): "for the
  comparisons of recipes, I like how it shows ITG next to the right of the comparisons.
  But I'd also like to see the variable rebindings there too, like i -> i, t->g, g->t".
- What is shown today: `tasks/reference/feature-spec.md` §4.12. The renaming maps the
  first recipe's start peg to the second's start, goal to goal and third to third
  (`recipe.peg_renaming`), so it always takes each role to the same role. Read in roles,
  a same-disc-count comparison is always `I -> I, T -> T, G -> G`.
- A worked pair: 'a' solves peg 1 to peg 3 (I = 1, T = 2, G = 3) and 'b' solves peg 1 to
  peg 2 (I = 1, T = 3, G = 2). The renaming is peg 1 -> 1, 2 -> 3, 3 -> 2. Written in
  'a''s letters, peg 2 (a's T) goes to peg 3 (a's G) and peg 3 (a's G) to peg 2 (a's T):
  `I -> I, T -> G, G -> T`, the request's example.
- The book teaches this relabelling: `docs/source/byhand*.rst`. The open task
  `tasks/variables-i-t-g-in-recipe-and-rebinding-views.md` decides the variables for the
  recipe view and the rebinding view; the parked
  `tasks/compare-recipes-of-n-and-n-plus-1.md` is the comparison in which the roles
  really do change between halves (an N+1 solve moves N discs from I to T first).

## Open questions

1. Which rebinding should the comparison show? (a) The renaming written in the first
   recipe's letters: each row says which of its variables a peg is and which variable
   the peg it becomes is, giving `I -> I, T -> G, G -> T` for 'a' (1 to 3) against 'b'
   (1 to 2), and `I -> I, T -> T, G -> G` when both share start and goal. (b) Each
   recipe as a relabelling of the 1-to-3 recipe (I = 1, T = 2, G = 3): 'a' shows
   `I -> I, T -> T, G -> G` and 'b' shows `I -> I, T -> G, G -> T`. (c) Something else:
   say what. Recommended: (a), since it reads the renaming the comparison already
   computes in the variables beside it.
