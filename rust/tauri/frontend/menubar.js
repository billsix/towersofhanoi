// Copyright (c) 2014-2017, PhosphorJS Contributors
// Copyright (c) Jupyter Development Team (Project Jupyter Contributors)
// Copyright (c) 2026 William Emerison Six
// SPDX-License-Identifier: BSD-3-Clause
//
// Redistribution and use in source and binary forms, with or without
// modification, are permitted provided that the following conditions are met:
//
// 1. Redistributions of source code must retain the above copyright notice,
//    this list of conditions and the following disclaimer.
// 2. Redistributions in binary form must reproduce the above copyright notice,
//    this list of conditions and the following disclaimer in the documentation
//    and/or other materials provided with the distribution.
// 3. Neither the name of the copyright holder nor the names of its
//    contributors may be used to endorse or promote products derived from
//    this software without specific prior written permission.
//
// THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
// AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
// IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
// ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE
// LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
// CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
// SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
// INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
// CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
// ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
// POSSIBILITY OF SUCH DAMAGE.
//
// The menu bar's behaviour, adapted from Lumino's MenuBar and Menu widgets
// (the widget library under JupyterLab). This file is BSD-3-Clause like its
// sources; the rest of hanoi is GPL-2.0-or-later. It works on the markup in
// index.html (`#menubar` > `.menu` > `.menu-btn` + `.menu-panel`) and exposes
// `globalThis.hanoiMenuBar.close()` for main.js, whose actions close the menu.
//
// Behaviour: a click opens or closes a menu; while one is open, hovering
// another label switches to it; Left/Right move between labels (wrapping) and
// switch an open menu; Down (or Enter/Space) opens a menu at its first item;
// Up/Down move between enabled items; Escape closes and returns focus to the
// label; a click outside closes. The bar is one tab stop (roving tabindex).
//
// Learned from (links carry no scheme because tools/check-no-network.sh flags
// any http(s) URL in the frontend):
// - github.com/jupyterlab/lumino/blob/6586ee6a/packages/widgets/src/menubar.ts
// - github.com/jupyterlab/lumino/blob/6586ee6a/packages/widgets/src/menu.ts
// Notes: tasks/reference/jupyterlab-menu-bar-look.md
// @ts-check

(() => {
  const bar = /** @type {HTMLElement} */ (document.getElementById("menubar"));

  /** @returns {HTMLButtonElement[]} every label in the bar, in order. */
  function labels() {
    return /** @type {HTMLButtonElement[]} */ ([
      ...bar.querySelectorAll(".menu-btn"),
    ]);
  }

  /** @returns {HTMLElement|null} the open `.menu`, if any. */
  function openMenu() {
    return /** @type {HTMLElement|null} */ (bar.querySelector(".menu.open"));
  }

  /**
   * The focusable controls of a menu: enabled items, and the fields hanoi
   * puts in its Game menu.
   * @param {HTMLElement} menu a `.menu`.
   * @returns {HTMLElement[]}
   */
  function items(menu) {
    return /** @type {HTMLElement[]} */ ([
      ...menu.querySelectorAll(
        ".menu-panel .menu-item:not(:disabled), .menu-panel input, .menu-panel select",
      ),
    ]);
  }

  /**
   * Close the open menu.
   * @param {boolean} [refocus] return focus to its label.
   * @returns {void}
   */
  function close(refocus = false) {
    const menu = openMenu();
    if (!menu) return;
    menu.classList.remove("open");
    const label = /** @type {HTMLButtonElement} */ (
      menu.querySelector(".menu-btn")
    );
    label.setAttribute("aria-expanded", "false");
    if (refocus) label.focus();
  }

  /**
   * Make one label the bar's tab stop (roving tabindex).
   * @param {HTMLButtonElement} label
   * @returns {void}
   */
  function makeTabStop(label) {
    for (const other of labels()) other.tabIndex = other === label ? 0 : -1;
  }

  /**
   * Open the menu of a label, closing any other.
   * @param {HTMLButtonElement} label
   * @param {boolean} focusFirst move focus to the menu's first item.
   * @returns {void}
   */
  function open(label, focusFirst) {
    close();
    if (label.disabled) return;
    const menu = /** @type {HTMLElement} */ (label.parentElement);
    menu.classList.add("open");
    label.setAttribute("aria-expanded", "true");
    makeTabStop(label);
    if (focusFirst) items(menu)[0]?.focus();
  }

  /**
   * Move focus to the label `step` places from `label`, wrapping and skipping
   * disabled ones; an open menu follows it.
   * @param {HTMLButtonElement} label
   * @param {number} step +1 or -1.
   * @returns {void}
   */
  function moveLabel(label, step) {
    const all = labels();
    const wasOpen = openMenu() !== null;
    for (let i = 1; i <= all.length; i++) {
      const next =
        all[(all.indexOf(label) + step * i + all.length) % all.length];
      if (next.disabled) continue;
      makeTabStop(next);
      if (wasOpen) open(next, true);
      else next.focus();
      return;
    }
  }

  for (const label of labels()) {
    label.setAttribute("role", "menuitem");
    label.setAttribute("aria-haspopup", "true");
    label.setAttribute("aria-expanded", "false");
    label.addEventListener("click", (e) => {
      e.stopPropagation();
      const menu = /** @type {HTMLElement} */ (label.parentElement);
      if (menu.classList.contains("open")) close();
      else open(label, false);
    });
    // Once a menu is open, hovering another label switches to it.
    label.addEventListener("mouseenter", () => {
      const menu = openMenu();
      if (menu && menu !== label.parentElement && !label.disabled) {
        open(label, false);
      }
    });
  }
  for (const panel of bar.querySelectorAll(".menu-panel")) {
    panel.setAttribute("role", "menu");
    // Clicks inside a menu stay there; actions close the menu themselves.
    panel.addEventListener("click", (e) => e.stopPropagation());
  }
  bar.setAttribute("role", "menubar");
  const first = labels().find((label) => !label.disabled);
  if (first) makeTabStop(first);

  bar.addEventListener("keydown", (e) => {
    const target = /** @type {HTMLElement} */ (e.target);
    const menu = /** @type {HTMLElement|null} */ (target.closest(".menu"));
    if (!menu) return;
    const label = /** @type {HTMLButtonElement} */ (
      menu.querySelector(".menu-btn")
    );
    const onLabel = target === label;
    // A field keeps its own arrow keys; Escape still closes.
    const inField = target.matches("input, select");
    /** @param {number} step */
    const moveItem = (step) => {
      const list = items(menu);
      const at = list.indexOf(target);
      list[(at + step + list.length) % list.length]?.focus();
    };
    switch (e.key) {
      case "ArrowLeft":
      case "ArrowRight":
        if (inField) return;
        moveLabel(label, e.key === "ArrowRight" ? 1 : -1);
        break;
      case "ArrowDown":
        if (inField) return;
        if (onLabel) open(label, true);
        else moveItem(1);
        break;
      case "ArrowUp":
        if (inField || onLabel) return;
        moveItem(-1);
        break;
      case "Enter":
      case " ":
        if (!onLabel) return;
        open(label, true);
        break;
      case "Escape":
        if (!openMenu()) return;
        close(true);
        break;
      default:
        return;
    }
    e.preventDefault();
    e.stopPropagation();
  });
  document.addEventListener("click", () => close());

  /** @type {any} */ (globalThis).hanoiMenuBar = { close };
})();
