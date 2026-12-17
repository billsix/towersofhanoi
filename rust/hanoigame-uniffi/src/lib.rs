// Copyright (c) 2025-2026 William Emerison Six
// SPDX-License-Identifier: GPL-2.0-or-later

//! `hanoigame-uniffi` — the `hanoigame` engine behind a UniFFI interface.
//!
//! One exported object, [`Engine`], holds a whole session (the game in progress, the
//! labelling, the move recorder and the saved recipes) and answers with plain records and
//! enums, so a Kotlin or Swift caller never sees a `hanoigame` type. The shape follows the
//! Android app's `HanoiEngine` interface
//! (`android/engine-api/src/main/kotlin/com/github/billsix/hanoi/engine/HanoiEngine.kt`),
//! whose implementation over these bindings is `android/engine-rust/`.
//!
//! All game logic and all wording come from `hanoigame`, with these exceptions, which
//! that crate does not have: the session's win bookkeeping ([`WinState`]), the typed
//! reason a move is refused ([`MoveRejection`]), the disc-count limit, and the "How to
//! play" text.
//!
//! Every number on the boundary is an `i32`, which Kotlin sees as `Int`. Pegs and labels
//! are numbered from 1.

use std::sync::{Arc, Mutex, MutexGuard, PoisonError};

use hanoigame::presenter::{
    change_labels_on_pegs, default_recipe_name, format_goal, format_move_tally,
    format_win_celebration, labels_to_towers, render, start_goal_error,
};
use hanoigame::recipe::{
    apply, binding_rows, compare, comparison_heading, comparison_list_segments, comparison_summary,
    format_comparison, format_rebinding_table, rebinding, rebinding_rows, rebound_moves,
    renamed_step_segments, renaming_rows, Segment, StepResult,
};
use hanoigame::{Command, DispatchResult, GameSession, HanoiGame, RecipeRegistry, Recorder};

uniffi::setup_scaffolding!();

/// The largest disc count whose optimal move count fits an `i32`.
const MAX_DISC_COUNT: i32 = 30;

/// The heading of the label-move panel for an applied recipe.
const RECIPE_LEFT_HEADER: &str = "Recipe (its labels)";

/// The heading of the label-move panel for a single move.
const MOVE_LEFT_HEADER: &str = "Move (your labels)";

/// The onboarding text: the goal, the two rules and the method.
const HOW_TO_PLAY_TEXT: &str = "\
Move the whole stack of discs from peg 1 to peg 3.
• Move one disc at a time — always the top disc of a peg.
• Never place a larger disc on a smaller one.

The method this teaches: solve a SMALL stack, then RELABEL the pegs to
reuse that solution for a bigger stack — \"solve small, relabel, replay.\"
Relabelling and saved recipes unlock after your first win.

New Game also lets you start the stack on any peg and choose any other
peg as the goal; peg 1 to peg 3 is the default. A solution from any
pegs can be saved as a recipe.";

/// A count or a peg number as the boundary carries it; saturates instead of wrapping.
fn int<T: TryInto<i32>>(value: T) -> i32 {
    value.try_into().unwrap_or(i32::MAX)
}

/// A boundary number as an index or count; a negative number becomes 0.
fn count(value: i32) -> usize {
    usize::try_from(value).unwrap_or(0)
}

/// Why an [`Engine`] call was refused.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Error)]
pub enum EngineError {
    /// A game cannot have that many discs.
    DiscCountOutOfRange {
        /// The disc count that was asked for.
        disc_count: i32,
    },
    /// The start and goal pegs are not two different pegs of 1, 2 and 3.
    PegsRefused {
        /// The reason to show the player (`presenter::start_goal_error`).
        reason: String,
    },
}

impl std::fmt::Display for EngineError {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        match self {
            EngineError::DiscCountOutOfRange { disc_count } => write!(
                f,
                "discCount must be from 1 to {MAX_DISC_COUNT}, got {disc_count}"
            ),
            EngineError::PegsRefused { reason } => {
                write!(f, "{reason}")
            }
        }
    }
}

impl std::error::Error for EngineError {}

/// One of the six ways the labels 1, 2, 3 can sit on the three physical pegs; the variant
/// names the labels worn by pegs 1, 2, 3 in that order.
#[derive(Debug, Clone, Copy, PartialEq, Eq, uniffi::Enum)]
pub enum Labelling {
    /// The default: each peg wears its own number.
    OneTwoThree,
    /// Pegs 1, 2, 3 show as 1, 3, 2.
    OneThreeTwo,
    /// Pegs 1, 2, 3 show as 2, 1, 3.
    TwoOneThree,
    /// Pegs 1, 2, 3 show as 2, 3, 1.
    TwoThreeOne,
    /// Pegs 1, 2, 3 show as 3, 1, 2.
    ThreeOneTwo,
    /// Pegs 1, 2, 3 show as 3, 2, 1.
    ThreeTwoOne,
}

