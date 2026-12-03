# Android: a release build signed with the maintainer's key

**Done:** 2026-11-30, asked for the same day by William Emerison Six <billsix@gmail.com>

**Docs:** `android/README.md` ("A release build"), `android/CLAUDE.md` ("The release
build")

## What was asked

A release build of the Android app, minified and signed with a key the maintainer owns,
for direct download; the key and its passwords never in the repository or the image.

## What was done

- `android/app/build.gradle.kts`: a `release` signing config read from four environment
  variables (`SIGNING_STORE_FILE`, `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS`,
  `SIGNING_KEY_PASSWORD`); the release build type turns on R8 and resource shrinking;
  the debug build type gets the id suffix `.debug`.
- `make release`: refuses to run without `KEYSTORE` and the three variables, mounts the
  keystore read-only, builds offline, and prints `apksigner verify` for the result.
- `:app:assembleRelease` joined the tasks the image warms, so the release build is
  offline too. The warm step builds it unsigned.
- `android/app/proguard-rules.pro`: no rule was needed; the file says when one would be.
- **Checked with a throwaway key** made by `keytool` in the session's scratch directory
  (30 days, never committed): `make release` built a 0.8 MB APK (the debug one is 4.3
  MB) and `apksigner` reported it verified with the v2 scheme. Without `KEYSTORE` the
  target stops with its usage message.

## Not done, and why

- **No engine tests against the minified build.** They would have to run inside the app
  on a device or emulator (`tasks/android-emulator-and-instrumented-tests.md`). The
  engine is plain Kotlin with no reflection, so R8 has nothing to break by renaming;
  that is an argument, not a test.
- **The maintainer's real key was not created**: creating and holding it is the
  maintainer's.
- **The release APK was not installed anywhere.**

## Options considered and what was decided

Decided by William Emerison Six <billsix@gmail.com>, 2026-11-30.

1. **Where is the APK distributed?**

   - Direct download. **Chosen.** The maintainer's reason: Google is making installation
     require either Google Play or `adb` on the command line, so the routine way onto
     the maintainer's own devices is `make local-deploy` (in the first Android task),
     and the signed APK is for handing to others.
   - F-Droid. Not chosen.
   - Google Play. Not chosen.

2. **Debug or release first?** The first Android task builds the debug-signed APK only;
   this task is the follow-up the maintainer asked for.

3. **How the key reaches the build** (decided during the work): environment variables
   plus a read-only mount, **chosen**; a `keystore.properties` file in the project,
   which Fossify's apps also accept, was rejected because it puts the passwords in a
   file inside the mounted tree.

4. **The debug id suffix `.debug`** (decided during the work): added, as Fossify's apps
   do, so a debug and a release build install side by side; `make local-deploy` starts
   whichever id is installed.
