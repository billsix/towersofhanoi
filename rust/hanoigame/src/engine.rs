// Copyright (c) 2025-2026 William Emerison Six
// SPDX-License-Identifier: GPL-2.0-or-later

//! Front-end-agnostic game session and command dispatcher.
//!
//! [`GameSession`] owns one in-progress game (board state, current labelling,
//! move recorder) plus a reference to the cross-game [`RecipeRegistry`].
//! [`GameSession::dispatch`] turns any parsed [`Command`] into a
//! [`DispatchResult`] with display lines and a quit flag, so the CLI, TUI, and
//! GUI front-ends behave identically. (Rust port of
//! `python/src/hanoigame/engine.py`, kept in sync.)
//!
//! Port note: the registry is shared, mutable, cross-game state. Python stores
//! it on the session; Rust models that as a `&mut RecipeRegistry` borrowed for
//! the life of the session (only one game is active at a time — a new game
//! takes a fresh session over the same registry once the old one is dropped).

use crate::commands::{py_repr, py_tuple, Command, HELP_TEXT};
use crate::model::{HanoiGame, Move, PegChoiceError};
use crate::presenter::{
    change_labels_on_pegs, default_recipe_name, format_move_tally, labelling_for, labels_to_towers,
    Labelling, Segment,
};
use crate::recipe::{
    apply, compare, format_comparison_segments, format_rebinding_table, replay_default_moves,
    Recipe, RecipeRegistry, Recorder, StepResult,
};

/// The fallout from [`GameSession::dispatch`]: the front-end renders `lines` and
/// breaks its loop if `quit` is true. When `segments` is not empty it holds the
/// same lines with their peg numbers coloured (today only a comparison), for a
/// front-end that draws colour.
#[derive(Debug, Default, Clone, PartialEq, Eq)]
pub struct DispatchResult {
    /// Lines for the front-end to display.
    pub lines: Vec<String>,
    /// Whether the front-end should quit.
    pub quit: bool,
    /// The same lines as coloured segments, or empty when they have no colour.
    pub segments: Vec<Vec<Segment>>,
}

impl DispatchResult {
    /// A result carrying only display lines (not a quit).
    fn from_lines(lines: Vec<String>) -> Self {
        Self {
            lines,
            ..Self::default()
        }
    }

    /// A result carrying coloured lines, with their plain text as `lines`.
    fn from_segments(segments: Vec<Vec<Segment>>) -> Self {
        Self {
            lines: segments
                .iter()
                .map(|line: &Vec<Segment>| -> String {
                    line.iter().map(|(text, _)| text.as_str()).collect()
                })
                .collect(),
            quit: false,
            segments,
        }
    }
}

/// One in-progress game plus the cross-game recipe registry.
pub struct GameSession<'r> {
    /// The current board state.
    pub game: HanoiGame,
    /// The active peg labelling.
    pub labelling: Labelling,
    /// The move recorder (default-label space), fed on every successful move.
    pub recorder: Recorder,
    /// The shared recipe store (borrowed, not owned).
    pub registry: &'r mut RecipeRegistry,
}

impl<'r> GameSession<'r> {
    /// Start a fresh game under the default labelling over `registry`.
    pub fn new(num_disks: u32, registry: &'r mut RecipeRegistry) -> Self {
        Self {
            game: HanoiGame::new(num_disks),
            labelling: Labelling::OneTwoThree,
            recorder: Recorder::new(),
            registry,
        }
    }

    /// Start a fresh game whose discs start on `start_peg` and are won on
    /// `goal_peg` (0-indexed, different), under the default labelling.
    pub fn with_pegs(
        num_disks: u32,
        registry: &'r mut RecipeRegistry,
        start_peg: usize,
        goal_peg: usize,
    ) -> Result<Self, PegChoiceError> {
        Ok(Self {
            game: HanoiGame::with_pegs(num_disks, start_peg, goal_peg)?,
            labelling: Labelling::OneTwoThree,
            recorder: Recorder::new(),
            registry,
        })
    }

