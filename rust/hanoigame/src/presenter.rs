// Copyright (c) 2025-2026 William Emerison Six
// SPDX-License-Identifier: GPL-2.0-or-later

//! UI-agnostic rendering and labelling for [`HanoiGame`].
//!
//! Owns the board-layout maths, the peg-relabelling enum, and the pure-text
//! [`render`] that turns a game state into ASCII lines. The TUI uses the layout
//! helpers and the labelling table directly so it can colour cells itself; the
//! CLI consumes [`render`] output unchanged. (Rust port of
//! `python/src/hanoigame/presenter.py`, kept in sync.)
//!
//! The layout functions assume `num_disks >= 1` and `1 <= size <= num_disks`;
//! [`render`] returns no lines for a 0-disc game before any layout maths runs.

use crate::model::HanoiGame;

// --- Labelling --------------------------------------------------------------

/// The six ways the three pegs can be labelled 1, 2, 3.
///
/// Each variant names the 1-indexed labels worn by physical pegs 0, 1, 2 in
/// order — e.g. `OneThreeTwo` labels peg 0 as 1, peg 1 as 3, peg 2 as 2.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash)]
pub enum Labelling {
    OneTwoThree,
    OneThreeTwo,
    TwoOneThree,
    TwoThreeOne,
    ThreeOneTwo,
    ThreeTwoOne,
}

impl Labelling {
    /// The 0-indexed labels worn by physical pegs 0, 1, 2, in order.
    pub fn label_order(self) -> [usize; 3] {
        match self {
            Labelling::OneTwoThree => [0, 1, 2],
            Labelling::OneThreeTwo => [0, 2, 1],
            Labelling::TwoOneThree => [1, 0, 2],
            Labelling::TwoThreeOne => [1, 2, 0],
            Labelling::ThreeOneTwo => [2, 0, 1],
            Labelling::ThreeTwoOne => [2, 1, 0],
        }
    }
}

/// The 0-indexed label currently attached to the peg at `tower_index`.
///
/// # Examples
/// ```
/// use hanoigame::Labelling;
/// use hanoigame::presenter::change_labels_on_pegs;
/// // default maps peg i to i; OneThreeTwo swaps pegs 1 and 2:
/// assert_eq!(change_labels_on_pegs(Labelling::OneTwoThree, 1), 1);
/// assert_eq!(change_labels_on_pegs(Labelling::OneThreeTwo, 1), 2);
/// assert_eq!(change_labels_on_pegs(Labelling::OneThreeTwo, 2), 1);
/// ```
pub fn change_labels_on_pegs(labelling: Labelling, tower_index: usize) -> usize {
    labelling.label_order()[tower_index]
}

/// The labelling under which pegs 0, 1, 2 carry `labels` (1-indexed), or `None`
/// if `labels` is not a permutation of (1, 2, 3).
///
/// # Examples
/// ```
/// use hanoigame::Labelling;
/// use hanoigame::presenter::labelling_for;
/// assert_eq!(labelling_for(&[1, 3, 2]), Some(Labelling::OneThreeTwo));
/// assert_eq!(labelling_for(&[1, 1, 1]), None); // not a permutation
/// assert_eq!(labelling_for(&[4, 1, 2]), None);
/// ```
pub fn labelling_for(labels: &[u32]) -> Option<Labelling> {
    match labels {
        [1, 2, 3] => Some(Labelling::OneTwoThree),
        [1, 3, 2] => Some(Labelling::OneThreeTwo),
        [2, 1, 3] => Some(Labelling::TwoOneThree),
        [2, 3, 1] => Some(Labelling::TwoThreeOne),
        [3, 1, 2] => Some(Labelling::ThreeOneTwo),
        [3, 2, 1] => Some(Labelling::ThreeTwoOne),
        _ => None,
    }
}

