// Copyright (c) 2025-2026 William Emerison Six
// SPDX-License-Identifier: GPL-2.0-or-later
//
// Towers of Hanoi — Tauri frontend. Plain vanilla JS (no bundler); uses the
// global Tauri API (`app.withGlobalTauri` in tauri.conf.json). Every backend
// command returns the same Snapshot, which render() paints. The game logic
// lives entirely in the Rust `hanoigame` crate behind the commands.
//
// The UI follows the three-tier learning flow (feature-spec.md §3.5, realized in
// the wxPython oracle): Tier 1 is always visible (board, goal line, move history,
// feedback, How-to-Play); Tier 2 (relabelling, saving/recipes) unlocks at the
// first win; Tier 3 keeps relabelling and recipes on the menu bar, out of the
// always-visible workspace.
// @ts-check

// --- IPC view-models: the serde shapes the Rust `#[tauri::command]`s return
// (src-tauri/src/main.rs). Field names are serde's snake_case; Rust `Option<T>`
// serialises to `T | null`. These are the one-serde-view boundary. -------------

/**
 * One saved recipe's summary (Rust `RecipeInfo`).
 * @typedef {object} RecipeInfo
 * @property {string} name
 * @property {number} disks
 * @property {number} start_peg
 * @property {number} goal_peg
 * @property {number} moves
 */

/**
 * The on-invoke three-panel rebinding view (Rust `ApplyView`, feature-spec §4.8):
 * the recipe's own moves | the label→peg rebinding | the rebound physical moves.
 * `relabelled` gates the panel.
 * @typedef {object} ApplyView
 * @property {string} name
 * @property {boolean} relabelled
 * @property {[number, number][]} recipe_moves
 * @property {[number, number][]} rebinding
 * @property {[number, number][]} rebound_moves
 */

/**
 * The whole game state every command returns (Rust `Snapshot`). `apply` is
 * populated only by `apply_recipe`, `null` otherwise.
 * @typedef {object} Snapshot
 * @property {string[]} board
 * @property {number[][]} towers
 * @property {number} num_disks
 * @property {number} start_peg
 * @property {number} goal_peg
 * @property {string} goal
 * @property {string} default_name
 * @property {number} moves
 * @property {number} min_moves
 * @property {[number, number, number]} labels
 * @property {[number, number][]} legal
 * @property {boolean} won
 * @property {boolean} board_won
 * @property {number|null} review
 * @property {[number, number][]} rebinding
 * @property {RecipeInfo[]} recipes
 * @property {[number, number][]} history
 * @property {string} message
 * @property {boolean} refused
 * @property {ApplyView|null} apply
 */

// `globalThis.__TAURI__` is injected at runtime by Tauri's `withGlobalTauri` (in the
// webview `globalThis === window`); it has no static type, so reach it through an `any`
// cast, give `invoke` an explicit signature, and cast each call's result to the
// Snapshot / string[] it returns.
/** @type {(cmd: string, args?: Record<string, unknown>) => Promise<unknown>} */
const invoke = /** @type {any} */ (globalThis).__TAURI__.core.invoke;

/** @type {[number, number, number][]} */
const RELABEL_PERMS = [[1, 2, 3], [1, 3, 2], [2, 1, 3], [2, 3, 1], [3, 1, 2], [
  3,
  2,
  1,
]];

// Tier-2 latch: once the player has won at least once this session, the Relabel
// and Recipe menus stay unlocked (dim-don't-remove; feature-spec §3.5).
let wonOnce = false;
// Whether the win celebration has been shown for the current win, so render()
// (which runs on every command) pops the modal once per win, not every frame.
let winCelebrated = false;
// Save-on-discard (the win-celebration UX doc): whether the current won solution
// was reached by replaying a recipe and whether it was already saved; both reset
// when a new game starts.
let wonViaApply = false;
let savedCurrent = false;
// The latest snapshot, so menu actions (Save) can read e.g. the disc count.
/** @type {Snapshot|null} */
let latest = null;

/** The keyboard move's typed from-peg label, or null. @type {number|null} */
let pendingFrom = null;

/**
 * The how-to-move line under the board, or the pending from-peg.
 * @returns {void}
 */
function showMoveHint() {
  el("move-hint").textContent = pendingFrom === null
    ? "Drag a top disc onto another peg, or type the from-peg number, then " +
      "the to-peg number (Esc cancels)."
    : `From peg ${pendingFrom}: type the to-peg number (Esc cancels).`;
}

// Disc drag-drop (spike, mirrored across the GUIs): the physical peg (0,1,2)
// whose top disc is being dragged (null = none), its size, and the pointer
// position on the canvas.
/** @type {number|null} */
let dragSrc = null;
let dragSize = 0;
let dragX = 0;
let dragY = 0;

/**
 * The three peg-centre x-coordinates on a `w`-wide canvas. Shared by the board
 * drawing and the drag hit-test so they agree on where the pegs are.
 * @param {number} w
 * @returns {number[]}
 */
function boardPegCentres(w) {
  const margin = 20;
  const availW = Math.max(w - 2 * margin, 80);
  const pegZoneW = availW / 3;
  return [0, 1, 2].map((i) => margin + pegZoneW * (i + 0.5));
}