    /// The 0-indexed peg this game's discs started on.
    pub fn start_peg(&self) -> usize {
        self.game.start_peg
    }

    /// The 0-indexed peg this game is won on.
    pub fn goal_peg(&self) -> usize {
        self.game.goal_peg
    }

    /// The default name for saving this game's solution (feature-spec §4.5):
    /// its disk count and its 1-indexed start and goal pegs.
    ///
    /// # Examples
    /// ```
    /// use hanoigame::{GameSession, RecipeRegistry};
    /// let mut registry: RecipeRegistry = RecipeRegistry::new();
    /// assert_eq!(GameSession::new(2, &mut registry).default_recipe_name(), "solve-2-1to3");
    /// let centre: GameSession = GameSession::with_pegs(3, &mut registry, 1, 2).unwrap();
    /// assert_eq!(centre.default_recipe_name(), "solve-3-2to3");
    /// ```
    pub fn default_recipe_name(&self) -> String {
        default_recipe_name(
            self.num_disks() as usize,
            self.start_peg() as u32 + 1,
            self.goal_peg() as u32 + 1,
        )
    }

    // --- Read-only helpers --------------------------------------------------

    /// The number of discs the current game started with.
    pub fn num_disks(&self) -> u32 {
        self.game.num_disks
    }

    /// How many moves have been made in the current game.
    pub fn current_moves(&self) -> u32 {
        self.game.current_moves
    }

    /// Whether the current game has been solved.
    pub fn is_won(&self) -> bool {
        self.game.check_win_condition()
    }

    /// The optimal move count for this game (`2^n - 1`).
    pub fn min_moves(&self) -> u64 {
        (1u64 << self.num_disks()) - 1
    }

    /// The board as it was after the first `count` moves of this game (for
    /// reviewing the move history); the session itself is unchanged.
    ///
    /// # Examples
    /// ```
    /// use hanoigame::{Command, GameSession, RecipeRegistry};
    /// let mut registry: RecipeRegistry = RecipeRegistry::new();
    /// let mut session: GameSession = GameSession::new(2, &mut registry);
    /// for (from, to) in [(1, 2), (1, 3), (2, 3)] {
    ///     session.dispatch(&Command::Move { from_label: from, to_label: to });
    /// }
    /// assert_eq!(session.state_after(1).towers, [vec![2], vec![1], vec![]]);
    /// ```
    pub fn state_after(&self, count: usize) -> HanoiGame {
        let count: usize = count.min(self.recorder.default_moves.len());
        replay_default_moves(
            self.num_disks(),
            self.start_peg(),
            self.goal_peg(),
            &self.recorder.default_moves[..count],
        )
        .expect("the recorder only holds moves that were legal when made")
    }

    /// Continue this game from move `count`: the board and the move history go
    /// back to their state after the first `count` moves (a later win is undone).
    ///
    /// # Examples
    /// ```
    /// use hanoigame::{Command, GameSession, RecipeRegistry};
    /// let mut registry: RecipeRegistry = RecipeRegistry::new();
    /// let mut session: GameSession = GameSession::new(1, &mut registry);
    /// session.dispatch(&Command::Move { from_label: 1, to_label: 3 });
    /// assert!(session.is_won());
    /// session.truncate_to(0);
    /// assert!(!session.is_won());
    /// assert!(session.recorder.default_moves.is_empty());
    /// ```
    pub fn truncate_to(&mut self, count: usize) {
        self.game = self.state_after(count);
        self.recorder.truncate(count);
    }

    /// A sorted `Valid moves: a -> b, ...` line in the current labels.
    pub fn valid_moves_str(&self) -> String {
        let mut pairs: Vec<String> = self
            .game
            .move_options()
            .iter()
            .map(|mv| {
                // The move in the current labels: from-label -> to-label.
                format!(
                    "{} -> {}",
                    change_labels_on_pegs(self.labelling, mv.from_peg) + 1,
                    change_labels_on_pegs(self.labelling, mv.to_peg) + 1
                )
            })
            .collect();
        pairs.sort();
        if pairs.is_empty() {
            "No valid moves.".to_string()
        } else {
            format!("Valid moves: {}", pairs.join(", "))
        }
    }