/// Which physical peg carries the 1-indexed `label` under `labelling` (the
/// inverse of [`change_labels_on_pegs`]); `None` if `label` is out of 1..=3.
///
/// # Examples
/// ```
/// use hanoigame::Labelling;
/// use hanoigame::presenter::label_to_tower;
/// // OneThreeTwo: pegs 0, 1, 2 carry labels 1, 3, 2
/// assert_eq!(label_to_tower(Labelling::OneThreeTwo, 3), Some(1));
/// assert_eq!(label_to_tower(Labelling::OneThreeTwo, 4), None);
/// ```
pub fn label_to_tower(labelling: Labelling, label: u32) -> Option<usize> {
    if !(1..=3).contains(&label) {
        return None;
    }
    // `label - 1` is the label's 0-based index, the value `label_order` holds per tower.
    labelling
        .label_order()
        .iter()
        .position(|&l| l == (label - 1) as usize)
}

// --- Colours (referenced by the TUI; harmless to ignore from the CLI) -------

/// TUI colour-pair number for label 1 (green: the terminal's nearest to the
/// GUIs' green, feature-spec §3).
pub const COLOR_GREEN: i32 = 5;
/// TUI colour-pair number for label 2 (yellow, for the GUIs' orange).
pub const COLOR_YELLOW: i32 = 3;
/// TUI colour-pair number for label 3 (magenta, for the GUIs' purple).
pub const COLOR_MAGENTA: i32 = 6;

// Colour follows the *label*, not the physical peg, so the student can keep
// tracking "label 1 is the green peg" after relabelling.
const PEG_COLOR_BY_LABEL: [i32; 3] = [COLOR_GREEN, COLOR_YELLOW, COLOR_MAGENTA];

/// The TUI colour-pair number for the peg at `tower_index` under `labelling`;
/// the colour tracks that peg's label, not its position.
///
/// # Examples
/// ```
/// use hanoigame::Labelling;
/// use hanoigame::presenter::peg_color;
/// // label 1 keeps its colour across relabellings (peg 0, then peg 1):
/// assert_eq!(
///     peg_color(Labelling::OneTwoThree, 0),
///     peg_color(Labelling::TwoOneThree, 1),
/// );
/// ```
pub fn peg_color(labelling: Labelling, tower_index: usize) -> i32 {
    PEG_COLOR_BY_LABEL[change_labels_on_pegs(labelling, tower_index)]
}

// --- Layout maths -----------------------------------------------------------

/// The fixed gap, in characters, between adjacent pegs.
pub const PEG_GAP: usize = 5;

/// The character width of a peg sized for `num_disks` discs.
///
/// # Examples
/// ```
/// use hanoigame::presenter::peg_visual_width;
/// assert_eq!(peg_visual_width(3), 5);
/// assert_eq!(peg_visual_width(5), 9);
/// ```
pub fn peg_visual_width(num_disks: usize) -> usize {
    num_disks * 2 - 1
}

/// The fixed gap, in characters, between adjacent pegs.
///
/// # Examples
/// ```
/// use hanoigame::presenter::peg_gap;
/// assert_eq!(peg_gap(), 5);
/// ```
pub fn peg_gap() -> usize {
    PEG_GAP
}

/// The full board width in characters for `num_disks` discs (all three pegs and
/// the gaps between them).
///
/// # Examples
/// ```
/// use hanoigame::presenter::total_width;
/// assert_eq!(total_width(3), 25); // (5 + 5) * 3 - 5
/// assert_eq!(total_width(5), 37);
/// ```
pub fn total_width(num_disks: usize) -> usize {
    (peg_visual_width(num_disks) + peg_gap()) * 3 - peg_gap()
}

/// The character width of a disc of the given `size`.
///
/// # Examples
/// ```
/// use hanoigame::presenter::disk_char_width;
/// assert_eq!([disk_char_width(1), disk_char_width(2), disk_char_width(3)], [1, 3, 5]);
/// ```
pub fn disk_char_width(size: usize) -> usize {
    size * 2 - 1
}