/**
 * The physical peg (0,1,2) whose centre is nearest `x` on a `w`-wide canvas --
 * forgiving drop targeting.
 * @param {number} x
 * @param {number} w
 * @returns {number}
 */
function nearestPeg(x, w) {
  const c = boardPegCentres(w);
  let best = 0;
  for (let i = 1; i < 3; i++) {
    if (Math.abs(x - c[i]) < Math.abs(x - c[best])) best = i;
  }
  return best;
}

// --- Graphics board (a <canvas> mirror of the wxDragon DC board; same palettes,
// disc-width curve and layout as rust/hanoi-gui/src/main.rs::draw_board_dc) -----

// Disc colour by size (1-indexed); cycles past 10 discs.
/** @type {[number, number, number][]} */
const DISC_RGB = [
  [232, 80, 80],
  [232, 145, 70],
  [235, 200, 75],
  [170, 210, 80],
  [85, 195, 130],
  [75, 170, 220],
  [100, 130, 220],
  [160, 110, 220],
  [220, 110, 200],
  [185, 145, 110],
];
// Label-badge colour by 0-indexed label: green / orange / purple, darker shades
// of the Okabe-Ito colour-blind-safe set with no blue (feature-spec §3).
/** @type {[number, number, number][]} */
const LABEL_RGB = [[0, 134, 98], [173, 119, 0], [163, 97, 134]];

/** @type {(c: [number, number, number]) => string} */
const rgb = ([r, g, b]) => `rgb(${r},${g},${b})`;
/** @type {(c: [number, number, number], amt: number) => string} */
const darken = ([r, g, b], amt) =>
  `rgb(${Math.floor(r * (1 - amt))},${Math.floor(g * (1 - amt))},${
    Math.floor(b * (1 - amt))
  })`;

/** @param {string} id @returns {HTMLElement} */
function el(id) {
  return /** @type {HTMLElement} */ (document.getElementById(id));
}

// Board colours that follow the OS light/dark theme. `prefers-color-scheme` in
// the webview reflects the desktop's configured theme on all three OSes
// (WKWebView / WebView2 / WebKitGTK), so reading the resolved CSS custom
// properties (style.css's token layer) gives the active palette. The wood and
// disc colours above stay theme-independent. refreshBoardTheme() re-reads these,
// at startup and whenever the OS theme flips while the app is open.
const boardTheme = {
  surface: "rgb(30,36,50)",
  muted: "rgb(170,178,195)",
};

/**
 * Re-read the themeable board colours from the CSS custom properties, so the
 * canvas board matches the current OS light/dark setting.
 * @returns {void}
 */
function refreshBoardTheme() {
  const style = getComputedStyle(document.documentElement);
  /** @type {(name: string, fallback: string) => string} */
  const read = (name, fallback) =>
    style.getPropertyValue(name).trim() || fallback;
  boardTheme.surface = read("--board-surface", boardTheme.surface);
  boardTheme.muted = read("--fg-muted", boardTheme.muted);
}

/**
 * Width of a disc of `size` in an `n`-disc game, up to `maxW` (smallest is 1/3 the
 * largest — a visible difference without being tiny).
 * @param {number} size
 * @param {number} n
 * @param {number} maxW
 * @returns {number}
 */
function discWidth(size, n, maxW) {
  if (n <= 1) return maxW;
  const smallest = maxW / 3;
  return smallest + (maxW - smallest) * (size - 1) / (n - 1);
}

/**
 * Filled + stroked rounded rectangle on the 2D context.
 * @param {CanvasRenderingContext2D} ctx
 * @param {number} x
 * @param {number} y
 * @param {number} w
 * @param {number} h
 * @param {number} r
 * @returns {void}
 */
function roundRect(ctx, x, y, w, h, r) {
  ctx.beginPath();
  // The corner radius, clamped so it never exceeds half the shorter side.
  ctx.roundRect(x, y, w, h, Math.max(0, Math.min(r, w / 2, h / 2)));
  ctx.fill();
  ctx.stroke();
}

/**
 * Paint the <canvas> board from a snapshot: base bar, pegs, size-coloured discs,
 * and the active label badges (+ the 1-2-3 reference row when relabelled).
 * @param {Snapshot} s
 * @returns {void}
 */
