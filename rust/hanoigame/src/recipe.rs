// Copyright (c) 2025-2026 William Emerison Six
// SPDX-License-Identifier: GPL-2.0-or-later

//! Recipes — saved sequences of moves the user can replay.
//!
//! Recipes are stored in **default-label space** (1-indexed physical peg
//! numbers — the labels visible under the default `OneTwoThree` labelling), so
//! a recipe is independent of whatever labelling was active when it was
//! captured. At apply time the stored values are reinterpreted as labels under
//! the *current* labelling — the relabel-and-replay teaching moment. (Rust port
//! of `python/src/hanoigame/recipe.py`, kept in sync.)
//!
//! Port note: Python's lazy `apply_iter` generator becomes [`Replay`], a
//! stepper whose [`Replay::step`] takes `&mut HanoiGame` per move — a Rust
//! `Iterator` can't both drive and let the caller observe the game between
//! steps. [`apply`] is the eager form the engine uses.

use std::collections::HashMap;

use crate::model::{HanoiGame, Move, MoveError};
use crate::presenter::{label_to_tower, labels_to_towers, Labelling};

/// A saved sequence of moves in default-label space (1-indexed).
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Recipe {
    /// The recipe's identifier, used as the registry key.
    pub name: String,
    /// Disc count of the game when the recipe was captured.
    pub disk_count: u32,
    /// The move sequence as `(from, to)` pairs of 1-indexed physical pegs.
    pub default_moves: Vec<(u32, u32)>,
    /// The 1-indexed physical peg the solved game started on.
    pub start_peg: u32,
    /// The 1-indexed physical peg the solved game ended on. Both pegs are shown
    /// with the recipe; apply never uses them to remap.
    pub goal_peg: u32,
}

impl Recipe {
    /// Construct a recipe from peg 1 to peg 3 directly (mostly for tests and
    /// the registry); [`Recipe::with_pegs`] sets other pegs.
    pub fn new(name: &str, disk_count: u32, default_moves: Vec<(u32, u32)>) -> Self {
        Self {
            name: name.to_string(),
            disk_count,
            default_moves,
            start_peg: 1,
            goal_peg: 3,
        }
    }

    /// The same recipe recorded from `start_peg` to `goal_peg` (1-indexed).
    ///
    /// # Examples
    /// ```
    /// use hanoigame::Recipe;
    /// let recipe: Recipe = Recipe::new("r", 1, vec![(2, 1)]).with_pegs(2, 1);
    /// assert_eq!((recipe.start_peg, recipe.goal_peg), (2, 1));
    /// ```
    #[must_use]
    pub fn with_pegs(mut self, start_peg: u32, goal_peg: u32) -> Self {
        self.start_peg = start_peg;
        self.goal_peg = goal_peg;
        self
    }
}

/// Front-end-side log of moves, stored in default-label space. The front-end
/// converts user-typed labels to default space (via
/// [`labels_to_towers`](crate::presenter::labels_to_towers) plus 1) before
/// calling [`Recorder::record`].
///
/// # Examples
/// ```
/// use hanoigame::recipe::{Recipe, Recorder};
/// let mut rec: Recorder = Recorder::new();
/// rec.record(1, 3);
/// rec.record(1, 2);
/// let recipe: Recipe = rec.to_recipe("two-moves", 2);
/// assert_eq!(recipe.default_moves, vec![(1, 3), (1, 2)]);
/// rec.reset(); // the recorder is emptied, the frozen recipe keeps its moves
/// assert_eq!(rec.default_moves, Vec::<(u32, u32)>::new());
/// assert_eq!(recipe.default_moves, vec![(1, 3), (1, 2)]);
/// ```
#[derive(Debug, Default, Clone)]
pub struct Recorder {
    /// Accumulated moves as `(from, to)` pairs of 1-indexed physical pegs.
    pub default_moves: Vec<(u32, u32)>,
}

impl Recorder {
    /// A fresh, empty recorder.
    pub fn new() -> Self {
        Self::default()
    }

    /// Record a move expressed as 1-indexed physical pegs (default-label space).
    pub fn record(&mut self, from_default: u32, to_default: u32) {
        self.default_moves.push((from_default, to_default));
    }

    /// Discard all recorded moves.
    pub fn reset(&mut self) {
        self.default_moves.clear();
    }

    /// Keep only the first `count` recorded moves, dropping the rest.
    ///
    /// # Examples
    /// ```
    /// use hanoigame::Recorder;
    /// let mut rec: Recorder = Recorder { default_moves: vec![(1, 3), (1, 2), (3, 2)] };
    /// rec.truncate(1);
    /// assert_eq!(rec.default_moves, vec![(1, 3)]);
    /// ```
    pub fn truncate(&mut self, count: usize) {
        self.default_moves.truncate(count);
    }

    /// Freeze the recorded moves into a named [`Recipe`].
    pub fn to_recipe(&self, name: &str, disk_count: u32) -> Recipe {
        Recipe::new(name, disk_count, self.default_moves.clone())
    }
}

/// Replay recorded moves on a fresh game: the board after those moves. This is
/// how a front-end shows "the board as it was after move k" when the student
/// reviews the move history (replay the first k moves).
///
/// `moves` are in default-label space (1-indexed physical pegs), as a
/// [`Recorder`] stores them; a move that is illegal at its point in the replay
/// returns its [`MoveError`].
///
/// # Examples
/// ```
/// use hanoigame::recipe::replay_default_moves;
/// use hanoigame::HanoiGame;
/// let game: HanoiGame = replay_default_moves(2, 0, 2, &[(1, 2), (1, 3)]).unwrap();
/// assert_eq!(game.towers, [vec![], vec![1], vec![2]]);
/// assert_eq!(game.current_moves, 2);
/// assert!(replay_default_moves(2, 0, 2, &[(2, 3)]).is_err()); // peg 2 is empty
/// let centre: HanoiGame = replay_default_moves(1, 1, 0, &[(2, 1)]).unwrap();
/// assert!(centre.check_win_condition()); // started on peg 2, won on peg 1
/// ```
///
/// # Panics
/// If `start_peg` and `goal_peg` are not a valid pair (see
/// [`HanoiGame::with_pegs`]); callers pass a live game's own pegs.
pub fn replay_default_moves(
    num_disks: u32,
    start_peg: usize,
    goal_peg: usize,
    moves: &[(u32, u32)],
) -> Result<HanoiGame, MoveError> {
    let mut game: HanoiGame = HanoiGame::with_pegs(num_disks, start_peg, goal_peg)
        .expect("the pegs come from a game that was started with them");
    for &(from_default, to_default) in moves {
        game.apply_move(Move::new(
            from_default as usize - 1,
            to_default as usize - 1,
        ))?;
    }
    Ok(game)
}

