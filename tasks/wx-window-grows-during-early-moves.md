# wx: the board shifts a little on the first moves, then stops

**Status:** done in code — awaiting the maintainer's check on a real display

**Priority:** 3

**Difficulty:** 4

**Created:** 2026-12-04 (William Emerison Six <billsix@gmail.com>)

## BLUF

In the wx front-ends, a three-disc game's first two moves made the window look as if it
resized slightly, then it stopped. The window never changed size: the move-history
panel's width followed its header text, so the board beside it shifted. The header now
has a fixed width in all three wx front-ends (Python, C++, Rust). What remains is the
maintainer's look on a real display.

## What was found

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
