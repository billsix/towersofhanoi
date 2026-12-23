.DEFAULT_GOAL := help

# The C++ subproject of hanoi: a Dear ImGui GUI over the hanoigame engine, built native
# (`make gui`) and as WebAssembly (`make webassembly`). Self-contained -- own image, own
# emacs set. Kept in sync with the Python canonical source (never a replacement).

# USE_EMACS installs emacs + the C/C++ dev set (clangd). USE_WASM installs the Emscripten
# SDK (for `make webassembly`; heavy). Both on by default; a lean MINIMAL_IMAGE build drops
# them (a small native-only image). EMSDK_VERSION pins the toolchain.
USE_EMACS ?= $(if $(filter 1,$(MINIMAL_IMAGE)),0,1)
USE_WASM ?= $(if $(filter 1,$(MINIMAL_IMAGE)),0,1)
# USE_WX installs the wxWidgets/wxGTK stack for `make wx`; dropped by a lean MINIMAL_IMAGE.
USE_WX ?= $(if $(filter 1,$(MINIMAL_IMAGE)),0,1)
EMSDK_VERSION ?= 3.1.74

CONTAINER_CMD ?= $(shell command -v podman >/dev/null 2>&1 && echo podman || echo docker)
CONTAINER_NAME = hanoi-cpp

# Only where the cgroup tree is read-only (an older host stack); elsewhere a nested run keeps
# its cgroup, so --memory, --cpus, --pids-limit and podman stats work.
PODMAN_RUN_FLAGS ?= $(if $(filter 1,$(NESTED_PODMAN)),$(if $(shell test -w /sys/fs/cgroup/cgroup.subtree_control || echo ro),--cgroups=disabled))

TMUX_FILE := $(HOME)/.tmux.conf
TMUX_REAL_PATH := $(shell readlink -f $(TMUX_FILE))
TMUX_MOUNT := $(shell if [ -f $(TMUX_REAL_PATH) ]; then echo "-v $(TMUX_REAL_PATH):/root/.tmux.conf:Z" ; fi)

REPO_MOUNT = /$(CONTAINER_NAME)
# The shared wx XRC lives at the repo-root ui/ (hanoi.xrc is a symlink -> ../ui/hanoi.xrc).
# Mount ui/ at /ui so the symlink resolves inside the container (a subproject at
# /hanoi-cpp makes `..` = /, so cpp/hanoi.xrc -> ../ui/hanoi.xrc lands on /ui/hanoi.xrc).
# Shared with the Python subproject's Makefile; see
# tasks/cpp-add-wx-frontend-and-recipe-view-parity.md Decision 1.
UI_MOUNT = -v $(shell pwd)/../ui:/ui:Z
FILES_TO_MOUNT = -v $(shell pwd):$(REPO_MOUNT):Z $(UI_MOUNT) $(TMUX_MOUNT)

# X11 + Wayland passthrough for the native ImGui window (SDL2/OpenGL).
X_FLAGS_FOR_CONTAINER = -e DISPLAY=$(DISPLAY) \
	-v /tmp/.X11-unix:/tmp/.X11-unix \
	--security-opt label=type:container_runtime_t
DRI_DEVICE := $(shell [ -d /dev/dri ] && echo "--device /dev/dri")
# The host's Wayland socket, by itself, in a runtime directory of the container's own.  Never
# the host's whole XDG_RUNTIME_DIR: it also holds the ssh and gpg agents' sockets.  realpath
# follows WSL's link into /mnt/wslg, and is empty when there is no socket; programs then use X11.
CONTAINER_RUNTIME_DIR := /run/user/0
host_socket = $(if $(and $(XDG_RUNTIME_DIR),$(1)),$(realpath $(XDG_RUNTIME_DIR)/$(1)))
WAYLAND_SOCKET := $(call host_socket,$(WAYLAND_DISPLAY))
WAYLAND_FLAGS_FOR_CONTAINER = -e XDG_RUNTIME_DIR=$(CONTAINER_RUNTIME_DIR) \
	--tmpfs $(CONTAINER_RUNTIME_DIR):rw,mode=0700 \
	$(if $(WAYLAND_SOCKET),-e XDG_SESSION_TYPE=wayland -e WAYLAND_DISPLAY=wayland-0 -v $(WAYLAND_SOCKET):$(CONTAINER_RUNTIME_DIR)/wayland-0) \
	$(DRI_DEVICE)

# Mount only the vendored elpa/ subdir (not the whole .emacs.d) so `make shell` uses the
# baked init.el/preferences.el and the committed source-only packages, with no MELPA
# download+compile at image build -- matching modelviewprojection/geometricalgebra. Refresh
# the packages with `make update-emacs-packages`.
ifeq ($(USE_EMACS), 1)
  ELPA_MOUNT = -v $(CURDIR)/entrypoint/dotfiles/.emacs.d/elpa:/root/.emacs.d/elpa:U,z
