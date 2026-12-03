# Win celebration & recipe discovery — the UX design (and why)

**Reference document.** How every hanoi front-end handles the **win moment** —
congratulating the player, teaching that *recipes* exist, and offering to save the
solution — and **why** it is shaped this way. Grounded in the Apple-HIG principles in
`tasks/reference/ui-design-principles.md`; this doc is the specific flow for the win →
teach → save experience. Not a task; update in place. Created 2026-11-01 (William
Emerison Six <billsix@gmail.com>).

## The domain in one paragraph (for a reader new to it)

hanoi teaches solving Towers of Hanoi **by hand** via "solve small, relabel, replay":
solve a small stack, **save** that solution as a named **recipe**, then **relabel** the
pegs and **replay** (apply) the recipe to solve a bigger stack. A novice does not know
this method exists. The three features that embody it — **recipes** (save a solve),
**relabelling** (rename the pegs), and the **rebinding view** (the three-panel picture
shown when you replay a recipe under a relabelling: *recipe moves | label→peg | rebound
physical moves*, `feature-spec.md` §4.8) — are the payoff. The UI must **teach that
these exist**, because a learner who already knew the method would not need the program.

## The problem this solves

Winning is the natural **teaching hinge** — the first moment recipes make sense (you can
only save a solution after producing one). It is also the moment the player finishes
what they set out to do, and must be told so every time. Three earlier designs failed:

1. **Silently** enabling the Relabel/Recipe menus at the first win — a novice never
   notices a menu quietly un-graying, so they never discover recipes. (The original bug
   this whole effort fixes.)
2. A win-celebration **modal** that congratulated + taught + offered **Save**, shown on
   **every** win — this **collided** with the rebinding view: a recipe-apply (or a
   relabelled move) that happens to *win* popped the rebinding teaching window **and**
   the celebration modal at once. Two teaching surfaces fighting for attention is
   confusing. (Found in the wxPython display-verify, 2026-11-01.)
3. A teaching modal on the **first** win only, later wins a status line (2026-11-01 to
   2026-12-03) — fixed the collision, but a player who started a New Game (say with
   another start and goal peg) and won again got no pop-up and could not tell they had
   finished. The maintainer: "It always should do that, to let me know I completed what
   I was trying to do" (William Emerison Six <billsix@gmail.com>, 2026-12-03, found in
   the Tauri app; record `tasks/archive/2026/12/03/win-popup-on-every-win.md`).

## What we chose (it differs by UI category — deliberately)

### Graphical UIs — wx (Python/Rust/C++), Python gl, egui, ImGui, the Tauri webview, Android