/// The left padding that centres a disc of `size` within a peg column.
///
/// # Examples
/// ```
/// use hanoigame::presenter::padding_left;
/// assert_eq!([padding_left(3, 1), padding_left(3, 2), padding_left(3, 3)], [2, 1, 0]);
/// ```
pub fn padding_left(num_disks: usize, size: usize) -> usize {
    (peg_visual_width(num_disks) - disk_char_width(size)) / 2
}

/// The 0-indexed column of the centre of `tower_index`.
///
/// # Examples
/// ```
/// use hanoigame::presenter::peg_center_x;
/// assert_eq!([peg_center_x(3, 0), peg_center_x(3, 1), peg_center_x(3, 2)], [2, 12, 22]);
/// ```
pub fn peg_center_x(num_disks: usize, tower_index: usize) -> usize {
    tower_index * (peg_visual_width(num_disks) + peg_gap()) + peg_visual_width(num_disks) / 2
}

/// The minimum terminal width the TUI needs to draw the board with padding.
///
/// # Examples
/// ```
/// use hanoigame::presenter::min_cols;
/// assert_eq!(min_cols(3), 29); // total_width(3) + 4
/// ```
pub fn min_cols(num_disks: usize) -> usize {
    total_width(num_disks) + 4
}

// --- Pure text rendering ----------------------------------------------------

/// A single digit `d` (1..=9) as its character.
fn digit_char(d: usize) -> char {
    char::from_digit(d as u32, 10).expect("label digit is 1..=9")
}

/// One piece of a coloured line: its text and the colour label (1, 2 or 3) it is
/// drawn in, or 0 for the default colour. The labels' palette is green, orange,
/// purple (feature-spec §3).
pub type Segment = (String, u32);

/// Split a line into segments, each digit 1-3 coloured as its label.
///
/// Colour follows the label, and a peg-label row prints the labels themselves,
/// so each digit is drawn in its own label's colour; runs of other characters
/// are one plain segment (colour 0).
///
/// # Examples
/// ```
/// use hanoigame::presenter::{colour_label_digits, Segment};
/// let segments: Vec<Segment> = colour_label_digits("  2    1  ");
/// assert_eq!(
///     segments,
///     vec![
///         ("  ".to_string(), 0),
///         ("2".to_string(), 2),
///         ("    ".to_string(), 0),
///         ("1".to_string(), 1),
///         ("  ".to_string(), 0),
///     ]
/// );
/// assert!(colour_label_digits("").is_empty());
/// ```
pub fn colour_label_digits(line: &str) -> Vec<Segment> {
    let mut segments: Vec<Segment> = Vec::new();
    for ch in line.chars() {
        let colour: u32 = match ch {
            '1'..='3' => ch.to_digit(10).expect("a digit"),
            _ => 0,
        };
        match segments.last_mut() {
            Some((text, 0)) if colour == 0 => text.push(ch),
            _ => segments.push((ch.to_string(), colour)),
        }
    }
    segments
}

/// [`render`], with each peg label coloured by its label: the peg-label rows
/// (the active labelling and, when relabelled, the default reference row) are
/// split by [`colour_label_digits`], every other line is one plain segment.
///
/// # Examples
/// ```
/// use hanoigame::{HanoiGame, Labelling};
/// use hanoigame::presenter::{render_segments, Segment};
/// let lines: Vec<Vec<Segment>> = render_segments(&HanoiGame::new(1), Labelling::OneTwoThree);
/// assert_eq!(
///     lines.last().unwrap(),
///     &vec![
///         ("1".to_string(), 1),
///         ("     ".to_string(), 0),
///         ("2".to_string(), 2),
///         ("     ".to_string(), 0),
///         ("3".to_string(), 3),
///     ]
/// );
/// ```
pub fn render_segments(game: &HanoiGame, labelling: Labelling) -> Vec<Vec<Segment>> {
    let label_rows_start: usize = game.num_disks as usize + 2;
    render(game, labelling)
        .into_iter()
        .enumerate()
        .map(|(index, line): (usize, String)| -> Vec<Segment> {
            if index >= label_rows_start {
                colour_label_digits(&line)
            } else {
                vec![(line, 0)]
            }
        })
        .collect()
}

