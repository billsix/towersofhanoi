#!/usr/bin/env bash
# Dev-shell setup for the Android subproject. No arguments: an interactive shell.
# Arguments (the `-c '...'` payload of `make shell-exec`): run them after the setup.
set -e
cd /hanoi-android
exec bash "$@"
