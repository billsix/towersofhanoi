# The Dear ImGui window's text is too small on a high-resolution display

**Status:** in progress (go-ahead: William Emerison Six <billsix@gmail.com>, 2026-12-24)

**Priority:** 2

**Difficulty:** 3

**Created:** 2026-12-24 (William Emerison Six <billsix@gmail.com>)

## BLUF

`make gui` (in `cpp/`) opens its window the way github.com/billsix/spimulator's C window
did, whose text the maintainer found "really small" on a 2560x1600 laptop at 167%. Find
out whether hanoi has the same fault, and correct it. Done means the window has the size
the desktop asks for under Wayland and X11, with sharp text.

## Context

- spimulator's record: its `tasks/archive/2026/12/24/gui-text-size-on-high-dpi.md`.
  Fedora's SDL2 is `sdl2-compat` over SDL3, which makes one unit of a Wayland window one
  pixel unless `SDL_VIDEO_WAYLAND_SCALE_TO_DISPLAY` is `0`; under X11 the program has to
  scale by itself.
- `cpp/main.cpp` opens the window; `cpp/imgui/` is Dear ImGui 1.91.5, older than
  spimulator's, without `FontScaleDpi`, and its built-in font is a picture made at one
  size.

## Plan

1. Measure the window on virtual desktops at 160 DPI, before and after.
2. Set the hint; under X11, scale the window, the style, the font and the fixed lengths.
3. Make the font's picture at the display's own resolution.
