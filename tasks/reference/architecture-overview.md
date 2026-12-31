# hanoi — architecture overview

**Reference document** — the command-dispatch data flow shared by all three frontends,
and the one genuinely subtle invariant (recipes stored in default-label space,
reinterpreted under the current labeling). This repo's first reference doc. Not a task;
update in place. Created 2026-08-27 (William Emerison Six <billsix@gmail.com>) from a
direct read (load-bearing anchors verified).

## Data flow: model → dispatch → commands → presenter → frontends

Input (from any frontend) → `commands.parse` produces a `Command` (a union of command
types, `commands.py`) → `GameSession.dispatch` (`engine.py`) runs an isinstance chain
and returns a `DispatchResult` (`lines` to show + a `quit` flag) → the frontend renders
`lines` and honors `quit`. The **three frontends share `engine.dispatch`**:

- **CLI** — `hanoicli.py` (stdin loop; the sole printer of the valid-moves string). At
  an interactive TTY it installs `readline` Tab-completion (verbs at line start; recipe
  names after `apply `/`show `) and reads via `input()`; **all interactive behavior is
  gated on `in_ is sys.stdin and sys.stdin.isatty()`** (`_is_interactive`), so an
  injected `io.StringIO` stream — what the tests use — takes the plain `readline()` path
  and its output stays byte-identical. The completion logic is a pure
  `_completions(buffer, text, registry)` (unit-tested without a PTY). The post-win save
  prompt defaults to `solve-<n>-<start>to<goal>` (Enter accepts, `-` skips), mirroring
  the GUI.
- **curses** — `hanoigame.py` (its column size check routes through
  `presenter.min_cols`; the row check stays local because it depends on this frontend's
  msg/hint layout — see "Orphan cleanup").
- **wx GUI** — `hanoigui.py` (XRC-driven; recipe apply/save wired to buttons, e.g.
  `recipe_apply` at `hanoigui.py:164,199`).

## The subtle invariant (the durable insight): recipes live in default-label space

Recipes (`recipe.py`) store their moves in **default-label space** and are
**reinterpreted under the current labeling at apply time** — that relabel-and-replay is
the teaching point.

- `apply_iter` (`recipe.py:129`) is the production replay path (no disk-count check, so
  a small recipe can act as a **sub-routine** inside a larger solve).
- `apply` (`recipe.py:184`) is a **test-only** convenience (production uses
  `apply_iter`).
- Relabeling math live in the presenter (`presenter.py` — the `Labelling` enum + tuple
  maps; `peg_color` follows the *label*, not the physical peg).
- The recipe registry is **RAM-only** (`recipe.py:92`) — no persistence.

### Making the rebinding visible (the teaching *display*, 2026-09-14)

That relabel-and-replay is now *shown* to the student, not just performed, as an
in-session step (no persistence). The pure logic is shared, in `recipe.py`:

- `rebinding(labelling)` — each recipe label 1..3 → the physical peg it resolves to (the
  full labeling permutation; identity under `ONE_TWO_THREE`).
