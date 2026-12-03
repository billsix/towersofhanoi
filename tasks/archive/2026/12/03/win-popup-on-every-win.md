# A win pop-up on every win, in every GUI

**Created:** 2026-12-03 (William Emerison Six <billsix@gmail.com>) — **done**
2026-12-03.

## What changed and why

The maintainer won a game in the Tauri app and got a pop-up, started a New Game with
other start and goal pegs, won again, and got none. That was the documented design: the
pop-up taught recipes on the first win, and later wins only changed the status line,
because a modal on a winning relabelled move or recipe apply had competed with the
rebinding view (spec §4.8). The maintainer reversed it: "It always should do that, to
let me know I completed what I was trying to do" (William Emerison Six
<billsix@gmail.com>, 2026-12-03). Decisions (same stamp): when the winning action also
opens the rebinding view, the view comes first and the pop-up opens when it closes, the
order the text UIs print them in; and the reference docs are rewritten as part of the
task.

## What was done

Every GUI shows the pop-up on every win; the recipe teaching is still first-win-only,
and the save offer stays at the New Game boundary. How each holds the pop-up behind the
rebinding view depends on that view:

- a dialog (wx in Python and C++): the pop-up lines are held and shown when the dialog
  closes; Rust wx shows its rebinding dialog modally, then the pop-up;
- an inline panel with a Dismiss or Clear button (Python gl, C++ ImGui, egui): the
  pop-up opens on Dismiss (egui also when View replaces the panel);
- an inline panel with no close control (Tauri, Android): the pop-up opens at once over
  the page, and the panel is still there when it is dismissed. This is a judgment call:
  holding it would need a close control those panels do not have.

Only a rebinding view opened by the winning action holds the pop-up; one left open from
an earlier move does not (the first design keyed on "a rebinding dialog is open", and
the wx smoke caught a stale dialog swallowing the pop-up). A held pop-up is dropped on
New Game. Android's `DialogState.FirstWin` became `Win`. The text UIs already announced
every win; the CLI tests pin it.

Docs: `tasks/reference/win-celebration-and-recipe-discovery-ux.md` was rewritten (the
three earlier designs, the per-GUI sequencing rule, the reversal); `feature-spec.md`
§4.9 and checklist row 20 and the summary line in `ui-design-principles.md` follow it.

Commit `54d5c22` on branch `overnight-2026-12-03`; three Android app tests that assumed
no dialog after a replayed or restored win were updated with the save-recipes Android
commit `1b7125d`.

## Verification

- Python: the test suite, and `tools/gui_smoke.py` under Xvfb, which now counts the
  pop-ups on a later win from other pegs; `gl_smoke.py`; type-check.
- Rust: `cargo check` of the workspace, egui and Tauri; rustfmt; the Deno gate.
- C++: build and 103 doctests.
- Android: the image's warm step and `make test` (Kotlin engine).
- Not checked on a real display: each GUI by hand (win, New Game with other pegs, win
  again; a relabelled winning move).
