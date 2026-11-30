// Copyright (c) 2025-2026 William Emerison Six
// SPDX-License-Identifier: GPL-2.0-or-later

//! The UniFFI bindings generator at the version this crate is built with.
//!
//! `uniffi-bindgen generate --library <libhanoigame_uniffi.so> --language kotlin --out-dir <dir>`
//! reads the interface out of the compiled library and writes the Kotlin source.

fn main() {
    uniffi::uniffi_bindgen_main()
}