- `rebound_moves(moves, labelling)` — a move list rewritten onto physical pegs (works
  for a recipe's moves *or* a single typed move).
- `format_rebinding_table(moves, labelling, left_header=…)` — the three aligned text
  columns (moves-in-their-labels │ label→peg key │ rebound-to-pegs); empty under the
  default labeling.

Wiring, one behavior across all three frontends: **CLI/curses** get it from the shared
engine — `_handle_apply` prepends the table, and
`GameSession.move_teaching_lines(cmd, result)` supplies it after a plain move. **Key
architecture note:** `move_teaching_lines` lives beside `dispatch`, *not* inside
`_handle_move`, because the **GUI treats a move's non-empty `result.lines` as an error**
(illegal-move popup) — so teaching text must not ride a move's lines. The **wx GUI**
instead shows a non-modal three-panel dialog (two synced scroll lists flanking the key)
from `_show_rebinding_dialog`. The **curses** message area is only `MSG_AREA_LINES`
tall, so output taller than it (the ~11-line apply table) opens a scrollable pager
(`_show_pager`). Work record:
`tasks/archive/2026/09/14/record-recipe-bindings-and-show-rebinding.md`.

### wx/GTK gotchas (both cost real debugging time — 2026-09-14/15)

- **Sizer alignment flags are orientation-specific.** A *vertical* alignment flag
  (`wx.ALIGN_CENTER_VERTICAL`) inside a **vertical** `BoxSizer` raises a
  `wxAssertionError` on GTK ("only horizontal alignment flags can be used in vertical
  sizers") — use `ALIGN_CENTER_HORIZONTAL` and let stretch spacers do vertical
  centering. (Mirror for horizontal sizers.)
- **Don't use radio menu items for an action that can be re-selected on wxGTK — use
  normal items.** wxGTK emits **no** `wx.EVT_MENU` when the user clicks the radio item
  GTK already considers active: the click is swallowed *before Python sees it*, so the
  handler never runs. GTK's active radio also persists across state resets (`_new_game`)
  and drifts from the model, so "the item GTK thinks is active" is frequently not the
  model's state — and clicking the item you actually want then does nothing. This caused
  a stubborn relabel bug (`hanoigui`, 2026-09): the relabel to the peg order left active
  by the *previous* game silently failed (repro: solve n=3 + save, n=4 ending on `2 1 3`
  \+ save, then n=5 → relabel to `2 1 3` did nothing). **Two fixes that operated in
  `_refresh`/`_on_relabel_menu` failed**, because the failing click produces no event at
  all — nothing handler-side can rescue it. The fix that worked: make the relabel items
  **normal (non-radio) `wxMenuItem`s** (which always emit on every click) and show the
  active one with a leading `●` bullet via `SetItemLabel` in `_refresh` (display-only;
  `SetItemLabel` emits nothing). The maintainer confirmed the exact repro relabels to
  `2 1 3` first-click after the change. Rule of thumb on wxGTK: a radio menu item is
  safe only when re-selecting the active choice is genuinely a no-op you never need an
  event for (e.g. board-style Text/Graphics, whose handler early-returns anyway);
  anything you might click again to re-fire must be a normal item. Never treat a wxGTK
  radio's checked state as source of truth — keep state in the model and reflect it into
  the menu's *labels*.

## Orphan cleanup (done 2026-09-15)

The formerly-orphaned helpers were resolved — routed where the presenter helper
genuinely matched, deleted where it didn't, documented where it's a legitimate public
API:

- **`presenter.min_cols`** — now WIRED: curses `_required_cols` calls it (they were
  byte-identical, `total_width(n) + 4`).
- **`presenter.min_rows`** — DELETED. It (`n + 7`) did *not* match the curses rows
  requirement (`_required_rows` = `n + 14`, which accounts for this frontend's
  `MSG_AREA_LINES`/ `HINT_AREA_LINES`), and the presenter has no business knowing those
  layout constants — so the curses rows check stays authoritative and local.
- **`presenter.render_with_legend`** — now WIRED into `hanoicli._print_board` (it
  returns `render(...) + ["Moves: N"]`, byte-identical to what the CLI built by hand).
- **`recipe.apply`** — kept as a documented public eager convenience over `apply_iter`
  (the engine uses `apply_iter` for streaming; `apply` is exercised by the tests).
- **`hanoirecursive.py` / `hanoiiterative.py`** — module docstrings now state they are
  standalone teaching scripts with no importers.

Work record: `tasks/archive/2026/09/15/wire-or-remove-orphaned-presenter-helpers.md`.

## Module map (teaching intent per file)

Every artifact models the same "solve small, relabel, replay" idea in a different
medium:

- `python/src/hanoigame/hanoimodel.py` — pure game state (`HanoiGame`, `Move`,
  `ValidMove`, `move_options()`). No I/O.
- `python/src/hanoigame/hanoirecursive.py` — pedagogical recursion: hand-written
  `hanoi_1..4` repeat the recursive shape four times before `hanoi_n` generalizes.
  `@snoop()`-decorated so a student can watch the call/return trace; args named
  `i / t / g` (initial / temporary / goal) to match the RST tutorial.
- `python/src/hanoigame/hanoiiterative.py` — same algorithm, no recursion: grows a
  move-list string by applying two label swaps (`swap_temporary_and_goal` = 2↔3,
  `swap_initial_and_temporary` = 1↔2) to the previous solution. The relabeling trick
  made fully explicit.
- `python/src/hanoigame/` also holds `presenter` (render + 6 peg labelings), `commands`
  (typed parser), `engine` (shared dispatcher), `recipe` (record/replay in label-space),
  the three front-ends (`hanoicli`, `hanoigame`, `hanoigui`), `board_renderers` (text +
  `wx.GraphicsContext`), and `hanoi.xrc`.
- `bash/` — the same pedagogy as a Unix pipeline: `hanoi1.sh` prints the trivial move;
  `hanoi2/3/4.sh` compose smaller solutions piped through `tr`-based relabel filters
  (`1to2.sh`, `2to3.sh`, …); `hanoin.sh` is the recursive generalization;
  `oneLineAtATime.sh` paginates output one move per Enter.
- `tools/` — repo dev scripts. `gen_byhand.py` generates `docs/source/byhand4/5.rst`
  from the Hanoi recursion (see the `docs/source/` note below).
- `docs/source/` — Sphinx tutorial mirroring the game: `intro` states the rules,
  `byhand1` walks all six 1-disc moves, `byhand2` introduces the I/T/G substitution,
  `byhand3`/`byhand4`/`byhand5` extend the same pattern to 3, 4 and 5 discs. `:ref:`
  cross-links each sub-problem back to the smaller solution it reuses. Note:
  `byhand4`/`byhand5` were **generated** from the standard Hanoi recursion (the move
  tables and the scaled ASCII start→goal art) to match `byhand3`'s structure — do not
  hand-edit them; regenerate with `tools/gen_byhand.py` (idempotent) if the format
  changes or to add further pages. `python/tests/test_byhand_drift.py` guards this — it
  fails the pytest gate if either page drifts from the generator's output.
- `workbook/` — the printable companion to the RST tutorial, built by
  `make -C workbook`:
  - `induction-workbook.tex` → PDF via pdflatex + TikZ: a fill-in-by-hand booklet
    written at a **fifth-grade reading level** (cover; "the big idea", the swap keys,
    move names and how to use the booklet; a picture-led worked example making Sheet 2
    from Sheet 1; one sheet per n=1..5; a "for grown-ups" page; an **answer key**; a
    cut-out disc page) teaching the method on concrete **numbered pegs 1/2/3**, read
    **top-to-bottom** (Step A move top n−1 discs peg 1→2 / Step B move the biggest disc
    peg 1→3 / Step C move n−1 discs peg 2→3). Reusing the n−1 sheet is a constant swap,
    shown as a printed **key** (Step A: 1 stays 1, 2 becomes 3, 3 becomes 2; Step C: 1
    becomes 2, 2 becomes 1, 3 stays 3). **Every move has one fixed name, "Sheet N, move
    K"** (K = 1..2^N−1 straight through A, B, C), printed where the move is written and
    wherever it is copied; there is no "old"/"new" wording. A copy row reads: the copied
    move's name → its from/to boxes → swap → this move's from/to boxes → this move's
    name, the paper form of the game's three-panel rebinding view (Recipe | Rebinding |
    Rebound). Each box carries a small "from"/"to" tag, so every box is uniquely named.
    Each sheet says where the previous sheet's moves sit (Step A / B / C). The answer
    key at the back lists every row of every sheet under the same names, with the copied
    move as well as the swapped one. Its rows are data (`\keycopy`/`\keyone`) checked by
    replaying each sheet on a simulated board. The grown-ups page maps a sheet to the
    game's `relabel 1 3 2` / `apply solve-<n−1>-1to3` / `1 -> 3` / `relabel 2 1 3` /
    `apply` sequence. Uses only packages the book image ships (tikz, lmodern; no
    `enumitem` or `needspace`). Gotcha: never draw a peg picture inside a positioned
    TikZ node (`right=`, `below=`); the inner picture inherits the positioning and every
    disc number shifts off its disc. Note this differs from the RST book's `byhand*`
    pages, which teach the same idea with I/T/G role labels. Design rationale: archived
    `tasks/archive/2026/09/16/redesign-induction-workbook-flow.md` (why numbered pegs
    beat I/T/G and shapes; box size; flow) and
    `tasks/archive/2026/11/06/workbook-kid-readable-rewrite.md` (reading level, move
    names, the worked example, the answer key). Extending to 8 discs was analysed and
    shelved: `tasks/archive/2026/11/05/workbook-extend-to-8-discs.md`.

## Documentation & roadmap history

- The original step-by-step roadmap (`PLAN.md`, steps 1–8 done, step 9 OpenGL attempted
  and reverted) and the original design-notes doc (`NOTES.md`) were archived under
  `tasks/archive/<YYYY>/<MM>/<DD>/` once their content was folded into README/CLAUDE.
- Optional follow-ons (descoped from the completed roadmap): recipe persistence to disk,
  a step-mode replay UI, a curses pass 2.

## Typing, docstrings & the type-check gate (2026-09-15)

The whole Python tree (`src` **and** `tests`) is **fully typed, dataclass-ified, and
Google-docstringed**, and stays that way via a gate:

- **`make type-check`** runs `ty` (Astral) over `src` then `tests` in-container
  (`entrypoint/type-check.sh` — portable host/container, *accumulating* so both steps
  always run and any diagnostic fails the gate). Kept **separate** from `make format`
  (ruff) so formatting stays fast. ruff and ty are pinned in `python/requirements.txt`
  and pip-installed from PyPI, not dnf, so a Fedora update cannot change the gates'
  findings.
- **Maximal local annotations are a deliberate hanoi-specific choice** (2026-09-15):
  *every* binding is annotated — every signature (params + returns), and every local,
  module constant, and loop/unpack/`with`-as target — not just the ones that "add
  information". This is stricter than the shared
  `github.com/billsix/runClaudeInContainer:tasks/reference/coding-standards/python-coding-standard.md`
  default, which was left unchanged. The only bindings left bare are the ones that
  **can't** be: comprehension / generator-expression variables (separate scope, no
  syntax), and the `xrcctrl = wx.xrc.XRCCTRL` function alias (annotating its return
  narrows XRCCTRL's dynamic result and breaks the specific-control method calls
  downstream).