impl From<hanoigame::Labelling> for Labelling {
    fn from(labelling: hanoigame::Labelling) -> Self {
        match labelling {
            hanoigame::Labelling::OneTwoThree => Labelling::OneTwoThree,
            hanoigame::Labelling::OneThreeTwo => Labelling::OneThreeTwo,
            hanoigame::Labelling::TwoOneThree => Labelling::TwoOneThree,
            hanoigame::Labelling::TwoThreeOne => Labelling::TwoThreeOne,
            hanoigame::Labelling::ThreeOneTwo => Labelling::ThreeOneTwo,
            hanoigame::Labelling::ThreeTwoOne => Labelling::ThreeTwoOne,
        }
    }
}

impl From<Labelling> for hanoigame::Labelling {
    fn from(labelling: Labelling) -> Self {
        match labelling {
            Labelling::OneTwoThree => hanoigame::Labelling::OneTwoThree,
            Labelling::OneThreeTwo => hanoigame::Labelling::OneThreeTwo,
            Labelling::TwoOneThree => hanoigame::Labelling::TwoOneThree,
            Labelling::TwoThreeOne => hanoigame::Labelling::TwoThreeOne,
            Labelling::ThreeOneTwo => hanoigame::Labelling::ThreeOneTwo,
            Labelling::ThreeTwoOne => hanoigame::Labelling::ThreeTwoOne,
        }
    }
}

/// A move of one disc between two pegs. Whether the numbers are labels or physical peg
/// numbers is stated by the field that holds the move.
#[derive(Debug, Clone, Copy, PartialEq, Eq, uniffi::Record)]
pub struct Move {
    /// The peg the top disc is taken from.
    pub from: i32,
    /// The peg the disc is placed on.
    pub to: i32,
}

impl From<&(u32, u32)> for Move {
    fn from(pair: &(u32, u32)) -> Self {
        Move {
            from: int(pair.0),
            to: int(pair.1),
        }
    }
}

/// A list of `hanoigame` move pairs as boundary moves.
fn moves_of(pairs: &[(u32, u32)]) -> Vec<Move> {
    pairs.iter().map(Move::from).collect()
}

/// One physical peg of a board.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct PegState {
    /// The peg's physical number, 1 to 3.
    pub number: i32,
    /// The label the peg wears under the board's labelling.
    pub label: i32,
    /// The sizes of the discs on the peg, bottom first.
    pub discs: Vec<i32>,
}

/// A board: where every disc is, and how the pegs are labelled.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct BoardState {
    /// The number of discs in the game.
    pub disc_count: i32,
    /// The labelling the pegs wear.
    pub labelling: Labelling,
    /// The three pegs in physical order.
    pub pegs: Vec<PegState>,
    /// How many moves led to this board.
    pub move_count: i32,
    /// The board drawn as equal-width text lines, top first.
    pub text_lines: Vec<String>,
}

/// One line of the move history.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct HistoryEntry {
    /// The move's position in the game, from 1.
    pub number: i32,
    /// The move in physical peg numbers.
    pub physical_move: Move,
    /// The display line, `<number>. <from> -> <to>`.
    pub text: String,
}

/// A saved, named sequence of moves.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct Recipe {
    /// The name it was saved under.
    pub name: String,
    /// The disc count of the game it was saved from.
    pub disc_count: i32,
    /// The moves in physical peg numbers.
    pub moves: Vec<Move>,
    /// The peg (1, 2 or 3) the game it was saved from started on.
    pub start_peg: i32,
    /// The peg (1, 2 or 3) the game it was saved from was won on; shown only, never
    /// used to remap.
    pub goal_peg: i32,
}

impl From<&hanoigame::Recipe> for Recipe {
    fn from(recipe: &hanoigame::Recipe) -> Self {
        Recipe {
            name: recipe.name.clone(),
            disc_count: int(recipe.disk_count),
            moves: moves_of(&recipe.default_moves),
            start_peg: int(recipe.start_peg),
            goal_peg: int(recipe.goal_peg),
        }
    }
}

/// The outcome of [`Engine::save_recipe`].
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct SaveResult {
    /// The recipe as saved.
    pub recipe: Recipe,
    /// Whether a recipe of that name existed and was replaced.
    pub overwrote: bool,
    /// The confirmation line.
    pub message: String,
}

/// One row of the rebinding key: a label and the physical peg wearing it.
#[derive(Debug, Clone, Copy, PartialEq, Eq, uniffi::Record)]
pub struct Binding {
    /// The label, 1 to 3.
    pub label: i32,
    /// The physical peg number the label sits on.
    pub peg: i32,
}

/// The three-panel rebinding view: moves written in labels, the label-to-peg key, and the
/// same moves on the physical pegs.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct RebindingView {
    /// The heading of the label-move panel.
    pub left_header: String,
    /// The moves in labels.
    pub label_moves: Vec<Move>,
    /// The key, one row per label 1, 2, 3.
    pub bindings: Vec<Binding>,
    /// The moves in physical peg numbers, lined up with `label_moves`.
    pub rebound_moves: Vec<Move>,
    /// The three panels as aligned text columns.
    pub text_lines: Vec<String>,
}

