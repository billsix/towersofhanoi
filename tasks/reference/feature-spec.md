# hanoi — feature specification (UI-independent)

**What this is:** the definition of what the hanoi program *is* and *does*, independent
of any user interface or implementation language. It states the rules, the domain
concepts, and every feature — for each: what the user can do, what the UI must show, and
**why** (the teaching intent). UI-category advice (TUI/CLI and GUI) follows at the end,
and a per-implementation **compliance checklist** closes the doc.

**Authority:** extracted from the **Python package** `python/src/hanoigame/` (the
behaviour oracle; see the repo-root `CLAUDE.md`). Where this spec and the Python code
disagree, that is a bug in one of them to reconcile — the spec and Python are kept in
step; the Rust, C++, and bash implementations conform to this spec. Written 2026-10-25
(William Emerison Six <billsix@gmail.com>). This is a reference doc — updated in place,
never archived.

## 1. Purpose & teaching intent

hanoi is a **teaching program**. The goal is not recursion for its own sake but learning
to solve the puzzle **by hand via peg relabelling**: solve a small stack, then reuse
that solution as a black box for a bigger stack by relabelling the pegs ("solve small,
relabel, replay"). **Every feature serves that idea** — especially recipes (save a
solve), relabelling (rename the pegs), and the rebinding display (see the relabelling
made concrete when a recipe is replayed). A UI that omits the relabelling/recipe/
rebinding features is not a hanoi UI in this sense, even if it can solve the puzzle.

## 2. The rules of Towers of Hanoi

- Three **pegs** and **N disks** of distinct sizes. The game starts with all N disks on
  the **start** peg (peg 1 unless the player chose another at New Game, §4.1), largest
  on the bottom, smallest on top.
- A **move** takes the **top** disk off one peg and places it on another peg. A move is
  **legal** only if the destination peg is empty or its top disk is **larger** than the
  disk being moved (never a larger disk onto a smaller one).
- The game is **won** when all N disks are stacked on the **goal** peg (peg 3 unless
  chosen otherwise; never the start peg).
- The **optimal** solution takes `2^N − 1` moves (shown as a target, not enforced).

(Source: `hanoimodel.py` — `HanoiGame`, `move_options`, `check_win_condition`;
`engine.min_moves`.)

## 3. Domain concepts (UI-independent vocabulary)

- **Physical pegs.** The three pegs have fixed physical positions (internally 0,1,2). By
  default the start peg is physical peg 1 and the goal peg is physical peg 3 (1-indexed
  as the user sees them); New Game can choose any other pair of different pegs (§4.1).
  Choosing them renames nothing: pegs 1, 2 and 3 keep their numbers and places, so start
  2 puts the tower on the centre peg.
- **Labels and the six labellings.** The pegs the user *sees* are 1-indexed **labels**.
  A **labelling** assigns the labels 1,2,3 to the three physical pegs — there are
  **six** (every permutation of 1,2,3). The **default** labelling is `1,2,3` (label =
  physical position). Relabelling changes which label sits on which physical peg; it
  never moves disks. (Source: `presenter.Labelling`.)
- **Colour follows the label, not the peg.** When a UI colours the pegs, the colour
  tracks the *label* (label 1 / 2 / 3 keep their colour across a relabel), so the
  student can keep tracking "label 1 is the green peg" after relabelling. (Source:
  `presenter._PEG_COLOR_BY_LABEL`, `peg_color`.)
- **The palette:** labels 1, 2, 3 are green `#008662`, orange `#AD7700` and purple
  `#A36186`, darker shades of the Okabe–Ito colour-blind-safe set, with no blue: a
  selected list row is blue on most desktops, and a blue (or red) peg number vanished on
  it. They read on a light or dark list and on the board. A list whose rows carry these
  colours draws its selected row pale (`#E4E4E4`) with dark plain text, in place of the
  theme's highlight. A terminal uses its nearest colours: green, yellow and magenta
  (William Emerison Six <billsix@gmail.com>, 2026-12-17; record
  `tasks/archive/2026/12/17/role-and-label-colours-without-blue.md`).
- **Default-label space.** Moves are recorded and stored as **physical** peg pairs
  (1-indexed = the default labelling), independent of whatever labelling was active when
  they were made. (Source: `recipe` module docstring; `engine._handle_move` records
  `fp+1, tp+1`.)
- **Recipe.** A saved, named sequence of moves (in default-label space) plus the disk
  count it solves. (Source: `recipe.Recipe`, `Recorder`, `RecipeRegistry`.)
- **Rebinding.** When a recipe is replayed under a **non-default** labelling, each move
  in the recipe's own labels maps to a **physical** peg — the **rebinding** (recipe's
  labels → physical pegs). The recipe's moves expressed on the physical pegs are the
  **rebound moves**. The default labelling has no rebinding to show. (Source:
  `recipe.rebinding`, `rebound_moves`, `format_rebinding_table`.)

