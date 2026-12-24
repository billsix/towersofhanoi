# The Dear ImGui window's text was too small on a high-resolution display

**Status:** done 2026-12-24 (go-ahead: William Emerison Six <billsix@gmail.com>,
2026-12-24)

**Created:** 2026-12-24 (William Emerison Six <billsix@gmail.com>)

`make gui` (in `cpp/`) had the fault the maintainer reported for
github.com/billsix/spimulator's C window (its
`tasks/archive/2026/12/24/gui-text-size-on-high-dpi.md`). On virtual desktops at 160
DPI, the setting of a 2560x1600 laptop at 167%, the window was 820x640 pixels, 60% of
the right size, under both Wayland and X11.

## What was done

- The Wayland hint, `window_scale` and `scaled()` for X11, and a font drawn for the
  display's pixels: `tasks/reference/imgui-cpp-native-and-wasm.md`, "The window follows
  the desktop's scale".
- `glViewport` counts pixels now, not the window's units.

## Checked

- At 160 DPI the window fills 1367x1067 pixels under both, and the text is sharp
  (pictures compared before and after). At 96 DPI it is 820x640, as before.
- The WebAssembly program builds. It was not opened in a browser: its scale is always 1,
  and only its font code is new.
- There is no automatic check of the size, unlike spimulator's: hanoi's image has no
  virtual desktop.

Not checked: the maintainer's own display.
