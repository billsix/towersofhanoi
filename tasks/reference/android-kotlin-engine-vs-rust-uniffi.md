# hanoi — the Android app's two engines compared: Kotlin, and Rust through UniFFI

**Reference document** — what the two designs ARE and what each costs, with
measurements. Not a task; update in place. Created 2026-11-30 (William Emerison Six
<billsix@gmail.com>). Every number was measured on that date in the build image of
`android/` (nested podman, AMD Ryzen 7 5700G, 16 threads), one run each, so read them as
sizes of effect, not as benchmarks. The pins they were measured with are the table in
`android/CLAUDE.md`.

## The two designs

The Android app (`android/`) reaches its game engine only through the Kotlin interface
`HanoiEngine` (`android/engine-api/`). Two build flavours put a different engine behind
it; the screens, layouts and screen logic are the same source.

|  | `kotlinEngine` | `rustEngine` |
| -- | -- | -- |
| Engine | `android/engine-kotlin/`, a port of the Python package written in Kotlin | `rust/hanoigame/`, the crate the Rust front-ends already share |
| Reaches the app as | Kotlin classes in the same process and language | `libhanoigame_uniffi.so`, loaded by JNA, called through Kotlin bindings that UniFFI generates |
| Glue | none | the wrapper crate `rust/hanoigame-uniffi/`, the adapter `android/engine-rust/` (`RustHanoiEngine`), three Gradle tasks that run cargo, R8 rules |
| The one app file that differs | `android/app/src/kotlinEngine/kotlin/com/github/billsix/hanoi/game/EngineFactory.kt` | `android/app/src/rustEngine/kotlin/com/github/billsix/hanoi/game/EngineFactory.kt` |
| Application id | `com.github.billsix.hanoi` | `com.github.billsix.hanoi.rust` |

How the Rust flavour is put together:

- `rust/hanoigame-uniffi/` is its own Cargo workspace (like `rust/tauri/` and
  `rust/hanoi-egui/`), so its `Cargo.lock` lists exactly what the Android image must
  hold and the Rust subproject's gates never compile UniFFI. It exports one object,
  `Engine`, shaped like `HanoiEngine`, with proc-macros (`#[uniffi::export]`,
  `#[derive(uniffi::Record)]`); there is no `.udl` file. `rust/hanoigame` has no binding
  code.
- `android/engine-rust/build.gradle.kts` runs cargo: `cargoBuildHost` (the wrapper and
  `uniffi-bindgen` for the build machine, debug profile), `generateUniffiBindings` (the
  Kotlin source, read out of that library), `cargoNdkBuild` (release libraries for
  `arm64-v8a` and `x86_64` through cargo-ndk). All offline, against the committed
  `Cargo.lock`.
- `RustHanoiEngine` translates the generated types to the interface's types and holds no
  logic.

## What has and has not been shown

- **Shown:** both flavours build, lint, and build minified signed releases, offline
  (`make build-no-network` runs with `--network=none`, cargo included). The Rust APK
  holds `libhanoigame_uniffi.so` and JNA's `libjnidispatch.so` for both ABIs, stored
  uncompressed and aligned to 16 KB. The same Rust code, built for the build machine and
  loaded through JNA's desktop jar, passes the engine test kit and the app's 49 unit
  tests on the JVM.
- **Not shown:** anything on Android. No device and no emulator has run either flavour
  from the build image. That JNA finds and loads the library inside an installed APK,
  that the R8 rules are enough at run time, and every timing on a device are unverified.

## Measurements

### Lines of code

Lines that are neither blank nor comment (total lines in brackets). Tests are counted
apart.

| What | Kotlin design | Rust design |
| -- | -- | -- |
| The engine | `android/engine-kotlin/src/main/`: 803 (1,226) | `rust/hanoigame/src/` without its test modules: 1,006 (1,831); 944 without the teaching solvers the app does not use. It existed before the app and five other front-ends use it |
| Glue written by hand | 0 | 808 in all: wrapper crate 563 (815), `RustHanoiEngine.kt` 152 (209), `engine-rust/build.gradle.kts` 93 (131) |
| Glue generated, never edited | 0 | 3,438 lines of Kotlin bindings |
| Image and packaging | `engine-kotlin/build.gradle.kts`: 12 | install scripts 29 (56), R8 rules 5 (18), plus the flavour block in `app/build.gradle.kts` and the Dockerfile and Makefile sections |
| Engine tests | shared test kit 597, plus 664 of tests of Kotlin internals | shared test kit 597, plus 84 in `engine-rust`, 106 in the wrapper crate, and the crate's own tests in `rust/hanoigame` |

The hand-written glue of the Rust design (808 lines) is as large as the whole Kotlin
engine (803). About a third of the wrapper is the record and enum definitions that
mirror the interface's data types; the rest is what `hanoigame` does not have (below).

