# Install the Python images' packages with pip, not uv

**Status:** in progress (go-ahead from William Emerison Six <billsix@gmail.com>, 2026-12-01)
**Priority:** 3
**Difficulty:** 2
**Part of:** github.com/billsix/runClaudeInContainer `tasks/replace-uv-with-pip-in-python-image-advice.md` (the decision and the new rule)

## BLUF

The book image (root `Dockerfile`) and the Python subproject's image (`python/Dockerfile`) install
`python/requirements.txt` and the `hanoigame` package with `uv pip install --system`. Switch them to
pip. Done means no uv in either build, and `make ci-local` passes.

## Context

- Both images install into the system Python (`/usr/local`), with no venv and no
  `constraints.txt`. That is this repo's own layout, not the house venv-and-lock rule in
  runClaudeInContainer `tasks/reference/python-coding-standard.md`. The switch keeps the layout:
  `uv pip install --system` becomes `pip install`, which as root also writes to `/usr/local`.
  Whether this repo should move to the venv rule, or use more Fedora packages, is the follow-up
  runClaudeInContainer `tasks/decide-system-packages-per-project.md`.
- `--force-reinstall` (the rule's flag for venvs) does not apply: in the system Python it would
  try to uninstall Fedora-owned copies.
- uv sites: both Dockerfiles (`UV_LINK_MODE`, the dependency install, the baked editable install),
  `entrypoint/{entrypoint,shell}.sh` and `python/entrypoint/{entrypoint,shell}.sh`, `PYTHON_SETUP`
  in `python/Makefile`, `uv` in both `01-install-base.sh`, and comments in
  `python/entrypoint/type-check.sh` and `python/CLAUDE.md`.
