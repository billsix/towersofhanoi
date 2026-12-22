# A comment above every regular expression

**Completed:** 2026-12-22, on branch `regex-comments-2026-12-22` (William Emerison Six
<billsix@gmail.com>, 2026-12-22: approved the fan-out,
`tasks/archive/2026/12/22/comment-above-every-regex-fan-out.md` in
github.com/billsix/runClaudeInContainer).

## What was done

Every regular expression in this repository's own code got a plain-words comment above
it, per "A regular expression gets a comment above it" in
github.com/billsix/runClaudeInContainer `tasks/reference/code-style-conventions.md`.
`tasks/adhoc/comment-above-every-regex/discover.sh` (the fan-out's discovery script,
plus `--extended-regexp` and the C, JavaScript and Emacs Lisp idioms) listed 8 sites in
`data/regex-sites.txt`; 7 comments were added. The script and its list were removed when
this task was archived; they are in the work commit.

- The five `Makefile`s' `help` targets (root, `cpp/`, `python/`, `rust/`, `android/`;
  each a `grep -E` or `grep --extended-regexp` that lists the targets with a
  `## description` comment) got a comment above `.PHONY: help`, outside the recipe.
- `cpp/tools/check-no-network.sh` and `rust/tools/check-no-network.sh`: the comment went
  on the `pattern=` assignment (the remote-URL pattern), which the `grep -nE` lines then
  use.
- `tools/ci_local.py` was not commented in place: it was re-copied byte-identical from
  the canonical in github.com/billsix/runClaudeInContainer `tasks/reference/ci_local.py`
  (the copy matched the canonical's previous version, so it had no local changes).
- Excluded beyond the fan-out's standing exclusions: `cpp/imgui/` and `cpp/doctest/`
  (third-party, never formatted).

## Verification

`make help` still prints the target list in all five folders. `bash -n` and shellcheck
pass on both changed scripts, and both still report no remote references.
`python3 -m py_compile` and `ruff format --check` pass on `tools/ci_local.py`.