function drawBoard(s) {
  const canvas =
    /** @type {HTMLCanvasElement} */ (document.getElementById("canvas"));
  const ctx = /** @type {CanvasRenderingContext2D} */ (canvas.getContext("2d"));
  const w = canvas.width;
  const h = canvas.height;

  ctx.fillStyle = boardTheme.surface;
  ctx.fillRect(0, 0, w, h);

  const n = s.num_disks;
  if (n === 0) return;
  const relabelled = s.rebinding.length > 0;

  const margin = 20;
  const labelBandH = relabelled ? 60 : 36;
  const baseH = 14;
  const availW = Math.max(w - 2 * margin, 80);
  const availH = Math.max(h - 2 * margin - labelBandH - baseH, 80);
  const pegZoneW = availW / 3;
  const discH = Math.min((availH / Math.max(n, 4)) * 0.92, 30);
  const maxDiscW = pegZoneW * 0.92;
  const pegW = Math.max(maxDiscW * 0.07, 8);
  const pegH = availH * 0.95;
  const baseY = h - margin - labelBandH - baseH;
  const pegTopY = baseY - pegH;
  const pegCentres = boardPegCentres(w);

  ctx.lineWidth = 1;

  // Base bar.
  ctx.strokeStyle = "rgb(90,64,38)";
  ctx.fillStyle = "rgb(150,110,70)";
  roundRect(ctx, margin, baseY, w - 2 * margin, baseH, 4);

  // Pegs.
  ctx.strokeStyle = "rgb(120,86,50)";
  ctx.fillStyle = "rgb(160,120,75)";
  for (const cx of pegCentres) {
    roundRect(ctx, cx - pegW / 2, pegTopY, pegW, pegH, pegW / 2);
  }

  // Discs (bottom-up), coloured by size.
  s.towers.forEach((stack, p) => {
    const cx = pegCentres[p];
    stack.forEach((size, idx) => {
      // Omit the disc currently being dragged from its home peg.
      if (p === dragSrc && idx === stack.length - 1) return;
      const dw = discWidth(size, n, maxDiscW);
      const y = baseY - (idx + 1) * discH * 1.04;
      const colour = DISC_RGB[(size - 1) % DISC_RGB.length];
      ctx.strokeStyle = darken(colour, 0.45);
      ctx.fillStyle = rgb(colour);
      roundRect(ctx, cx - dw / 2, y, dw, discH, discH / 3);
    });
  });

  // Active label badges (coloured circles with the label digit).
  const activeLabelY = baseY + baseH + (relabelled ? 18 : labelBandH / 2);
  ctx.textAlign = "center";
  ctx.textBaseline = "middle";
  ctx.font = "13px system-ui, sans-serif";
  pegCentres.forEach((cx, p) => {
    const label = s.labels[p];
    const colour = LABEL_RGB[(label - 1) % LABEL_RGB.length];
    ctx.strokeStyle = darken(colour, 0.4);
    ctx.fillStyle = rgb(colour);
    ctx.beginPath();
    ctx.arc(cx, activeLabelY, 14, 0, 2 * Math.PI);
    ctx.fill();
    ctx.stroke();
    ctx.fillStyle = "rgb(255,255,255)";
    ctx.fillText(String(label), cx, activeLabelY);
  });

  // Default 1-2-3 reference row when relabelled (the physical peg numbers).
  if (relabelled) {
    ctx.fillStyle = boardTheme.muted;
    pegCentres.forEach((cx, p) =>
      ctx.fillText(String(p + 1), cx, activeLabelY + 26)
    );
  }

  // The dragged disc follows the pointer, drawn on top in its size colour.
  if (dragSrc !== null) {
    const dw = discWidth(dragSize, n, maxDiscW);
    const colour = DISC_RGB[(dragSize - 1) % DISC_RGB.length];
    ctx.strokeStyle = darken(colour, 0.45);
    ctx.fillStyle = rgb(colour);
    roundRect(ctx, dragX - dw / 2, dragY - discH / 2, dw, discH, discH / 3);
  }
}

/**
 * Save-before-discard: if a hand-won, unsaved solution is on the board, ask
 * whether to save it as a recipe before a New Game discards it (the
 * save-before-you-close pattern). Resolves once the player chooses; a save is
 * suppressed when the solution was reached by applying a recipe or already
 * saved.
 * @returns {Promise<void>}
 */
async function maybeOfferSaveBeforeDiscard() {
  if (
    !latest || !latest.won || wonViaApply || savedCurrent
  ) {
    return;
  }
  const name = latest.default_name;
  const choice = /** @type {string} */ (
    await new Promise((resolve) => {
      const dialog = document.createElement("dialog");
      dialog.className = "howto";
      const para = document.createElement("p");
      para.textContent = "Save your solution as a recipe before starting over?";
      dialog.appendChild(para);
      const form = document.createElement("form");
      form.method = "dialog";
      const dont = document.createElement("button");
      dont.value = "discard";
      dont.textContent = "Don't save";
      const save = document.createElement("button");
      save.value = "save";
      save.textContent = "Save";
      form.appendChild(dont);
      form.appendChild(save);
      dialog.appendChild(form);
      document.body.appendChild(dialog);
      dialog.addEventListener("close", () => {
        const value = dialog.returnValue;
        dialog.remove();
        resolve(value);
      });
      dialog.showModal();
    })
  );
  if (choice === "save") {
    await invoke("save_recipe", { name });
    savedCurrent = true;
  }
}

/**
 * Paint the whole UI from a snapshot: board, goal line, message, history, the
 * Tier-2 menu gating, the menus, and the apply view.
 * @param {Snapshot} s
 * @returns {void}
 */
