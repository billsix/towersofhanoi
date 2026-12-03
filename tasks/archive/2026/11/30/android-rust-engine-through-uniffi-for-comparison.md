# Android: a second engine, the Rust crate through UniFFI, to compare with the Kotlin engine

**Done:** 2026-11-30, asked for the same day by William Emerison Six <billsix@gmail.com>

**The comparison:** `tasks/reference/android-kotlin-engine-vs-rust-uniffi.md`

**Subproject docs:** `android/CLAUDE.md`, `android/README.md`

**Follow-up:** `tasks/rust-hanoigame-parse-panic-and-message-parity.md`

## What was asked

The Android app was built first with an engine written in Kotlin. The maintainer wanted
the other design built as well, to compare and contrast: the existing Rust `hanoigame`
crate, compiled for Android and called from Kotlin through UniFFI, as a second build
flavour of the same app.

## What was done

- **`rust/hanoigame-uniffi/`**: a wrapper crate exporting one `Engine` through UniFFI's
  proc-macros, shaped like the Kotlin `HanoiEngine` interface. It is its own workspace
  root, like the Tauri and egui apps, so its `Cargo.lock` is exactly what the image
  fetches and the `rust/` gates never compile UniFFI. `rust/hanoigame` and
  `rust/Cargo.toml` are untouched.
- **The image**, behind `USE_RUST_ENGINE` (Dockerfile default 0, Makefile default 1
  through `MINIMAL_IMAGE`): the Android NDK, a pinned Rust toolchain with the two
  Android targets, `cargo-ndk`, and the wrapper's crates fetched at image build; runtime
  cargo runs `--offline --locked`.
- **Gradle:** modules `engine-rust` (the adapter `RustHanoiEngine` and the tasks that
  build the host library, generate the bindings and run `cargo ndk`) and
  `engine-testkit` (the interface-level tests and the golden transcripts, moved out of
  `engine-kotlin` so both engines run them). `:app` has the flavour dimension `engine`;
  the only file that differs between `kotlinEngine` and `rustEngine` is
  `game/EngineFactory.kt`.
- **Makefile:** `build`, `test`, `lint` and `build-no-network` cover both flavours;
  `local-deploy` and `release` take `ENGINE=kotlin|rust`; `check-rust` runs fmt, clippy
  with warnings denied, and cargo test.
- **Tests:** the Rust engine passes the same golden transcripts on the JVM, loaded
  through JNA's desktop jar from a library built for the container's own architecture:
  23 tests in `engine-rust`, 74 in `engine-kotlin`, and the app's 49 unit tests run once
  per flavour.
- **Pins:** NDK 29.0.14206865; rustup 1.29.3 (checksum verified); Rust 1.100.1;
  cargo-ndk 4.1.2; UniFFI 0.33.0; JNA 5.19.1. They are in the table in
  `android/CLAUDE.md`.

## What the comparison found (numbers in the reference doc)

|  | Kotlin engine | Rust engine |
| -- | -- | -- |
| Engine code | 803 lines, new | 1,006 lines, already written |
| Hand-written glue | none | 808 lines, plus 3,438 generated |
| Image | 2.05 GB | 5.92 GB |
| Clean debug build | 25 s | 62 s |
| After a one-line engine edit | 14 s | 14 s |
| Debug APK | 4.3 MB | 5.9 MB |
| Signed, minified release APK | 0.8 MB | 2.4 MB |

Not measured, because nothing ran on a device: cold-start time, the cost of a call
across the binding, and whether JNA loads the library from an installed APK at all.

## Findings about the Rust crate

The transcripts found two things in `rust/hanoigame` that its own tests had not: a panic
in `commands::parse` on a number above `u32`, and 18 error lines worded differently from
Python. Neither was fixed here (the crate was out of scope for this task); the wrapper
catches the panic, the differences are pinned in a table in the Android test, and the
follow-up task above fixes them at the source.

## Not verified

- The `rustEngine` flavour has never run on Android. It builds, the two `.so` files are
  in the APK (uncompressed, 16 KB aligned), and R8 keeps the UniFFI and JNA classes by
  name (checked with `apkanalyzer`); loading and calling at run time are unproven.
- `make local-deploy` for either engine.
- `USE_RUST_ENGINE=0` was checked on a separately tagged lean image, not by rebuilding
  `hanoi-android`.
- Whether docker accepts the `--build-context` the image build uses (podman does).

## Decisions made during the work, for the maintainer to revisit

- The 18 message differences are pinned in the test, not fixed in the crate.
- `rustEngine` has the application id suffix `.rust`, so both engines install side by
  side.
- `rustEngine` packages `arm64-v8a` and `x86_64` only.
- The Rust source reaches the image build as a second build context and the run targets
  as a read-only mount at `/hanoi-rust`.
- The bindings are generated from a debug build for the host, because the stripped
  release library carries no UniFFI metadata.
- `make image` now also warms the cargo builds; the default image grew from 2.05 GB to
  5.92 GB, of which the NDK is 2.4 GB. `MINIMAL_IMAGE=1` keeps the small one.
- An extra image, `localhost/hanoi-android-lean`, was left in the local store by the
  lean-image check.

## Options considered and what was decided

Decided by William Emerison Six <billsix@gmail.com>, 2026-11-30.

- **Kotlin engine or Rust engine?** Both, as two tasks, to compare; neither rejected.
  This task is the Rust half.
- **Where does the wrapper crate live** (decided during the work)? Its own workspace
  root, **chosen**; a member of the `rust/` workspace, rejected because every `rust/`
  gate would then compile UniFFI.
- **How are the two engines tested alike** (decided during the work)? One shared test
  module both depend on, **chosen**; a copy of the tests per engine, rejected.