else
  ELPA_MOUNT =
endif

.PHONY: all
all: shell ## Build the image and get a shell in it

.PHONY: image
image: ## Build the podman image (C++ toolchain + SDL2/GL; emsdk when USE_WASM=1)
	$(CONTAINER_CMD) build \
	                 --build-arg USE_EMACS=$(USE_EMACS) \
	                 --build-arg USE_WASM=$(USE_WASM) \
	                 --build-arg USE_WX=$(USE_WX) \
	                 --build-arg EMSDK_VERSION=$(EMSDK_VERSION) \
	                 -t $(CONTAINER_NAME) .

SHELL_RUN_FLAGS = \
		--entrypoint /bin/bash \
		$(FILES_TO_MOUNT) \
		$(X_FLAGS_FOR_CONTAINER) \
		$(WAYLAND_FLAGS_FOR_CONTAINER) \
		$(ELPA_MOUNT) \
		-v $(CURDIR)/entrypoint/.bashrc:/root/.bashrc:Z

SHELL_EXEC_ARGS = -c 'cd $(REPO_MOUNT) && $(if $(CMD),$(CMD),exec bash $(SCRIPT))'

.PHONY: shell
shell: ## Get a shell in an ephemeral container made from the image
	$(CONTAINER_CMD) run $(PODMAN_RUN_FLAGS) -it --rm $(SHELL_RUN_FLAGS) $(CONTAINER_NAME) /usr/local/bin/shell.sh

.PHONY: shell-exec
# First line of a target that runs in the image and must not build it: say what to run
# when the image is absent.
REQUIRE_IMAGE = @$(CONTAINER_CMD) image exists $(CONTAINER_NAME) || \
	{ echo "no '$(CONTAINER_NAME)' image: run 'make image' first"; exit 2; }

shell-exec: ## Run a script/command in the container env (no TTY): make shell-exec SCRIPT=path | CMD='...'
	$(if $(strip $(SCRIPT)$(CMD)),,$(error usage: make shell-exec SCRIPT=<repo-relative path> | CMD="..."))
	$(REQUIRE_IMAGE)
	$(CONTAINER_CMD) run $(PODMAN_RUN_FLAGS) --rm $(SHELL_RUN_FLAGS) $(CONTAINER_NAME) /usr/local/bin/shell.sh $(SHELL_EXEC_ARGS)

.PHONY: format
format: image ## Format the C++ with clang-format (entrypoint/format.sh; never the vendored imgui/)
	$(CONTAINER_CMD) run $(PODMAN_RUN_FLAGS) --rm \
		--entrypoint /bin/bash $(FILES_TO_MOUNT) $(CONTAINER_NAME) /format.sh

.PHONY: check-format
check-format: format ## (CI) run format, then fail if it changed any tracked file (never commits)
	git diff --exit-code

.PHONY: test
test: image ## Build + run the C++ unit tests (doctest, inline in src/*.hpp) under ctest
	$(CONTAINER_CMD) run $(PODMAN_RUN_FLAGS) --rm \
		--entrypoint /bin/bash $(FILES_TO_MOUNT) $(CONTAINER_NAME) \
		-c 'cd $(REPO_MOUNT) && cmake -S . -B build -G Ninja -DCMAKE_EXPORT_COMPILE_COMMANDS=ON && cmake --build build --target hanoi-tests && ctest --test-dir build --output-on-failure'

.PHONY: build
build: image ## (CI) configure + compile all native targets (both GUIs + tests), no display needed -- the compiler IS the C++ type check
	$(CONTAINER_CMD) run $(PODMAN_RUN_FLAGS) --rm \
		--entrypoint /bin/bash $(FILES_TO_MOUNT) $(CONTAINER_NAME) \
		-c 'cd $(REPO_MOUNT) && cmake -S . -B build -G Ninja -DCMAKE_EXPORT_COMPILE_COMMANDS=ON && cmake --build build'

# Static "no-network" gate for the wasm web source. A zero-dependency grep, so it
# runs HOST-SIDE (no `: image`) -- CI must not build the ~1.5 GB emsdk image just to
# grep one file. The script is portable (also runnable in a `make shell`).
.PHONY: check-no-network
check-no-network: ## (CI) statically verify the wasm web source (shell.html) references NO remote resource -- the app must run fully offline (host-side grep; no image)
	bash tools/check-no-network.sh

PLAY_FLAGS = --entrypoint /bin/bash $(FILES_TO_MOUNT) \
	$(X_FLAGS_FOR_CONTAINER) $(WAYLAND_FLAGS_FOR_CONTAINER)

.PHONY: gui
gui: image ## Build + run the NATIVE Dear ImGui app (cmake + SDL2/OpenGL, on your display)
	$(CONTAINER_CMD) run $(PODMAN_RUN_FLAGS) -it --rm $(PLAY_FLAGS) $(CONTAINER_NAME) \
		-c 'cd $(REPO_MOUNT) && cmake -S . -B build -G Ninja -DCMAKE_EXPORT_COMPILE_COMMANDS=ON && cmake --build build && exec ./build/hanoi-cpp'