function render(s) {
  /**
   * The on-invoke three-panel rebinding view (feature-spec §4.8): the recipe's own
   * moves | the label→peg rebinding | the rebound physical moves, plus the per-step
   * replay log. Shown only under a non-default labelling (nothing to teach otherwise).
   * @param {ApplyView|null} apply
   * @returns {void}
   */
  function renderApplyView(apply) {
    const panel = el("apply-view");
    if (!apply || !apply.relabelled) {
      panel.classList.add("hidden");
      panel.innerHTML = "";
      return;
    }
    // One table, so the three columns scroll together. Clicking a move row
    // selects it across all three columns and marks (▶) the two label→peg
    // bindings that move uses.
    const rows = Math.max(apply.recipe_moves.length, apply.rebinding.length);
    /** @type {(i: number) => string} */
    const row = (i) => {
      const m = apply.recipe_moves[i];
      const k = apply.rebinding[i];
      const r = apply.rebound_moves[i];
      const left = m ? `${i + 1}: ${m[0]} → ${m[1]}` : "";
      const mid = k
        ? `<span class="key-mark"></span>label ${k[0]} → peg ${k[1]}`
        : "";
      const right = r ? `${i + 1}: ${r[0]} → ${r[1]}` : "";
      const attrs = m ? ` class="move-row" data-row="${i}"` : "";
      return `<tr${attrs}><td>${left}</td><td data-label="${
        k ? k[0] : ""
      }">${mid}</td><td>${right}</td></tr>`;
    };
    panel.innerHTML =
      `<h3>Applying &lsquo;${apply.name}&rsquo; under your relabelling</h3>` +
      `<div class="apply-scroll"><table class="apply-table"><thead><tr>` +
      `<th>Recipe (its labels)</th><th>Rebinding (label &rarr; peg)</th>` +
      `<th>Rebound (physical pegs)</th></tr></thead><tbody>` +
      Array.from({ length: rows }, (_, i) => row(i)).join("") +
      `</tbody></table></div>`;
    const table = /** @type {HTMLTableElement} */ (
      panel.querySelector(".apply-table")
    );
    table.addEventListener("click", (e) => {
      const target = /** @type {HTMLElement} */ (e.target);
      const tr = /** @type {HTMLTableRowElement|null} */ (
        target.closest("tr.move-row")
      );
      if (!tr) return;
      const move = apply.recipe_moves[Number(tr.dataset.row)];
      table.querySelectorAll("tr.selected").forEach((t) =>
        t.classList.remove("selected")
      );
      tr.classList.add("selected");
      table.querySelectorAll("td[data-label]").forEach((td) => {
        const cell = /** @type {HTMLTableCellElement} */ (td);
        const mark = cell.querySelector(".key-mark");
        if (!mark) return;
        const label = Number(cell.dataset.label);
        mark.textContent = label === move[0] || label === move[1] ? "▶ " : "";
      });
    });
    panel.classList.remove("hidden");
  }

  /**
   * Fill the Recipe menu: Save current solution (enabled only at a win), then each
   * saved recipe as a row with View / Apply (Apply disabled once the game is solved).
   * @param {Snapshot} s
   * @returns {void}
   */
  function renderRecipeMenu(s) {
    // A won game from any pegs can be saved (feature-spec §4.1).
    const save =
      `<button class="menu-item" data-act="save"${
        s.won ? "" : " disabled"
      }>Save current solution</button>` +
      `<button class="menu-item" data-act="compare"${
        s.recipes.length >= 2 ? "" : " disabled"
      }>Compare recipes…</button><hr />`;
    const body = s.recipes.length === 0
      ? `<span class="menu-empty">(no saved recipes yet)</span>`
      : s.recipes.map((r) =>
        `<div class="recipe-row"><span>${r.name} (${r.disks} discs, peg ${r.start_peg} to peg ${r.goal_peg}, ${r.moves} moves)</span>` +
        `<button class="menu-item" data-act="view" data-name="${r.name}">View</button>` +
        `<button class="menu-item" data-act="apply" data-name="${r.name}"${
          s.won ? " disabled" : ""
        }>Apply</button></div>`
      ).join("");
    el("recipe-panel").innerHTML = save + body;
  }

  /**
   * Show the win pop-up as a modal <dialog> (the teaching hinge), on every win:
   * the shared wording from the backend `win_celebration` command (so the webview
   * reads identically to the other front-ends; the recipe teaching on the first
   * win only), with a single "Got it" dismiss and NO Save button. The inline
   * rebinding view of a relabelled winning apply stays on the page behind it;
   * the save is offered at the New Game boundary (`maybeOfferSaveBeforeDiscard`).
   * @param {boolean} firstWin
   * @returns {Promise<void>}
   */
  async function showWinPopup(firstWin) {
    const lines = /** @type {string[]} */ (
      await invoke("win_celebration", { firstWin })
    );
    const dialog = document.createElement("dialog");
    dialog.className = "howto";
    const heading = document.createElement("h2");
    heading.textContent = lines[0] || "You solved it!";
    dialog.appendChild(heading);
    for (const line of lines.slice(1)) {
      const para = document.createElement("p");
      para.textContent = line;
      dialog.appendChild(para);
    }
    const form = document.createElement("form");
    form.method = "dialog";
    const gotIt = document.createElement("button");
    gotIt.value = "ok";
    gotIt.textContent = "Got it";
    form.appendChild(gotIt);
    dialog.appendChild(form);
    document.body.appendChild(dialog);
    dialog.addEventListener("close", () => {
      dialog.remove();
    });
    dialog.showModal();
  }

  /**
   * Fill the Relabel menu: one item per permutation, the active labelling marked,
   * all disabled while the current game is already solved.
   * @param {Snapshot} s
   * @returns {void}
   */
  function renderRelabelMenu(s) {
    /** @type {(perm: number[]) => boolean} */
    const isActive = (perm) =>
      perm[0] === s.labels[0] && perm[1] === s.labels[1] &&
      perm[2] === s.labels[2];
    el("relabel-panel").innerHTML = RELABEL_PERMS.map((perm) =>
      `<button class="menu-item" data-perm="${perm.join("")}"${
        s.won ? " disabled" : ""
      }>${isActive(perm) ? "● " : "○ "}${perm.join(" ")}</button>`
    ).join("");
  }

  latest = s;
  const firstWin = s.won && !wonOnce;
  wonOnce = wonOnce || s.won;

  // Win celebration (the teaching hinge): the pop-up shows once per win, on
  // every win; the save is offered at New Game.
  if (!s.won) {
    winCelebrated = false;
  } else if (!winCelebrated) {
    winCelebrated = true;
    void showWinPopup(firstWin);
  }

  drawBoard(s);
  el("board").textContent = s.board.join("\n");

  // Tier-1 goal line (always visible).
  el("status").textContent = `${s.goal}    ` +
    `Moves: ${s.moves} / optimal ${s.min_moves}    Labelling: ${
      s.labels.join(" ")
    }`;

  let message = s.message || "";
  if (s.won && !message) {
    message = `Solved in ${s.moves} moves — save it as a recipe to replay it.`;
  }
  // The feedback line under the board (ui-design-principles ruling 8): a refusal
  // in the error colour; the element keeps its height while empty.
  el("message").textContent = message;
  el("message").classList.toggle("refused", s.refused);

  el("rebinding").textContent = s.rebinding.length
    ? "Rebinding: " +
      s.rebinding.map(([l, p]) => `label ${l} → peg ${p}`).join(",   ")
    : "";

  // Tier-1 move history (always visible): the running default-label tally.
  const hist = el("history");
  hist.classList.toggle("empty", s.history.length === 0);
  hist.innerHTML = s.history.length === 0
    ? `<li class="muted">(no moves yet)</li>`
    : s.history.map(([a, b], i) =>
      `<li data-count="${i + 1}"${
        s.review === i + 1 ? ' class="reviewing"' : ""
      }>${a} -&gt; ${b}</li>`
    ).join("");
  /** @type {HTMLButtonElement} */ (el("history-back")).hidden =
    s.review === null;

  // Tier-2 gating: the Relabel and Recipe menus unlock at the first win.
  /** @type {HTMLButtonElement} */ (el("relabel-btn")).disabled = !wonOnce;
  /** @type {HTMLButtonElement} */ (el("recipe-btn")).disabled = !wonOnce;
  renderRelabelMenu(s);
  renderRecipeMenu(s);

  renderApplyView(s.apply);
}