/// In-memory recipe store, scoped to a single session.
#[derive(Debug, Default)]
pub struct RecipeRegistry {
    by_name: HashMap<String, Recipe>,
}

impl RecipeRegistry {
    /// A fresh, empty registry.
    pub fn new() -> Self {
        Self::default()
    }

    /// Store `recipe`, replacing any existing recipe of the same name.
    pub fn save(&mut self, recipe: Recipe) {
        self.by_name.insert(recipe.name.clone(), recipe);
    }

    /// Look up a recipe by name.
    pub fn get(&self, name: &str) -> Option<&Recipe> {
        self.by_name.get(name)
    }

    /// All saved recipe names, sorted alphabetically.
    pub fn names(&self) -> Vec<String> {
        let mut names: Vec<String> = self.by_name.keys().cloned().collect();
        names.sort();
        names
    }

    /// The number of saved recipes.
    pub fn len(&self) -> usize {
        self.by_name.len()
    }

    /// Whether no recipes are saved.
    pub fn is_empty(&self) -> bool {
        self.by_name.is_empty()
    }

    /// Whether a recipe with the given name is saved.
    pub fn contains(&self, name: &str) -> bool {
        self.by_name.contains_key(name)
    }
}

/// One move's worth of [`apply`] / [`Replay::step`] output.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct StepResult {
    /// The recipe's stored source value (default-label space).
    pub from_label: u32,
    /// The recipe's stored destination value (default-label space).
    pub to_label: u32,
    /// 0-indexed physical source peg the move hit, or `None` if unresolved.
    pub from_peg: Option<usize>,
    /// 0-indexed physical destination peg, or `None` if unresolved.
    pub to_peg: Option<usize>,
    /// Failure message, or `None` if the move was applied successfully.
    pub error: Option<String>,
}

impl StepResult {
    /// Whether the move succeeded (no error recorded).
    pub fn ok(&self) -> bool {
        self.error.is_none()
    }
}

/// A recipe replay in progress: steps through the recipe's moves, applying each
/// legal one to a game passed to [`Replay::step`] and stopping after the first
/// failure. The eager [`apply`] drives this to completion.
#[derive(Debug)]
pub struct Replay {
    moves: Vec<(u32, u32)>,
    idx: usize,
    labelling: Labelling,
    stopped: bool,
}

impl Replay {
    /// Begin replaying `recipe` under `labelling`.
    pub fn new(recipe: &Recipe, labelling: Labelling) -> Self {
        Self {
            moves: recipe.default_moves.clone(),
            idx: 0,
            labelling,
            stopped: false,
        }
    }

    /// Apply the next recipe move to `game`, returning its [`StepResult`], or
    /// `None` once the recipe is exhausted or a prior step failed.
    pub fn step(&mut self, game: &mut HanoiGame) -> Option<StepResult> {
        /// A human-readable reason a recipe move is illegal in the current state.
        fn explain_illegal(
            game: &HanoiGame,
            from_peg: usize,
            to_peg: usize,
            from_label: u32,
            to_label: u32,
        ) -> String {
            let step: String = format!("recipe move '{from_label} -> {to_label}'");
            let Some(&from_top) = game.towers[from_peg].last() else {
                return format!(
                    "{step}: peg {from_label} (physical {}) is empty.",
                    from_peg + 1
                );
            };
            if let Some(&to_top) = game.towers[to_peg].last() {
                if from_top > to_top {
                    return format!(
                        "{step}: would put disc {from_top} on disc {to_top} — larger on smaller."
                    );
                }
            }
            format!("{step}: illegal in current state.")
        }

        if self.stopped || self.idx >= self.moves.len() {
            return None;
        }
        let (from_label, to_label): (u32, u32) = self.moves[self.idx];
        self.idx += 1;

        let Some((fp, tp)) = labels_to_towers(self.labelling, from_label, to_label) else {
            self.stopped = true;
            return Some(StepResult {
                from_label,
                to_label,
                from_peg: None,
                to_peg: None,
                error: Some(format!(
                    "Recipe move '{from_label} -> {to_label}' uses a label that \
                     doesn't exist under the current labelling."
                )),
            });
        };

        if game.is_valid_move(fp, tp) {
            game.apply_move(Move::new(fp, tp))
                .expect("move validated by is_valid_move just above");
            Some(StepResult {
                from_label,
                to_label,
                from_peg: Some(fp),
                to_peg: Some(tp),
                error: None,
            })
        } else {
            self.stopped = true;
            Some(StepResult {
                from_label,
                to_label,
                from_peg: Some(fp),
                to_peg: Some(tp),
                error: Some(explain_illegal(game, fp, tp, from_label, to_label)),
            })
        }
    }
}

/// Replay `recipe` against `game` under `labelling`, returning every
/// [`StepResult`] in order and stopping after the first failure. No disc-count
/// check: a small recipe may legitimately apply to a larger game (the whole
/// point — small solutions as sub-routines); move legality is the gatekeeper.
pub fn apply(recipe: &Recipe, game: &mut HanoiGame, labelling: Labelling) -> Vec<StepResult> {
    let mut replay: Replay = Replay::new(recipe, labelling);
    let mut results: Vec<StepResult> = Vec::new();
    while let Some(result) = replay.step(game) {
        let failed: bool = result.error.is_some();
        results.push(result);
        if failed {
            break;
        }
    }
    results
}

// --- The rebinding: recipe's local labels -> physical pegs ------------------

