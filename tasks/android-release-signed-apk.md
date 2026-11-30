# Android: a release build signed with the maintainer's key

**Status:** proposed — needs go-ahead
**Priority:** 7
**Difficulty:** 3
**Created:** 2026-11-30 (William Emerison Six <billsix@gmail.com>)
**Depends on:** `tasks/archive/2026/11/30/android-port-in-kotlin-built-like-the-fossify-apps.md` (which produces a debug-signed
APK only, by the maintainer's decision of 2026-11-30)

## BLUF

Add a release build of the Android app, minified and signed with a key the maintainer owns, so the APK can
be given to other people as a direct download. Done = `make release` produces a signed release APK offline, the key and its passwords are never in the repository or the image,
and the steps for the maintainer are in `android/README.md`.

## Context

- A debug APK is signed with a throwaway key the build makes; Android will not install a release over it,
  and stores reject it. A release key is permanent: losing it, or leaking it, cannot be undone for an app
  already published under it.
- So the keystore and its passwords stay with the maintainer: mounted into the container at build time
  from a path outside the repository and read from environment variables, never copied into an image
  layer, and the path ignored by git. The agent does not create or hold the key.
- Release builds turn on R8 (shrinking and renaming); if the Rust engine flavour exists, the keep rules
  must cover the UniFFI and JNA classes.
- Fossify's apps carry `foss` and `gplay` flavours for their two stores. hanoi is distributed as a direct
  download only (decision 1), so it has no store flavours and builds no app bundle.

## Plan

1. The maintainer creates the keystore with `keytool` (the command goes in the README).
2. A `signingConfig` for the release build type that reads the keystore path and passwords from the
   environment and fails with a clear message when they are absent.
3. `make release`, mounting the keystore read-only; verify the result with `apksigner verify`.
4. R8 rules, and a run of the engine tests against the minified build.

## Options considered and what was decided

Decided by William Emerison Six <billsix@gmail.com>, 2026-11-30.

1. **Where is the APK distributed?**
   - Direct download. **Chosen.** The maintainer's reason: Google is making installation require either
     Google Play or `adb` on the command line, so the routine way onto the maintainer's own devices is
     `make local-deploy` (in the first Android task), and the signed APK is for handing to others.
   - F-Droid. Not chosen.
   - Google Play. Not chosen.
2. **Debug or release first?** The first Android task builds the debug-signed APK only; this task is the
   follow-up the maintainer asked for.

## Open questions

1. Go ahead, after the first task is done?
