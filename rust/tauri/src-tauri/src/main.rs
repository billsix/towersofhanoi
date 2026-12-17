// Copyright (c) 2025-2026 William Emerison Six
// SPDX-License-Identifier: GPL-2.0-or-later

//! Tauri desktop front-end for the Towers of Hanoi game.
//!
//! A fourth front-end, reusing the same [`hanoigame`] library crate as the CLI,
//! TUI, and wxDragon GUI — not a reimplementation. The Rust backend owns the
//! game state and exposes it through `#[tauri::command]`s; a small static web
//! UI (../frontend) renders the board and drives play over Tauri's IPC. (New in
//! the Rust port; the teaching invariants — the six peg labellings and the
//! label-space recipe rebinding — live in the shared crate and are preserved.)
//!
//! Port note: GUI state is shared across command invocations via Tauri's managed
//! `Mutex<AppState>`; each command moves the game/labelling/recorder into a
//! transient `GameSession` that borrows the registry (the same adaptation the
//! wxDragon GUI uses for the engine's `&mut`-registry design).

// Hide the extra console window on Windows release builds.
#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

use std::sync::Mutex;

use serde::Serialize;
use tauri::State;

use hanoigame::commands::Command;
use hanoigame::engine::{DispatchResult, GameSession};
use hanoigame::model::HanoiGame;
use hanoigame::presenter::{self, change_labels_on_pegs, Labelling};
use hanoigame::recipe::{
    apply, binding_rows, compare, comparison_heading, comparison_list_segments, comparison_summary,
    rebinding, rebinding_rows, rebound_moves, renamed_step_segments, renaming_rows,
    replay_default_moves, RecipeRegistry, Recorder, Segment, StepResult,
};

const MAX_DISKS: u32 = 10;
const DEFAULT_DISKS: u32 = 3;

/// The backend's game state (one game + the cross-game recipe registry),
/// behind Tauri's managed `Mutex`.
struct AppState {
    registry: RecipeRegistry,
    game: HanoiGame,
    labelling: Labelling,
    recorder: Recorder,
    /// History review (clicking a history row): how many moves the board shows,
    /// or None for the live game.
    review: Option<usize>,
}

impl AppState {
    fn new(num_disks: u32) -> Self {
        Self {
            registry: RecipeRegistry::new(),
            game: HanoiGame::new(num_disks),
            labelling: Labelling::OneTwoThree,
            recorder: Recorder::new(),
            review: None,
        }
    }

    /// Start a fresh game; `start_peg`/`goal_peg` are 0-indexed and must
    /// differ (the `new_game` command checks them first).
    fn new_game(&mut self, num_disks: u32, start_peg: usize, goal_peg: usize) {
        self.game = HanoiGame::with_pegs(num_disks, start_peg, goal_peg)
            .expect("the new_game command only passes a valid peg pair");
        self.labelling = Labelling::OneTwoThree;
        self.recorder = Recorder::new();
        self.review = None;
    }

    /// The game the board shows: the state after the reviewed move, or the live game.
    fn shown(&self) -> HanoiGame {
        match self.review {
            Some(count) => replay_default_moves(
                self.game.num_disks,
                self.game.start_peg,
                self.game.goal_peg,
                &self.recorder.default_moves[..count],
            )
            .expect("the recorder only holds moves that were legal when made"),
            None => self.game.clone(),
        }
    }

