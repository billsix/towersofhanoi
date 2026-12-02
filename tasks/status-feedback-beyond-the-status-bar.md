# Status feedback that stands out more than the status bar

**Status:** ready — investigate, then implement (decided 2026-12-02)
**Priority:** 4
**Difficulty:** 5
**Created:** 2026-12-02 (William Emerison Six <billsix@gmail.com>)

## BLUF

The GUIs report what just happened (a move made, a move refused and why, a recipe saved) in the status
bar, where a learner does not notice it. Investigate a more visible channel (a transient pop-up/toast
near the board, an inline banner, a highlighted message area), pick one grounded in the Apple HIG
like the rest of `tasks/reference/ui-design-principles.md`, record it there, and implement it in every
graphical UI. Done means the reference doc names the channel and which messages use it, and every
graphical UI shows those messages in it.

## Context

- Request (William Emerison Six <billsix@gmail.com>, 2026-12-02): "figure out how to give a status
  besides the status bar, perhaps a menu pop-up. The status bar doesn't visually stand out to the user
  as far as what they've done."
- Decided 2026-12-02: investigate, record the decision, implement, archive (one task, not a separate
  investigation task).
- Today the goal line sits in the status bar (`ui-design-principles.md`, item 4 "Onboarding"), and
  move results go there too. Illegal moves already have distinct reasons
  (`feature-spec.md` §4.2); the win has its own celebration
  (`tasks/reference/win-celebration-and-recipe-discovery-ux.md`).
- Graphical UIs: Python wx, ImGui and GL; Rust wx (wxDragon), Tauri and egui; C++ wx and ImGui;
  Android. The text UIs (CLI, TUI) print messages already and need no change beyond what the decision
  says.

## Plan

1. Inventory what each GUI sends to its status bar today.
2. Decide the channel and which messages use it (refusals and saves at least); write it into
   `ui-design-principles.md` with the HIG grounding.
3. Implement per toolkit (a transient overlay label for ImGui/egui/GL, a `wx` popup or info bar, an
   HTML toast in Tauri, a Snackbar on Android).
4. Gates: each subproject's `make test` / `check` / `type-check` and `make format`; headless
   screenshots where the subproject has a recipe for them.

## Progress

- 2026-12-02, decision: the feedback line under the board, recorded as ruling 8 of
  `tasks/reference/ui-design-principles.md` (with the reasons a toast and a per-move modal lost).
  Inventory: the three wx UIs wrote results to status-bar field 1; ImGui (C++), GL (Python) and egui kept a
  `status` string drawn as plain text in a side panel; Tauri and Android have a status line of their own.
- 2026-12-02, shared XRC + Python: `ui/hanoi.xrc` gained a bold `feedback` label above `move_hint`. wxPython's
  `_set_status(text, refused=)` writes it (the error colour for a refused move, dark-mode aware), and its
  status bar went from three fields to two (goal, moves). `hanoi-gl` draws the result on a dark band across
  the bottom of the 3D board, the refusal in the error colour while `status == refused_status`; the panel's
  plain line went. Both smokes gained checks. Gates (in the `hanoi-python` image through `make shell-exec`):
  ruff, ty, pytest 161 passed, `gui_smoke.py` and `gl_smoke.py` OK under Xvfb.
  - Found: `make shell-exec` passes the session's `WAYLAND_DISPLAY`, under which `import imgui_bundle`
    fails (`undefined symbol: glfwGetX11Window`) and pytest errors at collection; `make test` sets no such
    variable and passes. The check script unsets `WAYLAND_DISPLAY XDG_SESSION_TYPE`. Setting
    `PYGLFW_LIBRARY` (as `make gl` does) breaks `gl_smoke.py` under Xvfb ("no valid context"); its
    documented recipe sets none.
- 2026-12-02, Rust: wxDragon's `GuiState::set_feedback(text, refused)` writes the XRC `feedback` label
  (it restores the label's own colour after a refusal, since wxDragon has no null colour), and the status
  bar went to two fields. egui draws a bold 17-point line right under the board painter, a refusal in
  `visuals().error_fg_color` while `status == refused_status`; its bottom status panel went. Tauri's
  Snapshot gained `refused` (set by a refused move or a refused New Game peg pair); the existing `#message`
  under the canvas became the feedback line (bold, larger, `.refused` in a new `--error` token, light and
  dark). Gates (`hanoi-rust` image, `make shell-exec`): fmt, workspace check and test (crate 30 + 37
  doctests, CLI 23, TUI 5), egui and Tauri check, the no-network check and Deno.
- 2026-12-02, C++: wxWidgets `set_status(text, refused)` writes the XRC `feedback` label (two status fields
  now); ImGui draws the line right after the board at 1.25x scale, and a refused move now sets it too (it
  went only to the "Illegal move" popup before). Gates (`hanoi-cpp` image, `make shell-exec`): clang-format,
  the CMake build of `hanoi-cpp` and `hanoi-wx`, doctest 103 assertions. The wasm build was not run.
- Next: Android.
