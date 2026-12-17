# wx: the board shifts a little on the first moves, then stops

**Status:** blocked

**Blocked on:** the maintainer's check on a real display (Linux on Wayland, and macOS),
after the second fix (2026-12-16).

**Recheck:** `cd python && make wx`, then the first moves of a three-disc game with the
mouse; cleared when the window and board keep their size. On macOS, run
`tasks/adhoc/wx-window-grows-during-early-moves/trace_sizes.py` (its docstring says how)
and read what it prints.

**Priority:** 3

**Difficulty:** 4

**Created:** 2026-12-04 (William Emerison Six <billsix@gmail.com>)

## BLUF

In the wx front-ends, a three-disc game's first two moves made the window look as if it
resized slightly, then it stopped. The window never changed size: the move-history
panel's width followed its header text, so the board beside it shifted. The header now
has a fixed width in all three wx front-ends (Python, C++, Rust). What remains is the
maintainer's look on a real display. A second look (2026-12-16) found a second cause on
Wayland, the frame sized before its title bar was known, and sized the client area
instead; macOS is not explained yet.

## Second look (2026-12-16)

The maintainer reported the window still changes size slightly on the first two or so
moves, made with the mouse, on Linux and on macOS.

- **Reproduced on Wayland, not on X11.** `measure_window.py` (driven by `run_window.sh`
  for Xvfb with and without openbox, `run_wayland.sh` for a headless weston and
  `run_mutter.sh` for a headless mutter, GNOME's compositor) prints the frame, client
  and sizer sizes per move. On X11 the frame stays 1100×650. Under mutter, `measure.py`
  shows the frame first mapped at 1152×739, then shrunk to 1100×650 before the first
  move was measured, every panel shrinking with it (the board by 52×89 px); the client
  area then was 1048×510, narrower than the layout's minimum width (1098 px).
- **Cause:** the frame was given its total size (`size=(1100, 650)`) up front. On
  Wayland GTK draws the title bar itself (client-side decorations), and wx learns its
  size only after the frame is mapped, then corrects the frame; on a real desktop the
  correction arrives with the next window events, such as the first clicks and drags.
  GTK3 also grows a toplevel whose content requests more than it has (GNOME bug 662043),
  and the client area was smaller than the layout's minimum. Sources:
  [wx-dev #22155](https://groups.google.com/g/wx-dev/c/LEi9O-4qd8Y),
  [wxWidgets commit 0388ce8](https://git.amebis.si/Amebis/wxWidgets/commit/0388ce8e25535415d9bdd79ce14eb20e73859279)
  ("Allow SetClientSize() to set correct size even when size of window decorations is
  not known"), [GNOME bug 771112](https://bugzilla.gnome.org/show_bug.cgi?id=771112)
  (windows grow on startup with CSD),
  [GNOME bug 662043](https://bugzilla.gnome.org/show_bug.cgi?id=662043).
- **Fix:** each wx front-end sizes the client area instead of the frame. Python and C++
  call `SetMinClientSize` with the frame sizer's minimum and `SetClientSize` with the
  larger of 1100×600 and that minimum; Rust calls `set_client_size(1040, 610)` (wxDragon
  0.9.23 exposes no sizer minimum). Under mutter the Python frame is now 1152×740 with a
  1100×600 client area from the start to the last move; on X11 it is 1100×651 with the
  same client area.
- **macOS is not explained.** Every control whose label changes on a move already has a
  fixed size (the history header, `feedback` and `move_hint` have `ST_NO_AUTORESIZE`),
  and the drag code changes no size. `trace_sizes.py` runs the game normally and prints
  each window whose size changes, with the move count, for the maintainer to run on a
  Mac.
- **Checks:** Python `format.sh`, `type-check.sh` clean, `pytest` 162 passed (with
  `--ignore=src/hanoigame/hanoigl.py`, whose `imgui_bundle` import fails in the current
  image, as before); C++ `hanoi-wx` builds and is clang-formatted; Rust
  `cargo check -p hanoi-gui` and `cargo fmt` clean. The C++ and Rust front-ends were not
  run under a compositor.

## What was found (first look, 2026-12-04)

- Measured with `tasks/adhoc/wx-window-grows-during-early-moves/measure.py` (driven by
  `run.sh` in the same folder, under Xvfb in the `hanoi-python` image; the docstring has
  the command): the frame stayed 1100×650 at every move. The history header
  (`"0 moves · optimal 7 (default 1-2-3 labels)"`) is 248 px wide, `"1 move …"` 242 px,
  `"2 moves …"` 248 px, and the header's best width sets the panel's width, so the panel
  went 260 → 254 → 260 px and the board panel 834 → 840 → 834 px. From "2 moves" on the
  width holds, until the count reaches two digits, where it grows again.
- The header is set in `_update_history` after every command; the panel takes the
  header's best width because nothing else in it is wider (the list's minimum width is
  240).

## What changed

- The count line is one helper per front-end: `history_header_text(count, optimal)` in
  `python/src/hanoigame/hanoigui.py` (with doctests), `cpp/hanoiwx.cpp` and
  `rust/hanoi-gui/src/main.rs`.
- The header's minimum width is the text width of the widest line it can show (a
  four-digit count at the largest disc count, `MAX_DISKS` = 10), so the panel's width no
  longer depends on the count. Python and C++ also give the header
  `ST_NO_AUTORESIZE | ST_ELLIPSIZE_END`, so a longer line is cut with "…"; wxDragon
  0.9.23 has neither style, and the sizer lays the Rust header out at its minimum width
  anyway.
- Cost: the history panel is about 47 px wider than before (header 295 px), so the board
  is that much narrower.
- After the change the measurement shows only the header text changing at each move; no
  control changes size.

## Checks

- Python: `format.sh` and `type-check.sh` clean; `python -m pytest` 154 passed, run with
  `--ignore=src/hanoigame/hanoigl.py` because the lean image `make ci-local` had just
  built cannot import `imgui_bundle` (undefined `glfwGetX11Window`), on the unchanged
  tree too.
- C++: `hanoi-wx` compiles, against the older full `hanoi-cpp` image (the current tag is
  the lean one, without wxGTK); clang-format applied.
- Rust: `cargo check -p hanoi-gui` and `cargo fmt` clean.
- Not run: the C++ and Rust front-ends under Xvfb (no driver like the Python harness);
  they share `ui/hanoi.xrc` and build the history panel the same way in code.
- Left for the maintainer, on a real display: `cd python && make wx`,
  `cd cpp && make wx`, `cd rust && make wx`; make the first moves of a three-disc game
  and watch the board.

## Found on the way, not acted on

- The C++ and Rust count lines read `3 moves  optimal 7 …` (two spaces), the Python one
  `3 moves · optimal 7 …`; the feature spec (§4.11) gives only
  `N moves (default 1-2-3 labels)`.