    /// Run a command through a transient [`GameSession`] borrowing the registry
    /// (moving the game/labelling/recorder in and back out).
    fn dispatch(&mut self, cmd: &Command) -> DispatchResult {
        let game: HanoiGame = std::mem::replace(&mut self.game, HanoiGame::new(0));
        let recorder: Recorder = std::mem::take(&mut self.recorder);
        let mut session: GameSession<'_> = GameSession {
            game,
            labelling: self.labelling,
            recorder,
            registry: &mut self.registry,
        };
        let result: DispatchResult = session.dispatch(cmd);
        self.labelling = session.labelling;
        self.game = std::mem::replace(&mut session.game, HanoiGame::new(0));
        self.recorder = std::mem::take(&mut session.recorder);
        result
    }

    fn save(&mut self, name: &str) -> String {
        let game: HanoiGame = std::mem::replace(&mut self.game, HanoiGame::new(0));
        let recorder: Recorder = std::mem::take(&mut self.recorder);
        let mut session: GameSession<'_> = GameSession {
            game,
            labelling: self.labelling,
            recorder,
            registry: &mut self.registry,
        };
        let msg: String = session.save_recipe(name);
        self.game = std::mem::replace(&mut session.game, HanoiGame::new(0));
        self.recorder = std::mem::take(&mut session.recorder);
        msg
    }

    /// Build the serializable view the frontend renders.
    fn snapshot(&self, message: String) -> Snapshot {
        let num_disks: u32 = self.game.num_disks;
        let shown: HanoiGame = self.shown();
        let labels: [u32; 3] =
            [0, 1, 2].map(|i| (change_labels_on_pegs(self.labelling, i) + 1) as u32);
        let legal: Vec<[u32; 2]> = shown
            .move_options()
            .iter()
            .map(|mv| {
                [
                    (change_labels_on_pegs(self.labelling, mv.from_peg) + 1) as u32,
                    (change_labels_on_pegs(self.labelling, mv.to_peg) + 1) as u32,
                ]
            })
            .collect();
        let relabelled: bool = self.labelling != Labelling::OneTwoThree;
        let rebinding: Vec<[u32; 2]> = if relabelled {
            rebinding(self.labelling)
                .iter()
                .map(|&(label, peg)| [label, peg])
                .collect()
        } else {
            Vec::new()
        };
        let recipes: Vec<RecipeInfo> = self
            .registry
            .names()
            .into_iter()
            .filter_map(|name| {
                self.registry.get(&name).map(|r| RecipeInfo {
                    name: name.clone(),
                    disks: r.disk_count,
                    start_peg: r.start_peg,
                    goal_peg: r.goal_peg,
                    moves: r.default_moves.len(),
                })
            })
            .collect();
        let history: Vec<[u32; 2]> = self
            .recorder
            .default_moves
            .iter()
            .map(|&(a, b)| [a, b])
            .collect();
        Snapshot {
            board: presenter::render(&shown, self.labelling),
            towers: shown.towers.clone(),
            num_disks,
            start_peg: self.game.start_peg,
            goal_peg: self.game.goal_peg,
            goal: presenter::format_goal(num_disks, self.game.start_peg, self.game.goal_peg),
            default_name: presenter::default_recipe_name(
                num_disks as usize,
                self.game.start_peg as u32 + 1,
                self.game.goal_peg as u32 + 1,
            ),
            moves: self.game.current_moves,
            min_moves: (1u64 << num_disks) - 1,
            labels,
            legal,
            won: self.game.check_win_condition(),
            board_won: shown.check_win_condition(),
            review: self.review,
            rebinding,
            recipes,
            history,
            message,
            refused: false,
            apply: None,
        }
    }

    /// Apply `name` to the game, mirroring `GameSession::handle_apply` (apply +
    /// record the successful steps) but capturing the structured result for the
    /// three-panel view. The crate's `apply` does the same game mutation the
    /// dispatch path would; we just keep the `StepResult`s instead of only lines.
    fn apply_structured(&mut self, name: &str) -> ApplyOutcome {
        let Some(recipe) = self.registry.get(name).cloned() else {
            return ApplyOutcome {
                message: format!("No recipe named '{name}'. Use the list to pick one."),
                view: None,
            };
        };
        let labelling: Labelling = self.labelling;
        let relabelled: bool = labelling != Labelling::OneTwoThree;
        let recipe_moves: Vec<[u32; 2]> =
            recipe.default_moves.iter().map(|&(a, b)| [a, b]).collect();
        let rebound: Vec<[u32; 2]> = rebound_moves(&recipe.default_moves, labelling)
            .iter()
            .map(|&(a, b)| [a, b])
            .collect();
        let rebind: Vec<[u32; 2]> = if relabelled {
            rebinding(labelling).iter().map(|&(l, p)| [l, p]).collect()
        } else {
            Vec::new()
        };

        let results: Vec<StepResult> = apply(&recipe, &mut self.game, labelling);
        let mut applied: usize = 0;
        let mut stopped: Option<String> = None;
        for r in &results {
            if r.ok() {
                // Record the step in default labels: the physical pegs, 1-based.
                self.recorder.record(
                    (r.from_peg.expect("a successful step carries pegs") + 1) as u32,
                    (r.to_peg.expect("a successful step carries pegs") + 1) as u32,
                );
                applied += 1;
            } else {
                stopped = r.error.clone();
            }
        }
        let message: String = match &stopped {
            Some(e) => format!("Applied '{name}' \u{2014} stopped: {e}"),
            None => format!("Applied '{name}' \u{2014} {applied} moves."),
        };
        ApplyOutcome {
            message,
            view: Some(ApplyView {
                name: name.to_string(),
                relabelled,
                recipe_moves,
                rebinding: rebind,
                rebound_moves: rebound,
            }),
        }
    }
}

