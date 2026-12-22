.DEFAULT_GOAL := help

# The Android subproject of hanoi: a Kotlin app (XML layouts, stock AndroidX) in two
# flavours, over an engine written in Kotlin (kotlinEngine) or over the repository's Rust
# crate called through UniFFI (rustEngine). Self-contained: its own image, which holds
# the JDK, the Android SDK, the Gradle dependency cache and, for the Rust engine, the
# NDK, a Rust toolchain and the crates, so every Gradle and cargo run here is offline.
# The recipe follows the Fossify carrier of github.com/billsix/imps (android/fossify/).

CONTAINER_CMD ?= $(shell command -v podman >/dev/null 2>&1 && echo podman || echo docker)
CONTAINER_NAME = hanoi-android
REPO_MOUNT = /$(CONTAINER_NAME)

# Only where the cgroup tree is read-only (an older host stack); elsewhere a nested run keeps
# its cgroup, so --memory, --cpus, --pids-limit and podman stats work.
PODMAN_RUN_FLAGS ?= $(if $(filter 1,$(NESTED_PODMAN)),$(if $(shell test -w /sys/fs/cgroup/cgroup.subtree_control || echo ro),--cgroups=disabled))

# USE_RUST_ENGINE puts the Rust engine's toolchain in the image (the NDK, rustup with the
# Android targets, cargo-ndk, the crates) and adds the rustEngine flavour to build, test,
# lint and build-no-network. On by default; a lean MINIMAL_IMAGE=1 build drops it, and
# every target then works on the Kotlin engine alone. Pass the same value to the run
# targets as the image was built with.
USE_RUST_ENGINE ?= $(if $(filter 1,$(MINIMAL_IMAGE)),0,1)

# The Gradle tasks the targets below run, per engine. `make image` hands GRADLE_TASKS to
# the image's warm step, which runs the list once with the network on
# (entrypoint/warm-gradle-cache.sh); that is what lets every target run offline. A task
# a target runs must be in one of these lists.
KOTLIN_BUILD_TASKS = :app:assembleKotlinEngineDebug
KOTLIN_TEST_TASKS = :engine-kotlin:test :app:testKotlinEngineDebugUnitTest
KOTLIN_LINT_TASKS = :app:lintKotlinEngineDebug
KOTLIN_RELEASE_TASKS = :app:assembleKotlinEngineRelease
RUST_BUILD_TASKS = :app:assembleRustEngineDebug
RUST_TEST_TASKS = :engine-rust:test :app:testRustEngineDebugUnitTest
RUST_LINT_TASKS = :app:lintRustEngineDebug
RUST_RELEASE_TASKS = :app:assembleRustEngineRelease
ifeq ($(USE_RUST_ENGINE),1)
BUILD_TASKS = $(KOTLIN_BUILD_TASKS) $(RUST_BUILD_TASKS)
TEST_TASKS = $(KOTLIN_TEST_TASKS) $(RUST_TEST_TASKS)
LINT_TASKS = $(KOTLIN_LINT_TASKS) $(RUST_LINT_TASKS)
RELEASE_TASKS = $(KOTLIN_RELEASE_TASKS) $(RUST_RELEASE_TASKS)
else
BUILD_TASKS = $(KOTLIN_BUILD_TASKS)
TEST_TASKS = $(KOTLIN_TEST_TASKS)
LINT_TASKS = $(KOTLIN_LINT_TASKS)
RELEASE_TASKS = $(KOTLIN_RELEASE_TASKS)
endif
GRADLE_TASKS = $(TEST_TASKS) $(BUILD_TASKS) $(LINT_TASKS) $(RELEASE_TASKS)
GRADLE = ./gradlew --no-daemon --offline

# The engine of the APK that local-deploy installs and release builds: kotlin or rust.
ENGINE ?= kotlin
ifeq ($(ENGINE),kotlin)
ENGINE_FLAVOUR = kotlinEngine
ENGINE_TASK = KotlinEngine
ENGINE_ID_SUFFIX =
else ifeq ($(ENGINE),rust)
ENGINE_FLAVOUR = rustEngine
ENGINE_TASK = RustEngine
ENGINE_ID_SUFFIX = .rust
else
$(error ENGINE must be kotlin or rust, got '$(ENGINE)')
endif

# adb's keys live here on the host so a wireless pairing survives the container.
ADB_KEYS_MOUNT = -v $(CURDIR)/.android-adb:/root/.android:Z
# The device's address for local-deploy: make local-deploy DEVICE=192.168.1.23:37115
DEVICE ?=
APK = app/build/outputs/apk/$(ENGINE_FLAVOUR)/debug/app-$(ENGINE_FLAVOUR)-debug.apk
APP_ID = com.github.billsix.hanoi$(ENGINE_ID_SUFFIX)

