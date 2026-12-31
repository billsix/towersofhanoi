# Python: wrapped calls stack one argument per line (trailing commas)

**Created:** 2026-12-04 (William Emerison Six <billsix@gmail.com>). **Done:**
2026-12-04, overnight batch, branch `overnight-2026-12-04`.

## What was done

The shared Python coding standard says a wrapped call, signature or display stacks its
items one per line, by a trailing comma after the last item
(github.com/billsix/runClaudeInContainer
`tasks/reference/coding-standards/python-coding-standard.md`, "A wrapped call stacks its
arguments one per line"). The shared tool `add_trailing_commas.py` (same repository,
`tasks/reference/`) added the commas, and `ruff format` stacked them.

- **Scope:** every tracked `.py` file of this repository's own: the Python
  implementation (`python/src`, `python/tests`, `python/tools`, `python/setup.py`,
  formatted in the `python/` container with `python/pyproject.toml`) and four root-level
  scripts (`android/tools/generate_golden_transcripts.py`, `docs/source/conf.py`,
  `tools/gen_byhand.py`, the `tasks/adhoc/` script; ruff's defaults, in the root image).
  Left out: the treemacs scripts in each vendored `entrypoint/dotfiles/.emacs.d/elpa/`
  and `tools/ci_local.py` (a shared tool kept byte-identical to its canonical copy in
  runClaudeInContainer).
- **Baseline:** 1 file(s) had drifted from the pinned ruff; commit `a2f7f4b` formatted
  them first.
- **Commits:** 117 commas in 15 files, then `ruff format` (`03ddfba`). A second run of
  the tool added nothing. The format commits are in `.git-blame-ignore-revs`.
- **Gates:** in the `python/` image: `entrypoint/format.sh` and `/type-check.sh` clean;
  `make -o image test` 177 passed, 2 skipped. (The same pytest run through
  `make shell-exec` fails to collect `hanoigl.py`: imgui-bundle cannot load against the
  glfw that `shell-exec`'s display variables select,
  `undefined symbol: glfwGetX11Window`. That is the shell environment, not this change;
  the `test` recipe sets no display variables.)
