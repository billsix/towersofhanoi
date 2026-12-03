# Save recipes from any start and goal peg

**Status:** proposed — needs go-ahead (open questions below)

**Priority:** 3

**Difficulty:** 7

**Created:** 2026-12-03 (William Emerison Six <billsix@gmail.com>)

**Next:** `tasks/compare-recipes-side-by-side.md`.

## BLUF

The maintainer is reversing a decision made 2026-12-02: a won game from any start peg to
any goal peg (say peg 2 to peg 3) can now be **saved** as a recipe, not only a peg 1 →
peg 3 game. The default recipe name changes to carry the start and goal pegs. Done = the
spec (`tasks/reference/feature-spec.md` §3.5 and §4.5) says so with the reason, the
Python oracle saves such recipes with the new default name, every port and front-end
follows it (parity), and each language's tests and the format gate pass.

## Context

- **The decision being reversed:**
  `tasks/archive/2026/12/02/choose-start-and-goal-pegs.md` (spec commit `731fc45`,
  "Start and goal pegs on New Game"). The spec's §3.5 bullet "Recipes are only for peg 1
  → peg 3" says a won game with another start or goal offers no save
  (`presenter.RECIPES_ONLY_ONE_TO_THREE`; `GameSession.save_recipe` refuses). The reason
  given then was to make the student relabel to reuse a recipe. The new reason (the
  maintainer, 2026-12-03): saving recipes from other pegs lets the student put two of
  them side by side and see that one is a renaming of the other (the next task).
- **Storage:** recipes are stored as physical peg moves ("default-label space", spec §2)
  and replayed through the current labelling. That stays (`CLAUDE.md`: "Preserve it"). A
  recipe now also needs its start and goal pegs recorded, so the UI can name and compare
  it.
- **Default name today:** `solve-<N>` (spec §4.5, "required of every UI"), from
  `presenter.default_recipe_name` (Python) and its twins: `cpp/src/presenter.hpp`
  `default_recipe_name`, `rust/hanoigame/src/presenter.rs`, the Kotlin engine
  (`android/engine-kotlin/.../Presenter.kt`).
- **Where the refusal lives (all go):** `RECIPES_ONLY_ONE_TO_THREE` in Python
  `presenter.py`/`engine.py`, the Rust presenter, `cpp/src/presenter.hpp`, the Kotlin
  `Presenter.kt`/`KotlinHanoiEngine.kt`; the dimmed save controls in each GUI.
  `git grep -n RECIPES_ONLY_ONE_TO_THREE` lists every site.
- Python is the behaviour oracle; ports follow it (`CLAUDE.md`).

## Plan

1. Spec first: rewrite §3.5's bullet and §4.5's default-name rule with the new reason;
   record the reversal in this task.
2. Python: recipe carries start/goal; drop the refusal; new
   `default_recipe_name(N, start, goal)`; doctests; every Python front-end (cli, tui,
   wx, gl).
3. Ports in turn: Rust (library + its front-ends), C++ (presenter + wx + the ImGui app),
   Kotlin engine + Android UI, the UniFFI binding; each with its tests.
4. Saved-recipe files (if any front-end persists recipes): read old recipes without
   start/goal as peg 1 → peg 3.

## Open questions

1. Default name format. Recommendation: `solve-<N>-<start>to<goal>`, e.g.
   `solve-3-2to3`, used for **every** game including peg 1 → peg 3 (`solve-3-1to3`), so
   all names line up when listed. Alternative: keep plain `solve-3` for peg 1 → peg 3
   and add the pegs only for other games. Which?
2. Applying a recipe saved from peg 2 → peg 3 in a game whose start and goal differ:
   recommendation is to keep apply exactly as it is (the moves replay through the
   current labelling; the student relabels first), so the recipe's start and goal are
   only shown, not used to remap. Agree?
