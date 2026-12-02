# Bind-mount build-only install scripts into their RUN instead of COPYing them

**Status:** done 2026-12-01 (overnight batch, branch `overnight-2026-12-01`)

**Created:** 2026-11-26 (William Emerison Six <billsix@gmail.com>)

**Source:** github.com/billsix/runClaudeInContainer `tasks/reference/build-time-bind-mounts-for-install-scripts.md` (the
research and its measurements)

## What was done

Every candidate was converted. In `Dockerfile` (the book), `cpp/Dockerfile`, `python/Dockerfile` and `rust/Dockerfile`, each
`entrypoint/0N-install-*.sh` is mounted with `RUN --mount=type=bind,source=…,target=/usr/local/bin/…` on the one `RUN`
that runs it, instead of `COPY`ed (runClaudeInContainer's `tools/convert_install_copy_to_bind_mount.py`: 1, 1, 1 and 4
`COPY` lines removed). `requirements.txt` (`python/requirements.txt` in the root image) is mounted on the pip `RUN` in
the root and python images, which now delete only their filtered copy; the comments that described the copies describe
mounts. No Makefile, script or workflow reads any of these in the finished image. `android/Dockerfile`, added after the
survey, copies no install script (its `COPY . /tmp/warm` warms the Gradle cache and stays). There is no `.dockerignore`
re-include to drop.

Check: all four images rebuilt nested (each from its first `RUN`, which changed). Then `python`: `make format`,
`make type-check`, `make test` (155 passed, 2 skipped); `cpp`: `make test`; `rust`: `make format`, `make type-check`,
`make test-lib`, `make check`; the root: `make docs` (built; 3 Sphinx warnings, as before). GitHub Actions'
`checks.yml` builds the images with Docker; its first run after this is the maintainer's to look at.
