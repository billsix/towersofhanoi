# Compare a recipe for N discs with one for N+1

**Status:** parked

**Priority:** 8

**Difficulty:** 6

**Created:** 2026-12-03 (William Emerison Six <billsix@gmail.com>), split out of
`tasks/archive/2026/12/03/compare-recipes-side-by-side.md` (Decisions 1).

**Depends on:** `tasks/archive/2026/12/03/compare-recipes-side-by-side.md`.

## BLUF

Extend Compare to two recipes whose disc counts differ by one. An N+1 solve is "the N
solve renamed, move the biggest disc, the N solve renamed again", so Compare would show
the smaller recipe twice against the bigger one, with a mapping for each half and the
big-disc move marked between them. Done = spec, Python oracle and every front-end show
it, as in the same-N task. Parked by the maintainer on 2026-12-03 until same-N Compare
exists.

## Context

- Same-N Compare (the task above) gives the mapping rule, colours and layout to reuse.
- Book chapters `docs/source/byhand*` teach exactly this N → N+1 step; the comparison
  should use their wording.
