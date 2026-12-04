#!/bin/bash
# The Rust subproject's gates, run inside its image by
#   make -C rust shell-exec SCRIPT=/hanoi-rust/../tasks/... (see the task doc)
# format, then the workspace check and test, then the separate egui, Tauri and
# uniffi crates, then the Tauri frontend type-check. Every step runs; the exit
# status is 1 if any failed.
status=0
cd /hanoi-rust || exit 1
export CARGO_HOME=/hanoi-rust/.container-cargo
bash /format.sh || status=1
git -C /hanoi-rust diff --quiet -- . || echo "format rewrote files"
CARGO_TARGET_DIR=/hanoi-rust/.container-target cargo check --workspace --all-targets -q || status=1
CARGO_TARGET_DIR=/hanoi-rust/.container-target cargo test --workspace -q 2>&1 | grep -E "test result|FAILED|panicked" || true
CARGO_TARGET_DIR=/hanoi-rust/.container-target cargo test --workspace -q >/dev/null 2>&1 || status=1
(cd hanoi-egui && CARGO_TARGET_DIR=/hanoi-rust/hanoi-egui/.container-target cargo check --all-targets -q) || status=1
(cd tauri/src-tauri && CARGO_TARGET_DIR=/hanoi-rust/tauri/.container-target cargo check --all-targets -q) || status=1
(cd hanoigame-uniffi && CARGO_TARGET_DIR=/hanoi-rust/hanoigame-uniffi/.container-target cargo test -q >/dev/null 2>&1) || status=1
bash tools/check-no-network.sh || status=1
(cd tauri/frontend && deno check --check-js --no-lock main.js menubar.js && deno lint main.js menubar.js && deno fmt --check) || status=1
echo "rust gates exit=$status"
exit $status
