# hanoi — the Android subproject

A Kotlin app for Android in two build flavours, `kotlinEngine` (an engine written in
Kotlin) and `rustEngine` (the repository's Rust crate, called through UniFFI), in the
per-language subproject shape (`tasks/reference/per-language-subproject-layout.md`): its
own `Dockerfile`, `Makefile` and `entrypoint/`, mounted at `/hanoi-android`. The Python
subproject stays the behaviour oracle; `tasks/reference/feature-spec.md` is what the app
conforms to. The two engines compared, with measurements:
`tasks/reference/android-kotlin-engine-vs-rust-uniffi.md`.

## Modules

- `engine-api/` — the engine as the app sees it: the `HanoiEngine` interface and its
  data types. Plain Kotlin/JVM, no Android dependency, no logic. **The app reaches the
  engine only through this module**; both engines stand behind it and the UI is the
  same.
- `engine-testkit/` — the tests every engine must pass, as abstract classes over
  `HanoiEngine` (`HanoiEngineContract`, `GoldenTranscriptContract`), and the golden
  transcripts (`src/main/resources/golden/`, generated from the Python oracle by
  `tools/generate_golden_transcripts.py`). Each engine module's tests extend them.
- `engine-kotlin/` — the engine in Kotlin, plain Kotlin/JVM, tested on the JVM against
  the Python oracle: the test kit, plus ported test cases of its internals.
- `engine-rust/` — the engine in Rust, plain Kotlin/JVM: `RustHanoiEngine` implements
  `HanoiEngine` over Kotlin bindings that UniFFI generates. It holds no game logic and
  no Rust; the Rust is `rust/hanoigame/` and the wrapper crate `rust/hanoigame-uniffi/`
  (its own Cargo workspace, with its own `Cargo.lock`). Three Gradle tasks here run
  cargo (`engine-rust/build.gradle.kts`): `cargoBuildHost` builds the wrapper for the
  build machine (the library the JVM tests load through JNA's desktop jar, and
  `uniffi-bindgen`), `generateUniffiBindings` writes the Kotlin bindings to
  `build/generated/uniffi/` (**never edit them; change the Rust and rebuild**), and
  `cargoNdkBuild` builds `libhanoigame_uniffi.so` for `arm64-v8a` and `x86_64` into
  `build/jniLibs/`. Its tests run the test kit against the Rust code on the JVM;
  `RustGoldenTranscriptTest` lists the 18 lines the Rust crate words differently from
  the oracle.
- `app/` — the Android application: XML layouts with view binding, stock AndroidX only
  (no Material Components, no Fossify `Commons`, no Compose). Tablet layouts in
  `res/layout-sw600dp/`, phone layouts in `res/layout/`. The flavour dimension `engine`
  has `kotlinEngine` and `rustEngine`; **the only source file that differs is
  `game/EngineFactory.kt`** (`src/kotlinEngine/` and `src/rustEngine/`). `rustEngine`
  adds the JNA Android AAR, the two `.so` files, R8 rules (`proguard-rust-engine.pro`),
  an ABI filter, and the application id suffix `.rust`, so both install side by side.

## The build is offline

The recipe is the Fossify carrier's, from github.com/billsix/imps (`android/fossify/`).

- The image holds, in committed layers, Temurin JDK 17 (the Android Gradle Plugin's
  minimum), the Android command-line tools, `platform-tools` (for `adb`), one platform,
  one build-tools, and `GRADLE_USER_HOME=/opt/gradle-cache`.
- **`USE_RUST_ENGINE`** (Dockerfile `ARG`, default 0; the Makefile passes 1 unless
  `MINIMAL_IMAGE=1`) adds the Rust engine's toolchain
  (`entrypoint/03-install-rust-android.sh`): the NDK, gcc, rustup and a Rust toolchain
  with the `aarch64-linux-android` and `x86_64-linux-android` targets, and cargo-ndk;
  then `entrypoint/04-fetch-rust-crates.sh` runs `cargo fetch --locked` on the wrapper
  crate, so `CARGO_HOME=/opt/cargo` holds every crate its `Cargo.lock` names.
- The Rust source is outside this directory. `make image` passes `../rust` as the
  additional build context `rust`, which the Dockerfile bind-mounts into the steps that
  need it; the run targets mount it read-only at `/hanoi-rust` (`HANOI_RUST_DIR`). Cargo
  writes only under `engine-rust/build/`.
- The last image step copies the project, runs the Makefile's `GRADLE_TASKS` with the
  network on (`entrypoint/warm-gradle-cache.sh`) and discards the copy. That fills the
  cache with the Gradle distribution, the plugins and every dependency.
- Every runtime target runs `./gradlew --no-daemon --offline …`, and every cargo run is
  `--offline --locked`, so a missing artifact or crate fails loudly.
  `make build-no-network` builds both flavours from clean with `--network=none`.
- **So: a new dependency, plugin, Gradle task or version needs `make image`**, and a new
  task must be added to the per-engine task lists in the `Makefile` (they make up
  `GRADLE_TASKS`), or the warm step never downloads what it needs. **A change to
  `rust/hanoigame-uniffi/Cargo.lock` needs `make image` too**; a change to Rust source
  does not.
- With `USE_RUST_ENGINE=0` (or `MINIMAL_IMAGE=1`) on `make image` and on the run
  targets, everything works on the Kotlin engine alone. A target that needs the Rust
  toolchain asks the image for it first and says how to get it when it is missing.
- The differences from the Fossify carrier: that one fetches other people's apps and
  applies comment-only patches (a `repos` manifest, `fetch.sh`, `apply.sh`, a
  comment-only gate). This app's source is in the repository, so none of that is here,
  and the warm step builds the source from the build context.

## Pins

| What | Pin | Where |
| -- | -- | -- |
| Base image | Fedora 45 | `Dockerfile` |
| JDK | Temurin 17 (Adoptium dnf repository) | `entrypoint/01-install-base.sh`, `entrypoint/adoptium.repo` |
| Android command-line tools | build 11076708 | `Dockerfile` (`CMDLINE_TOOLS_VERSION`) |
| Platform / build-tools | `android-36` / `36.0.0` | `Dockerfile`, and `compileSdk` in `gradle/libs.versions.toml` |
| Gradle | 9.9.1 | `gradle/wrapper/gradle-wrapper.properties` |
| Android Gradle Plugin | 9.5.1 | `gradle/libs.versions.toml` |
| Kotlin | 2.4.20 | `gradle/libs.versions.toml` |
| AndroidX libraries | see the file | `gradle/libs.versions.toml` |
| Android NDK (Rust engine) | r29, `29.0.14206865` | `Dockerfile` (`ANDROID_NDK_VERSION`, and `ANDROID_NDK_HOME`) |
| rustup (Rust engine) | 1.29.3, by SHA-256 | `Dockerfile` (`RUSTUP_VERSION`), `entrypoint/03-install-rust-android.sh` (the checksums) |
| Rust toolchain (Rust engine) | 1.100.1 | `Dockerfile` (`RUST_VERSION`) |
| cargo-ndk (Rust engine) | 4.1.2 | `Dockerfile` (`CARGO_NDK_VERSION`) |
| UniFFI (Rust engine) | 0.33.0 | `rust/hanoigame-uniffi/Cargo.toml` (`=0.33.0`); every crate in its `Cargo.lock` |
| JNA (Rust engine) | 5.19.1 (AAR in the app, jar in JVM tests) | `gradle/libs.versions.toml` |

The Gradle, plugin and Kotlin versions are those of Fossify's Calculator at its head on
2026-11-30, a combination known to build. The Android Gradle Plugin 9 compiles Kotlin
itself, so the app module applies `com.android.application` only; the engine modules
apply `org.jetbrains.kotlin.jvm`.

The application id is `com.github.billsix.hanoi` (`kotlinEngine`) and
`com.github.billsix.hanoi.rust` (`rustEngine`); minSdk 26 (Android 8.0), targetSdk 36.
The Rust libraries are built for API 26, the same minSdk.

## Running it

The sandbox and the build image have no device and no emulator. `make build`,
`make test`, `make lint` and `make check-rust` (rustfmt, clippy and the unit tests of
the wrapper crate) are what an agent can run; `make local-deploy` to a real device is
the maintainer's step (`README.md`). An emulator in the image is
`tasks/android-emulator-and-instrumented-tests.md`.

**The `rustEngine` flavour has never run on Android.** What is shown: it builds, lints
and minifies; the APK holds `libhanoigame_uniffi.so` and JNA's `libjnidispatch.so` for
both ABIs; and the same Rust code passes the engine test kit and the app's unit tests on
the JVM. That JNA finds and loads the library inside an installed APK is unverified.

## The release build

`make release` builds `:app:assembleKotlinEngineRelease`, or with `ENGINE=rust`
`:app:assembleRustEngineRelease` (R8 minification and resource shrinking, rules in
`app/proguard-rules.pro`, and for the Rust flavour also `app/proguard-rust-engine.pro`,
which keeps JNA and the generated bindings because native code reaches them by name),
signed with the maintainer's key, and verifies it with `apksigner`. The APK is
`app/build/outputs/apk/<flavour>/release/app-<flavour>-release.apk`. The key never
enters the repository or the image: `KEYSTORE` names the file on the host, it is mounted
read-only for that run, and `app/build.gradle.kts` reads the path, the alias and the two
passwords from the environment. Without those variables a release build is unsigned,
which is what the image's warm step builds. The debug build's application id ends in
`.debug`, so a debug and a release install side by side. Distribution is by direct
download, so there are no store flavours and no app bundle. An agent does not create or
hold the release key.

## What this subproject does not have yet

- The emacs set the other subprojects vendor (`entrypoint/dotfiles/.emacs.d/`).
- A formatter gate for Kotlin (`make format` / `check-format`); Android lint is the only
  Kotlin style gate. The Rust wrapper crate has one: `make check-rust`.

## The app (`app/`)

One activity, one screen. Everything under
`app/src/main/kotlin/com/github/billsix/hanoi/`, except `game/EngineFactory.kt`, which
each flavour has under its own `app/src/<flavour>/kotlin/`.

- **`game/` is plain Kotlin with no Android type**, tested on the JVM
  (`app/src/test/kotlin/`):
  - `game/EngineFactory.kt` — `createEngine`, the only place that names an engine
    implementation. Everything else sees `HanoiEngine`.
  - `game/GameSession.kt` — the screen logic over one engine: the tap-to-move selection
    (first tap picks the source peg, the same peg again cancels, another peg moves),
    history review and the "continue from move k?" question, the dialogs and their
    order, the save offer at the new-game boundary, the tier-2 lock until the first win.
    Its `state` is the whole screen as data (`game/UiModel.kt`: `UiState`, `Status`,
    `Detail`, `DialogState`, `Pane`); `onChange` fires after every change.
  - `game/SavedGame.kt` — what survives the end of the process, its text form (`encode`
    / `decode`), and `restoreSession`.
- `HanoiViewModel.kt` — keeps the `GameSession` across a rotation and across a switch
  between the phone and the tablet layout, so the game, the picked peg, the rebinding
  pane and the open dialog all stay.
- `MainActivity.kt` — draws `UiState`, passes taps and keys (1, 2, 3, Esc) to the
  session, and shows the one dialog the state names. It holds no game state. It has its
  own `Toolbar` (the theme is `Theme.AppCompat.DayNight.NoActionBar`) and pads the root
  by the system-bar insets, because targetSdk 36 draws edge to edge.
- `BoardView.kt` — the board on a `Canvas`. Each third of the view is the touch target
  of one peg. A peg is coloured by its label, a disc by its size; under a relabelling
  the physical numbers are written beneath the labels. Its content description states
  the board in words, and it offers one accessibility action per peg.
  `LegalMoveDiagramView.kt` is the figure in "How to play".
- `Adapters.kt` — the three `RecyclerView` adapters. The rebinding table is one list
  whose row holds the label move and the rebound move of the same step, so the two
  columns scroll and select together; the label-to-peg key sits over the middle column.
- All user-visible text is in `app/src/main/res/values/strings.xml`, except lines the
  engine words (rejections, confirmations, the celebration, "How to play"), which are
  shown unchanged. Colours are in `values/colors.xml` and `values-night/colors.xml`.

### Layouts

`activity_main.xml` exists four times and composes the same parts (`part_board.xml`,
`part_relabel.xml`, `pane_history.xml`, `pane_recipes.xml`, `pane_rebinding.xml`), so
every variant has the same view ids:

| Directory | Device | Arrangement |
| -- | -- | -- |
| `res/layout-sw600dp-land/` | tablet, landscape | board and relabel row left; history and recipes over the rebinding pane right |
| `res/layout-sw600dp/` | tablet, portrait | board and relabel row above; the three panes side by side below |
| `res/layout/` | phone, portrait | board, relabel row, three tabs (`part_tabs.xml`), one pane |
| `res/layout-land/` | phone, landscape | board left; relabel row, tabs and one pane right |

Only the phone variants include `part_tabs.xml`; `binding.tabs` being `null` is how the
activity knows every pane is visible.

### State restore

- **Rotation, layout switch:** the `ViewModel` keeps the `GameSession` and its engine.
- **End of the process:** the engine has no snapshot, so `onSaveInstanceState` stores
  `SavedGame.encode()` (disc count, start and goal pegs, labelling, the moves in
  physical pegs, the recipes, whether a game was won, the review position, the two
  save-offer flags, the phone pane) as one string. `restoreSession` replays it into a
  fresh engine: each recipe is replayed in a game of its own size and saved under its
  name; a past win with no recipe to show for it is made known to the engine by winning
  a one-disc game; then the current game is replayed and the labelling set. The open
  dialog, the picked peg, the feedback line and the rebinding pane are not saved across
  the end of the process.
- The "do not show How to play again" choice is in the `SharedPreferences` of the
  activity.

## Feature-spec compliance (`tasks/reference/feature-spec.md` section 7)

Audited 2026-11-30 from the code and the JVM tests. Nothing has run on a device, so
"met" means the logic is there, and tested where it has no Android type; rendering and
touch are unverified. Kotlin paths are under
`android/app/src/main/kotlin/com/github/billsix/hanoi/`, layouts under
`android/app/src/main/res/layout/`.

| Row | Result | Where, and what is missing |
| -- | -- | -- |
| 1 Pegs, discs, start | met | the engine; `BoardView.kt` |
| 2 Legal-move rule | met | the engine, reached through `game/GameSession.kt` |
| 3 Win, move count, optimal | met | `game/GameSession.kt` (`celebrate`); the counter in `MainActivity.kt` (`renderBoard`) |
| 4 Move in current labels, rejection reasons | met | `game/GameSession.kt` (`tapPeg`). Empty source and larger-on-smaller show the engine sentence on the feedback line under the board (`part_board.xml`, ui-design-principles ruling 8); out-of-range and same-peg cannot be produced by a tap (the same peg again cancels) |
| 5 Six labellings | met | the relabel row, `MainActivity.kt` (`renderRelabel`) |
| 6 Labels and physical reference | met | `BoardView.kt` |
| 7 Colour follows the label | met | `BoardView.kt` |
| 8 Valid moves | met | the engine line under the board, and the outlined target pegs; neither while reviewing |
| 9 Record, save, overwrite reported | met | `game/GameSession.kt` (`requestSave`, `confirmRecipeName`) |
| 10 List recipes | met | `Adapters.kt` (`RecipeAdapter`) |
| 11 Show a recipe | met | `game/GameSession.kt` (`viewRecipe`) |
| 12 Apply under the current labelling | met | `game/GameSession.kt` (`applyRecipe`) |
| 13 Three-panel rebinding, linked rows | met | `Adapters.kt` (`DetailAdapter`), `pane_rebinding.xml` |
| 14 Help, quit, empty input | met | "How to play" in the menu; leaving is the system back or home gesture; there is no text input |
| 15 Running move tally | met | `Adapters.kt` (`HistoryAdapter`), from `HanoiEngine.history` |
| 16 History always visible | partly | always on a tablet. On a phone it is the pane shown first, and choosing another tab hides it; the move counter stays |
| 17 Tier-2 gating | met | relabel buttons and Save disabled with a hint until the first win |
| 18 Tier-3 placement | partly | a secondary tab on a phone. On a tablet the recipes and rebinding panes are beside the board from the start (disabled, with a hint, until the first win), as the tablet layout was specified |
| 19 Goal line and "How to play" | met | `part_board.xml`, `dialog_how_to_play.xml` |
| 20 Win celebration, save at the new-game boundary | met | `game/GameSession.kt` (`celebrate`, `leaveForNewGame`) |
| 21 History review | met | `game/GameSession.kt` (`reviewMove`, `confirmTruncate`) |
| 22 Fixed-width text views | met | the `Mono` style: history, recipe steps, rebinding, the comparison. The board is drawn, not text |
| 23 Compare two recipes | met | `game/GameSession.kt` (`openCompare`, `chooseCompared`), `dialog_compare_recipes.xml`; the engine's `compareRecipes` (both engines, the test kit's compare tests and `compare-recipes` golden). The renaming table with the Variables table (I, T, G) beside it, the two move columns in one table (a tap selects the step in both) and the selected step renamed, peg numbers coloured by role, in `MainActivity.kt` (`showComparison`, `coloured`) |

Departures from the section 6.2 advice, chosen for touch: an illegal move is reported in
the feedback line under the board (bold, in the error colour, announced to accessibility
services), not in a dialog; a move is two taps, not a drag; the rebinding view of a
single relabelled move fills the rebinding pane and opens no window.
