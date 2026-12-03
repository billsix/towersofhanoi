# Compare two recipes side by side, with the peg renaming shown

**Status:** proposed — needs go-ahead (open question below)

**Priority:** 3

**Difficulty:** 7

**Created:** 2026-12-03 (William Emerison Six <billsix@gmail.com>)

**Depends on:** `tasks/save-recipes-from-any-start-and-goal.md` (recipes record their
start and goal pegs).

## BLUF

Add a **Compare** action to the recipe menu/list: pick two saved recipes and show their
moves in two columns, with the peg renaming that turns one into the other worked out by
the program, shown as a mapping (e.g. "1 → 2, 2 → 1, 3 → 3"), and the pegs colour coded
so the matching moves are obvious at a glance. Done = the spec has a new §4.x for
Compare, the Python oracle computes the mapping (doctested) and every front-end shows
the comparison, with parity across languages.

## Context

- **Why (the maintainer, 2026-12-03):** two solves of the same tower from different pegs
  are the same recipe with the pegs renamed; side by side, "the obvious pattern and
  renaming" should jump out. This is the teaching point of the whole game
  (`tasks/reference/feature-spec.md` §1: solve small, relabel, replay).
- **Deducing the renaming:** for recipes A (start a, goal b) and B (start c, goal d) of
  the same disc count, the renaming σ is the peg permutation with σ(a) = c, σ(b) = d,
  and the third peg to the third peg. It follows from start and goal alone; then check
  move by move whether σ(A's move i) = B's move i. Two optimal solves match on every
  move; a non-optimal solve shows where it departs (mark those rows).
- **Colour:** the spec says colour follows the **label**, not the physical peg
  (`presenter._PEG_COLOR_BY_LABEL`, `peg_color`). In the comparison, colour each move's
  pegs in column A by A's peg, and in column B by σ of it, so a peg and its image share
  a colour; the mapping line uses the same colours. Text front-ends use the same palette
  as ANSI colours, or `[1]`-style markers where colour is off.
- **Existing pieces to build on:** the rebinding table (`recipe.rebinding`,
  `format_rebinding_table`) already prints a label → physical mapping; the compare
  mapping can share its layout. Recipe list/view code per front-end: spec §4.6 and §4.7
  name the sources.
- Front-ends: Python cli/tui/wx/gl, Rust (library + front-ends), C++ (wx, ImGui), the
  Tauri web UI, Android. Text UIs get a `compare <name> <name>` command (with tab
  completion of recipe names, like `apply`).

## Plan

1. Spec §4.x: what Compare does, sees, the mapping rule, colours, the not-matching rows.
2. Python: `recipe.compare(a, b)` returning σ and per-move match; presenter formatting;
   doctests; the four Python front-ends.
3. Ports, in the same order as the save task.

## Open questions

1. Recipes of **different** disc counts (N and N+1): N+1 is "N renamed, move the big
   disc, N renamed again", so Compare could show the smaller recipe twice against the
   bigger one, with two mappings. Recommendation: do same-N comparison in this task and
   park N vs N+1 as a follow-up task. Agree, or include it now?