/// Render the board top-to-bottom as plain ASCII lines.
///
/// Rows 0..=num_disks are the peg verticals with discs overlaid, then the base
/// line, then the active-labelling peg-label row, then — only when `labelling`
/// is not the default — a default "1 2 3" reference row. Each line is
/// [`total_width`] characters wide; a 0-disc game renders to no lines.
///
/// # Examples
/// ```
/// use hanoigame::{HanoiGame, Labelling};
/// use hanoigame::presenter::render;
/// let game: HanoiGame = HanoiGame::new(3);
/// let lines: Vec<String> = render(&game, Labelling::OneTwoThree);
/// assert_eq!(
///     lines,
///     vec![
///         "  |         |         |  ",
///         "  *         |         |  ",
///         " ***        |         |  ",
///         "*****       |         |  ",
///         "=========================",
///         "  1         2         3  ",
///     ]
/// );
/// // a 0-disc game renders to nothing:
/// assert!(render(&HanoiGame::new(0), Labelling::OneTwoThree).is_empty());
/// ```
pub fn render(game: &HanoiGame, labelling: Labelling) -> Vec<String> {
    /// A line showing the default "1 2 3" labelling at the peg-centre columns, used
    /// as a reference row under a non-default labelling.
    fn default_label_row(num_disks: usize) -> String {
        let mut row: Vec<char> = vec![' '; total_width(num_disks)];
        for peg in 0..3 {
            row[peg_center_x(num_disks, peg)] = digit_char(peg + 1);
        }
        row.into_iter().collect()
    }

    let n: usize = game.num_disks as usize;
    if n == 0 {
        return Vec::new();
    }
    let width: usize = total_width(n);
    let mut grid: Vec<Vec<char>> = vec![vec![' '; width]; n + 3];

    // Vertical pegs (rows 0..=n).
    for peg in 0..3 {
        let cx: usize = peg_center_x(n, peg);
        for row in grid.iter_mut().take(n + 1) {
            row[cx] = '|';
        }
    }

    // Discs — bottom of each stack sits on row n; each next disc one row up.
    let pvw: usize = peg_visual_width(n);
    for (peg, stack) in game.towers.iter().enumerate() {
        let cx: usize = peg_center_x(n, peg);
        for (i, &size) in stack.iter().enumerate() {
            let row: usize = n - i;
            let start: usize = cx - pvw / 2 + padding_left(n, size as usize);
            for col in start..start + disk_char_width(size as usize) {
                grid[row][col] = '*';
            }
        }
    }

    // Base line.
    grid[n + 1] = vec!['='; width];

    // Peg labels under the active labelling.
    for peg in 0..3 {
        let cx: usize = peg_center_x(n, peg);
        grid[n + 2][cx] = digit_char(change_labels_on_pegs(labelling, peg) + 1);
    }

    let mut lines: Vec<String> = grid
        .into_iter()
        .map(|row| row.into_iter().collect())
        .collect();
    // Append the default reference row when the user has relabelled.
    if labelling != Labelling::OneTwoThree {
        lines.push(default_label_row(n));
    }
    lines
}

/// Same as [`render`], but with a trailing `Moves: <count>` status line.
pub fn render_with_legend(game: &HanoiGame, labelling: Labelling) -> Vec<String> {
    let mut lines: Vec<String> = render(game, labelling);
    lines.push(format!("Moves: {}", game.current_moves));
    lines
}

