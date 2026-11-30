# Android port in Kotlin, built the way the Fossify apps are built in imps

**Status:** decided, ready to implement — needs go-ahead to start
**Priority:** 4
**Difficulty:** 7
**Created:** 2026-11-30 (William Emerison Six <billsix@gmail.com>)
**Related:** `tasks/cross-platform-mobile-web-ports-and-methodology.md` (the blocked umbrella for all the
mobile and web ports; this task is its Android step, taken on its own)
**Next:** `tasks/android-rust-engine-through-uniffi-for-comparison.md`,
`tasks/android-emulator-and-instrumented-tests.md`, `tasks/android-release-signed-apk.md`

## BLUF

Add an Android app for hanoi, written in Kotlin with a Kotlin engine, for tablets first and phones too,
as a new self-contained subproject `android/`. Its build
container follows the Fossify carrier of the imps repository (github.com/billsix/imps,
`android/fossify/`): a Fedora 45 image with a pinned JDK, the Android SDK and the Gradle dependency cache
baked in at image build, so the app compiles with `./gradlew --offline` and no network. Done = `cd android
&& make image && make build` produces an installable APK offline; `make local-deploy` installs it on a
connected device; the app passes the compliance checklist
of `tasks/reference/feature-spec.md` (section 7); its engine tests pass in the container; and the
subproject is documented like `python/`, `rust/` and `cpp/`.

## Context

- **What hanoi is and how a port is judged.** `CLAUDE.md` (the teaching goal: peg relabelling, not
  recursion). `tasks/reference/feature-spec.md` defines the program independently of any UI and ends with
  a per-implementation checklist; `python/` is the behaviour oracle. `tasks/reference/ui-design-principles.md`
  and `tasks/reference/learner-knowledge-states.md` govern what a UI shows and when.
- **How a language subproject is shaped.** `tasks/reference/per-language-subproject-layout.md`: its own
  `Dockerfile`, `Makefile`, `entrypoint/` install scripts, `CLAUDE.md`, mounted at `/hanoi-<name>`; feature
  flags default 0; `PODMAN_RUN_FLAGS` on every `run`. The `cpp/` subproject was added this way and its
  record is `tasks/archive/2026/10/25/port-to-cpp-imgui-native-and-wasm.md`.
- **The model to copy for the Android build** is in the imps repository, `android/fossify/` (read its
  `README.md`, `CLAUDE.md`, `Dockerfile`, `Makefile` and `entrypoint/warm-gradle-cache.sh`). What it
  establishes, verified there on 2026-09-20 and again at the 2026-11-26 pins:
  - Fedora 45; Adoptium Temurin JDK 17 from a dnf repo file (`entrypoint/adoptium.repo`); the Android
    command-line tools at a pinned version; `sdkmanager` installing pinned `platforms;android-36` and
    `build-tools;36.0.0` with the licences accepted.
  - `GRADLE_USER_HOME` and `ANDROID_USER_HOME` under `/opt`, and a warm step at image build that runs the
    same Gradle task the runtime build runs, so every dependency and the Gradle wrapper distribution are
    in a committed image layer. The runtime build is `./gradlew --no-daemon --offline <task>`; a cache
    miss fails loudly. An exported image was proven to build with `--network=none`.
  - Makefile targets `image`, `image-export`, `image-import`, `build`, `shell`, `shell-exec`, `clean`,
    `distclean`.
  - The apps themselves: Kotlin 2.3.10, Android Gradle Plugin 9.3.1, compileSdk and targetSdk 36, Gradle
    wrapper committed in the project, product flavours (`foss`, `gplay`), mostly XML Views with view
    binding (Commons also has some Compose).
  - A lesson from there: a dependency on a published artifact can stop resolving years later (old
    Fossify tags did). Keep the dependency list short.
- **Differences from the Fossify carrier.** That carrier documents other people's apps: it fetches pinned
  upstream checkouts and applies comment-only patches. Here the app's source is ours and lives in the
  repository, so there is no `repos` manifest, `fetch.sh`, `apply.sh` or comment-only gate; the warm step
  resolves against the source in the build context instead of a throwaway clone.
- **What the sandbox cannot do.** There is no Android device and no emulator in the sandbox, so the agent
  can build, run JVM unit tests and lint, and cannot run the app. In this task, running it on a device is
  the maintainer's step; an emulator in the image is `tasks/android-emulator-and-instrumented-tests.md`.
- **The umbrella task's earlier research** recommended a shared Rust core bound to Kotlin with UniFFI.
  The maintainer wants both built so they can be compared: this task builds the Kotlin engine, and
  `tasks/android-rust-engine-through-uniffi-for-comparison.md` adds the Rust one behind the same
  interface. So the app must reach its engine through one Kotlin interface from the start (plan step 2).
- **Tablet first.** The maintainer's main use is a tablet; a phone must work too. On Android that is one
  app with layouts chosen by screen width (`res/layout/` and `res/layout-sw600dp/`), not two apps.
- **Committed docs name other repositories by URL**, not by a sandbox path: imps is github.com/billsix/imps.