/// Whether the current game is won.
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Enum)]
pub enum WinState {
    /// At least one disc is not yet on peg 3.
    InProgress,
    /// Every disc is on peg 3.
    Won {
        /// How many moves the game has taken.
        move_count: i32,
        /// The fewest moves possible.
        optimal_move_count: i32,
        /// Whether this is the first win since the engine was created.
        first_win_of_session: bool,
        /// The congratulation lines.
        celebration_lines: Vec<String>,
    },
}

/// Why a move was refused.
#[derive(Debug, Clone, Copy, PartialEq, Eq, uniffi::Enum)]
pub enum MoveRejection {
    /// A label is not 1, 2 or 3.
    LabelOutOfRange,
    /// The from-label and the to-label are the same.
    SamePeg,
    /// The from-peg holds no disc.
    SourceEmpty,
    /// The disc would land on a smaller one.
    LargerOnSmaller,
}

/// The outcome of [`Engine::make_move`].
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Enum)]
pub enum MoveResult {
    /// The move was made and recorded.
    Moved {
        /// The move in physical peg numbers.
        physical_move: Move,
        /// How the labels mapped onto the pegs; absent under the default labelling.
        rebinding: Option<RebindingView>,
        /// The win state after the move.
        win_state: WinState,
    },
    /// The move was refused and the game is unchanged.
    Rejected {
        /// Which rule refused it.
        reason: MoveRejection,
        /// The sentence to show the player.
        message: String,
    },
}

/// The outcome of [`Engine::apply_recipe`].
// The variants differ in size, but a value lives only until it is serialised for the
// caller, and a UniFFI enum field cannot be boxed.
#[allow(clippy::large_enum_variant)]
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Enum)]
pub enum ApplyResult {
    /// No recipe has that name; the game is unchanged.
    NotFound {
        /// The name that was asked for.
        name: String,
        /// The text log.
        lines: Vec<String>,
    },
    /// The recipe was replayed, wholly or up to its first illegal move.
    Applied {
        /// The recipe that was applied.
        recipe: Recipe,
        /// The view of the whole recipe; absent under the default labelling.
        rebinding: Option<RebindingView>,
        /// The moves that were made, in physical peg numbers.
        applied_moves: Vec<Move>,
        /// Why the replay stopped early; absent when every move was made.
        stopped_message: Option<String>,
        /// The text log.
        lines: Vec<String>,
        /// The win state after the replay.
        win_state: WinState,
    },
}

/// One piece of a comparison line (feature-spec §4.12).
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct ComparisonSegment {
    /// The text of the piece.
    pub text: String,
    /// The colour label (1, 2 or 3) it is drawn in, or 0 for the default colour.
    pub colour_label: i32,
}

/// A [`Segment`] across the boundary.
fn ffi_segment((text, label): Segment) -> ComparisonSegment {
    ComparisonSegment {
        text,
        colour_label: i32::try_from(label).unwrap_or(0),
    }
}

/// The outcome of [`Engine::compare_recipes`].
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Enum)]
pub enum CompareResult {
    /// No recipe has that name.
    NotFound {
        /// The name that was asked for.
        name: String,
        /// The message line.
        lines: Vec<String>,
    },
    /// The two recipes have different disc counts.
    Refused {
        /// The message line.
        lines: Vec<String>,
    },
    /// The two recipes side by side under the peg renaming.
    Compared {
        /// `renaming[p - 1]` is the peg that peg `p` of the first recipe becomes.
        renaming: Vec<i32>,
        /// The line naming both recipes, their pegs and the disc count.
        heading: String,
        /// The renaming as a table: one row per peg of the first recipe, two
        /// segments each (`peg p`, and the peg it becomes, in the colour of `p`'s
        /// role).
        renaming_rows: Vec<Vec<ComparisonSegment>>,
        /// The roles I, T and G as variables: one row per role, two segments
        /// each (`I = <peg>` for each recipe, in the role's colour).
        binding_rows: Vec<Vec<ComparisonSegment>>,
        /// The renaming in the first recipe's letters: one row per role, two
        /// segments each (the role, and the role of the peg it becomes, each in
        /// its role's colour).
        rebinding_rows: Vec<Vec<ComparisonSegment>>,
        /// The first recipe's moves, one row per step (`<step>: <from> -> <to>`,
        /// empty past its end), as coloured segments.
        first_moves: Vec<Vec<ComparisonSegment>>,
        /// The second recipe's moves, one row per step, as coloured segments; a
        /// step whose moves differ under the renaming ends in `  *`.
        second_moves: Vec<Vec<ComparisonSegment>>,
        /// Each step renamed beside the second recipe's move, as coloured
        /// segments: the line shown under the lists for the selected step.
        steps: Vec<Vec<ComparisonSegment>>,
        /// The line counting the steps that differ.
        summary: String,
        /// How many steps differ.
        differing: i32,
        /// The comparison as plain text lines.
        lines: Vec<String>,
    },
}