# The Rust engine's source is the repository's rust/ directory, beside this one. It is
# mounted read-only where the image's HANOI_RUST_DIR points; cargo writes only under
# engine-rust/build/.
RUST_MOUNT = -v $(CURDIR)/../rust:/hanoi-rust:ro,Z
FILES_TO_MOUNT = -v $(CURDIR):$(REPO_MOUNT):Z $(RUST_MOUNT)
SHELL_RUN_FLAGS = \
		--entrypoint /bin/bash \
		-e HOME=/root \
		$(FILES_TO_MOUNT) \
		$(ADB_KEYS_MOUNT)
SHELL_EXEC_ARGS = -c 'cd $(REPO_MOUNT) && $(if $(CMD),$(CMD),exec bash $(SCRIPT))'
RUN = $(CONTAINER_CMD) run $(PODMAN_RUN_FLAGS) --rm $(SHELL_RUN_FLAGS) $(CONTAINER_NAME)

# Lists each target whose line carries a "## description" comment, such as
# "image: ## Build the image"; awk splits each match at ":...## " into the name and
# the description.
.PHONY: help
help: ## Show this help
	@grep -E '^[a-zA-Z_-]+:.*## ' $(MAKEFILE_LIST) | awk 'BEGIN {FS = ":.*## "} {printf "  %-18s %s\n", $$1, $$2}'

.PHONY: image
image: ## Build the image: JDK 17, the Android SDK, the warmed Gradle cache; with USE_RUST_ENGINE=1 also the NDK, Rust and the crates (network; large)
	$(CONTAINER_CMD) build \
		--build-arg USE_RUST_ENGINE=$(USE_RUST_ENGINE) \
		--build-arg GRADLE_TASKS="$(GRADLE_TASKS)" \
		--build-context rust=$(CURDIR)/../rust \
		-t $(CONTAINER_NAME) .

.PHONY: image-exists
image-exists:
	@$(CONTAINER_CMD) image exists $(CONTAINER_NAME) || { echo "no $(CONTAINER_NAME) image: run 'make image' first" >&2; exit 1; }

# A target that builds the Rust engine needs an image built with USE_RUST_ENGINE=1. The
# probe asks the image itself, so a stale or lean image is reported before Gradle starts.
.PHONY: rust-toolchain-exists
rust-toolchain-exists: image-exists
	@$(CONTAINER_CMD) run $(PODMAN_RUN_FLAGS) --rm --entrypoint /bin/bash $(CONTAINER_NAME) -c 'command -v cargo-ndk >/dev/null' \
		|| { echo "the $(CONTAINER_NAME) image has no Rust toolchain: rebuild it with 'make image' (USE_RUST_ENGINE=1, the default), or pass USE_RUST_ENGINE=0 to work on the Kotlin engine alone" >&2; exit 1; }

# What the targets that follow USE_RUST_ENGINE need before they run.
ifeq ($(USE_RUST_ENGINE),1)
ENGINES_READY = rust-toolchain-exists
else
ENGINES_READY = image-exists
endif
# What a target that follows ENGINE needs.
ifeq ($(ENGINE),rust)
ENGINE_READY = rust-toolchain-exists
else
ENGINE_READY = image-exists
endif

.PHONY: shell
shell: image-exists ## Get a shell in an ephemeral container made from the image
	mkdir -p .android-adb
	$(CONTAINER_CMD) run $(PODMAN_RUN_FLAGS) --rm -it $(SHELL_RUN_FLAGS) $(CONTAINER_NAME) /shell.sh

.PHONY: shell-exec
shell-exec: image-exists ## Run a script/command in the container env (no TTY): make shell-exec SCRIPT=path | CMD='...'
	mkdir -p .android-adb
	$(RUN) /shell.sh $(SHELL_EXEC_ARGS)

.PHONY: build
build: $(ENGINES_READY) ## Build both flavours' debug APKs offline -> app/build/outputs/apk/<flavour>/debug/app-<flavour>-debug.apk
	mkdir -p .android-adb
	$(RUN) /shell.sh -c '$(GRADLE) $(BUILD_TASKS)'

.PHONY: test
test: $(ENGINES_READY) ## Run both engines' JVM tests and the app's unit tests over each engine, offline
	mkdir -p .android-adb
	$(RUN) /shell.sh -c '$(GRADLE) $(TEST_TASKS)'

.PHONY: lint
lint: $(ENGINES_READY) ## Run Android lint on both flavours of the app, offline (fails on an error)
	mkdir -p .android-adb
	$(RUN) /shell.sh -c '$(GRADLE) $(LINT_TASKS)'

# The wrapper crate has no gate in the Rust subproject (that image does not hold UniFFI),
# so its format, lint and unit-test gate runs here, where its crates are.
RUST_CRATE_CHECK = cd /hanoi-rust/hanoigame-uniffi && export CARGO_TARGET_DIR=$(REPO_MOUNT)/engine-rust/build/cargo-target && status=0; cargo fmt --check || status=1; cargo clippy --offline --locked --all-targets --features cli -- -D warnings || status=1; cargo test --offline --locked || status=1; exit $$status
.PHONY: check-rust
check-rust: rust-toolchain-exists ## Gate the UniFFI wrapper crate (rust/hanoigame-uniffi): rustfmt --check, clippy with warnings denied, cargo test; offline
	mkdir -p .android-adb
	$(RUN) /shell.sh -c '$(RUST_CRATE_CHECK)'