- **Line width is one source of truth:** `[tool.ruff] line-length = 80` in
  `python/pyproject.toml` governs *both* `ruff format` and the E501 lint;
  `entrypoint/format.sh` passes **no** `--line-length` flag. (They used to disagree —
  config defaulted to 88, the script forced 80.)

**Typing patterns worth knowing before editing the GUI/model** (each cleared a real `ty`
diagnostic): `hanoigui.HanoiFrame.session` is declared **non-Optional** (`_new_game`,
called in `__init__`, always sets it before any handler runs); `board_renderers` passes
the narrowed `game`/`labelling` into `_paint_game` rather than reading the Optional
attributes; a `registry.get(name)` whose `name` came from `registry.names()` is narrowed
with `assert … is not None`; `HELP_TEXT: str` so `.splitlines()` is `list[str]` (not the
invariant `list[LiteralString]`); and `BoardRenderer.__init__(self, parent)` exists only
to declare the constructor contract so `type[BoardRenderer]` is constructible with a
parent. Also fixed a latent bug on the way: `ValidMove.action`'s `default_factory=noop`
had set the default to `None` (the *result* of `noop()`); it is now
`default_factory=lambda: noop`.

## Cross-links

- `tasks/archive/2026/09/14/record-recipe-bindings-and-show-rebinding.md` +
  `tasks/archive/2026/09/16/latex-workbook-solve-1-5.md` (+ its refinement
  `tasks/archive/2026/09/16/redesign-induction-workbook-flow.md`) — all build on the
  recipe/relabelling model mapped here.
