# How JupyterLab's menu bar looks and behaves, and its license

Notes from reading JupyterLab's and Lumino's source, for giving hanoi's web UIs (first
the Tauri app's `rust/tauri/frontend/`) the same menu bar. States what upstream does as
of the commits below; the task that used it is
`tasks/archive/2026/12/02/jupyter-style-menu-bar-for-web-uis.md`.

**Sources read (2026-12-02):**

- Lumino (the widget library under JupyterLab), https://github.com/jupyterlab/lumino at
  `6586ee6a` (2026-11-26): `packages/widgets/style/menubar.css`, `menu.css` (structure
  only: flex row, no selection), `packages/widgets/src/menubar.ts` and `menu.ts`
  (behaviour).
- JupyterLab, https://github.com/jupyterlab/jupyterlab at `47d99998` (2026-12-01):
  `packages/application/style/menus.css` (the look),
  `packages/theme-light-extension/style/variables.css` (the colour and size variables it
  uses).

## L0

JupyterLab's menu bar is a thin flat strip (28 px) of text labels with 8 px side
padding, in the UI font at the small UI size. Hovering a label shades it; clicking opens
a drop-down that looks attached to the label: the open label turns the menu's background
colour, gains side borders, and both share one shadow, so label and menu read as one
tab. Once a menu is open, moving the pointer to another label switches menus without a
click, and the arrow keys move between labels and items. Items are 24 px tall, with the
keyboard shortcut right-aligned in a dimmer colour and disabled items greyed. Both
libraries are BSD-3-Clause.

## The look (`menus.css`)

| Element | Rule (values from the light theme) |
| -- | -- |
| Bar | background `--jp-layout-color1` (white), text `--jp-ui-font-color1`, `--jp-ui-font-size1` (13 px), height `--jp-private-menubar-height` 28 px |
| Bar label | `padding: 0 8px`; transparent 1 px left/right/top borders so the active state adds borders without shifting text; line height 28 px minus the borders |
| Hovered label (`.lm-mod-active` with no menu open) | background `--jp-layout-color2` (light grey) |
| Open label | background `--jp-layout-color0`, text `--jp-ui-font-color0`, 1 px `--jp-border-color1` left and right borders, `--jp-elevation-z6` shadow, raised above the menu (`z-index`) so the label and menu join |
| Menu | `padding: 4px 0`, background `--jp-layout-color0`, 1 px `--jp-border-color1` border, same shadow, small UI font |
| Menu item | 24 px tall (`--jp-private-menu-item-height`), no padding; hovered/active item background `--jp-layout-color2`; disabled text `--jp-ui-font-color3` |
| Item columns | icon, label, shortcut, submenu arrow; the shortcut column right-aligned in a dimmer colour |
| Separator | 1 px line in `--jp-border-color2` with a few px margin |
| Mnemonic | underlined letter |
| Focus | a solid focus outline (`--jp-focus-outline-*`) inset on the focused label |

## The behaviour (`menubar.ts`, `menu.ts`)

- Click a label: open its menu below it. Click again or press Escape: close.
- While a menu is open, hovering another label opens that menu instead (no click).
- Left/Right move between labels (wrapping) and switch the open menu; Down opens the
  menu and selects its first item; Up/Down move between items, skipping separators and
  disabled items; Enter or Space triggers; Escape closes and returns focus to the label;
  a mnemonic letter jumps.
- A click outside closes the menu. The bar is one tab stop (roving `tabindex`), with
  `role="menubar"`, `menuitem` roles and `aria-haspopup`/`aria-expanded`.

## License

Both Lumino and JupyterLab are under the **BSD 3-Clause ("Modified BSD") License**,
copyright Project Jupyter Contributors (Lumino's `LICENSE` also carries the BSD 3-Clause
notice of PhosphorJS Contributors, 2014–2017, whose code it grew from). Its conditions:
keep the copyright notice, the list of conditions and the disclaimer with any
redistribution in source form (and in documentation for binary form), and do not use the
contributors' names to endorse a derived product.

BSD 3-Clause is compatible with the GPL, version 2 included (the FSF lists the Modified
BSD license as GPL-compatible): a GPL-2.0 program may contain BSD-3-Clause code, as long
as that code's notice is kept. hanoi's code is GPL-2.0 (`LICENSE`). The project chose to
keep the BSD license on the derived code (William Emerison Six <billsix@gmail.com>,
2026-12-02): the Tauri app's menu bar is `rust/tauri/frontend/menubar.css` and
`menubar.js`, both BSD-3-Clause with the upstream notices; record:
`tasks/archive/2026/12/02/jupyter-style-menu-bar-for-web-uis.md`.
