# Add a local-only `make ci-local` target that runs every CI job

**Status:** in progress
**Priority:** 3
**Difficulty:** 2
**Part of:** github.com/billsix/runClaudeInContainer `tasks/run-ci-jobs-locally-before-merge.md` (the rule and the tool)

## BLUF

Vendor the shared `tools/ci_local.py` and add `make ci-local`. The target runs every `make` line in
`.github/workflows/`, with each image built without the layer cache, and prints a pass/fail summary
per job. Done means the target exists and one full run is recorded here.

## Context

- `checks.yml` has thirteen jobs across `python/`, `rust/` and `cpp/`; each step's `working-directory` picks the subproject, so the target lives in the root `Makefile` and the tool in the root `tools/`.
- The tool's rules (what it runs, what it reports as not run, `BUILDAH_LAYERS=false`) are in
  runClaudeInContainer `tasks/reference/git-workflow-conventions.md`, "Run every CI job locally before
  asking to merge".

## Plan

1. Copy `tools/ci_local.py` byte-identically from the canonical.
2. Add the `ci-local` target.
3. Run `make ci-local` and record the summary and timings.
