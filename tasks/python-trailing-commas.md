# Python: wrapped calls stack one argument per line (trailing commas)

**Status:** in progress (overnight batch, 2026-12-04)

**Priority:** 3

**Difficulty:** 2

**Created:** 2026-12-04 (William Emerison Six <billsix@gmail.com>)

## BLUF

The shared Python coding standard says a wrapped call, signature or display stacks its
items one per line, by a trailing comma after the last item
(github.com/billsix/runClaudeInContainer `tasks/reference/python-coding-standard.md`, "A
wrapped call stacks its arguments one per line"). Add those commas with the shared tool
`add_trailing_commas.py` (same repository, `tasks/reference/`), then `ruff format`. Done
means a second run of the tool adds nothing and the gates pass.

## Scope

every tracked `.py` file of this repository's own: the Python implementation
(`python/src`, `python/tests`, `python/tools`, `python/setup.py`, formatted in the
`python/` container with `python/pyproject.toml`) and four root-level scripts
(`android/tools/generate_golden_transcripts.py`, `docs/source/conf.py`,
`tools/gen_byhand.py`, the `tasks/adhoc/` script; ruff's defaults, in the root image).
Left out: the treemacs scripts in each vendored `entrypoint/dotfiles/.emacs.d/elpa/` and
`tools/ci_local.py` (a shared tool kept byte-identical to its canonical copy in
runClaudeInContainer).

## Progress

- [x] `ruff format` on the 1 file(s) that had drifted from the pinned ruff (commit
  `a2f7f4b`).
- [x] The tool added 117 commas in 15 files (this commit).
- [ ] `ruff format`, then the gates.
