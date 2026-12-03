#!/usr/bin/env bash
# Install basedpyright, the Python language server the vendored Emacs config drives
# through lsp-pyright, into its own venv at /opt/basedpyright, pinned by
# basedpyright-requirements.txt (basedpyright and the Node.js wheel it runs on), and
# link /usr/local/bin/basedpyright{,-langserver}. pip brings Node with it, so there is
# no npm and nothing is downloaded at run time (offline-safe).
#
# The Dockerfile bind-mounts this script and the requirements file into one RUN, as
# /usr/local/bin/install-basedpyright.sh and /usr/local/bin/basedpyright-requirements.txt.
# Host-runnable too: `sudo bash entrypoint/install-basedpyright.sh`.
#
# Canonical copy: github.com/billsix/runClaudeInContainer entrypoint/; a project
# whose Emacs is its only basedpyright user carries a byte-identical copy
# (tasks/reference/emacs-container-contract.md there).
set -euo pipefail
requirements="$(dirname "$0")/basedpyright-requirements.txt"
command -v python3 >/dev/null || dnf install -y python3
python3 -m venv /opt/basedpyright
/opt/basedpyright/bin/pip install --no-cache-dir --disable-pip-version-check -r "$requirements"
ln -sf /opt/basedpyright/bin/basedpyright /usr/local/bin/basedpyright
ln -sf /opt/basedpyright/bin/basedpyright-langserver /usr/local/bin/basedpyright-langserver
basedpyright --version