/// The outcome of [`Engine::run_command`].
#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct CommandResult {
    /// The command's output lines.
    pub lines: Vec<String>,
    /// The rebinding table of a successful move under a non-default labelling.
    pub teaching_lines: Vec<String>,
    /// Whether the command asked to leave the game.
    pub quit: bool,
}

/// Everything one session holds.
///
/// `hanoigame::GameSession` borrows its registry, so it cannot be stored beside the
/// registry it borrows; the parts are kept here and a session is assembled around them
/// for the length of one call ([`Session::with_game_session`]).
struct Session {
    game: HanoiGame,
    labelling: hanoigame::Labelling,
    recorder: Recorder,
    registry: RecipeRegistry,
    /// Whether the current win is the session's first; `None` while the game is not won.
    current_win_is_first: Option<bool>,
    has_won_this_session: bool,
}

impl Session {
    /// A session with a fresh game of `disc_count` discs and no recipes.
    fn new(disc_count: u32) -> Self {
        Session {
            game: HanoiGame::new(disc_count),
            labelling: hanoigame::Labelling::OneTwoThree,
            recorder: Recorder::new(),
            registry: RecipeRegistry::new(),
            current_win_is_first: None,
            has_won_this_session: false,
        }
    }

    /// Runs `action` on a `GameSession` made of this session's parts, puts the parts
    /// back, and brings the win bookkeeping in step with the board.
    fn with_game_session<T>(&mut self, action: impl FnOnce(&mut GameSession<'_>) -> T) -> T {
        let mut session: GameSession<'_> = GameSession {
            game: std::mem::replace(&mut self.game, HanoiGame::new(0)),
            labelling: self.labelling,
            recorder: std::mem::take(&mut self.recorder),
            registry: &mut self.registry,
        };
        let outcome: T = action(&mut session);
        let GameSession {
            game,
            labelling,
            recorder,
            registry: _,
        } = session;
        self.game = game;
        self.labelling = labelling;
        self.recorder = recorder;
        self.note_win_state();
        outcome
    }

    /// A game that has just become won is marked as the session's first win or not, and
    /// a game that is no longer won forgets its mark.
    fn note_win_state(&mut self) {
        if !self.game.check_win_condition() {
            self.current_win_is_first = None;
        } else if self.current_win_is_first.is_none() {
            self.current_win_is_first = Some(!self.has_won_this_session);
            self.has_won_this_session = true;
        }
    }

    /// The fewest moves that solve the current game.
    fn optimal_move_count(&self) -> u64 {
        (1u64 << self.game.num_disks) - 1
    }

    fn win_state(&self) -> WinState {
        let Some(first_win) = self.current_win_is_first else {
            return WinState::InProgress;
        };
        let moves: u64 = u64::from(self.game.current_moves);
        let optimal: u64 = self.optimal_move_count();
        WinState::Won {
            move_count: int(moves),
            optimal_move_count: int(optimal),
            first_win_of_session: first_win,
            celebration_lines: format_win_celebration(
                self.game.num_disks as usize,
                moves,
                optimal,
                first_win,
            ),
        }
    }

    /// `game` as a board under the current labelling.
    fn board_of(&self, game: &HanoiGame) -> BoardState {
        BoardState {
            disc_count: int(game.num_disks),
            labelling: self.labelling.into(),
            pegs: game
                .towers
                .iter()
                .enumerate()
                .map(|(tower_index, discs)| PegState {
                    number: int(tower_index + 1),
                    label: int(change_labels_on_pegs(self.labelling, tower_index) + 1),
                    discs: discs.iter().map(|&size| int(size)).collect(),
                })
                .collect(),
            move_count: int(game.current_moves),
            text_lines: render(game, self.labelling),
        }
    }

    /// The three-panel view of `label_moves` under the current labelling; `None` under
    /// the default labelling.
    fn rebinding_view(
        &self,
        label_moves: &[(u32, u32)],
        left_header: &str,
    ) -> Option<RebindingView> {
        if self.labelling == hanoigame::Labelling::OneTwoThree {
            return None;
        }
        Some(RebindingView {
            left_header: left_header.to_string(),
            label_moves: moves_of(label_moves),
            bindings: rebinding(self.labelling)
                .iter()
                .map(|&(label, peg)| Binding {
                    label: int(label),
                    peg: int(peg),
                })
                .collect(),
            rebound_moves: moves_of(&rebound_moves(label_moves, self.labelling)),
            text_lines: format_rebinding_table(label_moves, self.labelling, left_header),
        })
    }

    /// The legal moves in the current labels, sorted by from-label then to-label.
    fn valid_moves(&self) -> Vec<Move> {
        let mut moves: Vec<Move> = self
            .game
            .move_options()
            .iter()
            .map(|towers| Move {
                from: int(change_labels_on_pegs(self.labelling, towers.from_peg) + 1),
                to: int(change_labels_on_pegs(self.labelling, towers.to_peg) + 1),
            })
            .collect();
        moves.sort_by_key(|label_move| (label_move.from, label_move.to));
        moves
    }