/**
 * Close the open menu-bar dropdown (the menu bar is menubar.js, loaded first).
 * @returns {void}
 */
function closeMenus() {
  /** @type {any} */ (globalThis).hanoiMenuBar.close();
}

/**
 * Wire every control to its backend command and paint the initial snapshot.
 * @returns {Promise<void>}
 */
/**
 * Before a move or an apply while reviewing the history, ask whether to
 * continue from the reviewed move, deleting every later one. On yes the backend
 * truncates the game; on no the reviewed board is redrawn (a dragged disc
 * settles back) and the caller stops.
 * @returns {Promise<boolean>} whether the caller may go on
 */
async function leaveReview() {
  if (!latest || latest.review === null) return true;
  const count = latest.review;
  const total = latest.history.length;
  const later = count + 1 === total
    ? `move ${total}`
    : `moves ${count + 1}–${total}`;
  const choice = /** @type {string} */ (
    await new Promise((resolve) => {
      const dialog = document.createElement("dialog");
      dialog.className = "howto";
      const para = document.createElement("p");
      para.textContent = `Continue from move ${count}? This deletes ${later}.`;
      dialog.appendChild(para);
      const form = document.createElement("form");
      form.method = "dialog";
      const no = document.createElement("button");
      no.value = "no";
      no.textContent = "No";
      const yes = document.createElement("button");
      yes.value = "yes";
      yes.textContent = "Yes";
      form.appendChild(no);
      form.appendChild(yes);
      dialog.appendChild(form);
      document.body.appendChild(dialog);
      dialog.addEventListener("close", () => {
        const value = dialog.returnValue;
        dialog.remove();
        resolve(value);
      });
      dialog.showModal();
    })
  );
  if (choice !== "yes") {
    drawBoard(latest);
    return false;
  }
  render(/** @type {Snapshot} */ (await invoke("continue_from_review")));
  // The game changed, so a saved or replayed win no longer describes it.
  wonViaApply = false;
  savedCurrent = false;
  return true;
}

