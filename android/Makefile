.DEFAULT_GOAL := help

# The Android subproject of hanoi: a Kotlin app (XML layouts, stock AndroidX) over an
# engine written in Kotlin. Self-contained: its own image, which holds the JDK, the
# Android SDK and the Gradle dependency cache, so every Gradle run here is `--offline`.
# The recipe follows the Fossify carrier of github.com/billsix/imps (android/fossify/).

CONTAINER_CMD ?= $(shell command -v podman >/dev/null 2>&1 && echo podman || echo docker)
CONTAINER_NAME = hanoi-android
REPO_MOUNT = /$(CONTAINER_NAME)

PODMAN_RUN_FLAGS ?= $(if $(filter 1,$(NESTED_PODMAN)),--cgroups=disabled)

# The Gradle tasks the targets below run. The image's warm step runs the same list with
# the network on (entrypoint/warm-gradle-cache.sh), which is what lets them run offline.
GRADLE_TASKS = :engine-kotlin:test :app:assembleDebug :app:testDebugUnitTest :app:lintDebug :app:assembleRelease
GRADLE = ./gradlew --no-daemon --offline

# adb's keys live here on the host so a wireless pairing survives the container.
ADB_KEYS_MOUNT = -v $(CURDIR)/.android-adb:/root/.android:Z
# The device's address for local-deploy: make local-deploy DEVICE=192.168.1.23:37115
DEVICE ?=
APK = app/build/outputs/apk/debug/app-debug.apk
APP_ID = com.github.billsix.hanoi

FILES_TO_MOUNT = -v $(CURDIR):$(REPO_MOUNT):Z
SHELL_RUN_FLAGS = \
		--entrypoint /bin/bash \
		-e HOME=/root \
		$(FILES_TO_MOUNT) \
		$(ADB_KEYS_MOUNT)
SHELL_EXEC_ARGS = -c 'cd $(REPO_MOUNT) && $(if $(CMD),$(CMD),exec bash $(SCRIPT))'
RUN = $(CONTAINER_CMD) run $(PODMAN_RUN_FLAGS) --rm $(SHELL_RUN_FLAGS) $(CONTAINER_NAME)

.PHONY: help
help: ## Show this help
	@grep -E '^[a-zA-Z_-]+:.*## ' $(MAKEFILE_LIST) | awk 'BEGIN {FS = ":.*## "} {printf "  %-18s %s\n", $$1, $$2}'

.PHONY: image
image: ## Build the image: JDK 17, the Android SDK, and the warmed Gradle cache (network; large)
	$(CONTAINER_CMD) build --build-arg GRADLE_TASKS="$(GRADLE_TASKS)" -t $(CONTAINER_NAME) .

.PHONY: image-exists
image-exists:
	@$(CONTAINER_CMD) image exists $(CONTAINER_NAME) || { echo "no $(CONTAINER_NAME) image: run 'make image' first" >&2; exit 1; }

.PHONY: shell
shell: image-exists ## Get a shell in an ephemeral container made from the image
	mkdir -p .android-adb
	$(CONTAINER_CMD) run $(PODMAN_RUN_FLAGS) --rm -it $(SHELL_RUN_FLAGS) $(CONTAINER_NAME) /shell.sh

.PHONY: shell-exec
shell-exec: image-exists ## Run a script/command in the container env (no TTY): make shell-exec SCRIPT=path | CMD='...'
	mkdir -p .android-adb
	$(RUN) /shell.sh $(SHELL_EXEC_ARGS)

.PHONY: build
build: image-exists ## Build the debug APK offline -> app/build/outputs/apk/debug/app-debug.apk
	mkdir -p .android-adb
	$(RUN) /shell.sh -c '$(GRADLE) :app:assembleDebug'

.PHONY: test
test: image-exists ## Run the engine's JVM tests and the app's unit tests, offline
	mkdir -p .android-adb
	$(RUN) /shell.sh -c '$(GRADLE) :engine-kotlin:test :app:testDebugUnitTest'

.PHONY: lint
lint: image-exists ## Run Android lint on the app, offline (fails on an error)
	mkdir -p .android-adb
	$(RUN) /shell.sh -c '$(GRADLE) :app:lintDebug'