    fn make_move(&mut self, from_label: i32, to_label: i32) -> MoveResult {
        let labels: (Result<u32, _>, Result<u32, _>) =
            (u32::try_from(from_label), u32::try_from(to_label));
        let (from, to): (u32, u32) = match labels {
            (Ok(from), Ok(to)) if (1..=3).contains(&from) && (1..=3).contains(&to) => (from, to),
            _ => {
                return MoveResult::Rejected {
                    reason: MoveRejection::LabelOutOfRange,
                    message: format!(
                        "move labels must be 1, 2, or 3 — got {from_label} and {to_label}"
                    ),
                }
            }
        };
        if from == to {
            return MoveResult::Rejected {
                reason: MoveRejection::SamePeg,
                message: format!("can't move from peg {from} to itself"),
            };
        }
        let Some((from_peg, to_peg)) = labels_to_towers(self.labelling, from, to) else {
            // Unreachable for labels in 1..=3; answered as the range check answers.
            return MoveResult::Rejected {
                reason: MoveRejection::LabelOutOfRange,
                message: format!("Label out of range: {from}, {to}."),
            };
        };
        // Read before the move is tried: which rule a refusal would come from.
        let reason: MoveRejection = if self.game.towers[from_peg].is_empty() {
            MoveRejection::SourceEmpty
        } else {
            MoveRejection::LargerOnSmaller
        };
        let command: Command = Command::Move {
            from_label: from,
            to_label: to,
        };
        let result: DispatchResult = self.with_game_session(|session| session.dispatch(&command));
        if result.lines.is_empty() {
            MoveResult::Moved {
                physical_move: Move {
                    from: int(from_peg + 1),
                    to: int(to_peg + 1),
                },
                rebinding: self.rebinding_view(&[(from, to)], MOVE_LEFT_HEADER),
                win_state: self.win_state(),
            }
        } else {
            MoveResult::Rejected {
                reason,
                message: result.lines.join("\n"),
            }
        }
    }

    fn apply_recipe(&mut self, name: String) -> ApplyResult {
        let command: Command = Command::Apply(name.clone());
        let Some(recipe) = self.registry.get(&name).cloned() else {
            let result: DispatchResult =
                self.with_game_session(|session| session.dispatch(&command));
            return ApplyResult::NotFound {
                name,
                lines: result.lines,
            };
        };
        // A rehearsal on a copy of the board says where the replay stops and why; the
        // real replay below then goes through the dispatcher, which words the log.
        let rehearsal: Vec<StepResult> = apply(&recipe, &mut self.game.clone(), self.labelling);
        let stopped_message: Option<String> = rehearsal.last().and_then(|step| step.error.clone());
        let moves_before: usize = self.recorder.default_moves.len();
        let result: DispatchResult = self.with_game_session(|session| session.dispatch(&command));
        let applied: &[(u32, u32)] = self
            .recorder
            .default_moves
            .get(moves_before..)
            .unwrap_or(&[]);
        ApplyResult::Applied {
            recipe: Recipe::from(&recipe),
            rebinding: self.rebinding_view(&recipe.default_moves, RECIPE_LEFT_HEADER),
            applied_moves: moves_of(applied),
            stopped_message,
            lines: result.lines,
            win_state: self.win_state(),
        }
    }

    fn run_command(&mut self, line: String) -> CommandResult {
        let command: Command = hanoigame::commands::parse(&line);
        self.with_game_session(|session| {
            let result: DispatchResult = session.dispatch(&command);
            CommandResult {
                teaching_lines: session.move_teaching_lines(&command, &result),
                lines: result.lines,
                quit: result.quit,
            }
        })
    }
}

/// A disc count a game can have, or the error that refuses it.
fn checked_disc_count(disc_count: i32) -> Result<u32, EngineError> {
    match u32::try_from(disc_count) {
        Ok(discs) if (1..=MAX_DISC_COUNT).contains(&disc_count) => Ok(discs),
        _ => Err(EngineError::DiscCountOutOfRange { disc_count }),
    }
}

/// One hanoi session: the game in progress, the current labelling, the move history and
/// the recipes saved since the engine was created.
///
/// Calls are serialised by an internal lock, so the object may be shared between threads.
#[derive(uniffi::Object)]
pub struct Engine {
    session: Mutex<Session>,
}

impl Engine {
    /// The session, also after a panic in an earlier call: every method leaves the
    /// session's parts in place before it can fail.
    fn session(&self) -> MutexGuard<'_, Session> {
        self.session.lock().unwrap_or_else(PoisonError::into_inner)
    }
}

#[uniffi::export]
impl Engine {
    /// An engine with a fresh game of `disc_count` discs (1 to 30) and no recipes.
    #[uniffi::constructor]
    pub fn new(disc_count: i32) -> Result<Arc<Self>, EngineError> {
        Ok(Arc::new(Engine {
            session: Mutex::new(Session::new(checked_disc_count(disc_count)?)),
        }))
    }