/// Map each recipe label 1..=3 to the 1-indexed physical peg it resolves to
/// under `labelling` (the identity `[(1,1),(2,2),(3,3)]` under the default).
///
/// # Examples
/// ```
/// use hanoigame::Labelling;
/// use hanoigame::recipe::rebinding;
/// let identity: [(u32, u32); 3] = rebinding(Labelling::OneTwoThree);
/// assert_eq!(identity, [(1, 1), (2, 2), (3, 3)]);
/// // relabelled: label 2 now sits on peg 3, label 3 on peg 2:
/// assert_eq!(rebinding(Labelling::OneThreeTwo), [(1, 1), (2, 3), (3, 2)]);
/// ```
pub fn rebinding(labelling: Labelling) -> [(u32, u32); 3] {
    let mut pairs: [(u32, u32); 3] = [(0, 0); 3];
    for (i, label) in [1u32, 2, 3].into_iter().enumerate() {
        // The label's physical peg, 1-based.
        pairs[i] = (
            label,
            (label_to_tower(labelling, label).expect("a label in 1..=3 always resolves") + 1)
                as u32,
        );
    }
    pairs
}

/// Human-readable rebinding lines for the text front-ends; empty under the
/// default labelling (nothing to show).
pub fn format_rebinding(labelling: Labelling) -> Vec<String> {
    if labelling == Labelling::OneTwoThree {
        return Vec::new();
    }
    let body: String = rebinding(labelling)
        .iter()
        .map(|(label, peg)| format!("label {label} -> peg {peg}"))
        .collect::<Vec<String>>()
        .join(",  ");
    vec![
        "  Rebinding (this recipe's labels -> physical pegs, because you relabelled):".to_string(),
        format!("    {body}"),
        "    Each move below is the recorded label, rebound to the peg after '->'.".to_string(),
    ]
}

/// Rewrite each `(from_label, to_label)` move onto the 1-indexed physical pegs
/// those labels currently sit on (identity under the default labelling).
///
/// # Examples
/// ```
/// use hanoigame::Labelling;
/// use hanoigame::recipe::rebound_moves;
/// let moves: [(u32, u32); 3] = [(1, 2), (1, 3), (2, 3)];
/// // under the default labelling the moves are unchanged:
/// assert_eq!(rebound_moves(&moves, Labelling::OneTwoThree), vec![(1, 2), (1, 3), (2, 3)]);
/// // relabelled, each label is rebound to the peg it currently sits on:
/// assert_eq!(rebound_moves(&moves, Labelling::OneThreeTwo), vec![(1, 3), (1, 2), (3, 2)]);
/// ```
pub fn rebound_moves(moves: &[(u32, u32)], labelling: Labelling) -> Vec<(u32, u32)> {
    moves
        .iter()
        .map(|&(from_label, to_label)| {
            // The physical peg each label sits on, 1-based: (from, to).
            (
                (label_to_tower(labelling, from_label).expect("labels are 1..=3") + 1) as u32,
                (label_to_tower(labelling, to_label).expect("labels are 1..=3") + 1) as u32,
            )
        })
        .collect()
}

/// Render three aligned text columns — the text front-end's equivalent of the
/// GUI's three-panel rebinding view (recipe labels | label->peg key | rebound
/// pegs). Empty under the default labelling.
pub fn format_rebinding_table(
    moves: &[(u32, u32)],
    labelling: Labelling,
    left_header: &str,
) -> Vec<String> {
    if labelling == Labelling::OneTwoThree {
        return Vec::new();
    }
    let left: Vec<String> = moves
        .iter()
        .enumerate()
        .map(|(i, &(a, b))| format!("{}: {a} -> {b}", i + 1))
        .collect();
    let mid: Vec<String> = rebinding(labelling)
        .iter()
        .map(|(label, peg)| format!("label {label} -> peg {peg}"))
        .collect();
    let right: Vec<String> = rebound_moves(moves, labelling)
        .iter()
        .enumerate()
        .map(|(i, &(fp, tp))| format!("{}: {fp} -> {tp}", i + 1))
        .collect();

    let mhdr: &str = "Rebinding";
    let rhdr: &str = "Rebound (pegs)";
    let lw: usize = left
        .iter()
        .map(String::len)
        .chain(std::iter::once(left_header.len()))
        .max()
        .unwrap_or(0);
    let mw: usize = mid
        .iter()
        .map(String::len)
        .chain(std::iter::once(mhdr.len()))
        .max()
        .unwrap_or(0);
    let rows: usize = left.len().max(mid.len()).max(right.len());

    let cell = |col: &[String], i: usize, width: usize| -> String {
        let s: &str = col.get(i).map(String::as_str).unwrap_or("");
        format!("{s:<width$}")
    };

    let mut lines: Vec<String> = vec![
        format!("  {left_header:<lw$}   {mhdr:<mw$}   {rhdr}"),
        format!(
            "  {}   {}   {}",
            "-".repeat(lw),
            "-".repeat(mw),
            "-".repeat(rhdr.len())
        ),
    ];
    for i in 0..rows {
        lines.push(format!(
            "  {}   {}   {}",
            cell(&left, i, lw),
            cell(&mid, i, mw),
            cell(&right, i, 0)
        ));
    }
    lines
}

// --- Compare two recipes (feature-spec §4.12) -------------------------------
// Two solves of the same tower from different pegs are one recipe with the
// pegs renamed. The renaming follows from the start and goal pegs alone: start
// to start, goal to goal, the third peg to the third peg.

/// One step of a [`Comparison`].
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct ComparisonRow {
    /// The 1-indexed step number.
    pub step: usize,
    /// The first recipe's move at this step, or `None` past its end.
    pub first: Option<(u32, u32)>,
    /// `first` with both pegs renamed, or `None` past its end.
    pub renamed: Option<(u32, u32)>,
    /// The second recipe's move at this step, or `None` past its end.
    pub second: Option<(u32, u32)>,
    /// Whether `renamed` and `second` are the same move.
    pub matches: bool,
}

/// Two recipes of one disc count, side by side under a peg renaming.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Comparison {
    /// The recipe on the left.
    pub first: Recipe,
    /// The recipe on the right.
    pub second: Recipe,
    /// `renaming[p - 1]` is the peg that peg `p` of `first` becomes (1-indexed).
    pub renaming: [u32; 3],
    /// One row per step, as many as the longer recipe has moves.
    pub rows: Vec<ComparisonRow>,
}

