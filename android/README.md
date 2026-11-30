# hanoi — Android

The Android app: Kotlin, XML layouts, stock AndroidX, for tablets first and phones too.
Every command runs in a container; nothing but `podman` (or `docker`) and `make` is
needed on the host.

```sh
[HOST] make image             # once: JDK 17 + Android SDK + warmed Gradle cache (network, about 2 GB)
[HOST] make build             # the debug APK, built offline -> app/build/outputs/apk/debug/app-debug.apk
[HOST] make test              # the engine's JVM tests and the app's unit tests
[HOST] make lint              # Android lint
[HOST] make build-no-network  # the same build in a container with no network at all
[HOST] make shell             # a shell in the build container
[HOST] make help              # every target
```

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
   screen (its port differs from the pairing port and changes when debugging is toggled):

   ```sh
   [HOST] make local-deploy DEVICE=192.168.1.23:37115
   ```

> The pairing keys are kept in `.android-adb/` (ignored by git), so step 2 is not repeated
> until that directory is removed.

Why the build is offline, how the image is put together, and the pins: `CLAUDE.md` here.