- **Every win → the win pop-up** ("You solved it!"): the congratulation and the result
  (optimal, or how many moves over). On the **first** win of the session it also teaches
  the method in plain words ("save this solution as a recipe and replay it on a new game
  — even a bigger one, by relabelling the pegs"); later wins skip the teaching. **No
  Save button here** — just acknowledge with "Got it".

- **In sequence with the rebinding view.** A relabelled winning move or a winning recipe
  apply also opens the rebinding view (§4.8). The two never compete: the rebinding view
  comes first, and the pop-up opens when the player closes it, the same order the text
  UIs print them in. How each GUI does it depends on what its rebinding view is:

  - a **dialog** (wx in Python and C++): the pop-up lines are held and shown when that
    dialog closes; Rust wx shows its rebinding dialog modally, then the pop-up;
  - an **inline panel with a Dismiss/Clear button** (Python gl, C++ ImGui, egui): the
    pop-up opens when the panel is dismissed (egui also when View replaces the panel);
  - an **inline panel with no close control** (Tauri, Android): the pop-up opens at once
    over the page, and the rebinding panel is still there when it is dismissed.

  Only a rebinding view opened by the winning action holds the pop-up back; one left
  open from an earlier move never does. A held pop-up is dropped on New Game.

- **Save is offered when the solution is about to be discarded** — when the player
  starts a **New Game** (also New Game (Same Size) and a disc-count change): *"Save your
  solution as a recipe before starting over?"* This is the familiar
  **save-before-you-close** pattern, at a calm moment with nothing else on screen. It is
  **suppressed** when the finished solution was produced by **replaying a recipe**
  (nothing new to save) or was **already saved** from the Recipe menu.

### Text UIs — plain CLI, curses TUI

A terminal prints top-to-bottom with no overlapping windows, so it has more room and no
collision: it shows **everything in sequence** at the win — the rebinding table (if
relabelled), the congratulation, and the **save prompt** (prefilled
`solve-N-<start>to<goal>`, editable). The text UIs therefore keep offering the save **at
the win itself**. This is a deliberate divergence from the GUIs, allowed because
`feature-spec.md` §6 makes presentation a per-category choice while the *features* stay
mandatory.

## Why this shape (the principles)

- **Teach once, at the hinge** (knowledge-of-your-audience; progressive disclosure): the
  recipe concept is taught at the first win and not re-taught afterward.
- **Feedback on completion** (Apple HIG: tell people when a task finishes): every win
  gets the pop-up, because finishing the goal is the thing the player set out to do. The
  modal is a short "stop and notice" acknowledgement with one button.
- **One surface at a time**: the pop-up never shares the screen with a rebinding window
  the same action opened; it follows it.
- **Save-before-discard**: a well-understood pattern; moving the save to the New-Game
  boundary takes it out of the crowded win moment **without losing it**.
- **Perceived stability / dim-don't-remove**: the Tier-2 menus still *enable* at the
  first win (unchanged); the celebration explains what just became available, rather
  than relying on the player noticing.

### Alternatives considered for the 2026-11-01 collision (and why save-at-discard won)

1. **Suppress the celebration when a rebinding window is shown** — removes the
   collision, but also drops the congratulation and the save offer on those wins.
2. **Sequence the celebration after the rebinding window closes** — keeps it on every
   win, but adds a second window to dismiss and is awkward in the immediate-mode GUIs
   (egui/ImGui have no close event).
3. **Merge a "Solved! Save?" footer into the rebinding window** — one window, but
   invasive (the rebinding layout is a shared XRC/panel) and only helps the relabelled
   case.
4. **Make the celebration a non-modal in-window banner** — never competes as a window,
   but loses the deliberate "stop and notice" modal that works well for a clean win.
5. **(chosen) Move the save to the new-game / discard boundary** — removes the collision
   at the source: the win moment carries teaching only (and only on the first win), and
   the save happens later at a calm boundary. The full options log is
   `tasks/archive/2026/11/01/win-celebration-rebinding-collision.md`.

On 2026-12-03 the pop-up came back on every win, combining 5 (the save stays at the
discard boundary) with 2 (the pop-up follows the rebinding view). The immediate-mode
objection to 2 did not hold: their rebinding panels have a Dismiss/Clear button, which
is the close event.

## The shared mechanism (how it is built)

- **Wording** is one core helper per language —
  `presenter.format_win_celebration(num_disks, moves, min_moves, first_win)` plus
  `default_recipe_name(n, start, goal) → "solve-<n>-<start>to<goal>"` — mirrored from
  the Python oracle **string-for-string** (each port asserts the exact lines in a test).
  The helper returns the congratulation + result, plus the teaching lines only when
  `first_win` is true. Every GUI calls it on every win.
- A GUI whose rebinding view must close first keeps the pop-up lines (or a flag) while
  that view is up, set only when the winning action opened the view, shown from the
  view's close/Dismiss handler, and cleared on New Game.
- Each GUI tracks two bits of per-game state, both reset on a new game: whether the
  current won solution was **reached by applying a recipe** (→ suppress the save offer)
  and whether it has **already been saved** from the Recipe menu (→ don't re-offer). At
  each discard point the save is offered iff
  `won && !reached_by_apply && !already_saved`.
- **Caveat:** a player who wins and then **quits** (never starts a new game) is not
  offered the save — recipes are a teaching convenience, not precious data, so this is
  acceptable.

## Cross-links

- `tasks/reference/ui-design-principles.md` — the Apple-HIG grounding + the three-tier
  learning flow (the win is the Tier-2 hinge).
- `tasks/reference/learner-knowledge-states.md` — the whole journey as a state machine
  over what the learner knows; the win→teach→save step here is its S1→S2→S3 transitions.
- `tasks/reference/feature-spec.md` — §3.5 (learning flow), §4.5 (save a recipe), §4.8
  (rebinding view), §4.9 (win), §6 (per-category presentation).
- `tasks/archive/2026/11/01/win-celebration-recipe-discovery.md` (+ the python/rust/cpp
  children) — the implementation; `tasks/archive/2026/12/03/win-popup-on-every-win.md` —
  the pop-up on every win;
  `tasks/archive/2026/11/01/win-celebration-rebinding-collision.md` — the options log
  for this decision.