impl Comparison {
    /// The colour label (1, 2 or 3) of `peg`: its role's colour. A peg's
    /// role in its recipe is I (initial, the start peg), T (temporary, the
    /// third peg) or G (goal), coloured 1, 2 and 3 in every comparison; `renamed`
    /// says the peg is named in the second recipe. The renaming maps each role
    /// of the first recipe to the same role of the second, so a peg and its
    /// image share a colour.
    ///
    /// # Examples
    /// ```
    /// use hanoigame::recipe::compare;
    /// use hanoigame::Recipe;
    /// let a: Recipe = Recipe::new("a", 2, vec![(1, 2), (1, 3), (2, 3)]).with_pegs(2, 1);
    /// let colours: Vec<u32> = (1..=3)
    ///     .map(|peg| compare(&a, &a).unwrap().colour_of(peg, false))
    ///     .collect();
    /// assert_eq!(colours, [3, 1, 2]);
    /// ```
    pub fn colour_of(&self, peg: u32, renamed: bool) -> u32 {
        let roles: [u32; 3] = role_pegs(if renamed { &self.second } else { &self.first });
        let index: usize = roles.iter().position(|&role| role == peg).unwrap_or(0);
        u32::try_from(index).unwrap_or(0) + 1
    }

    /// The number of rows whose moves do not match.
    pub fn differing(&self) -> usize {
        self.rows.iter().filter(|row| !row.matches).count()
    }
}

/// The roles of the three pegs in a recipe, in colour order: I (initial, the
/// start peg), T (temporary, the third peg), G (goal).
pub const ROLES: [&str; 3] = ["I", "T", "G"];

/// What the role letters stand for.
pub const ROLE_LEGEND: &str = "I = initial, T = temporary, G = goal";

/// The heading over [`rebinding_rows`]: the renaming read in the variables.
pub const REBINDING_HEADING: &str = "Rebinding (in the first recipe's letters)";

/// The pegs bound to the roles I, T and G by `recipe`: its start peg, its
/// third peg and its goal peg.
///
/// # Examples
/// ```
/// use hanoigame::recipe::role_pegs;
/// use hanoigame::Recipe;
/// let b: Recipe = Recipe::new("b", 2, vec![(2, 3), (2, 1), (3, 1)]).with_pegs(2, 1);
/// assert_eq!(role_pegs(&b), [2, 3, 1]);
/// ```
pub fn role_pegs(recipe: &Recipe) -> [u32; 3] {
    [
        recipe.start_peg,
        6 - recipe.start_peg - recipe.goal_peg,
        recipe.goal_peg,
    ]
}

/// The renaming that turns the first recipe's start and goal pegs into the
/// second's: `renaming[p - 1]` for each peg `p` = 1, 2, 3.
///
/// # Examples
/// ```
/// use hanoigame::recipe::peg_renaming;
/// assert_eq!(peg_renaming(1, 3, 1, 3), [1, 2, 3]);
/// assert_eq!(peg_renaming(1, 3, 2, 1), [2, 3, 1]);
/// ```
pub fn peg_renaming(
    first_start: u32,
    first_goal: u32,
    second_start: u32,
    second_goal: u32,
) -> [u32; 3] {
    let first_third: u32 = 6 - first_start - first_goal;
    let second_third: u32 = 6 - second_start - second_goal;
    let mut renaming: [u32; 3] = [0; 3];
    for (from, to) in [
        (first_start, second_start),
        (first_goal, second_goal),
        (first_third, second_third),
    ] {
        renaming[(from - 1) as usize] = to;
    }
    renaming
}

/// Refusal of [`compare`] for two recipes of different disc counts.
pub const COMPARE_SAME_DISC_COUNT: &str = "Only recipes of the same disc count can be compared.";

/// Set two recipes of the same disc count side by side.
///
/// # Errors
/// [`COMPARE_SAME_DISC_COUNT`] when the disc counts differ.
///
/// # Examples
/// ```
/// use hanoigame::recipe::{compare, Comparison};
/// use hanoigame::Recipe;
/// let a: Recipe = Recipe::new("a", 2, vec![(1, 2), (1, 3), (2, 3)]);
/// let b: Recipe = Recipe::new("b", 2, vec![(2, 3), (2, 1), (3, 1)]).with_pegs(2, 1);
/// let c: Comparison = compare(&a, &b).unwrap();
/// assert_eq!((c.renaming, c.differing()), ([2, 3, 1], 0));
/// assert_eq!(c.colour_of(3, true), 2);
/// ```
pub fn compare(first: &Recipe, second: &Recipe) -> Result<Comparison, &'static str> {
    if first.disk_count != second.disk_count {
        return Err(COMPARE_SAME_DISC_COUNT);
    }
    let renaming: [u32; 3] = peg_renaming(
        first.start_peg,
        first.goal_peg,
        second.start_peg,
        second.goal_peg,
    );
    let steps: usize = first.default_moves.len().max(second.default_moves.len());
    let rows: Vec<ComparisonRow> = (0..steps)
        .map(|i| {
            let a: Option<(u32, u32)> = first.default_moves.get(i).copied();
            let renamed: Option<(u32, u32)> =
                a.map(|(from, to)| (renaming[(from - 1) as usize], renaming[(to - 1) as usize]));
            let b: Option<(u32, u32)> = second.default_moves.get(i).copied();
            ComparisonRow {
                step: i + 1,
                first: a,
                renamed,
                second: b,
                matches: renamed.is_some() && renamed == b,
            }
        })
        .collect();
    Ok(Comparison {
        first: first.clone(),
        second: second.clone(),
        renaming,
        rows,
    })
}

/// One piece of a comparison line (the presenter's [`Segment`], re-exported).
pub use crate::presenter::Segment;

/// The line naming both recipes, their pegs and the disc count.
pub fn comparison_heading(comparison: &Comparison) -> String {
    let first: &Recipe = &comparison.first;
    let second: &Recipe = &comparison.second;
    format!(
        "Comparing '{}' (peg {} to peg {}) with '{}' (peg {} to peg {}), {} discs:",
        first.name,
        first.start_peg,
        first.goal_peg,
        second.name,
        second.start_peg,
        second.goal_peg,
        first.disk_count
    )
}

