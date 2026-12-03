# Choose the start and goal pegs on New Game

**Done:** 2026-12-02 (agent, overnight batch; decisions: William Emerison Six
<billsix@gmail.com>, 2026-12-02)

Every game used to start on peg 1 and be won on peg 3. New Game now takes any start peg
and any goal peg, as long as the two differ, with 1 and 3 as the default, in every
engine (Python, Rust, C++, Kotlin, and the Rust engine behind Android's UniFFI wrapper)
and every UI. The spec is `tasks/reference/feature-spec.md` §2, §3, §4.1 and checklist
row 1, and the Tier 1 note in `tasks/reference/ui-design-principles.md`.

Request (William Emerison Six <billsix@gmail.com>, 2026-12-02): "Have games default to
having 1 as start and 3 as goal, but make it so on new game, any peg can be specified
for the starting position and the end position, but obviously, they need to be unique.
Update the reference document of how the user interaction should be, and update all UIs,
graphical and text."

## Decisions (William Emerison Six <billsix@gmail.com>, 2026-12-02)

1. **Physical pegs, not a renaming.** "start peg 2, end peg 1, means that the tower
   would start on peg 2. The point is to make it so the student can gain some
   flexibility in their thinking." And: "not a pure renaming of the pegs, 1 2 3 should
   remain the same. the discs could all start on peg 2, in the center." Pegs keep their
   numbers and places; the discs are placed on the start peg and the game is won when
   every disc is on the goal peg. Relabelling (§4.3) is unaffected.
2. **Recipes only from peg 1 to peg 3.** "recipes should only be for from peg 1 to peg
   3." Save is offered only in a game from peg 1 to peg 3; elsewhere the win celebration
   says why (`RECIPES_ONLY_ONE_TO_THREE`), and an engine refuses a save. Saved recipes
   keep their meaning, so a 1 → 3 recipe still applies in a 2 → 1 game after
   relabelling.

## What changed

- **Engines.** Each game type takes the pegs (`HanoiGame(start_peg=, goal_peg=)` in
  Python, `HanoiGame::with_pegs` returning `PegChoiceError` in Rust, `Game::with_pegs`
  returning `std::optional` in C++, `HanoiGame(discCount, startPeg, goalPeg)` in
  Kotlin), wins on the goal peg, and replays history from the start peg
  (`replay_default_moves` takes the pegs). Sessions expose the pegs and
  `can_save_recipe()`. The presenters share `format_goal` (the goal line names both
  pegs), `start_goal_error`, `RECIPES_ONLY_ONE_TO_THREE` and
  `format_win_celebration(..., recipe_allowed)`; Python and Rust also have
  `parse_new_game` and `NEW_GAME_PEG_HINT` for the text UIs.
- **Text UIs** (Python and Rust CLI and TUI): the disc prompt takes `N` or
  `N start goal`; a refused pair re-prompts with the reason.
- **Graphical UIs.** wx (Python, Rust, C++): New Game is a dialog with a disc spinner
  and two peg choices, and a refused pair keeps it open with the reason. ImGui/GL
  (Python, C++): Start peg and Goal peg submenus. egui: two peg rows in the New Game
  window. Tauri: two selects, with `new_game(discs, startPeg, goalPeg)` refusing a
  same-peg pair. Android: two radio rows in the New Game dialog, the reason shown in the
  dialog when the same peg is picked twice.
- **Android.** `HanoiEngine` gained `startPeg`, `goalPeg`, `goalText`, `canSaveRecipe`
  and `newGame(discCount, startPeg = 1, goalPeg = 3)` (a refused pair throws
  `IllegalArgumentException` with the reason; a refused save throws
  `IllegalStateException`). The UniFFI wrapper gained the same calls and the errors
  `PegsRefused` and `RecipeNotAllowed`, mapped by `RustHanoiEngine`. The app's
  `NewGame(discCount, startPeg, goalPeg)` travels through the save offer; `SavedGame`
  stores a `pegs <start> <goal>` line (an older save without it reads as peg 1 to peg
  3). The golden transcripts gained `start-and-goal-pegs`
  (`!new <discs> [<start> <goal>]`), generated from the Python oracle.

## Verification

Every check ran in the subproject's own image through `make shell-exec` or its `make`
target:

- Python: pytest 161 passed, ty, ruff, `tools/gui_smoke.py` (a 1-disc game from peg 2 to
  peg 1) and `tools/gl_smoke.py` under Xvfb.
- Rust: workspace check and test (crate 30 tests + 37 doctests, CLI 23, TUI 5), egui and
  Tauri check, the Deno gate; the UniFFI crate's `make check-rust` (6 tests, clippy,
  rustfmt).
- C++: the native build (ImGui, wx, tests) and doctest, 103 assertions. The wasm build
  was not run.
- Android: `make test` (Kotlin engine 75, Rust engine 24, app 100 over both flavours),
  `make build`, `make lint`. The first image build failed because stale gpg-agent
  sockets under `rust/entrypoint/dotfiles/.emacs.d/elpa/gnupg/` broke podman's checksum
  of the `rust` build context (`.dockerignore` does not apply to it); removing them
  fixed it. The same sockets remain under `python/` and `cpp/`.

Owed to the maintainer: every New Game dialog, menu and window on a display, and the
Android app on a device.
