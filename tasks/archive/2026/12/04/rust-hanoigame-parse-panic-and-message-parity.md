# Rust `hanoigame`: a parse panic, and 18 messages that differ from the Python oracle

**Created:** 2026-11-30 (William Emerison Six <billsix@gmail.com>)

**Done:** 2026-12-04, in the overnight batch, on branch `wx-resize-and-compare-table`
(go-ahead: William Emerison Six <billsix@gmail.com>, 2026-12-04).

**Source:** found while wrapping the crate for Android,
`tasks/archive/2026/11/30/android-rust-engine-through-uniffi-for-comparison.md`

## What was done

Running the Python-generated golden transcripts against the Rust crate had shown that
`commands::parse` panicked on a number too large for `u32` and that 18 error lines were
worded differently from the oracle. Both are fixed, and the Rust engine now replays all
seven transcripts exactly.

- `rust/hanoigame/src/commands.rs`: a typed label is read as a `Label` (its digits as
  Python's `int` prints them, with no leading zeros and any size, and a `u32` when it
  fits), so a large number is refused as "move labels must be 1, 2, or 3 — got
  99999999999999999999 and 1", as Python refuses it. New `py_repr` quotes text as
  Python's `repr` does (single quotes, or double when the text holds a single quote and
  no double quote; backslash, quote, tab, newline, return and control characters
  escaped), and `py_tuple` prints labels as `(1, 1, 1)`. Both have doctests.
- `rust/hanoigame/src/engine.rs`: every recipe name in a message is quoted with
  `py_repr`, as Python's `{name!r}` does; "No labelling matches" prints a tuple.
- `rust/hanoigame/tests/rejection_messages.rs`: the 37 state-independent lines of the
  `illegal-moves` transcript, typed into a fresh session and compared, so the Rust
  subproject catches a regression without Android (its container mounts only `rust/`, so
  the cases are copied, with the transcript named as their source).
- `rust/hanoigame-uniffi/src/lib.rs`: the `catch_unwind` around `parse` is gone; its
  test now pins the oracle's message. The "No recipe named" line of `compare_recipes`
  uses `py_repr`.
- Android: `RustGoldenTranscriptTest` no longer lists divergences, and
  `RustHanoiEngineTest` no longer overrides `helpParseErrorQuitAndEmpty`. The test kit's
  `knownDivergences` hook stays, empty by default, for an engine that does not yet
  conform. `tasks/reference/android-kotlin-engine-vs-rust-uniffi.md` and
  `android/CLAUDE.md` say the engines match.

## Verification

- `rust`: format, `cargo check --workspace --all-targets`, `cargo test --workspace` (the
  2 new integration tests and the new doctests), the egui, Tauri and uniffi crates, and
  the Tauri frontend's Deno gate, run by an ad-hoc gate script (removed at archive).
- `android`: `make test` (both engines; the Rust golden suite and the 25 contract cases
  ran against the rebuilt crate) and `make check-rust` (rustfmt, clippy, the wrapper's 6
  tests).

## Found along the way

- `rust/entrypoint/format.sh` formats the workspace, Tauri and egui, but not
  `rust/hanoigame-uniffi/`; `android`'s `make check-rust` is the only rustfmt gate on
  that crate. An unformatted import from the I/T/G commit (`binding_rows`) passed the
  Rust gates and failed `check-rust`; it was fixed here. `cargo fmt` run by hand in the
  Rust image did not reorder that import, while Android's toolchain did, so the two
  images' rustfmt may disagree; not investigated further.
- The C++ port was not run against the transcripts (the task's context suggested it
  might have the same differences).