/// Numbered running move list in the default 1-2-3 (physical) labelling: one
/// `"<n>. <from> -> <to>"` line per move in order, empty when there are none.
/// The moves are `(from, to)` pairs of 1-indexed *physical* pegs (default-label
/// space, as `Recorder` records them), so the list is independent of whatever
/// labelling was active for each move. Mirrors Python `presenter.format_move_tally`;
/// shared by the text UIs' `history` and the GUIs' move-history panels.
///
/// # Examples
/// ```
/// use hanoigame::presenter::format_move_tally;
/// assert_eq!(
///     format_move_tally(&[(1, 3), (1, 2), (3, 2)]),
///     vec!["1. 1 -> 3", "2. 1 -> 2", "3. 3 -> 2"]
/// );
/// assert!(format_move_tally(&[]).is_empty());
/// ```
pub fn format_move_tally(moves: &[(u32, u32)]) -> Vec<String> {
    moves
        .iter()
        .enumerate()
        .map(|(i, (from_peg, to_peg))| format!("{}. {from_peg} -> {to_peg}", i + 1))
        .collect()
}

// --- Win celebration / recipe discovery -------------------------------------

/// The default name offered when saving a just-won solution
/// (`solve-<N>-<start>to<goal>`, the pegs 1-indexed).
///
/// Every front-end prefills its save affordance with this (feature-spec §4.5),
/// mirroring the Python oracle's `presenter.default_recipe_name`.
///
/// # Examples
/// ```
/// use hanoigame::presenter::default_recipe_name;
/// assert_eq!(default_recipe_name(3, 1, 3), "solve-3-1to3");
/// assert_eq!(default_recipe_name(2, 2, 1), "solve-2-2to1");
/// ```
pub fn default_recipe_name(num_disks: usize, start_peg: u32, goal_peg: u32) -> String {
    format!("solve-{num_disks}-{start_peg}to{goal_peg}")
}

/// The win celebration + recipe-discovery message shown on winning.
///
/// Realizes the "win is the teaching hinge" of the learning flow (feature-spec
/// §3.5/§4.9): on *every* win it congratulates and reports the result; on the
/// player's *first* win of the session it additionally teaches what recipes are
/// and the "solve small, relabel, replay" method. The save control itself is
/// each front-end's to present (prefilled with [`default_recipe_name`]); this is
/// the shared wording, mirroring the Python oracle's `format_win_celebration`
/// string-for-string (the per-UI tests assert the exact lines).
///
/// # Examples
/// ```
/// use hanoigame::presenter::format_win_celebration;
/// let first: Vec<String> = format_win_celebration(3, 7, 7, true);
/// assert_eq!(first[0], "Congratulations — you solved it in 7 moves!");
/// assert_eq!(first[1], "Optimal — the fewest possible for 3 discs.");
/// assert_eq!(first.len(), 5); // 2 result lines + 3 first-win teaching lines
/// let later: Vec<String> = format_win_celebration(3, 9, 7, false);
/// assert_eq!(later.len(), 2);
/// assert_eq!(later[1], "That is 2 more than the optimal 7 for 3 discs.");
/// ```
pub fn format_win_celebration(
    num_disks: usize,
    moves: u64,
    min_moves: u64,
    first_win: bool,
) -> Vec<String> {
    let mut lines: Vec<String> = vec![format!(
        "Congratulations — you solved it in {moves} {noun}!",
        noun = if moves == 1 { "move" } else { "moves" }
    )];
    if moves == min_moves {
        lines.push(format!(
            "Optimal — the fewest possible for {num_disks} discs."
        ));
    } else {
        lines.push(format!(
            "That is {extra} more than the optimal {min_moves} for {num_disks} discs.",
            extra = moves - min_moves
        ));
    }
    if first_win {
        lines.push(
            "You can save this solution as a recipe and replay it on a new game —".to_string(),
        );
        lines.push("even a bigger stack — by relabelling the pegs.".to_string());
        lines.push("That is the method: \"solve small, relabel, replay\".".to_string());
    }
    lines
}

// --- Start and goal pegs (feature-spec §4.1) ---------------------------------

/// The New Game prompt's hint for the text UIs.
pub const NEW_GAME_PEG_HINT: &str =
    "add a start and goal peg, like '3 2 1', to change them from 1 and 3";