### Image

|  | Size | `make image` with the base layers cached |
| -- | -- | -- |
| `USE_RUST_ENGINE=0` (`MINIMAL_IMAGE=1`) | 2.05 GB | 4 min 19 s |
| `USE_RUST_ENGINE=1` (the default) | 5.92 GB | 4 min 30 s, with the toolchain layer also cached |

The 3.9 GB difference: the NDK 2.4 GB, the Rust toolchain with two Android targets 0.9
GB, the crates and cargo-ndk 0.17 GB, gcc 0.1 GB, and a larger warmed Gradle layer. The
time to download and install the toolchain layer from nothing was not measured apart
from the rest.

### Build time

`./gradlew --no-daemon --offline` in a fresh container with no network, wall clock
including the container and Gradle start.

| Build | Kotlin | Rust |
| -- | -- | -- |
| Debug APK from clean | 25 s | 62 s (cargo: 27 s for the build machine, 10 s and 5 s for the two ABIs) |
| Debug APK, nothing changed | 9 s | 9 s |
| Debug APK after a one-line edit of the engine | 14 s | 14 s (cargo: 0.6 s, 2.1 s, 2.0 s) |
| Minified release APK from clean | 42 s | 78 s |
| Engine tests and app unit tests from clean | 24 s | 51 s |

Both debug APKs from clean in one run: 70 s. The edit timed was a comment line appended
to `Presenter.kt` and to `presenter.rs`; cargo recompiles both crates for it. The first
Rust build compiles `uniffi-bindgen` and its dependencies for the build machine, which
is most of the gap; after that the two designs cost the same.

### APK size

| APK | Kotlin | Rust |
| -- | -- | -- |
| Debug | 4,290,738 bytes | 5,898,257 bytes |
| Release, minified, signed | 794,706 bytes | 2,369,196 bytes |

Inside the Rust release APK, per ABI: `libhanoigame_uniffi.so` 547,560 bytes
(`arm64-v8a`) and 585,808 (`x86_64`); `libjnidispatch.so` 176,520 and 126,912; and
`classes.dex` grows to 1,056,092 bytes because R8 keeps all of JNA and the generated
bindings. The APK holds two ABIs; a device uses one.

### Not measured

- Cold-start time on a device (there is no device or emulator). The Rust flavour loads
  two native libraries and JNA at the first engine call; what that costs is unknown.
- The cost of one engine call. In the Rust design every property read is a native call
  whose answer is serialised into a buffer and rebuilt as Kotlin objects; the screen
  reads the board, the history and the recipes after every change.
- Memory use, and anything else at run time on Android.

## Where the two engines differ in behaviour

The same golden transcripts (`android/engine-testkit/src/main/resources/golden/`,
generated from the Python oracle) and the same 22 interface cases run against both
engines (`android/engine-testkit/`). The Kotlin engine passes all of it. The Rust engine
passes six of the seven transcripts exactly; in `illegal-moves` it words 18 error lines
of the text command grammar differently from the oracle.
`android/engine-rust/src/test/kotlin/com/github/billsix/hanoi/engine/rust/RustGoldenTranscriptTest.kt`
lists each with what the crate says, and fails if the crate changes in either direction:

- text the player typed is quoted with Rust's `{:?}` (double quotes) where Python writes
  `repr` (13 lines: unrecognised commands and unparsed moves);
- a refused `relabel` prints its labels as `[1, 1, 1]`, not `(1, 1, 1)` (2 lines);
- a recipe name holding a single quote is not quoted as `repr` quotes it (1 line);
- **a move or relabel number that does not fit a `u32` makes
  `hanoigame::commands::parse` panic** (`rust/hanoigame/src/commands.rs`, the
  `.parse().unwrap()` calls). The wrapper crate catches the panic and answers with a
  message of its own (2 lines).

The app has no text input, so none of these lines can appear on its screen; they are
differences between `rust/hanoigame` and `python/src/hanoigame`, found by putting the
crate behind the same tests.

What `hanoigame` does not have, and the wrapper crate therefore holds: the "How to play"
text (the Python `presenter` has it), the typed reason a move is refused, the
first-win-of-session bookkeeping, the 1-to-30 disc limit, and a session that owns its
recipe registry (`GameSession<'r>` borrows it, so the wrapper keeps the parts and
assembles a session per call).

## What a change to the engine costs

| Change | Kotlin design | Rust design |
| -- | -- | -- |
| Behaviour or wording, interface unchanged | edit `android/engine-kotlin/`; Gradle recompiles the module and the app (14 s) | edit `rust/hanoigame/`; cargo rebuilds the build-machine library and both ABIs, the bindings come out the same (14 s). The crate's other front-ends change with it |
| A new member of `HanoiEngine` | `engine-api`, `engine-kotlin`, the test kit | `engine-api`, the wrapper crate (`lib.rs`), `RustHanoiEngine.kt`, the test kit; the bindings regenerate. And `engine-kotlin`, while both flavours exist |
| A new library dependency | `gradle/libs.versions.toml`, then `make image` | `rust/hanoigame-uniffi/Cargo.lock` changes, then `make image` |
| A toolchain bump | Kotlin and the Android Gradle Plugin | those, and Rust, the NDK, cargo-ndk, UniFFI (the library and the bindings must be the same version) and JNA |