/// The renaming as a table: one row per peg `p` of the first recipe, `peg p`
/// beside the peg it becomes in the second, both in the colour of `p`'s role.
///
/// # Examples
/// ```
/// use hanoigame::recipe::{compare, renaming_rows, Segment};
/// use hanoigame::Recipe;
/// let a: Recipe = Recipe::new("a", 2, vec![(1, 2), (1, 3), (2, 3)]);
/// let b: Recipe = Recipe::new("b", 2, vec![(2, 3), (2, 1), (3, 1)]).with_pegs(2, 1);
/// let rows: Vec<(Segment, Segment)> = renaming_rows(&compare(&a, &b).unwrap());
/// assert_eq!(rows[0], (("peg 1".to_string(), 1), ("peg 2".to_string(), 1)));
/// ```
pub fn renaming_rows(comparison: &Comparison) -> Vec<(Segment, Segment)> {
    (1..=3u32)
        .map(|peg| {
            (
                (format!("peg {peg}"), comparison.colour_of(peg, false)),
                (
                    format!("peg {}", comparison.renaming[(peg - 1) as usize]),
                    comparison.colour_of(peg, false),
                ),
            )
        })
        .collect()
}

/// The roles as variables: one row per role, `I = <peg>` for the first recipe
/// beside the same for the second, both in the role's colour, so a reader sees
/// the colours as the variables I, T and G, bound to different pegs by each
/// recipe.
///
/// # Examples
/// ```
/// use hanoigame::recipe::{binding_rows, compare, Segment};
/// use hanoigame::Recipe;
/// let a: Recipe = Recipe::new("a", 2, vec![(1, 2), (1, 3), (2, 3)]);
/// let b: Recipe = Recipe::new("b", 2, vec![(2, 3), (2, 1), (3, 1)]).with_pegs(2, 1);
/// let rows: Vec<(Segment, Segment)> = binding_rows(&compare(&a, &b).unwrap());
/// assert_eq!(rows[1], (("T = 2".to_string(), 2), ("T = 3".to_string(), 2)));
/// ```
pub fn binding_rows(comparison: &Comparison) -> Vec<(Segment, Segment)> {
    let firsts: [u32; 3] = role_pegs(&comparison.first);
    let seconds: [u32; 3] = role_pegs(&comparison.second);
    ROLES
        .iter()
        .zip(1u32..)
        .map(|(role, colour)| {
            let k: usize = (colour - 1) as usize;
            (
                (format!("{role} = {}", firsts[k]), colour),
                (format!("{role} = {}", seconds[k]), colour),
            )
        })
        .collect()
}

/// The renaming read in the first recipe's variables, one row per role: the
/// role (I, T or G) of one of the first recipe's pegs, and the role in the
/// first recipe of the peg it becomes. `I -> I, T -> G, G -> T` says the second
/// recipe is the first with its T and G pegs swapped. Each letter is drawn in
/// its own role's colour.
///
/// # Examples
/// ```
/// use hanoigame::recipe::{compare, rebinding_rows, Segment};
/// use hanoigame::Recipe;
/// let a: Recipe = Recipe::new("a", 2, vec![(1, 3), (1, 2), (3, 2)]);
/// let b: Recipe = Recipe::new("b", 2, vec![(1, 2), (1, 3), (2, 3)]).with_pegs(1, 2);
/// let rows: Vec<(Segment, Segment)> = rebinding_rows(&compare(&a, &b).unwrap());
/// let letters: Vec<(&str, &str)> = rows
///     .iter()
///     .map(|((from, _), (to, _))| (from.as_str(), to.as_str()))
///     .collect();
/// assert_eq!(letters, [("I", "I"), ("T", "G"), ("G", "T")]);
/// assert_eq!(rows[1].1 .1, 3);
/// ```
pub fn rebinding_rows(comparison: &Comparison) -> Vec<(Segment, Segment)> {
    let firsts: [u32; 3] = role_pegs(&comparison.first);
    (0..3)
        .map(|k: usize| -> (Segment, Segment) {
            let image: u32 = comparison.renaming[firsts[k] as usize - 1];
            let j: usize = firsts
                .iter()
                .position(|peg: &u32| *peg == image)
                .expect("the renaming maps a peg to a peg");
            (
                (ROLES[k].to_string(), k as u32 + 1),
                (ROLES[j].to_string(), j as u32 + 1),
            )
        })
        .collect()
}

/// One recipe's moves as coloured list rows, one per step of the comparison:
/// `<step>: <from> -> <to>` with each peg number its own segment, coloured by
/// [`Comparison::colour_of`] (the second recipe's pegs in the colour of the
/// first-recipe peg that renames to them), ending in a plain `  *` when the
/// step's moves differ under the renaming, and empty past the end of a shorter
/// recipe, so the two lists line up step for step. `second` picks the second
/// recipe's moves.
///
/// # Examples
/// ```
/// use hanoigame::recipe::{compare, comparison_list_segments, Segment};
/// use hanoigame::Recipe;
/// let a: Recipe = Recipe::new("a", 2, vec![(1, 2), (1, 3), (2, 3)]);
/// let b: Recipe = Recipe::new("b", 2, vec![(2, 3), (2, 1), (3, 2)]).with_pegs(2, 1);
/// let rows: Vec<Vec<Segment>> = comparison_list_segments(&compare(&a, &b).unwrap(), true);
/// let expected: Vec<Segment> = vec![
///     ("3: ".to_string(), 0),
///     ("3".to_string(), 2),
///     (" -> ".to_string(), 0),
///     ("2".to_string(), 1),
///     ("  *".to_string(), 0),
/// ];
/// assert_eq!(rows[2], expected);
/// ```
pub fn comparison_list_segments(comparison: &Comparison, second: bool) -> Vec<Vec<Segment>> {
    comparison
        .rows
        .iter()
        .map(|row| {
            let mv: Option<(u32, u32)> = if second { row.second } else { row.first };
            let mut cell: Vec<Segment> = match mv {
                None => Vec::new(),
                Some((from, to)) => vec![
                    (format!("{}: ", row.step), 0),
                    (from.to_string(), comparison.colour_of(from, second)),
                    (" -> ".to_string(), 0),
                    (to.to_string(), comparison.colour_of(to, second)),
                ],
            };
            if !row.matches {
                cell.push(("  *".to_string(), 0));
            }
            cell
        })
        .collect()
}

