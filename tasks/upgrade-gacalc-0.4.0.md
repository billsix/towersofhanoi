# Upgrade gacalc to 0.4.0, and use its OpenGL state managers in the 3D board

**Status:** in progress (go-ahead: William Emerison Six <billsix@gmail.com>, 2026-12-31;
gacalc 0.4.0 is on PyPI)

**Priority:** 4

**Difficulty:** 3

**Created:** 2026-12-31 (William Emerison Six <billsix@gmail.com>, who asked for the
upgrade and for a plan of what should change to use the new functionality)

## BLUF

Move the gacalc pin from 0.2.0 to 0.4.0 in `python/requirements.txt` (part A; no source
change expected), then set the OpenGL state of `python/src/hanoigame/hanoigl.py` through
`gacalc.gl.gl_state`, and give each of its two shader programs an object with its own
uniform locations (part B). Done means the tests pass, the board's picture is unchanged,
and picking a disc still works.

## Context (read first)

- gacalc's changes: github.com/billsix/geometricalgebra `CHANGELOG.md`, "[0.3.0]" and
  "[0.4.0]". This project skips 0.3.0, whose one break is in `gacalc.gl.cayley_gl`,
  which nothing here imports.
- `python/CLAUDE.md`, and `tasks/reference/opengl-color-id-picking.md` (the second
  render pass, which draws object IDs into a framebuffer).
- The previous upgrade: `tasks/archive/2026/12/23/upgrade-gacalc-0.2.0.md`.
- The patterns: github.com/billsix/geometricalgebra `tasks/reference/gl-toolkit.md` ("GL
  state is set in context managers", and one object per shader program).

## What 0.4.0 breaks here: nothing found by reading

The one import is `gacalc.gl.matrix_stack`, in `hanoigl.py`. Its functions now raise
`ValueError` when asked to change `modelview` or `modelviewprojection`, which are
computed from the others. This program only reads those two (`get_current_matrix`); it
changes only `projection`, `view` and `model`.

**Trial against 0.4.0's source (2026-12-31), in the project's own image: nothing
broke.** All 186 tests pass on both 0.2.0 and 0.4.0, and `ty check src` reports 10
findings where it reported 11. The 3D board was not drawn; look at it when the pin
moves.

## Part B: what to change to use the new functionality

`gacalc.gl.gl_state` needs only PyOpenGL, already a dependency, so the pin stays plain
`gacalc`, without the `gl` extra.

1. **First, in `main`:** `GL.glBindVertexArray(GL.glGenVertexArrays(1))` becomes
   `gl_state.make_default_vertex_array()`. It has to come before any
   `bound_vertex_array`, which otherwise goes back to vertex array 0, and macOS refuses
   to draw with 0 bound.
2. **`Mesh`:** its constructor leaves its vertex array and buffers bound, and `draw`
   leaves the vertex array bound. Use `bound_vertex_array` and `bound_buffer`. Leave the
   index buffer's block after the vertex array's, or bind it bare inside: a vertex array
   remembers its index buffer, so unbinding that while the vertex array is bound removes
   it, and the mesh draws nothing.
3. **`draw_board` and `_draw_pick_pass`:** `use_program`, `enabled(GL_DEPTH_TEST)` and
   `disabled(GL_BLEND, GL_SCISSOR_TEST)`. Neither unbinds its program today.
4. **The pick:** `bound_framebuffer` around the pick pass and `glReadPixels`, so an
   error while drawing cannot leave the window's drawing going to the hidden buffer.
   Also in `PickBuffer.resize`.
5. **One object per program:** `_load_matrices` and both passes look every uniform up by
   name for every object drawn. Two frozen dataclasses built once, `LitPipeline` (`mvp`,
   `modelview`, `normal_matrix`, `color`) and `PickPipeline` (`mvp`, `id_color`,
   `brightness`), replace the lookups, and the `if program != self.lit` test in
   `_load_matrices` goes away.

`halfway_vector` does not fit: the board's shader works its lighting out in GLSL.

## Milestones

1. The board runs on gacalc 0.4.0. Check: `make image`, then `make test` and
   `make type-check` in `python/` exit 0.
2. `hanoigl.py` sets its state through `gl_state`. Check: frame 0 of the board and of
   the pick buffer (`show_pick_buffer`) is byte-identical to milestone 1's under Xvfb,
   and a pick at a disc's pixel returns that disc's ID.
3. Each program has its own object. Check: the same pictures and the same pick.
4. The voice rewrite of this document.

No test opens the board's window today, so milestone 2 starts by writing the capture as
`tasks/adhoc/upgrade-gacalc-0.4.0/capture_board.py`, and running it on milestone 1.

## Decisions (William Emerison Six

<billsix@gmail.com>, 2026-12-31)

1. **The board takes both patterns,** `gl_state` and one object per shader program (part
   B). The agent's recommendation, which he took.

## Open questions

None.