/// The view-model the frontend renders (one shape returned by every command).
#[derive(Serialize)]
struct Snapshot {
    board: Vec<String>,
    /// The three physical pegs (0, 1, 2), each bottom-to-top disc sizes — the
    /// structured state the `<canvas>` graphics board draws (the text `board`
    /// above is the same state rendered as monospace lines).
    towers: [Vec<u32>; 3],
    num_disks: u32,
    /// The 0-indexed start and goal pegs of the live game (feature-spec §4.1).
    start_peg: usize,
    goal_peg: usize,
    /// The Tier-1 goal line naming both pegs (`presenter::format_goal`).
    goal: String,
    /// The default name for saving this game's solution (feature-spec §4.5,
    /// `presenter::default_recipe_name`): `solve-<N>-<start>to<goal>`.
    default_name: String,
    moves: u32,
    min_moves: u64,
    /// The active peg labels (1-indexed) at physical pegs 0, 1, 2.
    labels: [u32; 3],
    /// Currently legal `[from_label, to_label]` moves.
    legal: Vec<[u32; 2]>,
    /// Whether the live game is won.
    won: bool,
    /// Whether the board shown (`board`, `towers`, `legal`) is won: the live
    /// game, or the reviewed state while `review` is set.
    board_won: bool,
    /// While reviewing the history: how many moves the board shows (`board`,
    /// `towers` and `legal` describe that state); `null` for the live game.
    review: Option<usize>,
    /// `[label, physical_peg]` pairs when relabelled (empty under the default) —
    /// the recipe-rebinding teaching key.
    rebinding: Vec<[u32; 2]>,
    recipes: Vec<RecipeInfo>,
    /// The running move tally in default-label space (the Tier-1 always-visible
    /// history; `[from_peg, to_peg]` pairs as the recorder recorded them).
    history: Vec<[u32; 2]>,
    message: String,
    /// Whether `message` is a refusal, shown in the error colour on the feedback line
    /// (ui-design-principles ruling 8).
    refused: bool,
    /// Populated only by `apply_recipe`: the three-panel rebinding view
    /// (feature-spec.md §4.8). `None` for every other command.
    apply: Option<ApplyView>,
}

#[derive(Serialize)]
struct RecipeInfo {
    name: String,
    disks: u32,
    /// The 1-indexed pegs the recipe's game started and ended on (shown only).
    start_peg: u32,
    goal_peg: u32,
    moves: usize,
}

/// The on-invoke three-panel rebinding view (feature-spec.md §4.8), returned by
/// `apply_recipe`. `recipe_moves | rebinding | rebound_moves` are the three
/// columns; `relabelled` gates the panel (the three columns are the teaching
/// payoff only under a non-default labelling).
#[derive(Serialize)]
struct ApplyView {
    name: String,
    relabelled: bool,
    recipe_moves: Vec<[u32; 2]>,
    rebinding: Vec<[u32; 2]>,
    rebound_moves: Vec<[u32; 2]>,
}

/// `apply_structured`'s result: the status message + the view (None if no recipe).
struct ApplyOutcome {
    message: String,
    view: Option<ApplyView>,
}

#[tauri::command]
fn snapshot(state: State<'_, Mutex<AppState>>) -> Snapshot {
    state.lock().unwrap().snapshot(String::new())
}