    /// Extra teaching lines a text front-end prints after a plain move: the
    /// three-column rebinding table, but only for a `Move` that actually
    /// happened (dispatch produced no lines) and only under a non-default
    /// labelling. Empty otherwise.
    pub fn move_teaching_lines(&self, cmd: &Command, result: &DispatchResult) -> Vec<String> {
        match cmd {
            Command::Move {
                from_label,
                to_label,
            } if result.lines.is_empty() => format_rebinding_table(
                &[(*from_label, *to_label)],
                self.labelling,
                "Move (your labels)",
            ),
            _ => Vec::new(),
        }
    }

    /// Save the current move sequence under `name`; returns a one-line
    /// confirmation. The caller must not call this mid-game. The recipe
    /// records the game's start and goal pegs (1-indexed).
    pub fn save_recipe(&mut self, name: &str) -> String {
        let overwrote: bool = self.registry.contains(name);
        let recipe: Recipe = self
            .recorder
            .to_recipe(name, self.num_disks())
            .with_pegs(self.start_peg() as u32 + 1, self.goal_peg() as u32 + 1);
        self.registry.save(recipe);
        if overwrote {
            format!("Overwrote recipe {}.", py_repr(&name))
        } else {
            format!("Saved recipe {}.", py_repr(&name))
        }
    }

    // --- Dispatch -----------------------------------------------------------

    /// Route a parsed command to its handler.
    pub fn dispatch(&mut self, cmd: &Command) -> DispatchResult {
        match cmd {
            Command::Move {
                from_label,
                to_label,
            } => DispatchResult::from_lines(self.handle_move(*from_label, *to_label)),
            Command::Relabel(labels) => DispatchResult::from_lines(self.handle_relabel(*labels)),
            Command::Apply(name) => DispatchResult::from_lines(self.handle_apply(name)),
            Command::Show(name) => DispatchResult::from_lines(self.handle_show(name)),
            Command::Compare(names) => DispatchResult::from_segments(self.handle_compare(names)),
            Command::List => DispatchResult::from_lines(self.handle_list()),
            Command::History => DispatchResult::from_lines(self.handle_history()),
            Command::Save(_) => DispatchResult::from_lines(vec![
                "Save only works after winning a game. Keep playing — you'll be \
                 prompted to name the recipe when you finish."
                    .to_string(),
            ]),
            Command::Help => {
                DispatchResult::from_lines(HELP_TEXT.lines().map(str::to_string).collect())
            }
            Command::Quit => DispatchResult {
                quit: true,
                ..DispatchResult::default()
            },
            Command::Empty => DispatchResult::default(),
            Command::Error(message) => DispatchResult::from_lines(vec![message.clone()]),
        }
    }

    // --- Per-command handlers -----------------------------------------------

    fn handle_move(&mut self, from_label: u32, to_label: u32) -> Vec<String> {
        let Some((fp, tp)) = labels_to_towers(self.labelling, from_label, to_label) else {
            return vec![format!("Label out of range: {from_label}, {to_label}.")];
        };
        if self.game.is_valid_move(fp, tp) {
            self.game
                .apply_move(Move::new(fp, tp))
                .expect("move validated by is_valid_move just above");
            // Recipes store moves in default-label space (= physical + 1).
            self.recorder.record((fp + 1) as u32, (tp + 1) as u32);
            return Vec::new();
        }
        if self.game.towers[fp].is_empty() {
            return vec![format!("Peg {from_label} is empty — nothing to move.")];
        }
        if let Some(&to_top) = self.game.towers[tp].last() {
            let from_top = *self.game.towers[fp].last().expect("non-empty checked");
            if from_top > to_top {
                return vec![format!(
                    "Can't put disc {from_top} on disc {to_top} — larger on smaller."
                )];
            }
        }
        vec!["Invalid move.".to_string()]
    }