    /// The number of discs the current game started with.
    pub fn disc_count(&self) -> i32 {
        int(self.session().game.num_disks)
    }

    /// The peg number (1 to 3) the current game's discs started on.
    pub fn start_peg(&self) -> i32 {
        int(self.session().game.start_peg + 1)
    }

    /// The peg number (1 to 3) the current game is won on.
    pub fn goal_peg(&self) -> i32 {
        int(self.session().game.goal_peg + 1)
    }

    /// The goal line naming both pegs.
    pub fn goal_text(&self) -> String {
        let session: MutexGuard<'_, Session> = self.session();
        format_goal(
            session.game.num_disks,
            session.game.start_peg,
            session.game.goal_peg,
        )
    }

    /// The labelling the pegs currently wear.
    pub fn labelling(&self) -> Labelling {
        self.session().labelling.into()
    }

    /// The board of the current game under the current labelling.
    pub fn board(&self) -> BoardState {
        let session: MutexGuard<'_, Session> = self.session();
        session.board_of(&session.game)
    }

    /// How many moves have been made in the current game.
    pub fn move_count(&self) -> i32 {
        int(self.session().game.current_moves)
    }

    /// The fewest moves that solve the current game.
    pub fn optimal_move_count(&self) -> i32 {
        int(self.session().optimal_move_count())
    }

    /// The currently legal moves in the current labels, sorted by from-label then
    /// to-label.
    pub fn valid_moves(&self) -> Vec<Move> {
        self.session().valid_moves()
    }

    /// The legal moves as one display line.
    pub fn valid_moves_text(&self) -> String {
        self.session()
            .with_game_session(|session| session.valid_moves_str())
    }

    /// Whether the current game is won, with the celebration wording when it is.
    pub fn win_state(&self) -> WinState {
        self.session().win_state()
    }

    /// Whether any game has been won since this engine was created.
    pub fn has_won_this_session(&self) -> bool {
        self.session().has_won_this_session
    }

    /// Every move of the current game in order, in peg numbers.
    pub fn history(&self) -> Vec<HistoryEntry> {
        let session: MutexGuard<'_, Session> = self.session();
        let moves: &[(u32, u32)] = &session.recorder.default_moves;
        format_move_tally(moves)
            .into_iter()
            .zip(moves)
            .enumerate()
            .map(|(index, (text, pair))| HistoryEntry {
                number: int(index + 1),
                physical_move: Move::from(pair),
                text,
            })
            .collect()
    }

    /// The saved recipes, sorted by name.
    pub fn recipes(&self) -> Vec<Recipe> {
        let session: MutexGuard<'_, Session> = self.session();
        session
            .registry
            .names()
            .iter()
            .filter_map(|name| session.registry.get(name))
            .map(Recipe::from)
            .collect()
    }

    /// The name a save prompt is prefilled with: `solve-<disc count>-<start>to<goal>`.
    pub fn default_recipe_name(&self) -> String {
        let session: MutexGuard<'_, Session> = self.session();
        default_recipe_name(
            session.game.num_disks as usize,
            session.game.start_peg as u32 + 1,
            session.game.goal_peg as u32 + 1,
        )
    }

    /// The "How to play" text: the goal, the two rules and the relabelling method.
    pub fn how_to_play_text(&self) -> String {
        HOW_TO_PLAY_TEXT.to_string()
    }

    /// Starts a fresh game of `disc_count` discs (1 to 30) on peg `start_peg`, won on peg
    /// `goal_peg` (peg numbers 1 to 3, different): the default labelling, an empty
    /// history. Saved recipes and the session's win record are kept.
    pub fn new_game(
        &self,
        disc_count: i32,
        start_peg: i32,
        goal_peg: i32,
    ) -> Result<(), EngineError> {
        let discs: u32 = checked_disc_count(disc_count)?;
        let label = |peg: i32| -> u32 { u32::try_from(peg).unwrap_or(0) };
        if let Some(reason) = start_goal_error(label(start_peg), label(goal_peg)) {
            return Err(EngineError::PegsRefused {
                reason: reason.to_string(),
            });
        }
        let game: HanoiGame =
            HanoiGame::with_pegs(discs, count(start_peg) - 1, count(goal_peg) - 1).map_err(
                |error: hanoigame::PegChoiceError| EngineError::PegsRefused {
                    reason: error.to_string(),
                },
            )?;
        let mut session: MutexGuard<'_, Session> = self.session();
        session.game = game;
        session.labelling = hanoigame::Labelling::OneTwoThree;
        session.recorder = Recorder::new();
        session.note_win_state();
        Ok(())
    }

    /// Moves the top disc from the peg labelled `from_label` to the peg labelled
    /// `to_label`, if that is legal, and records the move.
    pub fn make_move(&self, from_label: i32, to_label: i32) -> MoveResult {
        self.session().make_move(from_label, to_label)
    }