## 3.5 Learning flow / progressive disclosure (information architecture)

hanoi's audience is a user who does **not already know** how to solve Towers of Hanoi
and who learns by **incremental discovery** (§1). The features in §4 are therefore
presented in **three tiers keyed to the learner's journey**, not all at once. The
rationale and the Apple-HIG grounding live in `tasks/reference/ui-design-principles.md`;
this section is the contract every UI conforms to.

- **Tier 1 — the core workspace, always visible.** The board; a one-line **goal**
  statement; the **move history** (§4.11, always visible — numbered, default 1-2-3
  labels, live count vs the optimal `2^N−1`); legal/illegal-move feedback (§4.2). This
  tier alone is enough to play and win a first game with no knowledge of recipes or
  relabelling.
- **Tier 2 — revealed at the first win.** Relabelling (§4.3) and saving a recipe (§4.5).
  These are meaningless before a win (a recipe can only be saved after winning, §4.5;
  relabelling has no motivation until there is a solved stack to reuse). The **win**
  (§4.9) is the teaching hinge: on winning, the UI offers the next step — save this
  solve, start a larger stack, reuse it under a relabelling. This is realized as an
  **explicit win celebration** (§4.9), not merely by enabling the menus. Tier-2
  affordances become available (not forced) at the first win and **stay available for
  the rest of the session**.
- **Tier 3 — advanced / reference, out of the main workspace.** Recipe list / show /
  apply (§4.6–4.8) and the three-panel rebinding view (§4.8). Present and discoverable,
  but never competing with the board: a **menu** in a GUI, a **secondary tab or toggled
  panel** in a TUI.

