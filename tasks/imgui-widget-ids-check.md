# Check the Dear ImGui windows for widgets that share an ID

**Status:** in progress — the Python window is checked; the C++ window needs a decision

**Priority:** 7

**Difficulty:** 4

**Created:** 2026-12-24 (William Emerison Six <billsix@gmail.com>)

## BLUF

The OpenGL Python window was run with a checker on 2026-12-27 and has no two widgets
with the same ID. The C++ window is still checked by reading only. Done means the C++
window is checked by a run as well, or the maintainer decides that reading is enough.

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

## Done: the Python window (2026-12-27)

`python/tools/check_widget_ids.py` runs `python/tools/gl_smoke.py` with a check behind
each function that draws a widget. The smoke run plays a game, saves and applies a
recipe, compares two recipes and reviews the history; the check then opens all six
dialogs. Menus and combo boxes are replaced by an ID scope named by their label, so
their items are drawn with nobody to open them.

- **Result:** 33 frames, 1521 widgets, 54 different labels, no shared ID. The labels it
  saw include `##history0`, `##rebind0`, `##compare0` and `##compare1`, the recipe
  names, and both "Save" buttons and both "Got it" buttons (each in its own dialog).
- **The ID is taken from the label before the widget is drawn** (`imgui.get_id`). The
  last item's ID after drawing is wrong in a window that skips its items.
- **Not seen:** a state the smoke run never reaches. The run has one or two recipes and
  a history of two moves, not the "several recipes and a long history" this task first
  asked for; the labels there carry an index or a registry name, which is unique.
- It is a manual check (it needs an X display), named in `python/CLAUDE.md`.

## Open: the C++ window

`cpp/main.cpp` calls Dear ImGui directly at about 35 places and has no run without a
person: nothing opens its menus and dialogs. spimulator's C++ check works because that
program draws every widget through one wrapper file, which this one does not have. Two
ways to check it by a run, neither started:

- **(a) A check built into a second program.** Build Dear ImGui with its test-engine
  hook turned on, which reports every widget drawn with no change where the widgets are
  called, and add a mode to `main.cpp` (an environment variable) that opens each menu
  and dialog in turn for a few frames and then exits. Needs a second build target, so
  the shipped program is unchanged, and about 100 lines.
- **(b) Wrapper functions in `main.cpp`** for the button, menu item, selectable and menu
  calls, as spimulator has. Simpler to check with, but it rewrites about 35 call sites
  of the teaching program.

Either needs the `hanoi-cpp` image, which was not built in the sandbox on 2026-12-27.

## Open questions

1. For the C++ window: (a) the built-in check with a second build target, (b) wrapper
   functions at the call sites, or (c) leave it as read only and archive this task?