    fn handle_relabel(&mut self, labels: [u32; 3]) -> Vec<String> {
        let Some(new_labelling) = labelling_for(&labels) else {
            return vec![format!("No labelling matches {}.", py_tuple(&labels))];
        };
        self.labelling = new_labelling;
        let [a, b, c] = labels;
        vec![format!(
            "Relabelled: physical pegs 1,2,3 now show as {a},{b},{c}."
        )]
    }

    fn handle_apply(&mut self, name: &str) -> Vec<String> {
        let Some(recipe) = self.registry.get(name).cloned() else {
            return vec![format!(
                "No recipe named {}. Try 'list' to see saved recipes.",
                py_repr(name)
            )];
        };
        let mut lines: Vec<String> = vec![format!(
            "Applying recipe {} ({} moves):",
            py_repr(&recipe.name),
            recipe.default_moves.len()
        )];
        let table: Vec<String> =
            format_rebinding_table(&recipe.default_moves, self.labelling, "Recipe (its labels)");
        let show_table: bool = !table.is_empty();
        if show_table {
            lines.push(String::new());
            lines.extend(table);
            lines.push(String::new());
        }
        let results: Vec<StepResult> = apply(&recipe, &mut self.game, self.labelling);
        for (i, result) in results.iter().enumerate() {
            let step: usize = i + 1;
            if result.ok() {
                // When the three-panel table is shown it already lists every
                // recipe move (left) and its rebound physical move (right), so
                // a per-step log just repeats the right column -- omit it under
                // a relabelling, keep it otherwise (feature-spec §4.8). The move
                // is recorded either way (the running tally depends on it).
                if !show_table {
                    lines.push(format!(
                        "  step {step}: {} -> {}",
                        result.from_label, result.to_label
                    ));
                }
                // Record the step in default labels: the physical pegs, 1-based.
                self.recorder.record(
                    (result.from_peg.expect("a successful step carries pegs") + 1) as u32,
                    (result.to_peg.expect("a successful step carries pegs") + 1) as u32,
                );
            } else {
                lines.push(format!(
                    "  step {step}: stopped — {}",
                    result.error.as_deref().unwrap_or("")
                ));
                return lines;
            }
        }
        lines.push("Done.".to_string());
        lines
    }

    fn handle_show(&self, name: &str) -> Vec<String> {
        let Some(recipe) = self.registry.get(name) else {
            return vec![format!(
                "No recipe named {}. Try 'list' to see saved recipes.",
                py_repr(name)
            )];
        };
        let n: usize = recipe.default_moves.len();
        let mut lines: Vec<String> = vec![format!(
            "Recipe {} ({} discs, peg {} to peg {}, {n} move{plural}):",
            py_repr(&recipe.name),
            recipe.disk_count,
            recipe.start_peg,
            recipe.goal_peg,
            plural = if n == 1 { "" } else { "s" }
        )];
        for (i, &(a, b)) in recipe.default_moves.iter().enumerate() {
            lines.push(format!("  step {}: {a} -> {b}", i + 1));
        }
        lines
    }

    /// Split the words after `compare` into two saved recipe names: every split
    /// at a space is tried (a name may hold spaces), and the first whose halves
    /// both name saved recipes wins. `None` when no split does.
    pub fn split_compare_names(&self, names: &str) -> Option<(String, String)> {
        let words: Vec<&str> = names.split_whitespace().collect();
        (1..words.len()).find_map(|i| {
            let first: String = words[..i].join(" ");
            let second: String = words[i..].join(" ");
            (self.registry.contains(&first) && self.registry.contains(&second))
                .then_some((first, second))
        })
    }

    fn handle_compare(&self, names: &str) -> Vec<Vec<Segment>> {
        let Some((first, second)) = self.split_compare_names(names) else {
            return vec![vec![(
                format!(
                    "No two saved recipes are named in {}. Try 'list' to see saved recipes.",
                    py_repr(names)
                ),
                0,
            )]];
        };
        match (self.registry.get(&first), self.registry.get(&second)) {
            (Some(a), Some(b)) => match compare(a, b) {
                Ok(comparison) => format_comparison_segments(&comparison),
                Err(refusal) => vec![vec![(refusal.to_string(), 0)]],
            },
            // split_compare_names checked that both names are saved.
            _ => Vec::new(),
        }
    }

