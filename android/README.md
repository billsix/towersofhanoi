# hanoi — Android

The Android app: Kotlin, XML layouts, stock AndroidX, for tablets first and phones too.
It builds in two flavours with the same screens: `kotlinEngine`, whose game engine is
written in Kotlin, and `rustEngine`, whose engine is this repository's Rust crate
(`../rust/hanoigame`) called through UniFFI. Every command runs in a container; nothing
but `podman` (or `docker`) and `make` is needed on the host.

```sh
[HOST] make image             # once: JDK 17 + Android SDK + NDK + Rust + warmed caches (network, about 6 GB)
[HOST] make build             # both debug APKs, built offline -> app/build/outputs/apk/<flavour>/debug/app-<flavour>-debug.apk
[HOST] make test              # both engines' JVM tests, and the app's unit tests over each engine
[HOST] make lint              # Android lint on both flavours
[HOST] make check-rust        # rustfmt, clippy and unit tests of the UniFFI wrapper crate
[HOST] make build-no-network  # both builds from clean in a container with no network at all
[HOST] make shell             # a shell in the build container
[HOST] make help              # every target
```

`<flavour>` is `kotlinEngine` or `rustEngine`.

> Without the Rust engine: `make image MINIMAL_IMAGE=1` builds an image of about 2 GB
> with no NDK and no Rust, and `make build MINIMAL_IMAGE=1` (likewise `test`, `lint`,
> `build-no-network`) then works on the Kotlin engine alone.

## Putting the app on a device

Over Wi-Fi, with Android's wireless debugging; no cable and no Google Play.

1. On the device: Settings > Developer options > Wireless debugging > on. (Developer
   options appear after tapping "Build number" seven times under "About".)

2. Pair once per machine. Tap "Pair device with pairing code"; it shows an address and a
   six-digit code:

   ```sh
   [HOST] make device-pair PAIR=192.168.1.23:41231 CODE=123456
   ```

3. Install and start the app. `DEVICE` is the address on the main Wireless debugging
   screen (its port differs from the pairing port and changes when debugging is
   toggled):

   ```sh
   [HOST] make local-deploy DEVICE=192.168.1.23:37115               # the Kotlin engine
   [HOST] make local-deploy DEVICE=192.168.1.23:37115 ENGINE=rust   # the Rust engine
   ```

   The two flavours have different application ids, so both stay installed side by side.

> The pairing keys are kept in `.android-adb/` (ignored by git), so step 2 is not
> repeated until that directory is removed.

## A release build

A release APK is minified and signed with **your** key, for handing to other people as a
direct download. The key is permanent: an app installed from it can only be updated by
an APK signed with the same key, so keep the keystore and its passwords backed up and
out of this repository.

1. Create the keystore once, somewhere outside the repository (it asks for a password):

   ```sh
   [HOST] keytool -genkeypair -keystore ~/keys/hanoi-release.jks -alias hanoi \
              -keyalg RSA -keysize 4096 -validity 10000
   ```

2. Build. The keystore is mounted read-only into the container for this one run; the
   passwords are read from your environment and are not written anywhere:

   ```sh
   [HOST] read -rs SIGNING_STORE_PASSWORD && export SIGNING_STORE_PASSWORD
   [HOST] read -rs SIGNING_KEY_PASSWORD && export SIGNING_KEY_PASSWORD
   [HOST] KEYSTORE=~/keys/hanoi-release.jks SIGNING_KEY_ALIAS=hanoi make release
   ```

   The APK is `app/build/outputs/apk/kotlinEngine/release/app-kotlinEngine-release.apk`;
   the target ends by printing `apksigner verify`'s result for it. Add `ENGINE=rust` for
   the Rust flavour
   (`app/build/outputs/apk/rustEngine/release/app-rustEngine-release.apk`).

> A release APK cannot be installed over the debug one (the debug build's id ends in
> `.debug`, so the two sit side by side), nor over a release signed with a different
> key.

Why the build is offline, how the image is put together, and the pins: `CLAUDE.md` here.
The two engines compared: `tasks/reference/android-kotlin-engine-vs-rust-uniffi.md`.