    /// Sets the current labelling and returns the confirmation line. No disc moves.
    pub fn relabel(&self, labelling: Labelling) -> String {
        let labelling: hanoigame::Labelling = labelling.into();
        let labels: [u32; 3] = [0, 1, 2].map(|tower_index| {
            u32::try_from(change_labels_on_pegs(labelling, tower_index) + 1).unwrap_or(0)
        });
        self.session()
            .with_game_session(|session| session.dispatch(&Command::Relabel(labels)))
            .lines
            .join("\n")
    }

    /// The board as it was after the first `move_count` moves of the current game
    /// (clamped to the history), under the current labelling. The game is unchanged.
    pub fn board_after(&self, move_count: i32) -> BoardState {
        let mut session: MutexGuard<'_, Session> = self.session();
        let earlier: HanoiGame =
            session.with_game_session(|game_session| game_session.state_after(count(move_count)));
        session.board_of(&earlier)
    }

    /// Continues the current game from an earlier point: drops every move after the
    /// first `move_count` (clamped to the history).
    pub fn truncate_to(&self, move_count: i32) {
        self.session()
            .with_game_session(|session| session.truncate_to(count(move_count)));
    }

    /// Saves the current game's moves as a recipe named `name`, replacing a recipe of
    /// the same name. The recipe records the game's start and goal pegs.
    pub fn save_recipe(&self, name: String) -> SaveResult {
        let mut session: MutexGuard<'_, Session> = self.session();
        let overwrote: bool = session.registry.contains(&name);
        let message: String =
            session.with_game_session(|game_session| game_session.save_recipe(&name));
        let recipe: Recipe = match session.registry.get(&name) {
            Some(saved) => Recipe::from(saved),
            // Unreachable: the line above saved it. Answered with what was asked for.
            None => Recipe {
                name,
                disc_count: int(session.game.num_disks),
                moves: moves_of(&session.recorder.default_moves),
                start_peg: int(session.game.start_peg + 1),
                goal_peg: int(session.game.goal_peg + 1),
            },
        };
        SaveResult {
            recipe,
            overwrote,
            message,
        }
    }

    /// The saved recipe named `name`, if there is one.
    pub fn recipe(&self, name: String) -> Option<Recipe> {
        self.session().registry.get(&name).map(Recipe::from)
    }

    /// Replays the recipe named `name` under the current labelling, stopping at the
    /// first illegal move. Every move made is recorded in the history.
    pub fn apply_recipe(&self, name: String) -> ApplyResult {
        self.session().apply_recipe(name)
    }

    /// Sets the recipes named `first` and `second` side by side under the peg renaming
    /// that maps start to start, goal to goal and the third peg to the third peg.
    pub fn compare_recipes(&self, first: String, second: String) -> CompareResult {
        let session: MutexGuard<'_, Session> = self.session();
        let missing = |name: String| -> CompareResult {
            CompareResult::NotFound {
                lines: vec![format!(
                    "No recipe named {}. Try 'list' to see saved recipes.",
                    hanoigame::commands::py_repr(&name)
                )],
                name,
            }
        };
        let Some(a) = session.registry.get(&first) else {
            return missing(first);
        };
        let Some(b) = session.registry.get(&second) else {
            return missing(second);
        };
        match compare(a, b) {
            Ok(comparison) => CompareResult::Compared {
                renaming: comparison
                    .renaming
                    .iter()
                    .map(|&peg| i32::try_from(peg).unwrap_or(0))
                    .collect(),
                heading: comparison_heading(&comparison),
                renaming_rows: renaming_rows(&comparison)
                    .into_iter()
                    .map(|(left, right)| vec![ffi_segment(left), ffi_segment(right)])
                    .collect(),
                binding_rows: binding_rows(&comparison)
                    .into_iter()
                    .map(|(left, right)| vec![ffi_segment(left), ffi_segment(right)])
                    .collect(),
                rebinding_rows: rebinding_rows(&comparison)
                    .into_iter()
                    .map(|(left, right)| vec![ffi_segment(left), ffi_segment(right)])
                    .collect(),
                first_moves: comparison_list_segments(&comparison, false)
                    .into_iter()
                    .map(|cell| {
                        cell.into_iter()
                            .filter(|(text, _)| text != "  *")
                            .map(ffi_segment)
                            .collect()
                    })
                    .collect(),
                second_moves: comparison_list_segments(&comparison, true)
                    .into_iter()
                    .map(|cell| cell.into_iter().map(ffi_segment).collect())
                    .collect(),
                steps: (1..=comparison.rows.len())
                    .map(|step| {
                        renamed_step_segments(&comparison, step)
                            .into_iter()
                            .map(ffi_segment)
                            .collect()
                    })
                    .collect(),
                summary: comparison_summary(&comparison),
                differing: i32::try_from(comparison.differing()).unwrap_or(i32::MAX),
                lines: format_comparison(&comparison),
            },
            Err(refusal) => CompareResult::Refused {
                lines: vec![refusal.to_string()],
            },
        }
    }

    /// Parses one line of the text command grammar and runs it. Input that does not
    /// parse comes back as a message line.
    pub fn run_command(&self, line: String) -> CommandResult {
        self.session().run_command(line)
    }

