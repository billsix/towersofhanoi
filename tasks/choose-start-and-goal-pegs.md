# Choose the start and goal pegs on New Game

**Status:** ready — questions answered 2026-12-02
**Priority:** 4
**Difficulty:** 7
**Created:** 2026-12-02 (William Emerison Six <billsix@gmail.com>)

## BLUF

Today every game starts with the disks on peg 1 and is won on peg 3. Keep that as the default, but
let New Game take any start peg and any goal peg, as long as the two differ. Done means
`tasks/reference/feature-spec.md` and `tasks/reference/ui-design-principles.md` describe the choice,
every engine (Python, Rust, C++, Kotlin) and every UI (text and graphical, in every language) offers it
with 1 and 3 preselected, start == goal is refused with a reason, and each subproject's tests cover a
non-default pair.

## Context

- Request (William Emerison Six <billsix@gmail.com>, 2026-12-02): "Have games default to having 1 as
  start and 3 as goal, but make it so on new game, any peg can be specified for the starting position
  and the end position, but obviously, they need to be unique. Update the reference document of how
  the user interaction should be, and update all UIs, graphical and text."
- The interaction spec is `tasks/reference/feature-spec.md`: §2 says the game starts on the **first**
  peg and is won on the **third**; §3 fixes "the start peg is physical peg 1, the goal peg is physical
  peg 3"; §4.1 is "Start a game with a chosen disk count". The UI layer is
  `tasks/reference/ui-design-principles.md`.
- Moves and recipes are stored as **physical** peg pairs (§3, "Default-label space"), and recipe reuse
  works by **rebinding** a recipe's labels to physical pegs. A different start/goal pair interacts with
  that: a recipe recorded from 1 to 3 must still be applicable to a game from 2 to 1.
- Subprojects (`CLAUDE.md`, Layout): `python/` (CLI, TUI, wx, ImGui, GL), `rust/` (CLI, TUI, wx,
  Tauri, egui native and web), `cpp/` (wx, ImGui native and wasm), `android/` (Kotlin, with a Rust
  engine via UniFFI and a Kotlin engine). `bash/` holds fixed scripts (`1to3.sh` and the like), not a
  game, and is out of scope.

## Decisions (William Emerison Six <billsix@gmail.com>, 2026-12-02)

1. **Physical pegs.** "start peg 2, end peg 1, means that the tower would start on peg 2. The point is
   to make it so the student can gain some flexibility in their thinking. The default should always be
   start on peg 1, end on peg 3, but, when they start the game, they should be able to change it, in
   all UIs." Clarified the same day: "not a pure renaming of the pegs, 1 2 3 should remain the same.
   the discs could all start on peg 2, in the center." So choosing the start and goal renames
   nothing: pegs 1, 2 and 3 keep their numbers and positions, the disks are placed on the chosen start
   peg (start 2 means the tower stands on the center peg), and the game is won when every disk is on
   the chosen goal peg. The separate relabelling feature (§4.3) is unaffected by this choice.
2. **Recipes.** "recipes should only be for from peg 1 to peg 3." Reading taken (by the agent, to be
   confirmed in the report): **Save** is offered only in a game from peg 1 to peg 3 (dimmed otherwise,
   like before the first win, with a reason); saved recipes keep their existing meaning (moves in the
   recipe's labels, replayed through the current labelling), so a student can still apply a 1→3 recipe
   in a 2→1 game by relabelling first, which is the flexibility the choice exists to teach.

## Plan

1. Update `feature-spec.md` (§2, §3, §4.1) and `ui-design-principles.md` with the chosen semantics.
2. Engines first (Python, Rust, C++, Kotlin), with tests for a non-default pair and for start == goal.
3. Every UI's New Game: two peg pickers, 1 and 3 preselected; the goal line names the goal peg.
4. Gates: each subproject's `make test` / `check` / `type-check`, and `make format`.