/// One recipe's moves as plain list rows: [`comparison_list_segments`], each
/// row's texts joined.
///
/// # Examples
/// ```
/// use hanoigame::recipe::{compare, comparison_list};
/// use hanoigame::Recipe;
/// let a: Recipe = Recipe::new("a", 2, vec![(1, 2), (1, 3), (2, 3)]);
/// let b: Recipe = Recipe::new("b", 2, vec![(2, 3), (2, 1), (3, 2)]).with_pegs(2, 1);
/// let rows: Vec<String> = comparison_list(&compare(&a, &b).unwrap(), true);
/// assert_eq!(rows, ["1: 2 -> 3", "2: 2 -> 1", "3: 3 -> 2  *"]);
/// ```
pub fn comparison_list(comparison: &Comparison, second: bool) -> Vec<String> {
    comparison_list_segments(comparison, second)
        .iter()
        .map(|row| row.iter().map(|(text, _)| text.as_str()).collect())
        .collect()
}

/// One step (1-indexed) of the first recipe renamed, beside the second's move:
/// the line a GUI shows under the two lists for the selected step, each peg
/// number its own segment coloured by [`Comparison::colour_of`].
///
/// # Examples
/// ```
/// use hanoigame::recipe::{compare, renamed_step_segments, Comparison, Segment};
/// use hanoigame::Recipe;
/// let a: Recipe = Recipe::new("a", 2, vec![(1, 2), (1, 3), (2, 3)]);
/// let b: Recipe = Recipe::new("b", 2, vec![(2, 3), (2, 1), (3, 2)]).with_pegs(2, 1);
/// let c: Comparison = compare(&a, &b).unwrap();
/// let line: Vec<Segment> = renamed_step_segments(&c, 3);
/// let text: String = line.iter().map(|(t, _)| t.as_str()).collect();
/// assert_eq!(text, "Step 3: 'a' 2 -> 3, renamed 3 -> 1; 'b' 3 -> 2 (differs).");
/// assert_eq!(line[1], ("2".to_string(), 2));
/// ```
pub fn renamed_step_segments(comparison: &Comparison, step: usize) -> Vec<Segment> {
    let row: &ComparisonRow = &comparison.rows[step - 1];
    let first: &str = &comparison.first.name;
    let second: &str = &comparison.second.name;
    let move_segments = |(from, to): (u32, u32), renamed: bool| -> Vec<Segment> {
        vec![
            (from.to_string(), comparison.colour_of(from, renamed)),
            (" -> ".to_string(), 0),
            (to.to_string(), comparison.colour_of(to, renamed)),
        ]
    };
    let mut line: Vec<Segment> = match (row.first, row.renamed) {
        (Some(mv), Some(renamed)) => {
            let mut left: Vec<Segment> = vec![(format!("Step {step}: '{first}' "), 0)];
            left.extend(move_segments(mv, false));
            left.push((", renamed ".to_string(), 0));
            left.extend(move_segments(renamed, true));
            left
        }
        _ => vec![(format!("Step {step}: '{first}' has no move"), 0)],
    };
    match row.second {
        Some(mv) => {
            line.push((format!("; '{second}' "), 0));
            line.extend(move_segments(mv, true));
        }
        None => line.push((format!("; '{second}' has no move"), 0)),
    }
    line.push((if row.matches { "." } else { " (differs)." }.to_string(), 0));
    line
}

/// The line counting the steps that differ.
pub fn comparison_summary(comparison: &Comparison) -> String {
    let differing: usize = comparison.differing();
    if differing == 0 {
        "Every move matches under the renaming.".to_string()
    } else {
        format!(
            "{differing} of {} steps {} (marked *).",
            comparison.rows.len(),
            if differing == 1 { "differs" } else { "differ" }
        )
    }
}

/// The comparison as plain text lines, for a front-end without lists: the
/// heading, the renaming table, the roles as variables (each recipe's peg for I, T
/// and G), the two recipes' moves in two columns, and the summary. Trailing spaces
/// are trimmed.
///
/// # Examples
/// ```
/// use hanoigame::recipe::{compare, format_comparison};
/// use hanoigame::Recipe;
/// let a: Recipe = Recipe::new("a", 2, vec![(1, 2), (1, 3), (2, 3)]);
/// let b: Recipe = Recipe::new("b", 2, vec![(2, 3), (2, 1), (3, 2)]).with_pegs(2, 1);
/// let lines: Vec<String> = format_comparison(&compare(&a, &b).unwrap());
/// assert_eq!(
///     lines,
///     [
///         "Comparing 'a' (peg 1 to peg 3) with 'b' (peg 2 to peg 1), 2 discs:",
///         "  Renaming:",
///         "    a       b",
///         "    -----   -----",
///         "    peg 1   peg 2",
///         "    peg 2   peg 3",
///         "    peg 3   peg 1",
///         "  Variables (I = initial, T = temporary, G = goal):",
///         "    a       b",
///         "    -----   -----",
///         "    I = 1   I = 2",
///         "    T = 2   T = 3",
///         "    G = 3   G = 1",
///         "  Rebinding (in the first recipe's letters):",
///         "    I -> T",
///         "    T -> G",
///         "    G -> I",
///         "  a           b",
///         "  ---------   ---------",
///         "  1: 1 -> 2   1: 2 -> 3",
///         "  2: 1 -> 3   2: 2 -> 1",
///         "  3: 2 -> 3   3: 3 -> 2  *",
///         "  1 of 3 steps differs (marked *).",
///     ]
/// );
/// ```
pub fn format_comparison(comparison: &Comparison) -> Vec<String> {
    format_comparison_segments(comparison)
        .into_iter()
        .map(|line: Vec<Segment>| -> String { line.into_iter().map(|(text, _)| text).collect() })
        .collect()
}