/**
 * Make a move (button or drop), first leaving history review if needed.
 * @param {number} from
 * @param {number} to
 * @returns {Promise<void>}
 */
async function moveFromHere(from, to) {
  if (!(await leaveReview())) return;
  render(/** @type {Snapshot} */ (await invoke("do_move", { from, to })));
}

/**
 * The two recipes' comparison (feature-spec §4.12), as returned by
 * `compare_recipes`: the heading, the two names, the renaming table rows, the
 * variables, the renaming in the first recipe's letters, the two move lists,
 * each step renamed and the summary; or the refusal.
 * @typedef {[string, number]} Segment
 * @typedef {{ heading: string, names: [string, string],
 *   renaming: [Segment, Segment][], bindings: [Segment, Segment][],
 *   rebindings: [Segment, Segment][],
 *   first: Segment[][], second: Segment[][],
 *   steps: Segment[][], summary: string, refusal: string | null }} ComparisonView
 */

/**
 * Append segments to an element, each peg number in its label colour.
 * @param {HTMLElement} parent
 * @param {Segment[]} segments
 * @returns {void}
 */
function appendSegments(parent, segments) {
  for (const [text, label] of segments) {
    if (label === 0) {
      parent.append(text);
    } else {
      const span = document.createElement("strong");
      span.textContent = text;
      span.style.color = rgb(LABEL_RGB[(label - 1) % LABEL_RGB.length]);
      parent.append(span);
    }
  }
}

/** What the role letters I, T and G stand for (the engine's `ROLE_LEGEND`). */
const ROLE_LEGEND = "I = initial, T = temporary, G = goal";

/** The heading over the rebinding (the engine's `REBINDING_HEADING`). */
const REBINDING_HEADING = "Rebinding (in the first recipe's letters)";

/**
 * Recipe → Compare recipes: a modal <dialog> with two recipe choosers over the
 * comparison: the renaming as a table, the two recipes' moves as the two
 * columns of one table (so a click selects the step in both and they scroll
 * together), and the selected step renamed; to the right of everything, the
 * roles I, T and G as variables, each recipe's peg for each. Every peg number
 * is drawn in its role's colour, so a peg of the first recipe and its image in
 * the second share a colour.
 * @param {string[]} names the saved recipe names (at least two)
 * @returns {Promise<void>}
 */
async function showCompareDialog(names) {
  const dialog = document.createElement("dialog");
  dialog.className = "howto compare";
  const heading = document.createElement("h2");
  heading.textContent = "Compare recipes";
  dialog.appendChild(heading);
  const choosers = document.createElement("p");
  /** @type {HTMLSelectElement[]} */
  const selects = [0, 1].map((side) => {
    const select = document.createElement("select");
    for (const name of names) {
      const option = document.createElement("option");
      option.value = name;
      option.textContent = name;
      select.appendChild(option);
    }
    select.selectedIndex = side;
    return select;
  });
  choosers.append(selects[0], " with ", selects[1]);
  dialog.appendChild(choosers);
  const body = document.createElement("div");
  dialog.appendChild(body);
  const form = document.createElement("form");
  form.method = "dialog";
  const close = document.createElement("button");
  close.textContent = "Close";
  form.appendChild(close);
  dialog.appendChild(form);
  document.body.appendChild(dialog);
  dialog.addEventListener("close", () => dialog.remove());

  /**
   * A table with a header row of `head` and the given body rows.
   * @param {string[]} head
   * @returns {[HTMLTableElement, HTMLTableSectionElement]}
   */
  function table(head) {
    const t = document.createElement("table");
    t.className = "apply-table";
    const headRow = t.createTHead().insertRow();
    for (const text of head) {
      const th = document.createElement("th");
      th.textContent = text;
      headRow.appendChild(th);
    }
    return [t, t.createTBody()];
  }

  /** Redraw the comparison of the two chosen recipes. */
  async function draw() {
    const view = /** @type {ComparisonView} */ (await invoke(
      "compare_recipes",
      { first: selects[0].value, second: selects[1].value },
    ));
    body.replaceChildren();
    if (view.refusal) {
      body.textContent = view.refusal;
      return;
    }
    const intro = document.createElement("p");
    intro.textContent = view.heading;
    const renamingLabel = document.createElement("p");
    renamingLabel.textContent = "Renaming:";
    const [renaming, renamingBody] = table(view.names);
    for (const [left, right] of view.renaming) {
      const tr = renamingBody.insertRow();
      appendSegments(tr.insertCell(), [left]);
      appendSegments(tr.insertCell(), [right]);
    }
    const scroll = document.createElement("div");
    scroll.className = "apply-scroll";
    const [moves, movesBody] = table(view.names);
    scroll.appendChild(moves);
    const stepLine = document.createElement("p");
    stepLine.className = "mono";
    /** @param {number} i the 0-indexed step to select */
    const select = (i) => {
      movesBody.querySelectorAll("tr.selected").forEach((t) =>
        t.classList.remove("selected")
      );
      movesBody.rows[i].classList.add("selected");
      stepLine.replaceChildren();
      appendSegments(stepLine, view.steps[i]);
    };
    view.first.forEach((left, i) => {
      const tr = movesBody.insertRow();
      tr.className = "move-row";
      appendSegments(tr.insertCell(), left);
      appendSegments(tr.insertCell(), view.second[i]);
      tr.addEventListener("click", () => select(i));
    });
    const summary = document.createElement("p");
    summary.textContent = view.summary;
    const main = document.createElement("div");
    main.append(intro, renamingLabel, renaming, scroll, stepLine, summary);
    // The variables, to the right of everything else.
    const variables = document.createElement("div");
    const variablesLabel = document.createElement("p");
    variablesLabel.textContent = "Variables:";
    const [bindings, bindingsBody] = table(view.names);
    for (const [left, right] of view.bindings) {
      const tr = bindingsBody.insertRow();
      appendSegments(tr.insertCell(), [left]);
      appendSegments(tr.insertCell(), [right]);
    }
    const legend = document.createElement("p");
    legend.className = "legend";
    legend.textContent = ROLE_LEGEND.replaceAll(", ", "\n");
    legend.style.whiteSpace = "pre-line";
    const rebindingLabel = document.createElement("p");
    rebindingLabel.textContent = `${REBINDING_HEADING}:`.replace(" (", "\n(");
    rebindingLabel.style.whiteSpace = "pre-line";
    const rebindings = document.createElement("div");
    for (const [from, to] of view.rebindings) {
      const line = document.createElement("div");
      appendSegments(line, [from, [" -> ", 0], to]);
      rebindings.append(line);
    }
    variables.append(
      variablesLabel,
      bindings,
      legend,
      rebindingLabel,
      rebindings,
    );
    body.className = "compare-body";
    body.append(main, variables);
    select(0);
  }

  for (const select of selects) select.addEventListener("change", draw);
  await draw();
  dialog.showModal();
}

