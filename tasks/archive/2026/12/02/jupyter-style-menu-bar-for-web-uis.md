# A JupyterLab-style menu bar for the web UIs

**Done:** 2026-12-02 (agent; request and decisions: William Emerison Six
<billsix@gmail.com>, 2026-12-02)

The Tauri app's menu bar now looks and behaves like JupyterLab's: a flat 28 px strip of
labels, a drop-down joined to its open label, hover-to-switch once a menu is open,
arrow-key navigation, Escape back to the label, and menu roles for assistive technology.
How JupyterLab does it, and its license, is
`tasks/reference/jupyterlab-menu-bar-look.md`.

Request (William Emerison Six <billsix@gmail.com>, 2026-12-02): "Download the source for
jupyter, the python notebook, and learn from it how it makes the menu bar. It looks so
nice, and I want any web based tech we use to have a similar look and feel, with links
in the generated code to where we learned from ... tell me what license they use and ask
me what I think we should do, and it's compatibility with our licensed code. In
particular, the tauri code we make should probably use this."

## Decisions (William Emerison Six <billsix@gmail.com>, 2026-12-02)

1. Study the current JupyterLab / Notebook 7 menu bar (the Lumino widget library), not
   the classic notebook.
2. **License: derived files under their own BSD-3-Clause license** (option (b); answer:
   "b, the one that keeps the original BSD license"). Lumino and JupyterLab are
   BSD-3-Clause, which is GPL-2.0 compatible; the menu bar lives in its own two files
   carrying the PhosphorJS and Project Jupyter notices and ours, and the rest of hanoi
   stays GPL-2.0-or-later. Rejected: (a) a clean-room rewrite under GPL-2.0, and (c)
   Lumino's npm package, which the frontend's no-npm, no-bundler rule rules out.

## What changed

- `rust/tauri/frontend/menubar.css` (new, BSD-3-Clause): the look, with JupyterLab's
  theme variables mapped onto the app's design tokens, so it follows the OS light/dark
  theme.
- `rust/tauri/frontend/menubar.js` (new, BSD-3-Clause): the behaviour on the existing
  `#menubar` markup, adapted from Lumino's `menubar.ts` and `menu.ts`; it exposes
  `globalThis.hanoiMenuBar.close()`, which `main.js`'s `closeMenus()` calls. Fields in
  the Game menu keep their own arrow keys.
- `main.js`: its own menu wiring went; the keyboard move ignores keys inside an open
  menu. `style.css`: the old menu rules went. `index.html` loads both new files. The
  menus and their items are unchanged (`tasks/reference/ui-design-principles.md`).
- The upstream links in both files carry no `https://`, because
  `rust/tools/check-no-network.sh` fails on any http(s) URL in the frontend, comments
  included.
- The Deno gate (`rust/Makefile` `type-check`, `deno.json`) covers `menubar.js` and
  formats both files.
- Not done: no menu item has a keyboard shortcut, so the shortcut column was left out;
  egui's own menu style (`rust/hanoi-egui`, drawn on a canvas, out of CSS's reach) is
  unchanged.

## Verification

In the `hanoi-rust` image through `make shell-exec`: `deno fmt`, `deno check`,
`deno lint`, `deno fmt --check` and `tools/check-no-network.sh` pass. The Tauri app ran
under Xvfb (it needs `GDK_BACKEND=x11` with `WAYLAND_DISPLAY` unset, or GTK connects to
the mounted `wayland-0` and no X window appears), driven by `xdotool`: a click opened
Game, hovering Help switched to it, Escape then Left three times skipped the disabled
Relabel and Recipe labels and wrapped, Down opened Game at its first field, and Escape
closed it with focus back on the label. Owed to the maintainer: a look on a real
display, in dark mode too.
