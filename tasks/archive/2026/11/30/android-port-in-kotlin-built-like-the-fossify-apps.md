# Android port in Kotlin, built the way the Fossify apps are built in imps

**Done:** 2026-11-30, asked for the same day by William Emerison Six <billsix@gmail.com>

**Subproject docs:** `android/CLAUDE.md`, `android/README.md`

**Follow-ups:**
`tasks/archive/2026/11/30/android-rust-engine-through-uniffi-for-comparison.md`,
`tasks/android-emulator-and-instrumented-tests.md`,
`tasks/archive/2026/11/30/android-release-signed-apk.md`

## What was asked

An Android app for hanoi in Kotlin, for tablets first and phones too, as a new
subproject `android/`, with a build container made the way the Fossify carrier of
github.com/billsix/imps (`android/fossify/`) makes its own: everything the build needs
baked into the image, so the APK builds with no network.

## What was done

- **The image** (`android/Dockerfile`, 2.04 GB): Fedora 45, Temurin JDK 17, the Android
  command-line tools at a pinned build, `platform-tools`, platform `android-36`,
  build-tools `36.0.0`, and a warm step that copies the project and runs the Makefile's
  Gradle tasks with the network on. Install scripts are bind-mounted into their `RUN`,
  not copied. It built on the first attempt.
- **The build is offline:** every target runs `./gradlew --no-daemon --offline`.
  `make build-no-network` builds the APK from clean in a container started with
  `--network=none`; it passed on the skeleton and on the finished app (`app-debug.apk`,
  4.3 MB).
- **The Gradle project:** Gradle 9.9.1, Android Gradle Plugin 9.5.1, Kotlin 2.4.20 (the
  combination at the head of Fossify's Calculator on 2026-11-30; the wrapper files are
  copied from there). Modules `engine-api`, `engine-kotlin`, `app`. Stock AndroidX only:
  appcompat, constraintlayout, recyclerview, lifecycle-viewmodel, activity, core.
- **The engine in Kotlin** (`android/engine-kotlin/`, behind the `HanoiEngine` interface
  of `android/engine-api/`): the model, the six labellings, the command grammar and
  dispatcher, recipes, win detection, history. 74 JVM tests: the Python test cases
  ported, plus seven golden transcripts (170 steps) generated from the Python engine by
  `android/tools/generate_golden_transcripts.py`; corrupting a transcript line fails the
  test, and regenerating gives identical files.
- **The app** (`android/app/`): one activity; the board is a custom view drawn on a
  canvas, moved by tapping a source peg and a destination peg; a relabel row; History,
  Recipes and Rebinding panes; dialogs for how to play, the disc count, saving a recipe
  and the first win. Tablet layouts (`layout-sw600dp`, `layout-sw600dp-land`) show the
  board and all three panes together; phone layouts show one pane at a time behind three
  tabs. 49 JVM unit tests of the logic that does not need Android.
- **State:** a `ViewModel` keeps the game across rotation and layout switches; for
  process death the activity saves the disc count, labelling, moves and recipes as one
  string and replays them into a fresh engine.
- **`make local-deploy DEVICE=ip:port`** installs the debug APK on a device over
  wireless debugging and starts it; `make device-pair` does the one-time pairing; the
  `adb` keys live in `android/.android-adb/`, ignored by git.
- **Feature-spec checklist** (section 7), filled in `android/CLAUDE.md`: 20 rows met, 2
  partly, none unmet. Row 16: on a phone the history is hidden while another tab is
  shown (the move counter stays). Row 18: on a tablet the Recipes and Rebinding panes
  sit beside the board from the start, disabled until the first win, which follows the
  tablet-layout decision but not "out of the first-solve workspace".
- Docs: `android/CLAUDE.md`, `android/README.md`, and the subproject added to
  `CLAUDE.md`, `README.md` and `tasks/reference/per-language-subproject-layout.md`.

## Not verified: nothing ran on a device

The sandbox has no device and no emulator. Verified here: the APK builds, the 123 JVM
tests pass, Android lint reports no error (10 warnings). **Not verified:** all rendering
(board geometry at 10 discs, text wrapping in the narrow tablet-portrait panes, day and
night colours), touch targets, the edge-to-edge insets that targetSdk 36 forces,
rotation and the phone/tablet switch on a real device, process-death restore end to end,
TalkBack, a hardware keyboard, and `make local-deploy` itself. The first
`make local-deploy` to a tablet and a phone is the maintainer's step and is the real
acceptance test.

