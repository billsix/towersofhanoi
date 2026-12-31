# Check the Dear ImGui windows for widgets that share an ID

**Done:** 2026-12-28. **Created:** 2026-12-24 (William Emerison Six
<billsix@gmail.com>).

Both Dear ImGui windows, the Python OpenGL one and the C++ one, were run with a check
that records every widget drawn, and neither draws two widgets with one ID. A widget's
ID is made from its label and the scope it is in, and of two with the same ID only the
first takes clicks (github.com/billsix/runClaudeInContainer
`tasks/reference/imgui-native-and-webassembly.md`, "Widget IDs: when to push one"). Each
check is a manual one, because it needs an X display.

## The Python window (2026-12-27)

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

## The C++ window (2026-12-28)

The maintainer chose a check built into a second program over wrapper functions at the
35 call sites and over leaving the window checked by reading only (William Emerison Six
<billsix@gmail.com>, 2026-12-28).

`cpp/CMakeLists.txt` builds `hanoi-widget-ids` from the same `cpp/main.cpp` as
`hanoi-cpp`, with two more definitions: `IMGUI_ENABLE_TEST_ENGINE`, which makes Dear
ImGui report every widget it draws to four functions the program supplies, and
`HANOI_WIDGET_ID_CHECK`, which includes `cpp/tools/widget_id_check.hpp`. `hanoi-cpp`
itself is compiled with neither. `main.cpp` holds three `#ifdef` blocks for it (a
declaration, one call before each frame, and the include).

The header's script wins a three-disc game, saves it as two recipes, then opens each
menu (the nested ones too), each of the seven dialogs, both combo boxes of the Compare
window, the recipe view under a relabeling and the history review. Menus and combo boxes
are opened by mouse events the script adds, aimed at the box the widget reported in the
frame before. `cpp/tools/check_widget_ids.sh` builds and runs it in the image against an
Xvfb display.

- **Result:** 144 frames, 103 widgets, no shared ID.
- **It can fail:** with the Save dialog's "Cancel" button changed to a second "Save",
  the run printed the shared ID with both labels and ended with status 1.
- **A step names labels it must draw**, and the run fails when one is missing, so a menu
  or dialog that did not open is not passed over.
- **The pointer position is added every frame.** The SDL backend reports the real
  pointer's position each frame; without the script's own position after it, a button
  was pressed on a combo box and released somewhere else, and the list never opened.
- **A widget below the window's bottom edge reports its ID but no label**, as does a
  combo box and a widget in a window's first frame. Its ID is still checked.
- **Not seen:** the WebAssembly build, and states the script does not reach (more than
  two recipes, a history longer than seven moves); the labels there carry an index or a
  registry name.
- `make build`, which CI runs, compiles `hanoi-widget-ids`, so it cannot stop building
  unnoticed. Nothing runs it in CI.