/// The Tier-1 goal line, naming the game's start and goal pegs (0-indexed in,
/// 1-indexed in the line, as the user sees them).
///
/// # Examples
/// ```
/// use hanoigame::presenter::format_goal;
/// assert_eq!(format_goal(3, 0, 2), "Goal: move all 3 discs from peg 1 to peg 3");
/// assert_eq!(format_goal(1, 1, 0), "Goal: move the disc from peg 2 to peg 1");
/// ```
pub fn format_goal(num_disks: u32, start_peg: usize, goal_peg: usize) -> String {
    let (start, goal): (usize, usize) = (start_peg + 1, goal_peg + 1);
    if num_disks == 1 {
        format!("Goal: move the disc from peg {start} to peg {goal}")
    } else {
        format!("Goal: move all {num_disks} discs from peg {start} to peg {goal}")
    }
}

/// Why a New Game start/goal choice (1-indexed, as typed) is refused, or
/// `None` for a valid pair.
///
/// # Examples
/// ```
/// use hanoigame::presenter::start_goal_error;
/// assert_eq!(start_goal_error(2, 1), None);
/// assert_eq!(
///     start_goal_error(2, 2),
///     Some("The start and goal pegs must be different pegs.")
/// );
/// assert_eq!(start_goal_error(0, 3), Some("Pegs are numbered 1, 2 and 3."));
/// ```
pub fn start_goal_error(start_label: u32, goal_label: u32) -> Option<&'static str> {
    if !(1..=3).contains(&start_label) || !(1..=3).contains(&goal_label) {
        Some("Pegs are numbered 1, 2 and 3.")
    } else if start_label == goal_label {
        Some("The start and goal pegs must be different pegs.")
    } else {
        None
    }
}

/// Read a text UI's New Game answer: a disc count, optionally a start and a
/// goal peg. A bare count is the default game, from peg 1 to peg 3; `"3 2 1"`
/// is three discs from peg 2 to peg 1. Returns `(discs, start_peg, goal_peg)`
/// with the pegs 0-indexed, or a one-line reason (the caller handles `quit`).
///
/// # Examples
/// ```
/// use hanoigame::presenter::parse_new_game;
/// assert_eq!(parse_new_game("3", 8), Ok((3, 0, 2)));
/// assert_eq!(parse_new_game(" 4 2 1 ", 8), Ok((4, 1, 0)));
/// assert_eq!(
///     parse_new_game("3 1 1", 8),
///     Err("The start and goal pegs must be different pegs.".to_string())
/// );
/// assert_eq!(parse_new_game("9", 8), Err("Please enter a number from 1 to 8.".to_string()));
/// ```
pub fn parse_new_game(text: &str, max_disks: u32) -> Result<(u32, usize, usize), String> {
    let range: String = format!("Please enter a number from 1 to {max_disks}.");
    let words: Vec<&str> = text.split_whitespace().collect();
    let all_digits: bool = words
        .iter()
        .all(|word| !word.is_empty() && word.bytes().all(|b| b.is_ascii_digit()));
    if !matches!(words.len(), 1 | 3) || !all_digits {
        return Err(range);
    }
    // Digits only, so a parse fails only on overflow: treat that as out of range.
    let numbers: Vec<u32> = words
        .iter()
        .map(|word| word.parse().unwrap_or(u32::MAX))
        .collect();
    let (start_label, goal_label): (u32, u32) = match numbers[..] {
        [_, start, goal] => (start, goal),
        _ => (1, 3),
    };
    if let Some(reason) = start_goal_error(start_label, goal_label) {
        return Err(reason.to_string());
    }
    if !(1..=max_disks).contains(&numbers[0]) {
        return Err(range);
    }
    Ok((
        numbers[0],
        start_label as usize - 1,
        goal_label as usize - 1,
    ))
}

// --- Move translation through the current labelling -------------------------