    /// Tab-completion candidates for the word `text` within the input line `buffer`.
    pub fn completions(&self, buffer: String, text: String) -> Vec<String> {
        hanoigame::commands::completions(&buffer, &text, &self.session().registry.names())
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn engine(disc_count: i32) -> Arc<Engine> {
        Engine::new(disc_count).expect("a disc count in range")
    }

    #[test]
    fn disc_count_must_be_in_range() {
        assert!(Engine::new(0).is_err());
        assert!(Engine::new(31).is_err());
        let engine: Arc<Engine> = engine(1);
        assert_eq!(
            engine.new_game(-4, 1, 3),
            Err(EngineError::DiscCountOutOfRange { disc_count: -4 })
        );
        assert_eq!(engine.disc_count(), 1);
    }

    #[test]
    fn new_game_chooses_the_start_and_goal_pegs() {
        let engine: Arc<Engine> = engine(3);
        assert_eq!((engine.start_peg(), engine.goal_peg()), (1, 3));
        engine.new_game(1, 2, 1).expect("two different pegs");
        assert_eq!(
            engine.goal_text(),
            "Goal: move the disc from peg 2 to peg 1"
        );
        assert_eq!(engine.default_recipe_name(), "solve-1-2to1");
        let saved: SaveResult = engine.save_recipe("centre".to_string());
        assert_eq!((saved.recipe.start_peg, saved.recipe.goal_peg), (2, 1));
        assert_eq!(
            engine.new_game(1, 3, 3),
            Err(EngineError::PegsRefused {
                reason: "The start and goal pegs must be different pegs.".to_string()
            })
        );
        assert_eq!((engine.start_peg(), engine.goal_peg()), (2, 1)); // unchanged
    }

    #[test]
    fn typed_move_rejections_carry_the_reason() {
        let engine: Arc<Engine> = engine(3);
        let reason = |result: MoveResult| match result {
            MoveResult::Rejected { reason, .. } => Some(reason),
            MoveResult::Moved { .. } => None,
        };
        assert_eq!(
            reason(engine.make_move(0, 2)),
            Some(MoveRejection::LabelOutOfRange)
        );
        assert_eq!(
            reason(engine.make_move(-1, 2)),
            Some(MoveRejection::LabelOutOfRange)
        );
        assert_eq!(reason(engine.make_move(2, 2)), Some(MoveRejection::SamePeg));
        assert_eq!(
            reason(engine.make_move(2, 3)),
            Some(MoveRejection::SourceEmpty)
        );
        assert_eq!(reason(engine.make_move(1, 2)), None);
        assert_eq!(
            reason(engine.make_move(1, 2)),
            Some(MoveRejection::LargerOnSmaller)
        );
        assert_eq!(engine.move_count(), 1);
    }

    #[test]
    fn first_win_is_marked_once_per_session() {
        let engine: Arc<Engine> = engine(1);
        assert!(!engine.has_won_this_session());
        engine.make_move(1, 3);
        assert!(matches!(
            engine.win_state(),
            WinState::Won {
                first_win_of_session: true,
                move_count: 1,
                optimal_move_count: 1,
                ..
            }
        ));
        engine.new_game(1, 1, 3).expect("a disc count in range");
        assert_eq!(engine.win_state(), WinState::InProgress);
        engine.make_move(1, 3);
        assert!(matches!(
            engine.win_state(),
            WinState::Won {
                first_win_of_session: false,
                ..
            }
        ));
        engine.truncate_to(0);
        assert_eq!(engine.win_state(), WinState::InProgress);
        assert!(engine.has_won_this_session());
    }

    #[test]
    fn a_number_too_large_for_the_parser_is_a_message_not_a_panic() {
        let engine: Arc<Engine> = engine(3);
        let result: CommandResult = engine.run_command("99999999999999999999 -> 1".to_string());
        assert_eq!(
            result.lines,
            ["move labels must be 1, 2, or 3 — got 99999999999999999999 and 1"]
        );
        assert!(!result.quit);
        assert_eq!(engine.move_count(), 0);
    }

    #[test]
    fn apply_reports_the_moves_made_and_where_it_stopped() {
        let engine: Arc<Engine> = engine(2);
        for (from, to) in [(1, 2), (1, 3), (2, 3)] {
            engine.make_move(from, to);
        }
        engine.save_recipe("two".to_string());
        engine.new_game(2, 1, 3).expect("a disc count in range");
        engine.make_move(1, 2);
        match engine.apply_recipe("two".to_string()) {
            ApplyResult::Applied {
                applied_moves,
                stopped_message,
                ..
            } => {
                assert_eq!(applied_moves, Vec::<Move>::new());
                assert!(stopped_message.is_some());
            }
            ApplyResult::NotFound { .. } => panic!("the recipe was saved"),
        }
        assert!(matches!(
            engine.apply_recipe("ghost".to_string()),
            ApplyResult::NotFound { .. }
        ));
    }
}
