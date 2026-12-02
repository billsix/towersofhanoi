# Rust wx GUI had features the Python wx lacks — decide which (if any) to add to the Python oracle

**Status:** done 2026-12-01 — already met; nothing was built (overnight batch, branch
`overnight-2026-12-01`)

**Created:** 2026-10-26 (William Emerison Six <billsix@gmail.com>). Spun off from
`tasks/archive/2026/10/26/rust-gui-use-shared-xrc.md`, when moving the Rust wx GUI onto
the shared `ui/hanoi.xrc` dropped its Help → "How to play" dialog.

## What was found

The one gap this task named, a "How to play" dialog in the Python wx front-end, then a
fan-out to every UI, was closed before the task was answered.
`tasks/archive/2026/10/31/how-to-play-welcome-screen.md` and
`tasks/archive/2026/10/31/ui-learning-flow-spec-and-wxpython.md` added a dismissible
first-run How to Play panel to the Python wx GUI, reopenable from Help → How to Play
(added in code, so the shared XRC menu is untouched), and
`tasks/archive/2026/11/01/fan-out-ui-learning-flow.md` carried it to the other
front-ends. On 2026-12-01 every front-end had it (`git grep -i 'how to play'`): the
Python wx, GL, CLI and TUI; the C++ wx and ImGui; the Rust wx, CLI, TUI, egui and Tauri;
and Android. `tasks/reference/feature-spec.md` lists it as onboarding (§3.5, compliance
item 19).

## Decision

1. **Add it to the Python wx and fan it out** (William Emerison Six <billsix@gmail.com>,
   2026-12-01, "what you recommend"). Already true, so the task closed without code.