/// Translate a typed `(from_label, to_label)` pair (1-indexed under
/// `labelling`) into physical `(from_peg, to_peg)` indices, or `None` if either
/// label is out of range.
///
/// # Examples
/// ```
/// use hanoigame::Labelling;
/// use hanoigame::presenter::labels_to_towers;
/// let l: Labelling = Labelling::OneThreeTwo; // pegs carry labels 1, 3, 2
/// assert_eq!(labels_to_towers(l, 1, 3), Some((0, 1)));
/// assert_eq!(labels_to_towers(l, 1, 9), None);
/// ```
pub fn labels_to_towers(
    labelling: Labelling,
    from_label: u32,
    to_label: u32,
) -> Option<(usize, usize)> {
    Some((
        label_to_tower(labelling, from_label)?,
        label_to_tower(labelling, to_label)?,
    ))
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::model::{HanoiGame, Move};

    // Ported from python/tests/test_presenter.py. The single-case layout,
    // labelling, colour and fresh-board checks are doctests on their functions
    // now; what stays here is the exhaustive/loop/multi-step coverage a doctest
    // would make unreadable.

    #[test]
    fn labelling_for_round_trip() {
        let cases: [(&[u32], Labelling); 6] = [
            (&[1, 2, 3], Labelling::OneTwoThree),
            (&[1, 3, 2], Labelling::OneThreeTwo),
            (&[2, 1, 3], Labelling::TwoOneThree),
            (&[2, 3, 1], Labelling::TwoThreeOne),
            (&[3, 1, 2], Labelling::ThreeOneTwo),
            (&[3, 2, 1], Labelling::ThreeTwoOne),
        ];
        for (labels, expected) in cases {
            assert_eq!(labelling_for(labels), Some(expected));
        }
    }

    #[test]
    fn render_after_one_move() {
        let mut game = HanoiGame::new(3);
        game.apply_move(Move::new(0, 2)).unwrap();
        let lines = render(&game, Labelling::OneTwoThree);
        assert_eq!(
            lines,
            vec![
                "  |         |         |  ",
                "  |         |         |  ",
                " ***        |         |  ",
                "*****       |         *  ",
                "=========================",
                "  1         2         3  ",
            ]
        );
    }

    #[test]
    fn render_label_row_changes_with_labelling() {
        let game = HanoiGame::new(3);
        let lines = render(&game, Labelling::ThreeTwoOne);
        assert_eq!(lines[lines.len() - 2], "  3         2         1  ");
        assert_eq!(lines[lines.len() - 1], "  1         2         3  ");
    }

    #[test]
    fn render_omits_reference_row_under_default() {
        let game = HanoiGame::new(3);
        let lines = render(&game, Labelling::OneTwoThree);
        assert_eq!(lines.len(), 3 + 3);
        assert_eq!(lines[lines.len() - 1], "  1         2         3  ");
    }

    #[test]
    fn render_appends_reference_row_when_relabelled() {
        let game = HanoiGame::new(3);
        let lines = render(&game, Labelling::OneThreeTwo);
        assert_eq!(lines.len(), 3 + 4);
        assert_eq!(lines[lines.len() - 2], "  1         3         2  ");
        assert_eq!(lines[lines.len() - 1], "  1         2         3  ");
    }

    #[test]
    fn render_dimensions() {
        for n in [1u32, 2, 3, 5, 8] {
            let game = HanoiGame::new(n);
            let lines = render(&game, Labelling::OneTwoThree);
            assert_eq!(lines.len(), n as usize + 3);
            for line in &lines {
                assert_eq!(line.chars().count(), total_width(n as usize));
            }
        }
    }

    #[test]
    fn render_with_legend_appends_move_count() {
        let mut game = HanoiGame::new(2);
        let lines = render_with_legend(&game, Labelling::OneTwoThree);
        assert_eq!(lines[lines.len() - 1], "Moves: 0");
        let mv = game.move_options()[0];
        game.apply_move(mv).unwrap();
        let lines = render_with_legend(&game, Labelling::OneTwoThree);
        assert_eq!(lines[lines.len() - 1], "Moves: 1");
    }
}