.PHONY: build-no-network
build-no-network: image-exists ## Prove the offline claim: build the APK in a container with no network at all
	mkdir -p .android-adb
	$(CONTAINER_CMD) run $(PODMAN_RUN_FLAGS) --rm --network=none $(SHELL_RUN_FLAGS) $(CONTAINER_NAME) /shell.sh -c '$(GRADLE) clean :app:assembleDebug'

.PHONY: device-pair
device-pair: image-exists ## Pair with a device over wireless debugging: make device-pair PAIR=ip:port CODE=123456
	@[ -n "$(PAIR)" ] && [ -n "$(CODE)" ] || { echo "usage: make device-pair PAIR=<ip:pairing-port> CODE=<six digits> (Developer options > Wireless debugging > Pair device with pairing code)" >&2; exit 1; }
	mkdir -p .android-adb
	$(CONTAINER_CMD) run $(PODMAN_RUN_FLAGS) --rm --network=host $(SHELL_RUN_FLAGS) $(CONTAINER_NAME) /shell.sh -c 'adb pair $(PAIR) $(CODE)'

.PHONY: local-deploy
local-deploy: build ## Install the debug APK on a paired device and start it: make local-deploy DEVICE=ip:port
	@[ -n "$(DEVICE)" ] || { echo "usage: make local-deploy DEVICE=<ip:port> (the address under Wireless debugging; pair once with make device-pair)" >&2; exit 1; }
	$(CONTAINER_CMD) run $(PODMAN_RUN_FLAGS) --rm --network=host $(SHELL_RUN_FLAGS) $(CONTAINER_NAME) /shell.sh -c 'adb connect $(DEVICE) && adb -s $(DEVICE) install -r $(APK) && adb -s $(DEVICE) shell monkey -p $(APP_ID).debug -c android.intent.category.LAUNCHER 1 || adb -s $(DEVICE) shell monkey -p $(APP_ID) -c android.intent.category.LAUNCHER 1'

# The release build. The keystore stays outside the repository: KEYSTORE names it on the
# host, it is mounted read-only, and the two passwords and the alias come from the
# caller's environment (never written into a file here, never baked into the image).
KEYSTORE ?=
RELEASE_APK = app/build/outputs/apk/release/app-release.apk
.PHONY: release
release: image-exists ## Build the signed release APK: KEYSTORE=/path/to.jks SIGNING_KEY_ALIAS=... SIGNING_STORE_PASSWORD=... SIGNING_KEY_PASSWORD=... make release
	@[ -n "$(KEYSTORE)" ] && [ -f "$(KEYSTORE)" ] || { echo "release: set KEYSTORE to your keystore file (see README.md, 'A release build')" >&2; exit 1; }
	@[ -n "$$SIGNING_KEY_ALIAS" ] && [ -n "$$SIGNING_STORE_PASSWORD" ] && [ -n "$$SIGNING_KEY_PASSWORD" ] || { echo "release: export SIGNING_KEY_ALIAS, SIGNING_STORE_PASSWORD and SIGNING_KEY_PASSWORD" >&2; exit 1; }
	mkdir -p .android-adb
	$(CONTAINER_CMD) run $(PODMAN_RUN_FLAGS) --rm $(SHELL_RUN_FLAGS) \
		-v "$(abspath $(KEYSTORE))":/keystore/release.jks:ro,Z \
		-e SIGNING_STORE_FILE=/keystore/release.jks \
		-e SIGNING_STORE_PASSWORD -e SIGNING_KEY_ALIAS -e SIGNING_KEY_PASSWORD \
		$(CONTAINER_NAME) /shell.sh -c '$(GRADLE) :app:assembleRelease && $$ANDROID_SDK_ROOT/build-tools/36.0.0/apksigner verify --verbose --print-certs $(RELEASE_APK) | head -8'

.PHONY: image-export
image-export: image-exists ## Save the image to a timestamped tar here
	$(CONTAINER_CMD) save -o $(CONTAINER_NAME)-$$(date +%Y%m%d-%H%M%S).tar $(CONTAINER_NAME)

.PHONY: image-import
image-import: ## Load an image tar: make image-import FILE=foo.tar
	$(CONTAINER_CMD) load -i $(FILE)

.PHONY: clean
clean: ## Remove Gradle build outputs
	rm -rf build */build .gradle .kotlin