/// Start a new game with `discs` discs from peg `start_peg` to peg `goal_peg`
/// (1-indexed, as the player chose them). A refused pair leaves the game as it
/// was and returns the reason as the snapshot's message.
#[tauri::command]
fn new_game(
    state: State<'_, Mutex<AppState>>,
    discs: u32,
    start_peg: u32,
    goal_peg: u32,
) -> Snapshot {
    let mut st: std::sync::MutexGuard<'_, AppState> = state.lock().unwrap();
    if let Some(reason) = presenter::start_goal_error(start_peg, goal_peg) {
        let mut snap: Snapshot = st.snapshot(reason.to_string());
        snap.refused = true;
        return snap;
    }
    st.new_game(
        discs.clamp(1, MAX_DISKS),
        start_peg as usize - 1,
        goal_peg as usize - 1,
    );
    st.snapshot(String::new())
}

#[tauri::command]
fn do_move(state: State<'_, Mutex<AppState>>, from: u32, to: u32) -> Snapshot {
    let mut st: std::sync::MutexGuard<'_, AppState> = state.lock().unwrap();
    let result: DispatchResult = st.dispatch(&Command::Move {
        from_label: from,
        to_label: to,
    });
    let refused: bool = !result.lines.is_empty();
    let message: String = result
        .lines
        .first()
        .cloned()
        .unwrap_or_else(|| format!("Moved {from} \u{2192} {to}."));
    let mut snap: Snapshot = st.snapshot(message);
    snap.refused = refused;
    snap
}

/// Review the board as it was after the first `count` moves; the last move is
/// the live game, so it leaves review.
#[tauri::command]
fn review_move(state: State<'_, Mutex<AppState>>, count: usize) -> Snapshot {
    let mut st: std::sync::MutexGuard<'_, AppState> = state.lock().unwrap();
    let total: usize = st.recorder.default_moves.len();
    st.review = if count >= 1 && count < total {
        Some(count)
    } else {
        None
    };
    let message: String = match st.review {
        Some(count) => format!(
            "Reviewing move {count} of {total}. Make a move to continue from here, or Back to current."
        ),
        None => String::new(),
    };
    st.snapshot(message)
}

/// Leave review and show the live game.
#[tauri::command]
fn review_back(state: State<'_, Mutex<AppState>>) -> Snapshot {
    let mut st: std::sync::MutexGuard<'_, AppState> = state.lock().unwrap();
    st.review = None;
    st.snapshot(String::new())
}

/// Continue from the reviewed move: the live game becomes the reviewed state and
/// every later move is deleted.
#[tauri::command]
fn continue_from_review(state: State<'_, Mutex<AppState>>) -> Snapshot {
    let mut st: std::sync::MutexGuard<'_, AppState> = state.lock().unwrap();
    if let Some(count) = st.review.take() {
        st.game = replay_default_moves(
            st.game.num_disks,
            st.game.start_peg,
            st.game.goal_peg,
            &st.recorder.default_moves[..count],
        )
        .expect("the recorder only holds moves that were legal when made");
        st.recorder.truncate(count);
    }
    st.snapshot(String::new())
}

#[tauri::command]
fn relabel(state: State<'_, Mutex<AppState>>, labels: [u32; 3]) -> Snapshot {
    let mut st: std::sync::MutexGuard<'_, AppState> = state.lock().unwrap();
    let result: DispatchResult = st.dispatch(&Command::Relabel(labels));
    st.snapshot(result.lines.first().cloned().unwrap_or_default())
}

#[tauri::command]
fn save_recipe(state: State<'_, Mutex<AppState>>, name: String) -> Snapshot {
    let mut st: std::sync::MutexGuard<'_, AppState> = state.lock().unwrap();
    let message: String = if st.game.check_win_condition() && !name.trim().is_empty() {
        st.save(name.trim())
    } else if !st.game.check_win_condition() {
        "Save only works after winning a game.".to_string()
    } else {
        "Enter a recipe name.".to_string()
    };
    st.snapshot(message)
}

