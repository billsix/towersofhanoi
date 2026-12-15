# Pin ruff and ty so the Python gates stop moving with Fedora

**Status:** in progress

**Priority:** 4

**Difficulty:** 2

**Created:** 2026-12-15 (William Emerison Six <billsix@gmail.com>)

## BLUF

`make check-format` and `make type-check` in `python/` (both CI jobs) use ruff and ty
from dnf, unpinned, so an image rebuild can turn the gates red with no change here.
dnf's ty went from 0.0.99 to 0.0.107 to 1.2.0 during Fedora 44 and 45, renaming rules
each time. Pin both from PyPI. Done means the image installs fixed versions and the CI
jobs pass on a fresh build.

## Context

- ruff and ty come from `python/entrypoint/01-install-base.sh` and
  `entrypoint/01-install-base.sh` (the root book image, whose `format.sh` and
  `type-check.sh` also run them).
- Both images already pip-install `python/requirements.txt`, an exact-version list, into
  `/usr/local`; the root image bind-mounts the same file.
- The fleet rule for a gate tool (github.com/billsix/runClaudeInContainer
  `tasks/reference/fedora-45.md`, "dnf"): a tool that must not move comes from PyPI with
  a pin.
- The maintainer asked for this fix (William Emerison Six <billsix@gmail.com>,
  2026-12-15).

## Plan

1. Add `ruff==0.17.7` and `ty==1.4.0` (the latest on PyPI, 2026-12-15) to
   `python/requirements.txt`; drop `ruff` and `ty` from both `01-install-base.sh`.
2. Fresh `make image` in `python/`; run the CI jobs (`make ci-local` at the root); fix
   any finding the new versions bring.
3. Update `python/CLAUDE.md` where it says where ruff and ty come from.

## Open questions

None.
