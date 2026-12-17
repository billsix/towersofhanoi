# Compare Recipes: show the rebinding of the variables I, T, G

**Done:** 2026-12-17 (asked for by William Emerison Six <billsix@gmail.com>)

## What was asked

> for the comparisons of recipes, I like how it shows ITG next to the right of the
> comparisons. But I'd also like to see the variable rebindings there too, like i -> i,
> t->g, g->t

## What the rebinding is

The renaming maps the first recipe's start peg to the second's start, goal to goal and
third to third (`recipe.peg_renaming`), so read in roles it always takes each role to
itself. The request's `I -> I, T -> G, G -> T` is the renaming written in the first
recipe's letters: for 'a' (peg 1 to 3: I = 1, T = 2, G = 3) against 'b' (peg 1 to 2),
the renaming takes peg 2 (a's T) to peg 3 (a's G) and peg 3 (a's G) to peg 2 (a's T).

## What changed

- The engine gives the rows: `recipe.rebinding_rows(comparison)` in Python, with the
  same function in the Rust crate and the C++ `recipe.hpp`, and `rebindingRows()` in the
  Kotlin engine. Each row is a pair of role letters, each in its role's colour; the
  heading is `REBINDING_HEADING`, "Rebinding (in the first recipe's letters)".
- Compare's text form (`format_comparison`, so the CLIs and TUIs) ends with the heading
  and three lines such as `T -> G`.
- Every GUI shows the rows under the Variables table and its legend: the three wx GUIs
  (Python, C++, Rust), both ImGui GUIs (Python, C++), egui, Tauri and Android.
- Android: the `Compared` record and the UniFFI wrapper carry `rebindingRows`; the
  golden transcript `compare-recipes.transcript` was regenerated from the Python oracle.
- `tasks/reference/feature-spec.md` §4.12 describes the rebinding.

## Decisions

1. Option (a): the comparison shows the renaming written in the first recipe's letters,
   since it reads the renaming the comparison already computes in the variables beside
   it (the maintainer took the recommendation, William Emerison Six <billsix@gmail.com>,
   2026-12-17).

## Checks

This task's work shares its commit with
`tasks/archive/2026/12/17/role-and-label-colours-without-blue.md`: both change the same
Compare dialogs, often the same lines.

- Python: format, `ty` and pytest (169 passed); the new doctest gives I -> I, T -> G, G
  -> T for 'a' against 'b'.
- Rust: format, `cargo check --workspace --all-targets`, `cargo test --workspace` (54
  doctests), and `cargo check` of the egui and Tauri crates; Deno check, lint and fmt of
  the Tauri frontend.
- C++: format, the build of `hanoi-cpp`, `hanoi-wx` and the tests (30 passed).
- Android: `make test` (both engines' JVM tests and the shared golden transcripts),
  `make build` (both flavours' APKs), `make lint` and `make check-rust` (the UniFFI
  wrapper: rustfmt, clippy, tests) pass.
- The wx dialog was screenshotted under Xvfb with the task
  `tasks/archive/2026/12/17/role-and-label-colours-without-blue.md`'s script.
