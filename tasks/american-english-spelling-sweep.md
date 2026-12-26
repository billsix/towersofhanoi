# Replace British English spellings with American English ones

**Completed:** 2026-12-26

**Source:** conversation, 2026-12-26

## What was done

The British spellings in this project's own prose were replaced with the American ones
of github.com/billsix/runClaudeInContainer
`tasks/reference/american-english-spelling.md`. The maintainer asked for the task in
every project and then for it to be done (William Emerison Six <billsix@gmail.com>,
2026-12-26).

- **Changed:** 88 files, 743 words. By top-level folder: rust 229, tasks 149, android
  147, cpp 103, python 93, (top level) 12, workbook 8, .github 1, entrypoint 1.
- **Most frequent:** colour 198, labelling 160, relabelling 88, coloured 70, relabelled
  47, behaviour 32, colours 27, flavour 19, centre 19, labelled 17, flavours 11,
  labellings 10, centred 9, maths 8, centres 5, grey 3, serialised 3, summarise 2,
  recognises 2, colouring 2, greyed 2, licences 1, analogue 1, summarises 1, normalised
  1, relabellings 1, serialises 1, honours 1, generalises 1, generalisation 1.
- **Searched:** `.`; left out: `cpp/doctest`, `cpp/imgui`. Also left out, marked
  third-party for the formatter: `cpp/doctest`, `cpp/imgui`. Never searched:
  `tasks/archive/`, `tasks/review/`, vendored Emacs packages, patches and license texts.

## What counts as prose

Markdown, reStructuredText and Org text outside code spans and code blocks, and the
comment lines of source files. A word was left alone when it touched a character that
joins the parts of a name, a path, a flag or a call, when it was in mixed case
(`wxColour`), or when it sat in a link or a slug.

## Left as it was

- **Identifiers and code** (open question 1, decided as recommended: prose only). Still
  spelled the British way in names and strings, most frequent first: `labelling` (1070),
  `colour` (271), `relabelled` (130), `centre` (86), `relabelling` (75), `coloured`
  (46), `wxcolour` (44), `colour_of` (36), `colour_label` (31), `colours` (23). Renaming
  them is a change to the code, and for a published name a breaking one.
- **Docstrings and trailing comments.** Only whole comment lines were read.
- **Anchors.** A heading that changed keeps no alias; nothing in the project was found
  linking to one by its old anchor.

## Method and checks

- `tasks/adhoc/american-english-spelling-sweep/fix.py`, removed with this record's
  archive commit. Second run: no file changed.
- Changed Markdown: rewrapped with `mdformat`.
- Changed Python: all 14 compile. Other source files: every one has as many lines added
  as removed, comment lines only.
- **Not run:** this project's own format gate and tests. The change is words inside
  comments and documents, none longer than the word it replaced.
