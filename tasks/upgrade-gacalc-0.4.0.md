# Upgrade gacalc to 0.4.0, and use its OpenGL state managers in the 3D board

**Done:** 2026-12-31 (asked for by William Emerison Six <billsix@gmail.com>)

gacalc moved from 0.2.0 to 0.4.0 and PyOpenGL from 3.1.10 to 4.0.0 in
`python/requirements.txt`. The 3D board (`python/src/hanoigame/hanoigl.py`) sets its
OpenGL state through `gacalc.gl.gl_state`, and each of its two shader programs is one
object with its own uniform locations. How the board works now:
`tasks/reference/opengl-color-id-picking.md`.

## Decisions and choices

- **The board takes both patterns,** `gl_state` and one object per program (William
  Emerison Six <billsix@gmail.com>, 2026-12-31; the agent's recommendation).
- **PyOpenGL moved too.** `gl_state`'s parameters are `int`, and PyOpenGL 4 ships the
  type stubs that make its constants `int`. gacalc is tested with 4.0.0.
- **The pin stays plain `gacalc`,** without the `gl` extra: `gl_state` and `matrix_stack`
  need only PyOpenGL and numpy, which the board already has.
- **The index buffer is bound without a block** in `Mesh`, because a vertex array
  remembers its index buffer.
- **Showing the pick buffer no longer clears the board twice:** `draw_board` hands over
  to the pick pass before its own clear.
- `halfway_vector`, also new, does not fit: the board's shader computes its lighting in
  GLSL.

## How it was checked

`make test` (184 pass) and `make type-check`. `tools/gl_smoke.py` under Xvfb. A capture
script (`tasks/adhoc/upgrade-gacalc-0.4.0/capture_board.py`, in git history) saved six
pictures of the board, the ID view among them, and the ID picked at 256 points in each of
three states: identical to the code before the upgrade at every milestone. The board was
not looked at on a real display or on macOS.

## Milestones

1. The board runs on gacalc 0.4.0 and PyOpenGL 4.0.0. Commit: `5f317cb`.
2. `hanoigl.py` sets its state through `gl_state`. Commit: `8ff7577`.
3. Each program has its own object. Commit: `bc99285`.
4. The voice rewrite of this document: the commit that follows them.