.PHONY: build-no-network
build-no-network: $(ENGINES_READY) ## Prove the offline claim: build both APKs from clean (cargo included) in a container with no network at all
	mkdir -p .android-adb
	$(CONTAINER_CMD) run $(PODMAN_RUN_FLAGS) --rm --network=none $(SHELL_RUN_FLAGS) $(CONTAINER_NAME) /shell.sh -c '$(GRADLE) clean $(BUILD_TASKS)'

.PHONY: device-pair
device-pair: image-exists ## Pair with a device over wireless debugging: make device-pair PAIR=ip:port CODE=123456
	@[ -n "$(PAIR)" ] && [ -n "$(CODE)" ] || { echo "usage: make device-pair PAIR=<ip:pairing-port> CODE=<six digits> (Developer options > Wireless debugging > Pair device with pairing code)" >&2; exit 1; }
	mkdir -p .android-adb
	$(CONTAINER_CMD) run $(PODMAN_RUN_FLAGS) --rm --network=host $(SHELL_RUN_FLAGS) $(CONTAINER_NAME) /shell.sh -c 'adb pair $(PAIR) $(CODE)'

.PHONY: local-deploy
local-deploy: $(ENGINE_READY) ## Build one flavour's debug APK, install it on a paired device and start it: make local-deploy DEVICE=ip:port [ENGINE=kotlin|rust]
	@[ -n "$(DEVICE)" ] || { echo "usage: make local-deploy DEVICE=<ip:port> [ENGINE=kotlin|rust] (the address under Wireless debugging; pair once with make device-pair)" >&2; exit 1; }
	mkdir -p .android-adb
	$(RUN) /shell.sh -c '$(GRADLE) :app:assemble$(ENGINE_TASK)Debug'
	$(CONTAINER_CMD) run $(PODMAN_RUN_FLAGS) --rm --network=host $(SHELL_RUN_FLAGS) $(CONTAINER_NAME) /shell.sh -c 'adb connect $(DEVICE) && adb -s $(DEVICE) install -r $(APK) && adb -s $(DEVICE) shell monkey -p $(APP_ID).debug -c android.intent.category.LAUNCHER 1 || adb -s $(DEVICE) shell monkey -p $(APP_ID) -c android.intent.category.LAUNCHER 1'

# The release build. The keystore stays outside the repository: KEYSTORE names it on the
# host, it is mounted read-only, and the two passwords and the alias come from the
# caller's environment (never written into a file here, never baked into the image).
KEYSTORE ?=
RELEASE_APK = app/build/outputs/apk/$(ENGINE_FLAVOUR)/release/app-$(ENGINE_FLAVOUR)-release.apk
.PHONY: release
release: $(ENGINE_READY) ## Build the signed release APK of one flavour: KEYSTORE=/path/to.jks SIGNING_KEY_ALIAS=... SIGNING_STORE_PASSWORD=... SIGNING_KEY_PASSWORD=... make release [ENGINE=kotlin|rust]
	@[ -n "$(KEYSTORE)" ] && [ -f "$(KEYSTORE)" ] || { echo "release: set KEYSTORE to your keystore file (see README.md, 'A release build')" >&2; exit 1; }
	@[ -n "$$SIGNING_KEY_ALIAS" ] && [ -n "$$SIGNING_STORE_PASSWORD" ] && [ -n "$$SIGNING_KEY_PASSWORD" ] || { echo "release: export SIGNING_KEY_ALIAS, SIGNING_STORE_PASSWORD and SIGNING_KEY_PASSWORD" >&2; exit 1; }
	mkdir -p .android-adb
	$(CONTAINER_CMD) run $(PODMAN_RUN_FLAGS) --rm $(SHELL_RUN_FLAGS) \
		-v "$(abspath $(KEYSTORE))":/keystore/release.jks:ro,Z \
		-e SIGNING_STORE_FILE=/keystore/release.jks \
		-e SIGNING_STORE_PASSWORD -e SIGNING_KEY_ALIAS -e SIGNING_KEY_PASSWORD \
		$(CONTAINER_NAME) /shell.sh -c '$(GRADLE) :app:assemble$(ENGINE_TASK)Release && $$ANDROID_SDK_ROOT/build-tools/36.0.0/apksigner verify --verbose --print-certs $(RELEASE_APK) | head -8'

.PHONY: image-export
image-export: image-exists ## Save the image to a timestamped tar here
	$(CONTAINER_CMD) save -o $(CONTAINER_NAME)-$$(date +%Y%m%d-%H%M%S).tar $(CONTAINER_NAME)

.PHONY: image-import
image-import: ## Load an image tar: make image-import FILE=foo.tar
	$(CONTAINER_CMD) load -i $(FILE)

.PHONY: clean
clean: ## Remove Gradle build outputs
	rm -rf build */build .gradle .kotlin
