# Upgrade gacalc to 0.2.0, and look through the Python for what should change with it

**Status:** in progress

**Priority:** 2

**Difficulty:** 3

**Created:** 2026-12-23 (William Emerison Six <billsix@gmail.com>)

## BLUF

`python/requirements.txt` pin gacalc 0.1.1; the newest on PyPI is 0.2.0 (2026-12-22).
Done means the pin is 0.2.0, the Python that uses gacalc has been read against the
changes, and the checks pass.

## Context (read first)

- The changes: `CHANGELOG.md` in github.com/billsix/geometricalgebra, "[0.2.0]".
- The ones most likely to matter: `G.from_real(x)` returns a `Scalar`, and
  `G.from_real(s) * e_1` is now the way to write a symbolic coefficient; `to_matrix`
  raises for a function that is not a map of vectors; `Odd_3` is `Odd`; comparisons of
  floats use a tolerance; the package ships its types (`py.typed`).
- Change gacalc's pin only. Moving the other packages too would hide the cause of a
  break.
