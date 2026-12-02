# Status feedback that stands out more than the status bar

**Done:** 2026-12-02 (agent, overnight batch; request and go-ahead: William Emerison Six
<billsix@gmail.com>, 2026-12-02)

Request (William Emerison Six <billsix@gmail.com>, 2026-12-02): "figure out how to give
a status besides the status bar, perhaps a menu pop-up. The status bar doesn't visually
stand out to the user as far as what they've done." Decided the same day: investigate,
record the decision, implement, archive, in one task.

## Decision

The result of the learner's last action now shows on a **feedback line directly under
the board**, bolder or larger than the text around it, a refusal in the error colour. It
stays until the next action, and its space is reserved while empty so the board never
moves. The status bar keeps only standing state (the goal line and the move count). The
choice and its 1992 HIG grounding (Feedback and Dialog; Forgiveness, which ruled out a
modal per refused move; a toast lost because it disappears on a timer) are ruling 8 of
`tasks/reference/ui-design-principles.md`.

## Inventory (before)

The three wx UIs wrote results to status-bar field 1. The C++ ImGui, Python GL and egui
UIs kept a `status` string drawn as plain text in a side or bottom panel; C++ ImGui sent
refusals only to its "Illegal move" popup. Tauri had a `#message` element under the
canvas, and Android a status line under the valid-moves line.

## What changed

- **Shared XRC** (`ui/hanoi.xrc`): a bold `feedback` label above `move_hint`, its label
  a space so the line keeps its height.
- **wx** (Python, Rust, C++): a `set_status`/`set_feedback(text, refused)` writes the
  label, a refusal in red (lighter in dark mode); the status bar went from three fields
  to two. wxDragon has no null colour, so the Rust UI restores the label's own colour
  after a refusal.
- **Python GL**: a dark band across the bottom of the 3D board, the text at 1.3x, red
  while `status == refused_status`; the panel's plain line went.
- **C++ ImGui**: the line right after the board at 1.25x; refused moves set it as well
  as the popup.
- **egui**: a bold 17-point line under the board painter, in `visuals().error_fg_color`
  for a refusal; the bottom status panel went.
- **Tauri**: the Snapshot gained `refused` (a refused move or New Game peg pair);
  `#message` became the feedback line (bold, larger, `.refused` in a new `--error` token
  for light and dark).
- **Android**: the status line moved directly under the board (above the valid-moves
  line), bold at 17sp; it already used the error colour and an accessibility live
  region.

## Verification

Each subproject's checks ran in its own image through `make shell-exec` or its `make`
target. Python: ruff, ty, pytest 161 passed, and `tools/gui_smoke.py` and
`tools/gl_smoke.py` under Xvfb, both extended (a refused drop shows its reason in the
error colour; the next result does not). A GL frame showed the band under the board.
Rust: workspace check and test, egui and Tauri check, Deno and the no-network check.
C++: the native build of `hanoi-cpp` and `hanoi-wx`, doctest 103 assertions (wasm not
built). Android: `make build` and `make lint`.

Found on the way: `make shell-exec` in `python/` passes the session's `WAYLAND_DISPLAY`,
under which `import imgui_bundle` fails (`undefined symbol: glfwGetX11Window`) and
pytest errors at collection; `make test` sets no such variable and passes. Setting
`PYGLFW_LIBRARY` as `make gl` does breaks `gl_smoke.py` under Xvfb; its documented
recipe sets none.

Owed to the maintainer: a look at the feedback line in each GUI on a display, and on an
Android device.
