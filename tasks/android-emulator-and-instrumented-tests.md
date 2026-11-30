# Android: an emulator in the build image, and instrumented tests on phone and tablet

**Status:** blocked
**Blocked on:** the sandbox being started with `/dev/kvm`. Checked 2026-11-30: the CPU has the
virtualisation flags, and `/dev/kvm` is absent inside the sandbox. The flag that passes it in is its own task in
the sandbox repositories: github.com/billsix/runClaudeInContainer and github.com/billsix/runCrushInContainer,
`tasks/sandbox-kvm-device-flag-for-android-work.md`.
**Recheck:** `ls -l /dev/kvm` inside the sandbox; cleared when the device node is listed and writable.
**Priority:** 8 (blocked)
**Difficulty:** 6
**Created:** 2026-11-30 (William Emerison Six <billsix@gmail.com>)
**Depends on:** `tasks/archive/2026/11/30/android-port-in-kotlin-built-like-the-fossify-apps.md`

## BLUF

The maintainer would prefer the Android app to be run and tested in an emulator inside the container, if
that can be made to work well; KVM and a larger image are acceptable. Done = `make emulator` starts an
emulator with the app installed (tablet by default, phone on request), `make test-instrumented` runs the
UI tests on both a tablet and a phone virtual device without a display, and the result is good enough to
replace "the maintainer tries it on a device" as the routine check.

## Context

- Without hardware acceleration the x86_64 emulator is too slow to use, so everything here depends on
  `/dev/kvm` reaching the container that runs it. There are two layers: the sandbox (launched from the
  runClaudeInContainer repository's Makefile, which passes `--device /dev/fuse` and `--device /dev/net/tun`
  today) and the nested `android/` container (a `KVM_DEVICE` variable like `DRI_DEVICE` in
  `python/Makefile`, added only when the node exists).
- The emulator and a system image add several gigabytes: `emulator`, `platform-tools`, and one
  `system-images;android-36;default;x86_64`, the plain Android image without Google services (decision 2),
  through `sdkmanager`, with the virtual devices created at image build so nothing is fetched at run time.
- Two virtual devices: a tablet profile and a phone profile, matching the two layouts of the app.
- Headless runs use `-no-window -no-audio -no-boot-anim` and wait for `sys.boot_completed`; a visible
  emulator needs the display forwarding the other GUI targets use (`python/Makefile`).
- The host can run the same targets directly; if the sandbox cannot be given KVM, that is the fallback.

## Plan

1. Pass `/dev/kvm` into the sandbox (a change in the runClaudeInContainer repository and a relaunch by the
   maintainer), and into the `android/` container from its Makefile.
2. Add the emulator, a system image and the two virtual devices to the image behind a build flag that
   defaults to 0.
3. `make emulator` (visible, tablet by default, `DEVICE=phone` for the other) and `make test-instrumented`
   (headless, both devices).
4. A few instrumented tests that walk the feature-spec checklist: a game to the win, a relabel, record and
   apply a recipe, rotation keeps the state.
5. Measure boot time and test time, and write down whether it works well enough to be the routine check.

## Options considered and what was decided

Decided by William Emerison Six <billsix@gmail.com>, 2026-11-30; each item lists every option that was on
the table.

1. **May the sandbox be started with `/dev/kvm`?**
   - Yes, behind a launch flag that is off by default. **Chosen**; the work is the sandbox task named
     under "Blocked on", mirrored in both sandbox repositories.
   - No, run the emulator targets on the host only. Kept as the fallback if the flag cannot be made to
     work nested.
2. **Which system image?**
   - (a) The plain Android image without Google services. **Chosen**: smaller, and the app uses none of
     them.
   - (b) The Google APIs image. Rejected.
3. **Emulator in the image at all?** The first Android task verifies by building and by the maintainer
   trying a device. The maintainer prefers an emulator in the container if it works well, and accepts KVM
   and a larger image; hence this task.