## Plan

1. Scaffold `android/`: `Dockerfile`, `Makefile`, `entrypoint/` (JDK repo file, SDK install, Gradle warm
   script), `CLAUDE.md`, `README.md`, and the Gradle project with its wrapper committed. Pin the JDK, the
   command-line tools, the platform, the build-tools, AGP, Kotlin and Gradle; record the pins in
   `android/CLAUDE.md`.
2. The engine in Kotlin, a plain JVM module with no Android dependency: model, command grammar,
   dispatcher, the six peg labellings, recipes. Test it on the JVM against cases generated from the Python
   oracle (the same approach the Rust and C++ ports used; see their records). The app module sees the
   engine only through one Kotlin interface in a small module of its own, so a second engine can be put
   behind it later without touching the UI.
3. The app module, in XML layouts with view binding and stock AndroidX: the screens the feature spec
   requires (start a game, move, relabel, valid moves, record / list / show / apply a recipe, the win
   celebration, history), following the learning-flow section of the spec. Design the tablet layout first
   (`layout-sw600dp`: board and recipe/history panes side by side, landscape and portrait), then the phone
   layout (one pane at a time). Rotation and the split between the two layouts keep the game state.
4. `make build` produces the APK offline; `make test` runs the JVM tests; `make format` and a lint step
   (ktlint or the Android lint, pinned and offline).
5. Prove the offline claim the way imps did: export the image, remove it, import it, build with
   `--network=none`.
6. Walk the feature-spec checklist and record the result in `android/CLAUDE.md`; add the subproject to
   the root `CLAUDE.md`, `README.md`, `tasks/reference/per-language-subproject-layout.md` and
   `tasks/reference/architecture-overview.md`; decide whether CI builds it
   (`tasks/reference/ci-github-actions.md`).
7. `make local-deploy`: install the debug APK on a connected device from the container with `adb`
   (`platform-tools` is in the image), then start the app. Wireless debugging first: `make device-pair`
   wraps `adb pair` with the address and code the device shows, and `local-deploy` runs `adb connect` and
   `adb install -r`. The `adb` keys live in a directory mounted from the host so a pairing survives the
   container. A USB cable needs `/dev/bus/usb` passed into the sandbox and the container; whether to add
   that is the open question of the sandbox task
   (github.com/billsix/runClaudeInContainer, `tasks/sandbox-kvm-and-usb-device-flags-for-android-work.md`).
8. The maintainer runs `make local-deploy` to a tablet and to a phone for the device check.

## Options considered and what was decided

Decided by William Emerison Six <billsix@gmail.com>, 2026-11-30; each item lists every option that was on the table.

1. **Where does the engine live?**
   - (a) Written again in Kotlin, a plain JVM module tested against the Python oracle. **This task.**
   - (b) The Rust `hanoigame` crate built with cargo-ndk and bound to Kotlin with UniFFI. **Its own task**,
     `tasks/android-rust-engine-through-uniffi-for-comparison.md`.
   - The maintainer chose both, as two tasks, to compare and contrast them later; neither was rejected.
2. **Which UI toolkit?**
   - (a) Android Views with XML layouts and view binding, as the Fossify apps are mostly built. **Chosen.**
   - (b) Jetpack Compose. Rejected.
3. **Use Fossify's `Commons` library?**
   - (a) No, a standalone app with stock AndroidX only. **Chosen.**
   - (b) Yes, to look and behave like a Fossify app. Rejected: a large dependency published through
     JitPack, old versions of which have stopped resolving.
4. **What counts as verified?**
   - (a) The APK builds offline, the engine's JVM tests pass, and the maintainer runs the app on a device.
     **This task.**
   - (b) An emulator in the build image with instrumented tests. **Preferred by the maintainer if it can
     be made to work well** (KVM and a larger image are acceptable); it is its own task,
     `tasks/android-emulator-and-instrumented-tests.md`, because it depends on the sandbox being given
     `/dev/kvm`, which it does not have today.
5. **Which APK?**
   - (a) A debug-signed APK only. **Chosen for this task.**
   - (b) Also a release build signed with the maintainer's key. **Follow-up task**,
     `tasks/android-release-signed-apk.md`.
6. **Application id and minimum Android version:** `com.github.billsix.hanoi`, minSdk 26 (Android 8.0),
   targetSdk 36. The maintainer left both to the recommendation. No alternatives were discussed.
8. **Getting the app onto a device** (a requirement the maintainer added, 2026-11-30): a Makefile target,
   named `local-deploy` or similar, by which the container pushes the app onto a device directly, since
   the image already holds the Android tools. Plan step 7 is how; `adb` over wireless debugging was put
   first by this document because it needs nothing passed into the container, and the cable is left to
   the sandbox task's open question.
7. **Phone and tablet** (a requirement the maintainer added): the app works on both, the tablet being the
   main use. Options: (a) one app with width-qualified layouts, **chosen** here as the standard Android
   way; (b) separate phone and tablet tasks or apps, which the maintainer allowed and which was not
   needed.
