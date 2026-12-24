# Check the Dear ImGui windows for widgets that share an ID

**Status:** proposed — needs go-ahead

**Priority:** 7

**Difficulty:** 2

**Created:** 2026-12-24 (William Emerison Six <billsix@gmail.com>)

## BLUF

Read on 2026-12-24, the C++ and the OpenGL Python window have no two widgets with the
same ID. That is from reading only. Done means a run with a checker confirms it, or the
clashes it finds are fixed.

## Context (read first)

- How IDs work and when to push one: github.com/billsix/runClaudeInContainer
  `tasks/reference/imgui-native-and-webassembly.md`, "Widget IDs: when to push one". In
  short, a widget's ID is made from its label and the scope it is in, and of two with
  the same ID only the first takes clicks.
- A check that finds every clash, not only one under the pointer, is in
  github.com/billsix/spimulator: `port/gui/check_ids.py` (Python, imgui_bundle) and the
  class `IdCheck` in `gui/imgui-wrapper.cpp` (C++). `port/gui/check.sh` runs both.
- Read in `cpp/main.cpp`: labels in loops end in an index (`##move%zu`, `##hist%zu`,
  `##step`), and the repeated "Save" and "Got it" buttons are in separate popups.
- Read in `python/src/hanoigame/hanoigl.py`: `##history{index}`, `##compare{side}`,
  `##rebind{row}`. Recipe names come from a registry, which has each name once.

## Plan

1. Run both windows with a checker like the one above, with every popup opened, several
   recipes defined and a long history.
2. Fix what it finds. If it finds nothing, record that and archive this task.