#[tauri::command]
fn apply_recipe(state: State<'_, Mutex<AppState>>, name: String) -> Snapshot {
    let mut st: std::sync::MutexGuard<'_, AppState> = state.lock().unwrap();
    let outcome: ApplyOutcome = st.apply_structured(&name);
    let mut snap: Snapshot = st.snapshot(outcome.message);
    snap.apply = outcome.view;
    snap
}

/// Two recipes side by side (feature-spec §4.12), returned by
/// `compare_recipes`: the heading, the two recipe names, the renaming table
/// (rows of `(text, colour label)` segments), the two move lists (one row per
/// step, as coloured segments), each step renamed (segments, one line per step), and the summary; or
/// the refusal, with everything else empty.
#[derive(Serialize, Default)]
struct ComparisonView {
    heading: String,
    names: [String; 2],
    renaming: Vec<(Segment, Segment)>,
    /// The roles I, T and G as variables: each recipe's peg for each role.
    bindings: Vec<(Segment, Segment)>,
    /// The renaming in the first recipe's letters: each role and the role of
    /// the peg it becomes.
    rebindings: Vec<(Segment, Segment)>,
    first: Vec<Vec<Segment>>,
    second: Vec<Vec<Segment>>,
    steps: Vec<Vec<Segment>>,
    summary: String,
    refusal: Option<String>,
}

#[tauri::command]
fn compare_recipes(
    state: State<'_, Mutex<AppState>>,
    first: String,
    second: String,
) -> ComparisonView {
    let st: std::sync::MutexGuard<'_, AppState> = state.lock().unwrap();
    let refused = |why: &str| -> ComparisonView {
        ComparisonView {
            refusal: Some(why.to_string()),
            ..ComparisonView::default()
        }
    };
    match (st.registry.get(&first), st.registry.get(&second)) {
        (Some(a), Some(b)) => match compare(a, b) {
            Ok(comparison) => ComparisonView {
                heading: comparison_heading(&comparison),
                names: [a.name.clone(), b.name.clone()],
                renaming: renaming_rows(&comparison),
                bindings: binding_rows(&comparison),
                rebindings: rebinding_rows(&comparison),
                // The `*` marking a differing step shows on the right only.
                first: comparison_list_segments(&comparison, false)
                    .into_iter()
                    .map(|cell| cell.into_iter().filter(|(text, _)| text != "  *").collect())
                    .collect(),
                second: comparison_list_segments(&comparison, true),
                steps: (1..=comparison.rows.len())
                    .map(|step| renamed_step_segments(&comparison, step))
                    .collect(),
                summary: comparison_summary(&comparison),
                refusal: None,
            },
            Err(refusal) => refused(refusal),
        },
        _ => refused("No such recipe."),
    }
}

#[tauri::command]
fn show_recipe(state: State<'_, Mutex<AppState>>, name: String) -> Vec<String> {
    let mut st: std::sync::MutexGuard<'_, AppState> = state.lock().unwrap();
    st.dispatch(&Command::Show(name)).lines
}

/// The win celebration + recipe-discovery lines (the shared wording, so the
/// webview reads identically to the other front-ends). `first_win` is the
/// webview's session latch (`wonOnce`): the recipe teaching shows only on the
/// first win, the congratulation + result on every win.
#[tauri::command]
fn win_celebration(state: State<'_, Mutex<AppState>>, first_win: bool) -> Vec<String> {
    let st: std::sync::MutexGuard<'_, AppState> = state.lock().unwrap();
    let num_disks: u32 = st.game.num_disks;
    presenter::format_win_celebration(
        num_disks as usize,
        u64::from(st.game.current_moves),
        (1u64 << num_disks) - 1,
        first_win,
    )
}

fn main() {
    tauri::Builder::default()
        .manage(Mutex::new(AppState::new(DEFAULT_DISKS)))
        .invoke_handler(tauri::generate_handler![
            snapshot,
            new_game,
            do_move,
            review_move,
            review_back,
            continue_from_review,
            relabel,
            save_recipe,
            apply_recipe,
            show_recipe,
            compare_recipes,
            win_celebration
        ])
        .run(tauri::generate_context!())
        .expect("error while running the Towers of Hanoi Tauri application");
}
