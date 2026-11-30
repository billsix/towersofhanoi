#!/usr/bin/env bash
# Download into CARGO_HOME, at image build with the network on, every crate the UniFFI
# wrapper crate's Cargo.lock names, for every target. The runtime builds then run
# `cargo --offline --locked`, so a crate that is not here fails the build loudly. A
# change to that Cargo.lock needs `make image`.
#
# usage: 04-fetch-rust-crates.sh <the repository's rust/ directory>
set -euo pipefail
rust_dir="${1:?usage: 04-fetch-rust-crates.sh <rust directory>}"
cargo fetch --locked --manifest-path "${rust_dir}/hanoigame-uniffi/Cargo.toml"
chmod -R a+rwX "${CARGO_HOME:?}"
