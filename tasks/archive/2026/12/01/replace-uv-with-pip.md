# Install the Python images' packages with pip, not uv

**Archived:** 2026-12-01

**Part of:** github.com/billsix/runClaudeInContainer `tasks/archive/2026/12/01/replace-uv-with-pip-in-python-image-advice.md` (the decision and the new rule)

The book image (root `Dockerfile`) and the Python subproject's image (`python/Dockerfile`) no longer
use uv. Both install `python/requirements.txt` (minus wxPython, which comes from dnf) with `pip
install -r` into the system Python, as root, so the packages land in `/usr/local`. There is no venv,
so a Fedora `python3-*` copy cannot shadow a console script, and `--force-reinstall` is not needed.
The `hanoigame` editable installs (both `entrypoint.sh` and `shell.sh`, `python/Makefile`'s
`PYTHON_SETUP`, `python/entrypoint/type-check.sh`) are plain `pip install --no-deps --no-index
--no-build-isolation -e`. Fedora's python3 does not ship pip, so `python3-pip` replaced `uv` in both
`01-install-base.sh` lists. The pip cache mount is `/root/.cache/pip`, and both images set
`PIP_DISABLE_PIP_VERSION_CHECK=1`. `python/CLAUDE.md` says pip. The repo has no `constraints.txt`,
so the requirements still install at their newest versions. `entrypoint/shell.sh` is mode 644, as it
was before this change; the image runs it with `bash`.

**Checked 2026-12-01 (nested):** `make ci-local`, all 13 `checks.yml` jobs. Eleven passed on the
first run. `python-check-format` and `python-type-check` failed when pypi.org refused connections
during their image builds; both passed on a rerun with `--only`.
