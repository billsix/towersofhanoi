# A JupyterLab-style menu bar for the web UIs

**Status:** waiting on the maintainer — investigation done (step 2); open question 1 blocks the implementation
**Priority:** 5
**Difficulty:** 5
**Created:** 2026-12-02 (William Emerison Six <billsix@gmail.com>)

## BLUF

Download JupyterLab's source, learn how it builds its menu bar (the Lumino widget library's
`MenuBar` and `Menu` and their CSS), and give hanoi's web-based UIs, starting with the Tauri app, the
same look and feel. The generated code links to the upstream files it learned from. Done means a
`tasks/reference/` note records how the JupyterLab menu bar works and what license it carries, the
maintainer has decided how that license fits hanoi's GPL-2.0, and the Tauri frontend's menu bar looks
and behaves like JupyterLab's (hover-to-open after the first click, keyboard navigation, shortcut
labels on the right).

## Context

- Request (William Emerison Six <billsix@gmail.com>, 2026-12-02): "Download the source for jupyter,
  the python notebook, and learn from it how it makes the menu bar. It looks so nice, and I want any
  web based tech we use to have a similar look and feel, with links in the generated code to where we
  learned from ... tell me what license they use and ask me what I think we should do, and it's
  compatibility with our licensed code. In particular, the tauri code we make should probably use
  this."
- Decided 2026-12-02: study the current JupyterLab / Notebook 7 menu bar (Lumino), not the classic
  notebook.
- hanoi is GPL-2.0 for code and GFDL-1.3 for documentation (`LICENSE`).
- The Tauri frontend is vanilla HTML/CSS/JS with a design-token layer for the native look
  (`tasks/reference/tauri-frontend-native-look.md`); keep it vanilla (no npm, no bundler; Deno gates
  it). The menu bar's information architecture (menus and their items) is
  `tasks/reference/ui-design-principles.md`; only the look and behaviour change.
- The other web UI is `rust/hanoi-egui` built for the web (`make egui-web`). egui draws its own
  widgets on a canvas, so CSS does not apply; record whether its menu style can be brought closer.
- Method for writing an in-tree version of a third-party library: runClaudeInContainer
  `tasks/reference/reimplementing-third-party-libraries.md` (clean-room vs derivative, headers,
  upstream links). Fetched source is for reading, not a dependency.

## Findings (2026-12-02)

- How JupyterLab's menu bar looks and behaves, and the license: `tasks/reference/jupyterlab-menu-bar-look.md`.
- Both Lumino and JupyterLab are **BSD 3-Clause**, which is GPL-2.0-compatible: hanoi may include such
  code if the BSD notice stays with it.
- The Tauri frontend already has its own HTML menu bar (`rust/tauri/frontend/index.html`, `#menubar`,
  `.menu-btn` / `.menu-panel`, styled in `style.css`, driven by `main.js`), so the work is restyling it
  and adding JupyterLab's behaviour (hover-to-switch once open, arrow keys, roles), not adding a menu
  bar. The menus and their items stay as `tasks/reference/ui-design-principles.md` sets them.
- egui (`rust/hanoi-egui`, native and web) draws its own widgets; CSS does not reach it. Its menu
  style could be brought closer through `egui::Style` (spacing, colours), but that is a separate
  change, not part of this task unless asked.

## Open questions

1. **How to use JupyterLab's BSD-3-Clause code in GPL-2.0 hanoi?**
   (a) **Clean room:** write our own CSS and JS from the description in the reference doc (sizes,
   colours, behaviour), under hanoi's GPL-2.0, with comments linking the upstream files as where we
   learned it. No BSD notice is owed, but values are re-derived rather than copied.
   (b) **Derived files under their license:** put the menu bar in its own files
   (`rust/tauri/frontend/menubar.css` and `menubar.js`), adapted directly from Lumino's and
   JupyterLab's rules and behaviour, licensed **BSD-3-Clause** with Project Jupyter's copyright notice
   kept and ours added, plus upstream links; the rest of hanoi stays GPL-2.0, which BSD-3-Clause allows.
   (c) **Use Lumino itself** (its npm package, bundled): rejected by the frontend's
   no-npm, no-bundler rule (`tasks/reference/tauri-frontend-native-look.md`).
   Recommendation: (b). It is what was asked ("if the license is close enough, use their license"),
   it lets the code follow upstream exactly, and keeping the notice in two small files is the whole
   obligation.

## Plan

1. Fetch JupyterLab and Lumino source to a scratch directory; read the menu bar's DOM structure,
   CSS (`@lumino/widgets` `menubar.css`/`menu.css`, JupyterLab's theme variables) and keyboard
   behaviour.
2. Write `tasks/reference/jupyterlab-menu-bar-look.md`: structure, styles, behaviour, license, the
   upstream file links. Ask the license question.
3. After the answer: implement in `rust/tauri/frontend/` with header comments linking upstream.
4. Gates: `cd rust && make type-check check-format`, and a headless screenshot of the Tauri app if
   it can run under Xvfb.
