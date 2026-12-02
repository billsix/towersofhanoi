# Choose the start and goal pegs on New Game

**Status:** in progress — spec and the Python oracle done 2026-12-02; the ports next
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

## Progress

**Done 2026-12-02 (agent, overnight batch): the spec and the Python oracle.**
- `tasks/reference/feature-spec.md` §2, §3, §4.1 and checklist row 1, and
  `tasks/reference/ui-design-principles.md` (Tier 1), describe the choice and the recipe rule.
- Python core: `HanoiGame(start_peg=, goal_peg=)` (0-indexed, validated, win on the goal peg),
  `replay_default_moves(..., start_peg, goal_peg)`, `GameSession(..., start_peg, goal_peg)` with
  `start_peg`/`goal_peg` properties and `can_save_recipe()`; `save_recipe` refuses outside 1 → 3.
  Presenter: `format_goal`, `start_goal_error`, `parse_new_game`, `NEW_GAME_PEG_HINT`,
  `RECIPES_ONLY_ONE_TO_THREE`, and `format_win_celebration(..., recipe_allowed=)`.
- Python UIs: CLI and TUI take `N` or `N start goal` at the disc prompt (a refused pair re-prompts with
  the reason); wx New Game is a dialog with a disc spinner and two peg choices (the reason shows in the
  dialog, which stays open); GL/ImGui New Game has Start peg / Goal peg submenus (the peg used by the
  other role is dimmed). All four show the two-peg goal line and offer no save outside 1 → 3.
- Gates, in the `hanoi-python` image: pytest 161 passed (2 skipped; new CLI tests for `1 2 1` and for
  `2 2 2`, doctests for every new helper), `ty` clean, ruff clean, `tools/gui_smoke.py` (extended: a
  1-disc game from peg 2 to peg 1, its goal line and the dimmed save) and `tools/gl_smoke.py` pass under
  Xvfb. Owed to the maintainer: a look at the wx New Game dialog and the GL submenus on a display (the
  smokes stub modals).

**Done 2026-12-02: Rust** (`rust/`), every check run in the `hanoi-rust` image through `make shell-exec`.
- Crate: `HanoiGame::with_pegs` / `GameSession::with_pegs` (`new` stays peg 1 to peg 3), `PegChoiceError`,
  `start_peg`/`goal_peg`/`can_save_recipe`, `save_recipe` refusing outside 1 → 3, `replay_default_moves`
  taking the pegs; presenter `format_goal`, `start_goal_error`, `parse_new_game`, `NEW_GAME_PEG_HINT`,
  `RECIPES_ONLY_ONE_TO_THREE`, and `format_win_celebration(..., recipe_allowed)`; doctests for each.
- CLI and TUI: `N start goal` at the disc prompt (the TUI shows the reason in red); CLI tests for `1 2 1`
  and `2 2 2`, a TUI render test for the hint and the reason.
- wx (`hanoi-gui`): New Game is a dialog with a disc spinner and two peg choices; a refused pair shows its
  reason and the dialog stays open. egui: Start peg / Goal peg rows in the New Game window (the other
  role's peg dimmed). Tauri: two selects in the Game menu, `new_game(discs, startPeg, goalPeg)` refusing
  a same-peg pair with the reason, and `goal`/`can_save`/`start_peg`/`goal_peg` in the snapshot.
- UniFFI wrapper: compiles; it passes `recipe_allowed` from the game's pegs, but its New Game still
  offers only the default game (the Android phase adds the choice).
- Gates: `cargo check --workspace --all-targets` and `cargo test --workspace` pass (crate 30 tests + 37
  doctests, CLI 23, TUI 5); egui and Tauri `cargo check --all-targets` pass; the Tauri Deno gate
  (`deno check`/`lint`/`fmt --check` + `tools/check-no-network.sh`) passes; uniffi `cargo test` passes.
  Owed to the maintainer: the wx dialog, the egui window and the Tauri menu on a display.

**Done 2026-12-02: C++** (`cpp/`), checked in the `hanoi-cpp` image through `make shell-exec`.
- Engine: `Game::with_pegs` (returns `std::optional`, like the rest of the engine; `Game{n}` stays peg 1 to
  peg 3), `start_peg()`/`goal_peg()`/`can_save_recipe()`, `replay_default_moves` taking the pegs, and
  `format_goal`, `start_goal_error`, `kRecipesOnlyOneToThree`, `format_win_celebration(..., recipe_allowed)`
  in `presenter.hpp`, each with a `TEST_CASE`. No text UI exists in C++, so no `parse_new_game`.
- ImGui (`main.cpp`): Start peg / Goal peg submenus under Game > New Game (the other role's peg dimmed).
  wx (`hanoiwx.cpp`): New Game is a dialog with a disc spinner and two peg choices; a refused pair shows
  its reason and the dialog stays open. Both show the two-peg goal line and offer no save outside 1 → 3.
- Gates: the native build of every target (ImGui, wx, tests) and `hanoi-tests` (23 cases, 103 assertions)
  pass. Not run: the wasm build (`make webassembly`, same `main.cpp`). Owed to the maintainer: both GUIs
  on a display.

**Next:**
3. Android (`android/`): `engine-api`, `engine-kotlin`, the UniFFI wrapper `rust/hanoigame-uniffi/`
   (follows the Rust crate), the shared `engine-testkit`, and the app's New Game.