/// [`format_comparison`] as coloured segments, one list per line: every peg
/// number in the renaming table, the Variables table and the two move columns is
/// coloured by [`Comparison::colour_of`], as the GUIs draw them (feature-spec
/// §4.12); a text front-end on a colour terminal prints these.
///
/// # Examples
/// ```
/// use hanoigame::recipe::{compare, format_comparison_segments, Segment};
/// use hanoigame::Recipe;
/// let a: Recipe = Recipe::new("a", 2, vec![(1, 2), (1, 3), (2, 3)]);
/// let b: Recipe = Recipe::new("b", 2, vec![(2, 3), (2, 1), (3, 2)]).with_pegs(2, 1);
/// let lines: Vec<Vec<Segment>> = format_comparison_segments(&compare(&a, &b).unwrap());
/// let s = |text: &str, colour: u32| -> Segment { (text.to_string(), colour) };
/// assert_eq!(lines[5], vec![s("    ", 0), s("peg 2", 2), s("   ", 0), s("peg 3", 2)]);
/// ```
pub fn format_comparison_segments(comparison: &Comparison) -> Vec<Vec<Segment>> {
    let text = |cell: &[Segment]| -> String { cell.iter().map(|(t, _)| t.as_str()).collect() };
    let trimmed = |line: Vec<Segment>| -> Vec<Segment> {
        let mut kept: Vec<Segment> = line.into_iter().filter(|(t, _)| !t.is_empty()).collect();
        while kept.last().is_some_and(|(t, _)| t.trim_end().is_empty()) {
            kept.pop();
        }
        if let Some((t, _)) = kept.last_mut() {
            *t = t.trim_end().to_string();
        }
        kept
    };
    let names: [&str; 2] = [&comparison.first.name, &comparison.second.name];
    let columns =
        |left: Vec<Vec<Segment>>, right: Vec<Vec<Segment>>, indent: &str| -> Vec<Vec<Segment>> {
            let width_of =
                |cell: &[Segment]| -> usize { text(cell).trim_end_matches("  *").chars().count() };
            let widths: [usize; 2] = [
                left.iter()
                    .map(|c| width_of(c))
                    .chain([names[0].chars().count()])
                    .max()
                    .unwrap_or(0),
                right
                    .iter()
                    .map(|c| width_of(c))
                    .chain([names[1].chars().count()])
                    .max()
                    .unwrap_or(0),
            ];
            let mut rows: Vec<(Vec<Segment>, Vec<Segment>)> = vec![
                (
                    vec![(names[0].to_string(), 0)],
                    vec![(names[1].to_string(), 0)],
                ),
                (
                    vec![("-".repeat(widths[0]), 0)],
                    vec![("-".repeat(widths[1]), 0)],
                ),
            ];
            rows.extend(left.into_iter().zip(right));
            rows.into_iter()
                .map(|(a, b): (Vec<Segment>, Vec<Segment>)| -> Vec<Segment> {
                    let pad: usize = widths[0] - text(&a).chars().count();
                    let mut line: Vec<Segment> = vec![(indent.to_string(), 0)];
                    line.extend(a);
                    line.push((format!("{}   ", " ".repeat(pad)), 0));
                    line.extend(b);
                    trimmed(line)
                })
                .collect()
        };
    let cells = |rows: &[(Segment, Segment)], second: bool| -> Vec<Vec<Segment>> {
        rows.iter()
            .map(|(left, right)| vec![if second { right.clone() } else { left.clone() }])
            .collect()
    };
    let renaming: Vec<(Segment, Segment)> = renaming_rows(comparison);
    let bindings: Vec<(Segment, Segment)> = binding_rows(comparison);
    let first_column: Vec<Vec<Segment>> = comparison_list_segments(comparison, false)
        .into_iter()
        .map(|row: Vec<Segment>| -> Vec<Segment> {
            row.into_iter()
                .filter(|(t, c)| !(t == "  *" && *c == 0))
                .collect()
        })
        .collect();
    let mut lines: Vec<Vec<Segment>> = vec![
        vec![(comparison_heading(comparison), 0)],
        vec![("  Renaming:".to_string(), 0)],
    ];
    lines.extend(columns(
        cells(&renaming, false),
        cells(&renaming, true),
        "    ",
    ));
    lines.push(vec![(format!("  Variables ({ROLE_LEGEND}):"), 0)]);
    lines.extend(columns(
        cells(&bindings, false),
        cells(&bindings, true),
        "    ",
    ));
    lines.push(vec![(format!("  {REBINDING_HEADING}:"), 0)]);
    lines.extend(rebinding_rows(comparison).into_iter().map(
        |(from, to): (Segment, Segment)| -> Vec<Segment> {
            vec![("    ".to_string(), 0), from, (" -> ".to_string(), 0), to]
        },
    ));
    lines.extend(columns(
        first_column,
        comparison_list_segments(comparison, true),
        "  ",
    ));
    lines.push(vec![(format!("  {}", comparison_summary(comparison)), 0)]);
    lines
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::model::HanoiGame;

    // Ported from python/tests/test_recipe.py (the GameSession-dependent
    // teaching-lines test lives in engine.rs).

    /// Apply user-typed (label, label) moves, recording each in default space —
    /// the translation the front-end does (the Python test's `_play_labeled`).
    fn play_labeled(
        game: &mut HanoiGame,
        labelling: Labelling,
        moves: &[(u32, u32)],
        rec: &mut Recorder,
    ) {
        for &(from_label, to_label) in moves {
            let (fp, tp) = labels_to_towers(labelling, from_label, to_label).expect("legal label");
            game.apply_move(Move::new(fp, tp)).expect("legal move");
            rec.record((fp + 1) as u32, (tp + 1) as u32);
        }
    }

    // rebinding / rebound_moves single-case identity-vs-relabel and the Recorder
    // round-trip are doctests on those items now; the format/table/apply/replay
    // tests below keep the multi-column and multi-step coverage.

    #[test]
    fn format_rebinding_default_vs_relabelled() {
        assert!(format_rebinding(Labelling::OneTwoThree).is_empty());
        let joined = format_rebinding(Labelling::OneThreeTwo).join("\n");
        assert!(joined.contains("label 2 -> peg 3"));
        assert!(joined.contains("label 3 -> peg 2"));
    }

    #[test]
    fn format_rebinding_table_panels() {
        let moves = [(1, 2), (1, 3), (2, 3)];
        assert!(
            format_rebinding_table(&moves, Labelling::OneTwoThree, "Recipe (its labels)")
                .is_empty()
        );
        let joined = format_rebinding_table(&moves, Labelling::OneThreeTwo, "Recipe (its labels)")
            .join("\n");
        assert!(joined.contains("Recipe (its labels)"));
        assert!(joined.contains("Rebinding"));
        assert!(joined.contains("Rebound (pegs)"));
        assert!(joined.contains("1: 1 -> 2"));
        assert!(joined.contains("label 2 -> peg 3"));
        assert!(joined.contains("1: 1 -> 3"));

        let joined2 =
            format_rebinding_table(&[(2, 3)], Labelling::OneThreeTwo, "Move (your labels)")
                .join("\n");
        assert!(joined2.contains("Move (your labels)"));
        assert!(joined2.contains("1: 2 -> 3"));
        assert!(joined2.contains("1: 3 -> 2"));
    }

    #[test]
    fn registry_save_get_names() {
        let mut reg = RecipeRegistry::new();
        reg.save(Recipe::new("foo", 2, vec![(1, 3)]));
        assert!(reg.get("foo").is_some());
        assert!(reg.get("bar").is_none());
        assert_eq!(reg.names(), vec!["foo".to_string()]);
        assert!(reg.contains("foo"));
        assert_eq!(reg.len(), 1);

        reg.save(Recipe::new("foo", 3, vec![(1, 2)]));
        assert_eq!(reg.get("foo").unwrap().default_moves, vec![(1, 2)]);
        assert_eq!(reg.len(), 1);

        reg.save(Recipe::new("zebra", 2, vec![]));
        reg.save(Recipe::new("alpha", 2, vec![]));
        assert_eq!(
            reg.names(),
            vec!["alpha".to_string(), "foo".to_string(), "zebra".to_string()]
        );
    }

    #[test]
    fn apply_same_labelling_wins() {
        let mut g = HanoiGame::new(2);
        let mut rec = Recorder::new();
        play_labeled(
            &mut g,
            Labelling::OneTwoThree,
            &[(1, 2), (1, 3), (2, 3)],
            &mut rec,
        );
        assert!(g.check_win_condition());
        let recipe = rec.to_recipe("solve2", 2);

        let mut g2 = HanoiGame::new(2);
        let results = apply(&recipe, &mut g2, Labelling::OneTwoThree);
        assert!(results.iter().all(StepResult::ok));
        assert_eq!(g2.towers, [vec![], vec![], vec![2, 1]]);
        assert_eq!(g2.current_moves, 3);
    }

    #[test]
    fn recipe_normalises_to_default_space_at_save_time() {
        let mut g = HanoiGame::new(2);
        let mut rec = Recorder::new();
        play_labeled(
            &mut g,
            Labelling::OneThreeTwo,
            &[(1, 2), (1, 3), (2, 3)],
            &mut rec,
        );
        assert_eq!(g.towers, [vec![], vec![2, 1], vec![]]);

        let recipe = rec.to_recipe("solve-from-relabel", 2);
        assert_eq!(recipe.default_moves, vec![(1, 3), (1, 2), (3, 2)]);

        let mut g2 = HanoiGame::new(2);
        let results = apply(&recipe, &mut g2, Labelling::OneTwoThree);
        assert!(results.iter().all(StepResult::ok));
        let pegs: Vec<(Option<usize>, Option<usize>)> =
            results.iter().map(|r| (r.from_peg, r.to_peg)).collect();
        assert_eq!(
            pegs,
            vec![(Some(0), Some(2)), (Some(0), Some(1)), (Some(2), Some(1))]
        );
        assert_eq!(g2.towers, [vec![], vec![2, 1], vec![]]);
    }

    #[test]
    fn apply_through_relabel_solves_subproblem() {
        // Bill's worked example.
        let mut g2 = HanoiGame::new(2);
        let mut rec = Recorder::new();
        play_labeled(
            &mut g2,
            Labelling::OneTwoThree,
            &[(1, 2), (1, 3), (2, 3)],
            &mut rec,
        );
        assert!(g2.check_win_condition());
        let recipe = rec.to_recipe("solve-2-from-1-to-3", 2);

        let mut g3 = HanoiGame::new(3);
        assert_eq!(g3.towers, [vec![3, 2, 1], vec![], vec![]]);
        let results = apply(&recipe, &mut g3, Labelling::OneThreeTwo);
        assert!(results.iter().all(StepResult::ok));
        assert_eq!(g3.towers, [vec![3], vec![2, 1], vec![]]);
        assert_eq!(g3.current_moves, 3);
    }

    #[test]
    fn apply_stops_with_explanation_on_illegal_move() {
        let mut g2 = HanoiGame::new(2);
        let mut rec = Recorder::new();
        play_labeled(
            &mut g2,
            Labelling::OneTwoThree,
            &[(1, 2), (1, 3), (2, 3)],
            &mut rec,
        );
        let recipe = rec.to_recipe("r", 2);

        let mut g1 = HanoiGame::new(1);
        let results = apply(&recipe, &mut g1, Labelling::OneTwoThree);
        assert_eq!(results.len(), 2);
        assert!(results[0].ok());
        let err = results[1].error.as_ref().unwrap();
        assert!(err.contains("is empty"), "got {err:?}");
    }

    #[test]
    fn apply_reports_larger_on_smaller() {
        let mut g3 = HanoiGame::new(3);
        g3.apply_move(Move::new(0, 2)).unwrap(); // disc 1 to peg 3
        let recipe = Recipe::new("bad", 3, vec![(1, 3)]);
        let results = apply(&recipe, &mut g3, Labelling::OneTwoThree);
        assert_eq!(results.len(), 1);
        let err = results[0].error.as_ref().unwrap();
        assert!(err.contains("larger on smaller"), "got {err:?}");
    }

    #[test]
    fn replay_is_lazy_step_mode() {
        let mut g2 = HanoiGame::new(2);
        let mut rec = Recorder::new();
        play_labeled(
            &mut g2,
            Labelling::OneTwoThree,
            &[(1, 2), (1, 3), (2, 3)],
            &mut rec,
        );
        let recipe = rec.to_recipe("r", 2);

        let mut target = HanoiGame::new(2);
        let mut replay = Replay::new(&recipe, Labelling::OneTwoThree);
        replay.step(&mut target);
        assert_eq!(target.towers, [vec![2], vec![1], vec![]]);
        replay.step(&mut target);
        assert_eq!(target.towers, [vec![], vec![1], vec![2]]);
        replay.step(&mut target);
        assert_eq!(target.towers, [vec![], vec![], vec![2, 1]]);
    }
}
