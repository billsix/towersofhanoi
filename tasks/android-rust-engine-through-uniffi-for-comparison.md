# Android: a second engine, the Rust crate through UniFFI, to compare with the Kotlin engine

**Status:** proposed — needs go-ahead
**Priority:** 5
**Difficulty:** 7
**Created:** 2026-11-30 (William Emerison Six <billsix@gmail.com>)
**Depends on:** `tasks/archive/2026/11/30/android-port-in-kotlin-built-like-the-fossify-apps.md` (the app, its build image and
the engine interface must exist first)

## BLUF

The Android app is built first with an engine written in Kotlin. The maintainer wants the other design
built too, so the two can be compared: the existing Rust `hanoigame` crate (`rust/hanoigame/`), compiled
for Android and called from Kotlin through UniFFI. Done = the same app builds in two product flavours,
`kotlinEngine` and `rustEngine`, both offline, both passing the same engine test cases and the
feature-spec checklist, and a comparison is written down in `tasks/reference/`.

## Context

- The earlier research for this design is in `tasks/cross-platform-mobile-web-ports-and-methodology.md`
  (the Android and "Why Rust" bullets): cargo-ndk builds the crate to a `.so` per ABI; UniFFI generates
  the Kotlin bindings; UniFFI's Kotlin side loads the library through JNA, which skips `JNI_OnLoad`.
- The app reaches its engine through one Kotlin interface (plan step 2 of the first task). This task adds
  a second implementation of that interface; the UI is not changed.
- The build image of the first task has no Rust toolchain or NDK. This task adds them behind a build
  flag that defaults to 0, per `tasks/reference/per-language-subproject-layout.md`: the NDK through
  `sdkmanager`, rustup targets for the Android ABIs, cargo-ndk, and the crates vendored so the build stays
  offline (the Rust subproject's offline arrangement is in `rust/CLAUDE.md`).
- The Rust crate is a library with its own types; UniFFI needs an interface definition (proc-macros or a
  `.udl` file) in a thin wrapper crate, so `hanoigame` itself stays free of binding code.

## Plan

1. A wrapper crate `rust/hanoigame-uniffi/` exporting what the Kotlin interface needs.
2. The image: NDK, Rust Android targets, cargo-ndk, vendored crates, behind `USE_RUST_ENGINE`.
3. A Gradle step that builds the `.so` for `arm64-v8a` and `x86_64` and places the generated Kotlin
   bindings; a `rustEngine` flavour that implements the engine interface with them.
4. Run the engine test cases against both flavours.
5. Write the comparison as `tasks/reference/android-kotlin-engine-vs-rust-uniffi.md`: lines of code,
   image size, build time, APK size, cold-start time on a device, what a change to the engine costs in
   each, debugging, and what would be shared with an iOS port.

## Open questions

1. Go ahead, after the first task is done?