    fn handle_list(&self) -> Vec<String> {
        if self.registry.is_empty() {
            return vec!["No recipes saved yet.".to_string()];
        }
        let names: Vec<String> = self.registry.names();
        let width: usize = names.iter().map(String::len).max().unwrap_or(0);
        let mut lines: Vec<String> = vec!["Saved recipes:".to_string()];
        for name in &names {
            let recipe: &Recipe = self.registry.get(name).expect("name came from names()");
            lines.push(format!(
                "  {name:<width$}  ({} discs, peg {} to peg {}, {} moves)",
                recipe.disk_count,
                recipe.start_peg,
                recipe.goal_peg,
                recipe.default_moves.len()
            ));
        }
        lines
    }

    /// The running move history: a header with the live count vs the optimal
    /// 2^N-1, then the numbered default-space (physical 1-2-3) move tally --
    /// every move this game, resetting with a new game. The text-UI form of the
    /// always-visible Tier-1 history (feature-spec §4.11, §6.1).
    fn handle_history(&self) -> Vec<String> {
        let moves: &[(u32, u32)] = &self.recorder.default_moves;
        let count: usize = moves.len();
        let mut lines: Vec<String> = vec![format!(
            "History — {count} {noun} (optimal {}, default 1-2-3 labels):",
            self.min_moves(),
            noun = if count == 1 { "move" } else { "moves" }
        )];
        let tally: Vec<String> = format_move_tally(moves);
        if tally.is_empty() {
            lines.push("  (no moves yet)".to_string());
        } else {
            lines.extend(tally);
        }
        lines
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    // Ported from python/tests/test_recipe.py's GameSession-dependent test.

    #[test]
    fn move_teaching_lines_only_for_a_relabelled_successful_move() {
        let mut reg = RecipeRegistry::new();

        // Default labelling: a move gets no teaching table.
        {
            let mut s = GameSession::new(3, &mut reg);
            let cmd = Command::Move {
                from_label: 1,
                to_label: 2,
            };
            let r = s.dispatch(&cmd);
            assert_eq!(s.move_teaching_lines(&cmd, &r), Vec::<String>::new());
        }

        // Relabelled + a legal move: the three-column table, headed "Move ...".
        {
            let mut s = GameSession::new(3, &mut reg);
            s.dispatch(&Command::Relabel([1, 3, 2]));
            let good = Command::Move {
                from_label: 1,
                to_label: 2,
            };
            let r = s.dispatch(&good);
            let lines = s.move_teaching_lines(&good, &r);
            assert!(lines.iter().any(|ln| ln.contains("Move (your labels)")));
        }

        // Relabelled but an illegal move (empty peg): no teaching, because
        // dispatch produced an error line.
        {
            let mut s = GameSession::new(3, &mut reg);
            s.dispatch(&Command::Relabel([1, 3, 2]));
            let bad = Command::Move {
                from_label: 2,
                to_label: 3,
            };
            let r = s.dispatch(&bad);
            assert_eq!(s.move_teaching_lines(&bad, &r), Vec::<String>::new());
        }
    }

    #[test]
    fn dispatch_basics() {
        let mut reg = RecipeRegistry::new();
        let mut s = GameSession::new(3, &mut reg);
        assert!(s.dispatch(&Command::Quit).quit);
        assert!(s.dispatch(&Command::Empty).lines.is_empty());
        assert_eq!(s.min_moves(), 7);
        // A legal move leaves no message; an illegal one explains.
        assert!(s
            .dispatch(&Command::Move {
                from_label: 1,
                to_label: 3
            })
            .lines
            .is_empty());
        let err = s.dispatch(&Command::Move {
            from_label: 2,
            to_label: 3,
        });
        assert_eq!(err.lines.len(), 1);
        // list is empty initially.
        assert_eq!(
            s.dispatch(&Command::List).lines,
            vec!["No recipes saved yet.".to_string()]
        );
    }
}