## Decisions made during the work, for the maintainer to revisit

Engine (where the Kotlin differs from the Python oracle):

- The disc count is limited to 1..30 so the optimal move count fits an `Int`; the app
  offers 1..10, as the wxPython front-end does.
- The engine tracks the first win of a session; in Python that lives in the CLI.
- A typed `move()` runs the grammar's range and same-peg checks first, so a GUI gets the
  four distinct messages.
- Only ASCII digits are accepted in commands (Python's `isdigit()` also takes other
  Unicode digits).
- Recipes and game state are in memory only, as in Python; nothing is written to
  storage, so recipes do not outlive the app's process beyond the instance-state
  restore.

App:

- An illegal move shows in a status line, not a dialog (the spec's GUI section advises a
  dialog).
- Moves are tap, then tap; there is no drag.
- The save offer has a Cancel button that aborts the new game; the wxPython front-end
  starts the new game regardless.
- Viewing a recipe under a relabelling computes its table in the app from the labelling,
  because the interface returns that view only from a move or an apply; a test checks it
  against the engine.
- The theme is `Theme.AppCompat.DayNight.NoActionBar` with the app's own toolbar and
  manual inset padding.
- A vector launcher icon was added (lint warned about the missing one).

Subproject:

- No emacs set and no formatter gate, which the per-language contract asks for; Android
  lint is the only style gate. No release build (its own task).
- The image's warm step copies the whole project, so any source change rebuilds that
  layer (about two minutes with the network) on the next `make image`; runtime builds do
  not need it.
- Two agents did the engine port and the app, each briefed with the spec and the gates;
  the caller re-ran `make test`, `make lint` and `make build-no-network` on each result.

## Options considered and what was decided

Decided by William Emerison Six <billsix@gmail.com>, 2026-11-30; each item lists every
option that was on the table.

1. **Where does the engine live?**
   - (a) Written again in Kotlin, a plain JVM module tested against the Python oracle.
     **This task.**
   - (b) The Rust `hanoigame` crate built with cargo-ndk and bound to Kotlin with
     UniFFI. **Its own task**,
     `tasks/archive/2026/11/30/android-rust-engine-through-uniffi-for-comparison.md`.
   - The maintainer chose both, as two tasks, to compare and contrast them later;
     neither was rejected.
2. **Which UI toolkit?**
   - (a) Android Views with XML layouts and view binding, as the Fossify apps are mostly
     built. **Chosen.**
   - (b) Jetpack Compose. Rejected.
3. **Use Fossify's `Commons` library?**
   - (a) No, a standalone app with stock AndroidX only. **Chosen.**
   - (b) Yes, to look and behave like a Fossify app. Rejected: a large dependency
     published through JitPack, old versions of which have stopped resolving.
4. **What counts as verified?**
   - (a) The APK builds offline, the engine's JVM tests pass, and the maintainer runs
     the app on a device. **This task.**
   - (b) An emulator in the build image with instrumented tests. **Preferred by the
     maintainer if it can be made to work well** (KVM and a larger image are
     acceptable); it is its own task,
     `tasks/android-emulator-and-instrumented-tests.md`, because it depends on the
     sandbox being given `/dev/kvm`, which it does not have today.
5. **Which APK?**
   - (a) A debug-signed APK only. **Chosen for this task.**
   - (b) Also a release build signed with the maintainer's key. **Follow-up task**,
     `tasks/archive/2026/11/30/android-release-signed-apk.md`.
6. **Application id and minimum Android version:** `com.github.billsix.hanoi`, minSdk 26
   (Android 8.0), targetSdk 36. The maintainer left both to the recommendation. No
   alternatives were discussed.
7. **Getting the app onto a device** (a requirement the maintainer added, 2026-11-30): a
   Makefile target, named `local-deploy` or similar, by which the container pushes the
   app onto a device directly, since the image already holds the Android tools. Plan
   step 7 is how; `adb` over wireless debugging was put first because it needs nothing
   passed into the container. Options: (a) wireless debugging only, **chosen** by the
   maintainer; (b) also a USB flag in the sandbox for a cable, not done now; (c) both
   from the start, rejected.
8. **Phone and tablet** (a requirement the maintainer added): the app works on both, the
   tablet being the main use. Options: (a) one app with width-qualified layouts,
   **chosen** here as the standard Android way; (b) separate phone and tablet tasks or
   apps, which the maintainer allowed and which was not needed.