.PHONY: wx
wx: image ## Build + run the wxWidgets app (shared XRC via /ui; on your display; needs a USE_WX=1 image)
	$(CONTAINER_CMD) run $(PODMAN_RUN_FLAGS) -it --rm $(PLAY_FLAGS) $(CONTAINER_NAME) \
		-c 'cd $(REPO_MOUNT) && cmake -S . -B build -G Ninja -DCMAKE_EXPORT_COMPILE_COMMANDS=ON && cmake --build build && exec ./build/hanoi-wx'

.PHONY: webassembly
webassembly: image ## Build the WebAssembly app into ./web/ (needs a USE_WASM=1 image)
	$(CONTAINER_CMD) run $(PODMAN_RUN_FLAGS) --rm $(FILES_TO_MOUNT) --entrypoint /bin/bash $(CONTAINER_NAME) \
		-c '. /opt/emsdk/emsdk_env.sh >/dev/null 2>&1 && cd $(REPO_MOUNT) && emcmake cmake -S . -B build-web -DCMAKE_BUILD_TYPE=Release && cmake --build build-web'

.PHONY: serve
serve: webassembly ## Build the wasm (if needed) + serve ./web/ over http at http://localhost:8000
	@echo
	@echo "  Open http://localhost:8000/ in a browser (Ctrl-C to stop the server)."
	@echo
	$(CONTAINER_CMD) run $(PODMAN_RUN_FLAGS) -it --rm -p 8000:8000 $(FILES_TO_MOUNT) --entrypoint /bin/bash $(CONTAINER_NAME) \
		-c 'cd $(REPO_MOUNT) && python3 -m http.server -d web -b 0.0.0.0 8000'

.PHONY: update-imgui
update-imgui: ## Re-vendor Dear ImGui at a ref (overwrites imgui/): make update-imgui IMGUI_REF=v1.92.0
	@[ -n "$(IMGUI_REF)" ] || { echo 'usage: make update-imgui IMGUI_REF=<branch|tag|SHA>'; exit 2; }
	bash tools/update-imgui.sh "$(IMGUI_REF)"

.PHONY: update-doctest
update-doctest: ## Re-vendor the doctest header at a ref (overwrites doctest/): make update-doctest DOCTEST_REF=v2.5.3
	@[ -n "$(DOCTEST_REF)" ] || { echo 'usage: make update-doctest DOCTEST_REF=<branch|tag|SHA>'; exit 2; }
	bash tools/update-doctest.sh "$(DOCTEST_REF)"

.PHONY: image-export
image-export: ## export the OCI image to a timestamped tar in this dir
	$(CONTAINER_CMD) save $(CONTAINER_NAME) -o $(CONTAINER_NAME)-$(shell date +%m-%d-%Y_%H-%M-%S).tar

.PHONY: image-import
image-import: ## import an OCI image tar: make image-import FILE=foo.tar
	$(CONTAINER_CMD) load -i $(FILE)

.PHONY: update-emacs-packages
update-emacs-packages: ## USE_EMACS=1: rebuild, wipe+reinstall vendored elpa, strip *.elc/*.eln, git add -f
	$(MAKE) image USE_EMACS=1
	mkdir -p $(CURDIR)/entrypoint/dotfiles/.emacs.d/elpa
	$(CONTAINER_CMD) run $(PODMAN_RUN_FLAGS) --rm \
		-v $(CURDIR)/entrypoint/dotfiles/.emacs.d/elpa:/root/.emacs.d/elpa:U,z \
		-v $(CURDIR)/entrypoint/dotfiles/.emacs.d/install-melpa-packages.el:/root/.emacs.d/install-melpa-packages.el:ro,z \
		--entrypoint /bin/bash \
		$(CONTAINER_NAME) \
		-c 'set -e; find /root/.emacs.d/elpa -mindepth 1 -delete; \
		    emacs --batch --load /root/.emacs.d/install-melpa-packages.el'
	cd $(CURDIR)/entrypoint/dotfiles/.emacs.d/elpa && \
		find . \( -iname '*.elc' -o -iname '*.eln' \) -delete && \
		git add -A -f .
	@echo "Done: reinstalled packages, stripped *.elc/*.eln, staged elpa -- review and commit."

# Lists each target whose line carries a "## description" comment, such as
# "image: ## Build the image". The pattern matches a target name (letters, digits,
# "_", "-") and a colon, then "## " and the text; awk splits each match at
# ":...## " into the name and the description.
.PHONY: help
help:
	@grep --extended-regexp '^[a-zA-Z0-9_-]+:.*?## .*$$' $(MAKEFILE_LIST) | sort | awk 'BEGIN {FS = ":.*?## "}; {printf "\033[36m%-30s\033[0m %s\n", $$1, $$2}'
