# The Dear ImGui program: one source, native and WebAssembly

**Reference document** — what is particular to `cpp/`'s Dear ImGui program. How to build
such a program in general (the flags, the emsdk, the traps) is
github.com/billsix/runClaudeInContainer
`tasks/reference/imgui-native-and-webassembly.md`; read that first. The port's record:
`tasks/archive/2026/10/25/port-to-cpp-imgui-native-and-wasm.md`. (William Emerison Six
<billsix@gmail.com>, 2026-10-24; cut down to hanoi's own facts 2026-12-24.)

## One CMakeLists drives both targets

`cpp/CMakeLists.txt` compiles the same `main.cpp` and the vendored `cpp/imgui/` for
both, and keeps the browser's flags under `if(EMSCRIPTEN)`:

- **Native:** `cmake -B build && cmake --build build` (`make gui`).
- **Browser:** `emcmake cmake -B build-web && cmake --build build-web`
  (`make webassembly`). `emcmake` passes Emscripten's toolchain file. The target's
  suffix is `.html`, which makes `emcc` write `web/index.html`, `index.js` and
  `index.wasm`; all three are needed.
- wxWidgets and the unit tests are native only.

## hanoi's own choices

- **OpenGL ES 3 for the browser** is explicit: `-DIMGUI_IMPL_OPENGL_ES3`,
  `-sMIN_WEBGL_VERSION=2 -sMAX_WEBGL_VERSION=2`, and an ES 3 context with
  `#version 300 es` in `main.cpp`. Without them nothing is drawn.
- **No files:** `-sNO_FILESYSTEM=1`, `-DIMGUI_DISABLE_FILE_FUNCTIONS` and
  `io.IniFilename = nullptr`. The font is Dear ImGui's built-in one, and the board is
  drawn with draw-list primitives.
- **Assertions follow the build type:** `-sASSERTIONS=0` for the Release build that
  `make webassembly` makes, `1` otherwise. `-sENVIRONMENT=web` leaves out the start-up
  code for Node.js. Measured 2026-11-21 against the previous flags: `index.js` 187,486 →
  152,712 bytes, `index.wasm` 753,999 → 742,879 bytes (gzipped, the wasm went 265,931 →
  271,769 and the js 41,546 → 32,952).
- **The image fills Emscripten's cache** with a throwaway build (`cpp/Dockerfile`), so
  `make webassembly` needs no network.
- **`make serve` publishes port 8000 on every network interface** (`-p 8000:8000` in
  `cpp/Makefile`); `-p 127.0.0.1:8000:8000` would keep it on this machine.

## The window follows the desktop's scale

- **Wayland:** `main` sets `SDL_VIDEO_WAYLAND_SCALE_TO_DISPLAY` to `0` before
  `SDL_Init`. Fedora's SDL2 is `sdl2-compat` over SDL3, which otherwise makes a window's
  unit one pixel, whatever scale the desktop has.
- **X11:** a unit is a pixel, so the program scales itself: `window_scale` is the
  desktop's DPI over 96. **Write every fixed length as `scaled(20.0f)`.** Under Wayland
  and in a browser the scale is 1.
- **The font's picture is drawn for the display's pixels** (`match_font_to_display`),
  and again when the window moves to a display with another scale, so the text is sharp.

## Deploying the web build

1. `make webassembly` (a Release build: no runtime assertions).
2. Upload `web/index.html`, `web/index.js` and `web/index.wasm` to any static host, and
   open it over http(s). It is single-threaded, so it needs no COOP/COEP headers, and it
   fetches nothing at run time (`make check-no-network` checks the source).
3. Optional: have the host serve `.wasm` as `application/wasm` (otherwise Emscripten
   falls back to a slower load path with a console warning, and still runs) and compress
   with gzip or brotli.

Checked 2026-11-21 by loading the Release build from `python3 -m http.server -d web` in
headless Chromium (`--use-angle=swiftshader --enable-unsafe-swiftshader --screenshot`):
the board, menus and the first-run How-to-Play rendered.