async function init() {
  /**
   * Wire disc drag-drop on the <canvas> board (spike, mirrored across the GUIs):
   * press picks up the top disc of the nearest peg, pointer moves it, release
   * drops on the nearest peg and dispatches `do_move` (which validates + reports
   * an illegal drop). Pointer capture keeps the drag alive outside the canvas;
   * dragging is off once won. The keyboard move is the mouse-free path.
   * @returns {void}
   */
  function initBoardDrag() {
    const canvas =
      /** @type {HTMLCanvasElement} */ (document.getElementById("canvas"));
    /**
     * @param {PointerEvent} e
     * @returns {{ x: number; y: number }}
     */
    const canvasPos = (e) => {
      const rect = canvas.getBoundingClientRect();
      return {
        x: (e.clientX - rect.left) * (canvas.width / rect.width),
        y: (e.clientY - rect.top) * (canvas.height / rect.height),
      };
    };
    canvas.addEventListener("pointerdown", (e) => {
      if (!latest || latest.board_won) return;
      const { x, y } = canvasPos(e);
      const peg = nearestPeg(x, canvas.width);
      const stack = latest.towers[peg];
      if (!stack || stack.length === 0) return;
      dragSrc = peg;
      dragSize = stack[stack.length - 1];
      dragX = x;
      dragY = y;
      canvas.setPointerCapture(e.pointerId);
      drawBoard(latest);
    });
    canvas.addEventListener("pointermove", (e) => {
      if (dragSrc === null || !latest) return;
      const p = canvasPos(e);
      dragX = p.x;
      dragY = p.y;
      drawBoard(latest);
    });
    canvas.addEventListener("pointerup", async (e) => {
      if (dragSrc === null || !latest) return;
      const src = dragSrc;
      const target = nearestPeg(canvasPos(e).x, canvas.width);
      dragSrc = null;
      if (target === src) {
        drawBoard(latest); // no move: redraw to settle the disc back on its peg
        return;
      }
      // A move is coming: DON'T repaint the old snapshot first (that would flash
      // the disc back to its source during the await) -- leave the dragged-disc
      // frame up until render() paints the result at the destination.
      const from = latest.labels[src];
      const to = latest.labels[target];
      await moveFromHere(from, to);
    });
    canvas.addEventListener("pointercancel", () => {
      dragSrc = null;
      if (latest) drawBoard(latest);
    });
  }

  initBoardDrag();

  refreshBoardTheme();
  // Repaint the board when the OS flips light/dark while the app is open.
  globalThis.matchMedia("(prefers-color-scheme: dark)").addEventListener(
    "change",
    () => {
      refreshBoardTheme();
      if (latest) drawBoard(latest);
    },
  );

  // The keyboard move (ui-design-principles ruling 7): type the from-peg
  // number, then the to-peg number; Esc cancels. Keys typed into a field, inside
  // an open menu, or while a dialog is open are left alone.
  document.addEventListener("keydown", async (e) => {
    const target = /** @type {HTMLElement} */ (e.target);
    if (target.closest("input, textarea, dialog, .menu-panel") || !latest) {
      return;
    }
    if (e.key === "Escape") {
      pendingFrom = null;
      showMoveHint();
      return;
    }
    if (!["1", "2", "3"].includes(e.key) || latest.board_won) return;
    const label = Number(e.key);
    const from = pendingFrom;
    pendingFrom = null;
    if (from === null) {
      pendingFrom = label;
    } else if (from !== label) {
      await moveFromHere(from, label);
    }
    showMoveHint();
  });

  // History review: clicking a move shows the board as it was after it.
  el("history").addEventListener("click", async (e) => {
    const target = /** @type {HTMLElement} */ (e.target);
    const li =
      /** @type {HTMLElement|null} */ (target.closest("li[data-count]"));
    if (!li) return;
    render(
      /** @type {Snapshot} */ (await invoke("review_move", {
        count: Number(li.dataset.count),
      })),
    );
  });
  el("history-back").addEventListener("click", async () => {
    render(/** @type {Snapshot} */ (await invoke("review_back")));
  });

  // Relabel menu (delegated: the items are re-rendered each snapshot).
  el("relabel-panel").addEventListener("click", async (e) => {
    const target = /** @type {HTMLElement} */ (e.target);
    const raw = target.dataset ? target.dataset.perm : undefined;
    if (!raw) return;
    closeMenus();
    render(
      /** @type {Snapshot} */ (await invoke("relabel", {
        labels: [Number(raw[0]), Number(raw[1]), Number(raw[2])],
      })),
    );
  });

  // Recipe menu (delegated): Save current solution / per-recipe View / Apply.
  el("recipe-panel").addEventListener("click", async (e) => {
    const target = /** @type {HTMLElement} */ (e.target);
    const act = target.dataset ? target.dataset.act : undefined;
    if (!act) return;
    const name = target.dataset.name;
    closeMenus();
    if (act === "save") {
      if (!latest) return;
      render(
        /** @type {Snapshot} */ (await invoke("save_recipe", {
          name: latest.default_name,
        })),
      );
      savedCurrent = true;
    } else if (act === "compare" && latest) {
      await showCompareDialog(latest.recipes.map((r) => r.name));
    } else if (act === "view" && name) {
      // The recipe's steps, one per line.
      alert(
        /** @type {string[]} */ (await invoke("show_recipe", { name })).join(
          "\n",
        ),
      );
    } else if (act === "apply" && name) {
      if (!(await leaveReview())) return;
      render(/** @type {Snapshot} */ (await invoke("apply_recipe", { name })));
      if (latest && latest.won) wonViaApply = true;
    }
  });

  el("newgame").addEventListener("click", async () => {
    const discs = parseInt(
      /** @type {HTMLInputElement} */ (el("discs")).value,
      10,
    ) || 3;
    const startPeg = parseInt(
      /** @type {HTMLSelectElement} */ (el("start-peg")).value,
      10,
    );
    const goalPeg = parseInt(
      /** @type {HTMLSelectElement} */ (el("goal-peg")).value,
      10,
    );
    if (startPeg === goalPeg) {
      // Refused before any save offer; the backend gives the same reason.
      render(
        /** @type {Snapshot} */ (await invoke("new_game", {
          discs,
          startPeg,
          goalPeg,
        })),
      );
      return;
    }
    closeMenus();
    await maybeOfferSaveBeforeDiscard();
    render(
      /** @type {Snapshot} */ (await invoke("new_game", {
        discs,
        startPeg,
        goalPeg,
      })),
    );
    wonViaApply = false;
    savedCurrent = false;
  });

  // New Game (Same Size): restart at the current disc count (no new command --
  // "same size" is just the live num_disks), matching the wx front-ends.
  el("newgame-same").addEventListener("click", async () => {
    const discs = latest ? latest.num_disks : 3;
    // Same pegs as the current game.
    const startPeg = latest ? latest.start_peg + 1 : 1;
    const goalPeg = latest ? latest.goal_peg + 1 : 3;
    closeMenus();
    await maybeOfferSaveBeforeDiscard();
    render(
      /** @type {Snapshot} */ (await invoke("new_game", {
        discs,
        startPeg,
        goalPeg,
      })),
    );
    wonViaApply = false;
    savedCurrent = false;
  });

  // How-to-Play dialog: opens from the Help menu, and once automatically on first run.
  const dialog = /** @type {HTMLDialogElement} */ (el("howto-dialog"));
  el("howto").addEventListener("click", () => {
    closeMenus();
    dialog.showModal();
  });

  // Text / Graphics board toggle (the graphics canvas is the default view, as in
  // the wxDragon GUI; the monospace text board is one click away).
  el("toggle-view").addEventListener("click", (e) => {
    const canvas =
      /** @type {HTMLCanvasElement} */ (document.getElementById("canvas"));
    const text = el("board");
    const btn = /** @type {HTMLElement} */ (e.target);
    const showText = canvas.classList.toggle("hidden");
    text.classList.toggle("hidden", !showText);
    btn.textContent = showText ? "Graphics view" : "Text view";
  });

  render(/** @type {Snapshot} */ (await invoke("snapshot")));
  dialog.showModal();
}

globalThis.addEventListener("DOMContentLoaded", init);
