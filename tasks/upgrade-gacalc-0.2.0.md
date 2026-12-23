# Upgrade gacalc to 0.2.0, and look through the Python for what should change with it

**Completed:** 2026-12-23, on branch `upgrade-gacalc-0.2.0`

**Created:** 2026-12-23 (William Emerison Six <billsix@gmail.com>)

gacalc went from 0.1.1 to 0.2.0 in `python/requirements.txt`, the only place that pins
it; no other package moved. The changes are in github.com/billsix/geometricalgebra
`CHANGELOG.md`, "[0.2.0]".

**No Python had to change.** The only use is `gacalc.gl.matrix_stack` in
`python/src/hanoigame/hanoigl.py`: identity, `perspective`, `translate`, `rotate_x`,
`rotate_y`, `push_matrix` and `get_current_matrix`. None of those changed. The new
`rotate_around_axis` is not needed, since the camera turns about the x and y axes only,
and there is no vector or symbol for `G.from_real` to matter to.

**Checks, in a new image:** `make test` (184 passed, 2 skipped) and `make type-check`.
Not checked: `make gl` on a real display.