Neither needs `make image` for a source change.

## Testing and debugging

- **Kotlin:** JVM tests of the engine's internals and of the interface. One language
  from a tap to the model: a stack trace, a breakpoint and R8's mapping file cover the
  whole path.
- **Rust:** three layers of tests. `rust/hanoigame` has its own
  (`cd rust && make test`); the wrapper crate has unit tests, rustfmt and clippy
  (`cd android && make check-rust`); and `android/engine-rust` runs the test kit through
  the real bindings and JNA on the JVM, which is the only place the generated code and
  the adapter are exercised. A Kotlin stack trace stops at the generated `uniffi…` call.
  A Rust panic is turned by the bindings into their `InternalException` (UniFFI's
  design; no test here lets one through), and the panic text goes to standard error.
  Stepping into the library on a device needs a native debugger and an unstripped
  library (the release profile strips it); that was not tried.

## UniFFI and JNA: what was met

- **Bindings come from the debug library.** `uniffi-bindgen` reads the interface out of
  the compiled library; the release profile (`lto`, `strip`) removes it ("No UniFFI
  metadata found").
- **`uniffi-bindgen` runs `cargo metadata`,** which offline wants every dependency of
  every platform present. `--metadata-no-deps` avoids that; the image also fetches the
  whole lock file.
- **JNA comes twice.** The bindings compile against JNA (`compileOnly` in
  `engine-rust`); the app takes the Android AAR, which carries `libjnidispatch.so`; JVM
  tests take the desktop jar. One version serves both.
- **The JNA AAR carries seven ABIs.** Without `abiFilters` on the flavour, the APK would
  install on a 32-bit device and fail at the first engine call for want of the Rust
  library.
- **JNA loads the library itself.** The bindings call `Native.register` with the
  library's name; nothing calls `System.loadLibrary`, so a `JNI_OnLoad` in the Rust
  library would never run. This crate needs none. A crate that wants the Java VM or an
  Android `Context` (through `ndk-context`, for example) must be handed them by an
  explicit call.
- **Finding the library inside the APK is unverified.** minSdk 26 packages native
  libraries uncompressed and does not extract them; JNA must then open
  `libhanoigame_uniffi.so` from within the APK. If that fails on a device, the usual
  remedy is `packaging.jniLibs.useLegacyPackaging = true`, which extracts them at
  install.
- **R8 must be told.** Native code finds JNA's classes and the bindings' `external`
  functions and `Structure` fields by name. `android/app/proguard-rust-engine.pro` keeps
  `com.sun.jna.**` and the bindings package whole; the minified APK was checked to hold
  them under their names.
- **The Android Gradle Plugin does not strip the libraries** ("Unable to strip"): no
  `ndkVersion` is configured, so they are packaged as cargo and JNA made them. The Rust
  profile strips its own.
- **Types.** A Rust `u32` is a Kotlin `UInt`, so the boundary uses `i32` throughout. A
  Rust error enum `EngineError` becomes the Kotlin exception `EngineException`, whose
  message is the field dump, not the Rust `Display` text. A field cannot be named `move`
  in Rust.
- **Lifetime.** The generated `Engine` is `AutoCloseable` and also registers a cleaner;
  the app never closes it, so the native session is freed at garbage collection. On API
  levels below 33 the bindings use JNA's cleaner.
- **Panics cross as exceptions,** so a panic in the crate is a crash the interface's
  contract ("never throws") does not expect, unless the wrapper catches it, as it does
  around `parse`.

## What an iOS port would share

- **Rust design:** `rust/hanoigame` and `rust/hanoigame-uniffi` as they are, built for
  the Apple targets; `uniffi-bindgen --language swift` writes the Swift side from the
  same library, with no JNA (Swift calls the C ABI directly). Not shared:
  `RustHanoiEngine.kt`, the Gradle tasks, the R8 rules, cargo-ndk. The wrapper's shape
  follows a Kotlin interface, so a Swift app would use the generated `Engine` directly
  or wrap it once more.
- **Kotlin design:** nothing without more work. `engine-api` and `engine-kotlin` are
  Kotlin for the JVM (they use `java.math.BigInteger`, `java.util.TreeMap` and
  `String.format`); sharing them means making them Kotlin Multiplatform, or writing the
  engine again in Swift.
- **Either design:** the golden transcripts are text files and the test kit's format is
  simple, so any engine on any platform can be held to them.
