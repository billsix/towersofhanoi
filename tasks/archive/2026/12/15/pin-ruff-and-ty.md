# ruff and ty are pinned, so the Python gates no longer move with Fedora (done 2026-12-15)

`make check-format` and `make type-check` in `python/` (both CI jobs) used ruff and ty
from dnf, unpinned, so an image rebuild could turn them red with no change here. dnf's
ty went from 0.0.99 to 0.0.107 to 1.2.0 during Fedora 44 and 45, renaming rules each
time. The maintainer asked for the fix (William Emerison Six <billsix@gmail.com>,
2026-12-15). The fleet rule is that a gate tool that must not move comes from PyPI with
a pin (github.com/billsix/runClaudeInContainer `tasks/reference/fedora-45.md`, "dnf").

## What changed

- `python/requirements.txt` pins `ruff==0.17.7` and `ty==1.4.0`, the latest on PyPI on
  2026-12-15 (dnf had ruff 0.17.6 and ty 1.2.0). Both images pip-install that file into
  `/usr/local`; the root book image bind-mounts the same file.
- `ruff` and `ty` left the dnf lists in `python/entrypoint/01-install-base.sh` and
  `entrypoint/01-install-base.sh`.
- `python/CLAUDE.md` and `tasks/reference/architecture-overview.md` say where the two
  come from.

## Checks

- `tools/ci_local.py --only` ran the four jobs this change can affect, with images built
  without the layer cache: `python-type-check` and `python-test` passed, with ruff
  0.17.7 and ty 1.4.0 installed and "All checks passed!". The two check-format jobs ran
  the formatters with no changes; they failed only because this work was not yet
  committed, and passed on the re-run after the commit.
- Not run: the Rust and C++ jobs. This change does not touch their images.