**Gating is "dim, don't remove"** (perceived stability): before the first win a Tier-2/3
affordance is **disabled with a hint** ("available after your first win"), not absent —
the layout stays stable. **Onboarding:** every UI shows an always-present **goal line**
and offers a dismissible **"How to play"** (the rules + the one legal-move rule + "solve
small, relabel, replay"); implicit teaching is not sufficient for an audience that does
not know the puzzle.

## 4. Features — what the user can do

Each feature lists *what it does*, what the UI must let the user **see**/**do**, and
**why**.

### 4.1 Start a game with a chosen disk count, start peg and goal peg

- **Does:** begins a fresh game with N disks, all on the chosen **start peg**, won when
  all are on the chosen **goal peg**, default labelling, empty move count. The start and
  goal default to **peg 1 and peg 3**; any two **different** physical pegs may be
  chosen. A start equal to the goal is refused with the reason "The start and goal pegs
  must be different pegs." (Python `presenter.start_goal_error`). Relabelling (§4.3) is
  separate and unaffected. (Decided by William Emerison Six <billsix@gmail.com>,
  2026-12-02.)
- **See:** the initial board; a goal line naming both pegs ("Goal: move all 3 discs from
  peg 2 to peg 1", Python `presenter.format_goal`). **Do:** choose N, and optionally the
  start and goal pegs, with 1 and 3 preselected. Text UIs take them on the disc-count
  prompt (`3` is the default game, `3 2 1` is three discs from peg 2 to peg 1;
  `presenter.parse_new_game`); GUIs show two peg pickers beside the disc count (a
  dialog, or New Game submenus).
- **Recipes from any start and goal.** A won game from any start peg to any goal peg can
  be saved as a recipe (§4.5); the recipe records its start and goal pegs, and its
  default name carries them. Saved recipes **apply** in any game, unchanged: the moves
  replay through the current labelling, and the recipe's start and goal are shown, never
  used to remap. Two recipes saved from different pegs can be put side by side to see
  that one is a renaming of the other. (William Emerison Six <billsix@gmail.com>,
  2026-12-03, reversing the 2026-12-02 rule that only a peg 1 → peg 3 game could be
  saved; record `tasks/archive/2026/12/03/save-recipes-from-any-start-and-goal.md`.)
- **Why:** small N first is the whole method — you solve N, then relabel and reuse it
  for N+1. A different start and goal makes the student re-see a solved tower from
  another angle ("the point is to make it so the student can gain some flexibility in
  their thinking").

### 4.2 Make a move

- **Does:** moves the top disk from one labelled peg to another, if legal; increments
  the move count; records the move (in default-label space).
- **See:** the updated board and move count; on an **illegal/invalid** move, a reason —
  distinct messages for: label out of range, source == destination, source peg empty,
  and "larger on smaller" (naming the two disks). (Source: `commands._move_or_error`,
  `engine._handle_move`.)
- **Do:** specify a from-peg and a to-peg **in the current labels**.
- **Why:** the player drives the solve; clear rejection reasons teach the legal-move
  rule.

### 4.3 Relabel the pegs

- **Does:** sets the current labelling to a chosen permutation of 1,2,3 (physical pegs
  1,2,3 now show as a,b,c). Disks do not move.
- **See:** confirmation of the new labelling; thereafter the board's label row shows the
  new labels **and** a reference row showing the physical 1,2,3 underneath (so both are
  visible). (Source: `presenter.render` default-reference row;
  `engine._handle_relabel`.)
- **Do:** pick a labelling (a permutation of 1,2,3); a non-permutation is rejected with
  a reason.
- **Why:** relabelling is the mechanism that lets a solved sub-problem be reused — the
  core lesson.

### 4.4 View valid moves

- **Does:** reports the currently legal moves, expressed **in the current labels**,
  sorted.
- **See:** the list of legal moves (or "no valid moves"). (Source:
  `engine.valid_moves_str`.)
- **Why:** scaffolds the learner without solving it for them.

### 4.5 Record and save a recipe

- **Does:** every legal move (typed or applied) is recorded; **after a win**, the move
  sequence can be **saved** under a name as a recipe (with its disk count and its start
  and goal pegs, 1-indexed, from any game, §4.1). Saving under an existing name
  overwrites it (reported). Saving is only meaningful after winning. (Source:
  `Recorder`, `engine.save_recipe`; `save` dispatched mid-game returns the "only works
  after winning" guidance.)
- **See:** a save confirmation (or overwrite notice); the prompt/affordance to name a
  recipe on winning (part of the win celebration, §4.9 — offered on **every** win,
  prefilled `solve-<N>-<start>to<goal>`).
- **Default name (required of every UI):** the save prompt MUST **prepopulate** the name
  field with the default **`solve-<N>-<start>to<goal>`**, where N is the disk count and
  start and goal are the game's 1-indexed physical pegs (a 3-disc game from peg 1 to peg
  3 defaults to `solve-3-1to3`, from peg 2 to peg 3 to `solve-3-2to3`), which the user
  accepts as-is or edits. One shared helper per implementation builds it (Python
  `presenter.default_recipe_name(num_disks, start_peg, goal_peg)`, reached through
  `GameSession.default_recipe_name()`); a save affordance that collects a name must
  offer it pre-filled, so the common case is one confirmation.
- **Do:** name and save the just-won solution (accept or edit the prefilled default).
- **Why:** a saved small solve is the black box you replay (under a relabelling) to
  solve a bigger one.

### 4.6 List recipes

- **Does:** lists every saved recipe with its disk count, its start and goal pegs, and
  its move count (`solve-3-2to3  (3 discs, peg 2 to peg 3, 7 moves)`). (Source:
  `engine._handle_list`.)
- **See:** the saved recipes (or "none yet"). **Do:** request the list.

### 4.7 Show a recipe

- **Does:** prints a named recipe's moves in order (in default-label space), with its
  disk count, start and goal pegs and move count. (Source: `engine._handle_show`.)
  **See:** each step `from -> to`. **Do:** name the recipe.
- **Why:** inspect the stored solution independent of replaying it.

### 4.8 Apply (replay/invoke) a recipe — the rebinding moment

- **Does:** replays a named recipe's moves **translated through the current labelling**,
  applying each to the board (recording the applied moves), stopping with a reason if a
  step is illegal in the current state. (Source: `engine._handle_apply`,
  `recipe.apply_iter`.)
- **See — and this is the parity-critical part:**
  1. the **recipe** being invoked (its moves),
  2. the **rebinding** — the recipe's own labels → the physical pegs they map to under
     the current labelling (shown only when a non-default labelling is active; the
     default has no rebinding),
  3. the **rebound move set on the global/physical pegs** — the recipe's moves expressed
     on the physical pegs,
  4. a final **"Done."** (or "stopped — <reason>" on an illegal step). These three —
     recipe moves, the label→peg rebinding, the rebound physical moves — are the
     **three-panel rebinding view** (`recipe.format_rebinding_table`:
     `<left_header> | Rebinding (label -> peg) | Rebound (physical pegs)`).
- **Per-step log — only under the default labelling** (decision 2026-10-31, William
  Emerison Six <billsix@gmail.com>): the per-step `step N: <from> -> <to>` lines are
  shown **only** when no table is shown (the default labelling). **Under a relabelling
  the per-step log is omitted** — the three-panel table's left and right columns already
  list every recipe move and its rebound physical move, so a per-step log merely repeats
  the Rebound column (it confused readers). Text UIs (CLI/TUI) follow this; GUIs show
  the three panels as their own view and summarise to a move count.
  (`engine._handle_apply`.)
- **Linked rows (GUIs; decided 2026-11-21, William Emerison Six <billsix@gmail.com>):**
  the recipe and rebound columns line up move for move, so they behave as one:
  **scrolling** one scrolls the other to the same top row, **selecting** a move selects
  the same row on the other side, and the key **marks** (▶, or `>` where the font has no
  ▶) the two label→peg bindings the selected move uses (its from- and to-label). A
  toolkit with a table draws the view as one table (ImGui, egui, the Tauri DOM, and Rust
  wxDragon's single list box, since its `ListBox` cannot read or set its scroll
  position); the Python and C++ wx dialogs keep two list boxes linked by mirroring the
  selection and polling the top row.
- **Do:** name a recipe to invoke under the current labelling.
- **Why:** this is where the relabelling method becomes concrete — the learner *sees*
  their small solve, under the current renaming, become the moves that advance the
  bigger puzzle. (Rationale:
  `tasks/archive/2026/09/14/record-recipe-bindings-and-show-rebinding.md`.)

### 4.9 Win detection + celebration (the teaching hinge)

- **Does:** detects the win (all disks on the goal peg) and surfaces it with the move
  count vs. the optimal `2^N − 1`, **as an explicit celebration + recipe-discovery
  moment** — not merely by enabling the Tier-2 menus. **On every win** the UI
  congratulates and reports the result (optimal, or how many over the minimum); **on the
  player's first win of the session** it additionally **teaches what recipes are**
  ("solve small, relabel, replay"), so a novice discovers the method instead of missing
  the quietly unlocked menu. A **GUI** shows this as a **pop-up on every win** (any
  start and goal peg, after any New Game); when the winning action is a relabelled move
  or a recipe apply that opens the rebinding view (§4.8), the rebinding view comes first
  and the pop-up follows when it is closed, so the two never compete. The player is
  **offered the chance to save the solution as a recipe** (prefilled with the default
  name, §4.5) — **where** that offer appears is per UI category: a **text UI** shows it
  inline at the win; a **GUI** defers it to the **new-game / discard boundary** ("save
  before starting over?") so it does not compete with the rebinding view (§4.8) on a
  relabelled winning move/apply. The wording is a **single shared core helper** per
  implementation (Python `presenter.format_win_celebration`). Full UX rationale + the
  shared mechanism: `tasks/reference/win-celebration-and-recipe-discovery-ux.md`.
- **See:** that the game is won + the counts (a GUI: in a pop-up, every win); the save
  affordance; on a first win, the recipe teaching.
- **Why:** the **win is the teaching hinge** (§3.5) — where recipes/relabelling first
  become meaningful; surfacing it is how the learner discovers the program's core
  method, rather than a silent menu-enable.

### 4.10 Help and quit

- **Help:** show the command/feature reference. **Quit:** exit. **Empty input:** redraw
  / re-prompt, no state change. (Source: `commands.HELP_TEXT`, `engine.dispatch`.)

### 4.11 Move history / running tally (CONTRACT finalized 2026-10-26 from the wxPython oracle)

- **Does:** keep a **running tally of every move made** this game — typed,
  applied-from-a-recipe, or from any other path — expressed in the **default 1-2-3
  (physical) labelling**, independent of whatever labelling was active when each move
  was made. The tally is **inspectable**: the user can view the full move list at any
  time.
- **See:** an ordered, **numbered** list of the moves so far in default-label space —
  each line `"<n>. <from> -> <to>"` (e.g. `1. 1 -> 3`, `2. 1 -> 2`, …) — with a **live
  count** (e.g. `N moves (default 1-2-3 labels)`). Moves only: relabels are not moves
  and are not listed (§4.3 is a separate concern). The line format is the single shared
  helper **`presenter.format_move_tally(moves)`**, so every UI renders identical lines.
- **How it's inspected (the finalized presentation):** an **on-demand, non-modal view**
  the user opens (the wxPython oracle: the **View → Move history…** menu item,
  `Ctrl+H`). It is sourced from `recipe.Recorder.default_moves` (existing state — not
  new bookkeeping) and **updates live** as moves are made while it is open; it **resets
  with a new game** (the recorder's own lifetime). A UI may present the same content as
  an always-visible panel instead of a dialog, as long as it is the numbered
  default-space list + live count, moves-only, reset-per-game. **Per the learning flow
  (§3.5), the always-visible panel is the preferred Tier-1 presentation**; an on-demand
  dialog/menu item may remain as an additional way to focus it, but the history should
  not be hidden by default.
- **Review a past move (GUIs; decided 2026-11-21, William Emerison Six
  <billsix@gmail.com>):** clicking (or arrowing to) move *k* in the history shows the
  board as it was **after move *k*** (the first *k* moves replayed:
  `recipe.replay_default_moves`, `GameSession.state_after`), under the **current**
  labelling, with a "Back to current" control; the last move is the live game. While
  reviewing, dragging and the keyboard move follow the reviewed board. A move or recipe
  apply made while reviewing first asks **"Continue from move *k*? This deletes moves
  *k+1*…*n*."**: yes truncates the game to *k* moves (`GameSession.truncate_to`), which
  un-wins a won game and disables Save until the next win, then makes the move; no stays
  in review. The board takes no other move until the student answers. Text UIs have no
  review command (a possible follow-up).
- **Why:** the player and the teacher can audit exactly what was done against the
  physical pegs — the ground truth beneath any relabelling, the same default-label-space
  invariant recipes already use. Review lets the student study a solve step by step
  without being able to reach a board that no game produced.
- **Status:** implemented in the **wxPython GUI** (the oracle) 2026-10-26
  (`tasks/archive/2026/10/26/wxpython-running-move-tally.md`). Fan-out to every other UI
  was done in `tasks/archive/2026/11/01/fan-out-move-tally.md`.

### 4.12 Compare two recipes (added 2026-12-03)

- **Does:** sets two saved recipes of the **same disc count** side by side and works out
  the **peg renaming** that turns the first into the second: the first recipe's start
  peg becomes the second's start peg, goal becomes goal, and the third peg the third peg
  (`recipe.peg_renaming`). It follows from the start and goal pegs alone. Then each move
  of the first recipe is renamed and set beside the second recipe's move of the same
  step; a step whose moves differ is marked. Two optimal solves of one tower match on
  every step; a longer solve shows where it departs. Recipes of different disc counts
  are refused with a reason (comparing N against N+1 is
  `tasks/compare-recipes-of-n-and-n-plus-1.md`). (Source: `recipe.compare`,
  `recipe.comparison_segments`, `recipe.format_comparison`; the text command
  `compare <name> <name>`, `engine.GameSession._handle_compare`, where a name may hold
  spaces and every split is tried.)
- **See:** a heading naming both recipes with their pegs; the renaming as a small table
  headed by the two recipe names, one row per peg of the first recipe (`peg 1` beside
  the peg it becomes, `peg 2`); the two recipes' moves side by side, one row per step
  (`3: 2 -> 3`), a row whose moves differ under the renaming ending in `*`; the selected
  step with the first recipe's move renamed
  (`Step 3: 'a' 2 -> 3, renamed 3 -> 1; 'b' 3 -> 2 (differs).`); and a summary
  (`Every move matches under the renaming.` or `1 of 7 steps differs (marked *).`).
  There is no column of renamed moves: the table and the selected step carry the
  renaming. **The variables:** to the right of everything, a **Variables** table headed
  by the two recipe names gives each recipe's peg for each **role**: **I** (initial, the
  start peg), **T** (temporary, the third peg) and **G** (goal), one row per role
  (`I = 1` beside `I = 2`), under the legend `I = initial, T = temporary, G = goal`. It
  teaches that a recipe is written over the variables I, T, G and a solve binds them to
  peg numbers, as the book's byhand pages do. Roles are only ever letters, never digits,
  so they are not mistaken for the peg labellings (§4.3). **The rebinding:** under the
  Variables table, headed `Rebinding (in the first recipe's letters)`, one line per role
  reads the renaming in the first recipe's variables: the role of one of its pegs and
  the role, in the first recipe, of the peg it becomes (`I -> I`, `T -> G`, `G -> T` for
  a peg 1 to 3 recipe against a peg 1 to 2 one: the second is the first with T and G
  swapped). Each letter is drawn in its role's colour (`recipe.rebinding_rows`, with
  `recipe.REBINDING_HEADING`; William Emerison Six <billsix@gmail.com>, 2026-12-17,
  record `tasks/archive/2026/12/17/compare-recipes-show-the-variable-rebinding.md`). On
  a phone-width screen the tables may sit beside the renaming table instead, so the move
  columns keep the width. A GUI's Compare view never extends past the screen or the
  browser page: where the comparison and the Variables table do not fit side by side,
  Variables goes under the rest, and what still does not fit scrolls inside the view
  (the egui UI; William Emerison Six <billsix@gmail.com> reported the window wider than
  the page, 2026-12-19). **Colour follows the role:** I is colour 1, T colour 2, G
  colour 3 (the label palette of §3: green, orange, purple) in every comparison. Each
  peg number in the renaming table, the two move lists and the selected-step line is
  drawn in the colour of its role in its own recipe, which the renaming preserves, so a
  peg and its image share a colour; the Variables rows are drawn in their role's colour.
  A wx UI draws the move lists as HTML list boxes, or as one rich text view where the
  binding has none (wxDragon). The pieces come from `recipe.renaming_rows`,
  `recipe.comparison_list_segments`, `recipe.renamed_step_segments`,
  `recipe.binding_rows` (with `recipe.ROLE_LEGEND`), `recipe.comparison_heading` and
  `recipe.comparison_summary`, so every UI shows the same text and colours the same
  pieces. A text UI prints `recipe.format_comparison`: the heading, the renaming table,
  the Variables table with its legend, the rebinding, the two move columns and the
  summary. On a colour terminal it prints the same lines in colour, from
  `recipe.format_comparison_segments` (carried as `DispatchResult.segments`): a CLI with
  ANSI codes, unless its output is not a terminal, `TERM` is `dumb` or `NO_COLOR` is
  set; a TUI with its colour pairs. Without colour the letters are their own marker
  (William Emerison Six <billsix@gmail.com>, 2026-12-04, and for the text UIs' colour
  2026-12-16; records
  `tasks/archive/2026/12/04/compare-recipes-table-and-linked-lists.md` and
  `tasks/archive/2026/12/04/compare-recipes-pegs-as-variables-i-t-g.md` and
  `tasks/archive/2026/12/16/text-front-ends-colour-like-the-guis.md`).
- **Do:** choose the two recipes (a GUI: Recipe → Compare Recipes…, enabled once two
  recipes are saved, with two recipe choosers; a text UI: `compare <a> <b>`, with tab
  completion of both names). In a GUI the two move lists are **linked** as the rebinding
  lists are (§4.8): selecting a step in one selects it in the other and shows it renamed
  under them, and scrolling one scrolls the other; the first step is selected when the
  view opens.
- **Why:** two solves of the same tower from different pegs are one recipe with the pegs
  renamed. Seeing the renaming beside the matching moves is the "relabel" of solve
  small, relabel, replay (§1), shown on the learner's own solutions (William Emerison
  Six <billsix@gmail.com>, 2026-12-03; record
  `tasks/archive/2026/12/03/compare-recipes-side-by-side.md`).

## 5. What a UI must SHOW (summary)

A conformant UI must be able to present: the **board** (pegs + disks); the **current
labelling** on the pegs, with the physical 1,2,3 reference visible when relabelled; the
**move count** (and the optimal count); the **legal moves** in current labels; the
**recipe list**; a recipe's **moves** (show); the **comparison** of two recipes with
their peg renaming (§4.12); the **three-panel rebinding view** on apply (recipe moves |
rebinding label→peg | rebound physical moves); the **win** state; and **rejection
reasons** for illegal input. Colour, where used, follows the label.

## 6. UI-category guidance (advice, not core)

These are recommendations for *how* a category of UI presents the features above; the
features and the "what it must show" list are mandatory, the presentation is not.

### 6.1 TUI / CLI (terminal)

- A **command grammar** drives everything: moves as `<from> -> <to>` (also accept `1 3`
  and `13`), and the verbs `relabel a b c`, `save <name>`, `apply <name>`,
  `show <name>`, `list`, `history` (alias `moves`), `help`, `quit` (`quit`/`q`/`exit`,
  `help`/`h`/`?`). (Source: `commands.parse`, `HELP_TEXT`, `COMMAND_VERBS`.)
- **Tab-completion** of the command verbs and saved-recipe names at the prompt — in
  **both** a readline CLI **and** a full-screen / curses TUI (the TUI must implement it
  on its own input line, not rely on readline). Keep `COMMAND_VERBS` the single source
  so completion can't drift from the grammar, and share the candidate logic across
  front-ends (a pure `completions(buffer, text, names)` helper).
- Render the board and the three-panel rebinding as **aligned text columns**
  (`format_rebinding_table`); after a single move under a relabelling, a text UI may
  print that one move's rebinding inline (`engine.move_teaching_lines`). Keep a **plain
  stdin/stdout** mode usable by screen readers (no curses required).
- **Colour as the GUIs do, where the terminal has colour:** the board's peg labels by
  label (`presenter.render_segments`) and a comparison's peg numbers by role
  (`DispatchResult.segments`), in the label palette (green, yellow and magenta in a
  terminal; bold ANSI 32, 33, 35 in a CLI). A CLI writes no escape codes when its output
  is not a terminal, `TERM` is `dumb` or `NO_COLOR` is set (https://no-color.org), so
  piped output and tests stay plain.
- **Apply the learning-flow tiers (§3.5):** keep the board + goal line + the move
  history as the always-present Tier-1 view (a curses TUI shows the history in a visible
  region or a toggled panel; a plain CLI prints it on demand and after each move); treat
  relabel/save as Tier-2 (surface them once a game is won) and recipe list/show/apply as
  Tier-3 (a secondary tab or a toggled panel, not the main prompt). A plain CLI can
  state the gating in text rather than disabling a control.

### 6.2 GUI (windowed)

- Group actions on a **menubar**: a Game menu (**New Game** at a chosen disc count +
  **New Game (Same Size)** to restart at the current count, quit — the same shape in
  every GUI), a Relabel menu (the six labellings), a Recipe menu (**Save** first, then
  each saved recipe as a **submenu → View / Apply** — the realized shape, see
  `ui-design-principles.md` ruling #2; not separate Apply/Show/List choosers). Keep
  action controls **stable** — disable an unavailable action rather than hiding it, so
  controls don't jump. **Moves have no buttons** (decided 2026-11-21, William Emerison
  Six <billsix@gmail.com>): drag a disc onto a peg, or use the **keyboard move** — type
  the from-peg number, then the to-peg number (Esc cancels), shown in a hint line under
  the board that also shows a pending from-peg. Both go through the same dispatch path
  as each other (`ui-design-principles.md` ruling 7).
- **Apply the learning-flow tiers (§3.5):** keep the board + goal line + an
  **always-visible move-history panel** as the Tier-1 workspace; **gate the Relabel and
  Recipe menus** until the first win (disabled with a hint, "dim don't remove"), then
  leave them enabled for the session; present recipes/rebinding as the Tier-3 menu
  content. Offer the "How to play" onboarding (§3.5) from a dismissible panel or a Help
  menu item.
- Present the **three-panel rebinding view** as three side-by-side panels/lists (recipe
  moves | rebinding | rebound physical moves), not only as text.
- An **illegal move** is surfaced as a dialog, not folded into the board redraw.
  (Source: the GUI treats a non-empty move result as an error —
  `engine.move_teaching_lines` docstring.)
- Colour the pegs by **label** (so colour tracks a label across relabels). Offer the
  save-recipe **prompt on winning**. A 2D-graphics board or a text board are both
  acceptable.
- **Every text view that shows aligned columns uses a fixed-width font** — the text
  board, the move history, the recipe view and the rebinding view. The shared lines
  (`presenter.render`, `recipe.format_rebinding_table`, `presenter.format_move_tally`)
  are aligned by character count, so a proportional font makes the columns drift (the
  Rust wx text board did, until 2026-11-21).

## 7. Compliance checklist (per implementation / UI)

Audit any implementation or new UI against these rows. Mark each: **✓** (present),
**partial**, **✗** (absent), or **n/a** (justified — e.g. a non-interactive educational
script).

01. Three pegs, N disks, correct start position; New Game offers the start and goal pegs
    (1 and 3 preselected), refuses start == goal with a reason, and saves a recipe from
    any start and goal (§4.1).
02. Legal-move rule enforced (never larger-on-smaller; never from empty).
03. Win detection (all on the goal peg) + move count + optimal `2^N−1` shown.
04. Make a move in the current labels; distinct rejection reasons (range / same peg /
    empty / larger-on-smaller).
05. The six labellings; relabel to any permutation; relabel never moves disks.
06. Board shows the current labelling + the physical 1,2,3 reference when relabelled.
07. Colour (if any) follows the label, not the physical peg.
08. Valid-moves display in current labels.
09. Record moves in default-label space; save a recipe (post-win) with a name + disk
    count; overwrite reported.
10. List recipes (name, disk count, start and goal pegs, move count).
11. Show a recipe's moves.
12. **Apply a recipe under the current labelling** — applies to the board, records,
    stops-with-reason.
13. **The three-panel rebinding view on apply** — recipe moves | rebinding (label→peg) |
    rebound physical moves; rebinding shown only under a non-default labelling. In a GUI
    the rows are **linked** (§4.8): scroll and selection follow across columns, and the
    selected move's two key bindings are marked.
14. Help/quit/empty-input behavior (interactive UIs).
15. **Inspectable running move tally** in default-label space (§4.11): an on-demand (or
    always-visible) view listing every move this game, numbered, in default 1-2-3
    labels, with a live count, moves-only, resetting on new game, via
    `presenter.format_move_tally`. Implemented across **all** UIs (the learning-flow
    fan-out, 2026-11-01): the GUIs as an always-visible panel, the text UIs as a
    `history` command through the shared engine.
16. **Move history is always-visible** (§3.5 Tier 1), not hidden behind an on-demand
    action by default.
17. **Tier-2 gating** (§3.5): relabel + save-recipe are gated until the first win
    (disabled-with-hint in a GUI, stated in text in a CLI), then available for the
    session.
18. **Tier-3 placement** (§3.5): recipe list/show/apply + the rebinding view live in a
    menu (GUI) or a secondary tab/panel (TUI), not in the first-solve workspace.
19. **Onboarding for the non-knower** (§3.5): an always-present goal line + a
    dismissible "How to play".
20. **Win celebration + recipe discovery** (§4.9): every win surfaces an explicit
    congratulation + result (a GUI: a pop-up on every win, after the §4.8 rebinding view
    when the winning action opened it); the first win of the session additionally
    teaches what recipes are; the player is offered the save-as-recipe (prefilled the
    default name) — a **text UI** inline at the win, a **GUI** at the new-game / discard
    boundary (so it doesn't compete with the §4.8 rebinding view). Shared wording via a
    core helper. UX rationale:
    `tasks/reference/win-celebration-and-recipe-discovery-ux.md`.
21. **History review** (§4.11, GUIs): clicking a history move shows the board after it;
    a move while reviewing asks to continue from there, deleting the later moves.
22. **Fixed-width text views** (§6.2, GUIs): the text board, move history, recipe view,
    rebinding view and comparison use a monospace font.
23. **Compare two recipes** (§4.12): the renaming from the start and goal pegs, the
    renaming table, the Variables table (each recipe's peg for I, T and G, with the
    legend) to the right, the two move lists with differing steps marked, the selected
    step renamed, the summary, pegs coloured by their role (where the UI has colour);
    same disc count only.

## Python conformance (the authority) — reconciled 2026-10-25

The Python package implements all of §§2–6 and nothing beyond it that this spec omits:
the command set (`commands.parse`/`HELP_TEXT`) is exactly
move/relabel/save/apply/show/compare/list/history/help/quit (+ empty/error); dispatch
(`engine.GameSession.dispatch`) has one handler each; the board, labelling reference
row, valid moves, move count, optimal count, rebinding table, and colour-by-label are
all present and are all captured above. No Python behavior was found that is not
represented in this spec (so nothing was flagged as cruft, and nothing was added to the
spec beyond Python). The three front-ends (`hanoicli`, `hanoigame`, `hanoigui`) are
UI-category evidence for §6, not additional core.

## Other implementations — compliance (audited 2026-10-25)

Summary (full per-row table + gaps:
`tasks/archive/2026/10/25/program-feature-spec-and-compliance.md` § Audit results):

- **Rust** — the shared `hanoigame` crate implements the full spec (all
  recipe/rebinding/three-panel logic, unit-tested); the only gaps are presentation-layer
  in two front-ends: the **Tauri** app shows no three-panel view on apply (§4.8) and the
  **ratatui TUI** shows no valid-moves line (§4.4), plus weak help in wx/Tauri. →
  `tasks/archive/2026/10/25/rust-feature-parity-tauri-tui-gaps.md`.
- **C++** — now at full parity (implemented 2026-10-25). The ImGui/wasm GUI gained the
  §4.8 three-panel view, §4.7 show-recipe, apply-records-moves, and the smaller items
  (optimal count, physical reference row, distinct rejection reasons, overwrite report,
  save-gated-on-win, help/quit); and a **wxWidgets `make wx`** front-end was added over
  the shared `ui/hanoi.xrc`. Verified headless (native ImGui, wasm, wx); the
  maintainer's on-display run is the last check. →
  `tasks/archive/2026/10/25/cpp-add-wx-frontend-and-recipe-view-parity.md`.
- **Python `hanoi-gl`** (added 2026-11-21; full parity the same day) — the 3D OpenGL
  board with a Dear ImGui interface (imgui-bundle, as
  github.com/billsix/modelviewprojection uses it). Every row of §7 holds; the board's
  labels are drawn under the pegs, colour follows the label, and the keyboard move and a
  dropped disc share one dispatch path. Its How-to-Play shows on every start (no stored
  "don't show again"), like the C++ ImGui app. Design:
  `tasks/reference/opengl-color-id-picking.md`.
- **bash** — a by-design non-interactive demo of the relabelling method (solve scripts
  composed through six `tr` relabel filters); embodies §3/§4.3 relabelling cleanly but
  is not a game UI, so most interactive rows are n/a. Not a parity target.

**Update (2026-11-01):** the 2026-10-25 Rust gaps are closed — the **Tauri** app now
shows the §4.8 three-panel view on apply, and the **ratatui** TUI shows the §4.4
valid-moves line. Since then the three-tier **learning flow** (rows 16–19:
always-visible move history, Tier-2 gating, Tier-3 menu placement, the goal-line + "How
to Play" onboarding) and **direct-manipulation disc drag-drop** (one shared dispatch;
the move buttons were later replaced by the keyboard move, 2026-11-21) were fanned out
to **every** front-end and on-display-verified. Design authority:
`tasks/reference/ui-design-principles.md` rulings 1–7. Archived fan-out tasks under
`tasks/archive/2026/11/01/` (learning-flow, drag-drop, move-tally).

**Update (2026-11-01):** row 20 (win celebration + recipe discovery) added. Implemented
in **Python** (the oracle — `presenter.format_win_celebration` + `default_recipe_name`,
wired into all three front-ends); **Rust and C++ are scheduled** to mirror it
(`tasks/archive/2026/11/01/win-celebration-recipe-discovery.md` umbrella + the
per-language children).

## Related

- Authority: `python/src/hanoigame/` (`hanoimodel`, `presenter`, `recipe`, `commands`,
  `engine`, the three front-ends, `board_renderers`).
- `tasks/reference/architecture-overview.md` — the dispatch data-flow + the
  default-label-space invariant.
- `tasks/archive/2026/09/14/record-recipe-bindings-and-show-rebinding.md` — the
  rebinding teaching moment.
- Spec-driven parity tasks:
  `tasks/archive/2026/10/25/cpp-add-wx-frontend-and-recipe-view-parity.md`,
  `tasks/archive/2026/10/26/rust-gui-use-shared-xrc.md`; the audit + process:
  `tasks/archive/2026/10/25/program-feature-spec-and-compliance.md`.
