# Status feedback that stands out more than the status bar

**Status:** ready — investigate, then implement (decided 2026-12-02)
**Priority:** 4
**Difficulty:** 5
**Created:** 2026-12-02 (William Emerison Six <billsix@gmail.com>)

## BLUF

The GUIs report what just happened (a move made, a move refused and why, a recipe saved) in the status
bar, where a learner does not notice it. Investigate a more visible channel (a transient pop-up/toast
near the board, an inline banner, a highlighted message area), pick one grounded in the Apple HIG
like the rest of `tasks/reference/ui-design-principles.md`, record it there, and implement it in every
graphical UI. Done means the reference doc names the channel and which messages use it, and every
graphical UI shows those messages in it.

## Context

- Request (William Emerison Six <billsix@gmail.com>, 2026-12-02): "figure out how to give a status
  besides the status bar, perhaps a menu pop-up. The status bar doesn't visually stand out to the user
  as far as what they've done."
- Decided 2026-12-02: investigate, record the decision, implement, archive (one task, not a separate
  investigation task).
- Today the goal line sits in the status bar (`ui-design-principles.md`, item 4 "Onboarding"), and
  move results go there too. Illegal moves already have distinct reasons
  (`feature-spec.md` §4.2); the win has its own celebration
  (`tasks/reference/win-celebration-and-recipe-discovery-ux.md`).
- Graphical UIs: Python wx, ImGui and GL; Rust wx (wxDragon), Tauri and egui; C++ wx and ImGui;
  Android. The text UIs (CLI, TUI) print messages already and need no change beyond what the decision
  says.

## Plan

1. Inventory what each GUI sends to its status bar today.
2. Decide the channel and which messages use it (refusals and saves at least); write it into
   `ui-design-principles.md` with the HIG grounding.
3. Implement per toolkit (a transient overlay label for ImGui/egui/GL, a `wx` popup or info bar, an
   HTML toast in Tauri, a Snackbar on Android).
4. Gates: each subproject's `make test` / `check` / `type-check` and `make format`; headless
   screenshots where the subproject has a recipe for them.
