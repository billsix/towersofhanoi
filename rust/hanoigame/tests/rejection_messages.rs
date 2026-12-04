//! Every rejection of the text grammar, worded as the Python oracle words it.
//!
//! The cases are the state-independent lines of the `illegal-moves` golden
//! transcript that `android/tools/generate_golden_transcripts.py` writes from
//! the Python engine (`android/engine-testkit/src/main/resources/golden/`): each
//! line is typed into a fresh three-disc session and its first reply compared.
//! The Rust subproject's container mounts only `rust/`, so the cases are copied
//! here; regenerate the transcript and compare when the oracle's wording
//! changes.

use hanoigame::commands::parse;
use hanoigame::{DispatchResult, GameSession, RecipeRegistry};

/// (typed line, the oracle's first reply line)
const CASES: [(&str, &str); 37] = [
    ("3 3", "can't move from peg 3 to itself"),
    ("22", "can't move from peg 2 to itself"),
    ("1 -> 1", "can't move from peg 1 to itself"),
    ("4 1", "move labels must be 1, 2, or 3 — got 4 and 1"),
    ("0 3", "move labels must be 1, 2, or 3 — got 0 and 3"),
    ("44", "move labels must be 1, 2, or 3 — got 4 and 4"),
    ("12 3", "move labels must be 1, 2, or 3 — got 12 and 3"),
    (
        "99999999999999999999 -> 1",
        "move labels must be 1, 2, or 3 — got 99999999999999999999 and 1",
    ),
    ("007 -> 1", "move labels must be 1, 2, or 3 — got 7 and 1"),
    (
        "1 -> wat",
        "couldn't parse move '1 -> wat' — expected '<from> -> <to>', e.g. '1 -> 3'",
    ),
    (
        "-> 3",
        "couldn't parse move '-> 3' — expected '<from> -> <to>', e.g. '1 -> 3'",
    ),
    (
        "save a->b",
        "couldn't parse move 'save a->b' — expected '<from> -> <to>', e.g. '1 -> 3'",
    ),
    (
        "wat",
        "unrecognised command: 'wat'. Type 'help' for the command list.",
    ),
    (
        "move 1 3",
        "unrecognised command: 'move 1 3'. Type 'help' for the command list.",
    ),
    (
        "1 2 3",
        "unrecognised command: '1 2 3'. Type 'help' for the command list.",
    ),
    (
        "123",
        "unrecognised command: '123'. Type 'help' for the command list.",
    ),
    (
        "it's",
        "unrecognised command: \"it's\". Type 'help' for the command list.",
    ),
    (
        "say \"hi\"",
        "unrecognised command: 'say \"hi\"'. Type 'help' for the command list.",
    ),
    (
        "say \"hi\" it's",
        "unrecognised command: 'say \"hi\" it\\'s'. Type 'help' for the command list.",
    ),
    (
        "back\\slash",
        "unrecognised command: 'back\\\\slash'. Type 'help' for the command list.",
    ),
    (
        "tab\there",
        "unrecognised command: 'tab\\there'. Type 'help' for the command list.",
    ),
    (
        "relabel",
        "relabel takes three labels, e.g. 'relabel 2 1 3'",
    ),
    (
        "relabel 1 2",
        "relabel takes three labels, e.g. 'relabel 2 1 3'",
    ),
    (
        "relabel 1 2 3 4",
        "relabel takes three labels, e.g. 'relabel 2 1 3'",
    ),
    (
        "relabel 1 1 1",
        "relabel needs a permutation of 1,2,3 — got (1, 1, 1)",
    ),
    (
        "relabel 1 2 4",
        "relabel needs a permutation of 1,2,3 — got (1, 2, 4)",
    ),
    (
        "relabel 03 02 99999999999999999999",
        "relabel needs a permutation of 1,2,3 — got (3, 2, 99999999999999999999)",
    ),
    (
        "relabel a b c",
        "relabel takes three labels, e.g. 'relabel 2 1 3'",
    ),
    (
        "relabel-now 1 2 3",
        "unrecognised command: 'relabel-now 1 2 3'. Type 'help' for the command list.",
    ),
    (
        "save",
        "save needs a recipe name, e.g. 'save my-3-disc-solve'",
    ),
    (
        "apply",
        "apply needs a recipe name, e.g. 'apply my-3-disc-solve'",
    ),
    (
        "apply ghost",
        "No recipe named 'ghost'. Try 'list' to see saved recipes.",
    ),
    (
        "apply it's",
        "No recipe named \"it's\". Try 'list' to see saved recipes.",
    ),
    (
        "show",
        "show needs a recipe name, e.g. 'show my-3-disc-solve'",
    ),
    (
        "show ghost",
        "No recipe named 'ghost'. Try 'list' to see saved recipes.",
    ),
    ("list", "No recipes saved yet."),
    (
        "list extra",
        "unrecognised command: 'list extra'. Type 'help' for the command list.",
    ),
];

#[test]
fn every_rejection_is_worded_as_the_oracle_words_it() {
    for (typed, expected) in CASES {
        let mut registry: RecipeRegistry = RecipeRegistry::default();
        let mut session: GameSession = GameSession::new(3, &mut registry);
        let result: DispatchResult = session.dispatch(&parse(typed));
        assert_eq!(
            result.lines.first().map(String::as_str),
            Some(expected),
            "typed {typed:?}"
        );
    }
}

#[test]
fn a_recipe_name_is_quoted_as_the_oracle_quotes_it() {
    let mut registry: RecipeRegistry = RecipeRegistry::default();
    let mut session: GameSession = GameSession::new(1, &mut registry);
    session.dispatch(&parse("1 3"));
    assert_eq!(session.save_recipe("it's"), "Saved recipe \"it's\".");
    assert_eq!(session.save_recipe("it's"), "Overwrote recipe \"it's\".");
}
