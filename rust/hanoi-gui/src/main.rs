// Copyright (c) 2025-2026 William Emerison Six
// SPDX-License-Identifier: GPL-2.0-or-later

//! wxDragon GUI front-end for the Towers of Hanoi game.
//!
//! The three-tier learning flow (feature-spec.md §3.5), mirroring the wxPython
//! oracle `python/src/hanoigame/hanoigui.py`: Tier 1 is always visible (the
//! board, a goal line in the status bar, an always-visible move-history panel,
//! and move feedback); Tier 2 (relabelling + recipes) unlocks at the first win
//! and stays unlocked; Tier 3 keeps recipes and relabelling on the menu bar,
//! out of the workspace. A first-run "How to Play" panel teaches the one rule
//! and the method (solve small, relabel, replay), reopenable from Help.
//!
//! Port notes: the board panel + move hint are loaded from the **shared
//! `ui/hanoi.xrc`** (the one UI definition the Python and C++ wx front-ends also
//! use) via wxDragon's `XmlResource`; the XRC stays shared and structural, so
//! each front-end carries the tier wiring in its own code (the oracle does the
//! same). Two wxDragon-specific departures from the oracle, both keeping the XRC
//! untouched: (1) the **menu bar is built in code** rather than loaded from the
//! XRC, because wxDragon exposes no way to insert a menu into an XRC-loaded
//! menu bar (`MenuBar` has only a builder `append` and `replace`); (2) the XRC
//! recipe sidebar is **destroyed** rather than hidden, because wxDragon has no
//! sizer hide/detach to collapse the freed slot. The graphics board is drawn in
//! code with the wxDC model (solid fills; no `wxGraphicsContext` in wxDragon).
//! GUI state is shared across wxDragon's `'static` event closures via
//! `Rc<RefCell<GuiState>>`. The recipe-show and rebinding views are monospace
//! dialogs (the same teaching content as the Python's scrollable 3-panel one).

use std::cell::RefCell;
use std::rc::Rc;

use wxdragon::dc::{GradientDirection, Rect as DcRect};
use wxdragon::prelude::*;
use wxdragon::widgets::textctrl::TextAttr;

use hanoigame::commands::Command;
use hanoigame::engine::{DispatchResult, GameSession};
use hanoigame::model::HanoiGame;
use hanoigame::presenter::{self, change_labels_on_pegs, format_move_tally, Labelling};
use hanoigame::recipe::{
    binding_rows, compare, comparison_heading, comparison_list_segments, comparison_summary,
    rebinding, rebound_moves, renamed_step_segments, renaming_rows, replay_default_moves,
    Comparison, Recipe, RecipeRegistry, Recorder, Segment, REBINDING_HEADING, ROLE_LEGEND,
};

/// The shared wx UI definition (repo-root `ui/hanoi.xrc`, reached via the
/// git-tracked `hanoi.xrc` symlink in this crate). `include_str!` bakes the
/// bytes into the binary at compile time, so no XRC file is needed at run time.
/// Only the board panel + move hint are taken from it; the menu bar is built
/// in code (see the module docs).
const XRC_DATA: &str = include_str!("../hanoi.xrc");

const MAX_DISKS: u32 = 10;
const DEFAULT_DISKS: u32 = 3;

/// The six peg-label permutations; each is a Relabel-menu item.
const RELABEL_PERMS: [[u32; 3]; 6] = [
    [1, 2, 3],
    [1, 3, 2],
    [2, 1, 3],
    [2, 3, 1],
    [3, 1, 2],
    [3, 2, 1],
];

/// Tier-1 onboarding text (How to Play), mirroring `hanoigui.py` HOWTO_TEXT. The
/// goal itself lives in the status bar; this teaches the one rule and the method.
const HOWTO_TEXT: &str = "Move the whole stack of discs from peg 1 to peg 3.\n\
     - Move one disc at a time -- always the top disc of a peg.\n\
     - Never place a larger disc on a smaller one.\n\
     \n\
     The method this teaches: solve a SMALL stack, then RELABEL the pegs to\n\
     reuse that solution for a bigger stack -- \"solve small, relabel, replay.\"\n\
     Relabelling and saved recipes unlock after your first win.\n\
     \n\
     New Game also lets you start the stack on any peg and choose any other\n\
     peg as the goal; peg 1 to peg 3 is the default. A solution from any\n\
     pegs can be saved as a recipe.";

/// `Config` key: show the How-to-Play panel on launch. Cleared by the panel's
/// "Don't show this again" checkbox; re-shown any time from Help / View.
const CONFIG_SHOW_HOWTO: &str = "show_howto_on_start";

// Menu command ids. The menu bar is built in code and dispatched through
// `frame.on_menu_selected` by id -- `MenuItem::on_click` does NOT fire for a
// menu-bar item (it binds on the item's parent *window*, which is null for a
// code-built menu). Custom ids sit above `wxID_HIGHEST` (5999) so they never
// collide with the stock ids (ID_EXIT / ID_ABOUT, used for Quit / About).
const ID_NEW: i32 = 6001;
const ID_NEW_SAME: i32 = 6002;
const ID_STYLE_TEXT: i32 = 6003;
const ID_STYLE_GRAPHICS: i32 = 6004;
const ID_HISTORY_TOGGLE: i32 = 6005;
const ID_HELP_HOWTO: i32 = 6007;
const ID_SAVE: i32 = 6008;
const ID_COMPARE: i32 = 6009;
/// First of the six Relabel items (one per permutation): `ID_RELABEL_BASE + i`.
const ID_RELABEL_BASE: i32 = 6010;
/// Per-recipe submenu items: `ID_RECIPE_BASE + 2*i` = View, `+ 2*i + 1` = Apply,
/// where `i` indexes `registry.names()` (sorted, so stable between rebuild and
/// click). Must stay clear of the Relabel block above.
const ID_RECIPE_BASE: i32 = 6100;

// --- Colour palettes (from board_renderers.py) ------------------------------

/// Disc colour by size (1-indexed); cycles past 10 discs.
fn disc_rgb(size: u32) -> (u8, u8, u8) {
    const DISCS: [(u8, u8, u8); 10] = [
        (232, 80, 80),
        (232, 145, 70),
        (235, 200, 75),
        (170, 210, 80),
        (85, 195, 130),
        (75, 170, 220),
        (100, 130, 220),
        (160, 110, 220),
        (220, 110, 200),
        (185, 145, 110),
    ];
    DISCS[((size as usize).saturating_sub(1)) % DISCS.len()]
}

/// Label-badge colour by 0-indexed label: green / orange / purple, darker
/// shades of the Okabe-Ito colour-blind-safe set with no blue (feature-spec §3).
fn label_rgb(label: usize) -> (u8, u8, u8) {
    const LABELS: [(u8, u8, u8); 3] = [(0, 134, 98), (173, 119, 0), (163, 97, 134)];
    LABELS[label % 3]
}

fn colour((r, g, b): (u8, u8, u8)) -> Colour {
    Colour::rgb(r, g, b)
}

fn darken((r, g, b): (u8, u8, u8), amount: f64) -> Colour {
    let f: f64 = 1.0 - amount;
    Colour::rgb(
        (f64::from(r) * f) as u8,
        (f64::from(g) * f) as u8,
        (f64::from(b) * f) as u8,
    )
}

/// Width of a disc of `size` in an `n`-disc game, up to `max_w` (smallest is
/// 1/3 the largest — a visible difference without being tiny).
fn disc_width(size: u32, n: u32, max_w: f64) -> f64 {
    if n <= 1 {
        return max_w;
    }
    let smallest: f64 = max_w / 3.0;
    smallest + (max_w - smallest) * f64::from(size - 1) / f64::from(n - 1)
}

/// Draw the board onto a device context (solid fills; no gradients/shadows).
/// The three peg-centre x-coordinates for a board `w` pixels wide. Shared by the
/// board drawing and the drag hit-test so they agree on where the pegs are.
fn board_peg_centres(w: i32) -> [f64; 3] {
    let margin: i32 = 20;
    // A third of the width left between the margins (at least 80 px).
    let peg_zone_w: f64 = f64::from((w - 2 * margin).max(80)) / 3.0;
    [0, 1, 2].map(|i| f64::from(margin) + peg_zone_w * (f64::from(i) + 0.5))
}

/// The physical peg (0,1,2) whose centre is nearest `x` on a board `w` wide --
/// forgiving drop targeting (the decided spike behaviour).
fn nearest_board_peg(x: i32, w: i32) -> usize {
    let centres: [f64; 3] = board_peg_centres(w);
    let xf: f64 = f64::from(x);
    let mut best: usize = 0;
    for i in 1..3 {
        if (xf - centres[i]).abs() < (xf - centres[best]).abs() {
            best = i;
        }
    }
    best
}

/// One two-disc stack centred in `[x0, x0+width]`: wide-under-narrow when
/// `legal`, else narrow-under-wide struck through, with a caption.
fn draw_diagram_example(dc: &AutoBufferedPaintDC, x0: i32, width: i32, legal: bool) {
    let cx: i32 = x0 + width / 2;
    let disc_h: i32 = 16;
    let top_y: i32 = 42;
    let big_w: i32 = 78;
    let small_w: i32 = 42;
    let bottom_w: i32 = if legal { big_w } else { small_w };
    let upper_w: i32 = if legal { small_w } else { big_w };
    let accent: (u8, u8, u8) = if legal { (40, 150, 60) } else { (200, 55, 55) };

    dc.set_pen(Colour::rgb(30, 30, 40), 1, PenStyle::Solid);
    dc.set_brush(Colour::rgb(210, 210, 215), BrushStyle::Solid);
    dc.draw_rounded_rectangle(cx - bottom_w / 2, top_y + disc_h, bottom_w, disc_h, 4.0);
    dc.draw_rounded_rectangle(cx - upper_w / 2, top_y, upper_w, disc_h, 4.0);

    if !legal {
        dc.set_pen(colour(accent), 3, PenStyle::Solid);
        dc.draw_line(
            cx - big_w / 2,
            top_y - 4,
            cx + big_w / 2,
            top_y + disc_h + 4,
        );
    }

    dc.set_text_foreground(colour(accent));
    let caption: &str = if legal {
        "\u{2713}  smaller on larger"
    } else {
        "\u{2717}  larger on smaller"
    };
    let (tw, _th): (i32, i32) = dc.get_text_extent(caption);
    dc.draw_text(caption, cx - tw / 2, 84);
}

/// The whole GUI's mutable state.
struct GuiState {
    registry: RecipeRegistry,
    game: HanoiGame,
    labelling: Labelling,
    recorder: Recorder,
    disc_count: u32,
    /// The 0-indexed start and goal pegs the next New Game uses (peg 1 and
    /// peg 3 by default; chosen in the New Game dialog, feature-spec §4.1).
    start_peg: usize,
    goal_peg: usize,
    graphics_mode: bool,
    /// Tier-2 gating (feature-spec §3.5): relabel + recipes unlock at the first
    /// win and stay unlocked for the rest of the session.
    won_once: bool,
    /// Save-on-discard (feature-spec §4.9; the win-celebration UX doc): whether
    /// the current won solution was reached by replaying a recipe (then there is
    /// nothing new to save) and whether it was already saved. Both reset per game.
    won_via_apply: bool,
    saved_current: bool,
    frame: Frame,
    board_text: TextCtrl,
    board_graphics: Panel,
    move_hint: StaticText,
    /// The feedback line under the board (ui-design-principles ruling 8).
    feedback: StaticText,
    /// The feedback line's default text colour, restored after a refusal.
    feedback_colour: Colour,
    /// The keyboard move's typed from-peg label, waiting for the to-peg.
    pending_from: Option<u32>,
    // Menu handles `refresh` touches (the menu is built in code, not from XRC).
    relabel_items: Vec<MenuItem>,
    recipe_menu: Menu,
    recipe_save_item: MenuItem,
    recipe_compare_item: MenuItem,
    // Tier-1 onboarding + always-visible history, built in code.
    config: Config,
    history_panel: Panel,
    history_header: StaticText,
    history_list: ListBox,
    history_back: Button,
    history_toggle: MenuItem,
    /// History review (clicking a history row): how many moves the board shows
    /// and the board after them, or None for the live game. While set, a move
    /// first asks to delete the later moves (`confirm_leave_review`).
    review: Option<(usize, HanoiGame)>,
    // Disc drag-drop (spike): the physical peg (0,1,2) whose top disc is being
    // dragged, its size, and the cursor position on the board panel.
    drag_src: Option<usize>,
    drag_size: u32,
    drag_x: i32,
    drag_y: i32,
}

impl GuiState {
    /// Run a command through a transient [`GameSession`] borrowing the shared
    /// registry (moving the game/labelling/recorder in and back out).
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

    /// Save the current (won) solution under `name`; returns the confirmation.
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

    /// Start a fresh `n`-disc game. The `won_once` latch is NOT reset — Tier 2
    /// stays unlocked for the rest of the session once earned (feature-spec §3.5).
    fn new_game(&mut self, n: u32) {
        self.disc_count = n;
        self.game = HanoiGame::with_pegs(n, self.start_peg, self.goal_peg)
            .expect("the New Game dialog only accepts a valid peg pair");
        self.labelling = Labelling::OneTwoThree;
        self.recorder = Recorder::new();
        self.review = None;
        self.won_via_apply = false;
        self.saved_current = false;
    }

    /// The default name for saving this game's solution (feature-spec §4.5):
    /// `solve-<N>-<start>to<goal>`, the pegs 1-indexed.
    fn default_recipe_name(&self) -> String {
        hanoigame::presenter::default_recipe_name(
            self.game.num_disks as usize,
            self.game.start_peg as u32 + 1,
            self.game.goal_peg as u32 + 1,
        )
    }

    /// The game the board shows: the reviewed state, or the live game.
    fn board(&self) -> &HanoiGame {
        self.review.as_ref().map_or(&self.game, |(_, game)| game)
    }

    fn is_won(&self) -> bool {
        self.game.check_win_condition()
    }

    fn min_moves(&self) -> u64 {
        (1u64 << self.game.num_disks) - 1
    }

    /// The text board, horizontally centred and pushed to the bottom of the text
    /// control — matching the wxPython TextBoardRenderer (which the maintainer
    /// prefers), rather than sitting top-left. Recomputed on every refresh from
    /// the control's current size (wxDragon exposes no resize hook, so a bare
    /// window-resize reflows only on the next state change — close enough).
    fn centred_board_text(&self) -> String {
        let lines: Vec<String> = presenter::render(self.board(), self.labelling);
        let Some(first) = lines.first() else {
            return String::new();
        };
        let size: Size = self.board_text.get_size();
        let char_w: i32 = self.board_text.get_char_width().max(1);
        let line_h: i32 = self.board_text.get_char_height().max(1);
        let visible_cols: i32 = (size.width / char_w).max(1);
        let visible_rows: i32 = (size.height / line_h).max(1);
        let line_width: i32 = first.chars().count() as i32;
        let h_pad: usize = ((visible_cols - line_width) / 2).max(0) as usize;
        let pad: String = " ".repeat(h_pad);
        let centred: Vec<String> = lines.iter().map(|l| format!("{pad}{l}")).collect();
        // -1 of slack so the bottom line isn't under a horizontal scrollbar.
        let v_pad: usize = (visible_rows - centred.len() as i32 - 1).max(0) as usize;
        format!("{}{}", "\n".repeat(v_pad), centred.join("\n"))
    }

    /// Redraw the board and re-sync every control to the session.
    fn refresh(&self) {
        // Board.
        self.board_text.set_value(&self.centred_board_text());
        if self.graphics_mode {
            self.board_graphics.refresh(true, None);
        }

        // Relabel-menu bullets (active permutation marked; display-only). The
        // items are NORMAL (not radio) — a radio's checked state is unreliable on
        // wxGTK — so the active one is marked by rewriting its label. Tier-2
        // gating: each item is enabled only once `won_once`.
        let current: [u32; 3] =
            [0, 1, 2].map(|i| (change_labels_on_pegs(self.labelling, i) + 1) as u32);
        for (item, perm) in self.relabel_items.iter().zip(RELABEL_PERMS.iter()) {
            let marker: &str = if *perm == current {
                "\u{25CF}  "
            } else {
                "    "
            };
            item.set_label(&format!("{marker}{} {} {}", perm[0], perm[1], perm[2]));
            item.enable(self.won_once);
        }

        // Tier-2 gating (dim, don't remove): the Relabel and Recipe top menus are
        // disabled until the first win, then stay enabled for the session. Save
        // is enabled only on a won game.
        if let Some(mb) = self.frame.get_menu_bar() {
            mb.enable_top(1, self.won_once); // Relabel pegs
            mb.enable_top(2, self.won_once); // Recipe
        }
        self.recipe_save_item.enable(self.is_won());

        self.update_history();
        self.update_goal();
        self.frame
            .set_status_text(&format!("Moves: {}", self.game.current_moves), 1);
    }

    /// Shows `text` on the feedback line under the board, a refused action in the
    /// error colour (ui-design-principles ruling 8). An empty text keeps the line's
    /// height, so the board does not move.
    fn set_feedback(&self, text: &str, refused: bool) {
        let error: Colour = if wxdragon::appearance::is_system_dark_mode() {
            Colour::rgb(255, 120, 120)
        } else {
            Colour::rgb(190, 0, 0)
        };
        self.feedback
            .set_foreground_color(if refused { error } else { self.feedback_colour });
        self.feedback
            .set_label(if text.is_empty() { " " } else { text });
        self.feedback.refresh(true, None);
    }

    /// Repopulate the always-visible move-history panel from the recorder: every
    /// move this game in the default 1-2-3 labels, with a live count vs 2^N-1.
    /// The selected row is the move the board shows (the reviewed move, or the
    /// last move in the live game), so Up and Down step on from it.
    fn update_history(&self) {
        let tally: Vec<String> = format_move_tally(&self.recorder.default_moves);
        self.history_list.clear();
        for line in &tally {
            self.history_list.append(line);
        }
        let shown: Option<usize> = match &self.review {
            Some((count, _)) => Some(*count as usize),
            None => (!tally.is_empty()).then_some(tally.len()),
        };
        if let Some(count) = shown {
            self.history_list.set_selection(count as u32 - 1, true);
        }
        self.history_back.enable(self.review.is_some());
        self.history_header.set_label(&history_header_text(
            self.recorder.default_moves.len(),
            self.min_moves(),
        ));
    }

    /// The how-to-move line under the board, or the pending from-peg.
    fn show_move_hint(&self) {
        let text: String = match self.pending_from {
            None => {
                "Drag a top disc onto another peg, or type the from-peg number, then the to-peg \
                     number (Esc cancels)."
                    .to_string()
            }
            Some(label) => format!("From peg {label}: type the to-peg number (Esc cancels)."),
        };
        self.move_hint.set_label(&text);
    }

    /// The persistent goal line in the status bar (field 0) for the current disc
    /// count; the full rules live in the How-to-Play panel, so this stays terse.
    fn update_goal(&self) {
        self.frame.set_status_text(
            &presenter::format_goal(self.game.num_disks, self.game.start_peg, self.game.goal_peg),
            0,
        );
    }
}

/// On a win (the teaching hinge, feature-spec §4.9): unlock Tier 2, note the
/// result in the status bar, and show the win pop-up on EVERY win (the recipe
/// teaching in it on the first win only). Callers show the modal §4.8 rebinding
/// view first, so the pop-up follows it. The save is offered at the new-game
/// boundary (see `maybe_offer_save_before_discard`). No-op when the game is not
/// won.
fn celebrate_win(state: &Rc<RefCell<GuiState>>) {
    let (frame, lines): (Frame, Vec<String>) = {
        let mut st: std::cell::RefMut<'_, GuiState> = state.borrow_mut();
        if !st.is_won() {
            return;
        }
        let first_win: bool = !st.won_once;
        st.won_once = true;
        st.refresh();
        let lines: Vec<String> = hanoigame::presenter::format_win_celebration(
            st.game.num_disks as usize,
            u64::from(st.game.current_moves),
            st.min_moves(),
            first_win,
        );
        if let Some(first) = lines.first() {
            st.set_feedback(first, false);
        }
        (st.frame.clone(), lines)
    };

    let dlg: Dialog = Dialog::builder(&frame, "You solved it!").build();
    let heading: StaticText = StaticText::builder(&dlg).with_label(&lines[0]).build();
    if let Some(head_font) = Font::builder()
        .with_point_size(13)
        .with_weight(FontWeight::Bold)
        .build()
    {
        heading.set_font(&head_font);
    }
    let rest: String = if lines.len() > 1 {
        lines[1..].join("\n")
    } else {
        String::new()
    };
    let body: StaticText = StaticText::builder(&dlg).with_label(&rest).build();
    let got_it: Button = Button::builder(&dlg).with_label("Got it").build();

    let foot_row: BoxSizer = BoxSizer::builder(Orientation::Horizontal).build();
    foot_row.add_stretch_spacer(1);
    foot_row.add(&got_it, 0, SizerFlag::AlignCenterVertical, 0);
    let sizer: BoxSizer = BoxSizer::builder(Orientation::Vertical).build();
    sizer.add(&heading, 0, SizerFlag::All, 12);
    sizer.add(
        &body,
        0,
        SizerFlag::Left | SizerFlag::Right | SizerFlag::Bottom,
        12,
    );
    sizer.add_sizer(
        &foot_row,
        0,
        SizerFlag::Expand | SizerFlag::Left | SizerFlag::Right | SizerFlag::Bottom,
        12,
    );
    dlg.set_sizer(sizer, true);
    dlg.fit();
    dlg.centre();
    {
        let d: Dialog = dlg.clone();
        got_it.on_click(move |_| d.end_modal(ID_OK));
    }
    dlg.show_modal();
}

/// At a discard point (new game), if the finished game was won by hand and not
/// yet saved, offer to save its solution as a recipe first (save-before-you-
/// close; the win-celebration UX doc). No-op otherwise.
fn maybe_offer_save_before_discard(state: &Rc<RefCell<GuiState>>) {
    let frame: Frame = {
        let st: std::cell::Ref<'_, GuiState> = state.borrow();
        if !st.is_won() || st.won_via_apply || st.saved_current {
            return;
        }
        st.frame.clone()
    };
    let dlg: Dialog = Dialog::builder(&frame, "Save solution?").build();
    let label: StaticText = StaticText::builder(&dlg)
        .with_label("Save your solution as a recipe before starting over?")
        .build();
    let save_btn: Button = Button::builder(&dlg).with_label("Save").build();
    let discard: Button = Button::builder(&dlg).with_label("Don't save").build();
    let foot: BoxSizer = BoxSizer::builder(Orientation::Horizontal).build();
    foot.add_stretch_spacer(1);
    foot.add(&discard, 0, SizerFlag::Right, 6);
    foot.add(&save_btn, 0, SizerFlag::AlignCenterVertical, 0);
    let sizer: BoxSizer = BoxSizer::builder(Orientation::Vertical).build();
    sizer.add(&label, 0, SizerFlag::All, 12);
    sizer.add_sizer(
        &foot,
        0,
        SizerFlag::Expand | SizerFlag::Left | SizerFlag::Right | SizerFlag::Bottom,
        12,
    );
    dlg.set_sizer(sizer, true);
    dlg.fit();
    dlg.centre();
    {
        let d: Dialog = dlg.clone();
        save_btn.on_click(move |_| d.end_modal(ID_OK));
    }
    {
        let d: Dialog = dlg.clone();
        discard.on_click(move |_| d.end_modal(ID_CANCEL));
    }
    if dlg.show_modal() == ID_OK {
        on_save(state);
    }
}

// --- Handlers ---------------------------------------------------------------

/// Clicking (or arrowing to) a history row: show the board as it was after that
/// move. The last move is the live game, so selecting it leaves review.
fn on_history_select(state: &Rc<RefCell<GuiState>>) {
    let mut st: std::cell::RefMut<'_, GuiState> = state.borrow_mut();
    let Some(row) = st.history_list.get_selection() else {
        return;
    };
    let count: usize = row as usize + 1;
    let total: usize = st.recorder.default_moves.len();
    if count >= total {
        st.review = None;
        st.set_feedback("", false);
    } else {
        let game: HanoiGame = replay_default_moves(
            st.game.num_disks,
            st.game.start_peg,
            st.game.goal_peg,
            &st.recorder.default_moves[..count],
        )
        .expect("the recorder only holds moves that were legal when made");
        st.review = Some((count, game));
        st.set_feedback(
            &format!("Reviewing move {count} of {total}. Make a move to continue from here, or Back to current."),
            false,
        );
    }
    st.refresh();
}

/// "Back to current": leave review and show the live game again.
fn on_history_back(state: &Rc<RefCell<GuiState>>) {
    let mut st: std::cell::RefMut<'_, GuiState> = state.borrow_mut();
    st.review = None;
    st.set_feedback("", false);
    st.refresh();
}

/// Before a move or an apply while reviewing, ask whether to continue from the
/// reviewed move, deleting every later one. True when the caller may go on (not
/// reviewing, or the student said yes and the later moves were deleted).
fn confirm_leave_review(state: &Rc<RefCell<GuiState>>) -> bool {
    let (frame, count, total): (Frame, usize, usize) = {
        let st: std::cell::Ref<'_, GuiState> = state.borrow();
        let Some((count, _)) = &st.review else {
            return true;
        };
        (st.frame.clone(), *count, st.recorder.default_moves.len())
    };
    let later: String = if count + 1 == total {
        format!("move {total}")
    } else {
        format!("moves {}\u{2013}{total}", count + 1)
    };
    let answer: i32 = MessageDialog::builder(
        &frame,
        &format!("Continue from move {count}? This deletes {later}."),
        "Continue from here?",
    )
    .with_style(MessageDialogStyle::YesNo | MessageDialogStyle::IconQuestion)
    .build()
    .show_modal();
    let mut st: std::cell::RefMut<'_, GuiState> = state.borrow_mut();
    if answer != ID_YES {
        st.refresh(); // snap a dragged disc back onto the reviewed board
        return false;
    }
    if let Some((count, game)) = st.review.take() {
        st.game = game;
        st.recorder.truncate(count);
        // The game changed, so a saved or replayed win no longer describes it.
        st.saved_current = false;
        st.won_via_apply = false;
    }
    true
}

/// The keyboard move: a peg number picks the from-peg, the next one moves there
/// (through `on_move`, like a drop); Esc cancels. Other keys go on.
fn on_key(state: &Rc<RefCell<GuiState>>, ev: &WindowEventData) {
    let WindowEventData::Keyboard(key_event) = ev else {
        ev.skip(true);
        return;
    };
    let key: i32 = key_event.get_key_code().unwrap_or(0);
    let move_to: Option<(u32, u32)> = {
        let mut st: std::cell::RefMut<'_, GuiState> = state.borrow_mut();
        let label: Option<u32> = match key {
            k if (i32::from(b'1')..=i32::from(b'3')).contains(&k) => {
                Some((k - i32::from(b'0')) as u32)
            }
            WXK_ESCAPE => {
                st.pending_from = None;
                None
            }
            _ => {
                ev.skip(true);
                return;
            }
        };
        let pending: Option<u32> = st.pending_from.take();
        let move_to: Option<(u32, u32)> = match (pending, label) {
            (None, Some(label)) => {
                st.pending_from = Some(label);
                None
            }
            (Some(from_label), Some(to_label)) if from_label != to_label => {
                Some((from_label, to_label))
            }
            _ => None,
        };
        st.show_move_hint();
        move_to
    };
    if let Some((from_label, to_label)) = move_to {
        on_move(state, from_label, to_label);
    }
}

fn on_move(state: &Rc<RefCell<GuiState>>, from_label: u32, to_label: u32) {
    if !confirm_leave_review(state) {
        return;
    }
    let moves_for_dialog: Option<Vec<(u32, u32)>> = {
        let mut st: std::cell::RefMut<'_, GuiState> = state.borrow_mut();
        let relabelled: bool = st.labelling != Labelling::OneTwoThree;
        let result: DispatchResult = st.dispatch(&Command::Move {
            from_label,
            to_label,
        });
        let refused: bool = !result.lines.is_empty();
        let (status, moves): (String, Option<Vec<(u32, u32)>>) =
            if let Some(line) = result.lines.first() {
                (line.clone(), None)
            } else {
                (
                    format!("Moved {from_label} \u{2192} {to_label}."),
                    if relabelled {
                        Some(vec![(from_label, to_label)])
                    } else {
                        None
                    },
                )
            };
        st.set_feedback(&status, refused);
        st.refresh();
        moves
    };
    if let Some(moves) = moves_for_dialog {
        let (frame, labelling): (Frame, Labelling) = {
            let st: std::cell::Ref<'_, GuiState> = state.borrow();
            (st.frame.clone(), st.labelling)
        };
        show_rebinding(&frame, "Rebinding for your move", &moves, labelling);
    }
    celebrate_win(state);
}

/// The move-history panel's count line.
fn history_header_text(count: usize, optimal: u64) -> String {
    let noun: &str = if count == 1 { "move" } else { "moves" };
    format!("{count} {noun}  optimal {optimal} (default 1-2-3 labels)")
}

/// The fixed-width font every text view that shows aligned columns uses (the
/// text board, the move history, the recipe and rebinding views), as the
/// Python oracle's `wx.FONTFAMILY_TELETYPE`. `None` if the font can't be built.
fn monospace_font() -> Option<Font> {
    Font::builder()
        .with_point_size(11)
        .with_family(FontFamily::Teletype)
        .build()
}

/// The rows of the three-panel rebinding view as aligned monospace text: the
/// move in the recipe's labels | the label->peg key | the rebound move. A key
/// cell is marked `>` when it is one of the two bindings that move `selected`
/// (a row index) uses. Row 0 is the header.
fn rebinding_rows(
    moves: &[(u32, u32)],
    labelling: Labelling,
    selected: Option<usize>,
) -> Vec<String> {
    let key: [(u32, u32); 3] = rebinding(labelling);
    let rebound: Vec<(u32, u32)> = rebound_moves(moves, labelling);
    let used: Option<(u32, u32)> = selected.map(|i| moves[i]);
    let rows: usize = moves.len().max(key.len());
    let mut lines: Vec<String> = vec![format!(
        "{:<20}| {:<20}| {}",
        "Recipe (its labels)", "Rebinding", "Rebound (pegs)"
    )];
    for i in 0..rows {
        let left: String = moves
            .get(i)
            .map(|&(from_label, to_label)| format!("{}: {from_label} -> {to_label}", i + 1))
            .unwrap_or_default();
        let mid: String = key
            .get(i)
            .map(|&(label, peg)| {
                let marked: bool = used
                    .is_some_and(|(from_label, to_label)| label == from_label || label == to_label);
                format!(
                    "{} label {label} -> peg {peg}",
                    if marked { ">" } else { " " }
                )
            })
            .unwrap_or_default();
        let right: String = rebound
            .get(i)
            .map(|&(from_peg, to_peg)| format!("{}: {from_peg} -> {to_peg}", i + 1))
            .unwrap_or_default();
        lines.push(format!("{left:<20}| {mid:<20}| {right}"));
    }
    lines
}

/// The three-panel rebinding view (feature-spec §4.8) as ONE list box, one
/// row per move: wxDragon's `ListBox` cannot read or set its scroll position,
/// so the three columns live in one control, which keeps them scrolling and
/// selecting together. Selecting a move row marks the two key bindings it uses.
fn show_rebinding(frame: &Frame, title: &str, moves: &[(u32, u32)], labelling: Labelling) {
    if labelling == Labelling::OneTwoThree {
        return;
    }
    let dlg: Dialog = Dialog::builder(frame, title).with_size(640, 460).build();
    let mono: Option<Font> = monospace_font();
    let rows: Vec<String> = rebinding_rows(moves, labelling, None);
    let header: StaticText = StaticText::builder(&dlg).with_label(&rows[0]).build();
    let list: ListBox = ListBox::builder(&dlg).build();
    if let Some(font) = mono.as_ref() {
        header.set_font(font);
        list.set_font(font);
    }
    let body: Vec<&str> = rows[1..].iter().map(String::as_str).collect();
    list.set_items(&body);
    let moves_owned: Vec<(u32, u32)> = moves.to_vec();
    let list_for_select: ListBox = list.clone();
    list.on_selection_changed(move |_| {
        let Some(row) = list_for_select.get_selection() else {
            return;
        };
        let row: usize = row as usize;
        if row >= moves_owned.len() {
            return;
        }
        let marked: Vec<String> = rebinding_rows(&moves_owned, labelling, Some(row));
        for (i, line) in marked[1..].iter().enumerate() {
            list_for_select.set_string(i as u32, line);
        }
        list_for_select.set_selection(row as u32, true);
    });
    let close: Button = Button::builder(&dlg).with_label("Close").build();
    let sizer: BoxSizer = BoxSizer::builder(Orientation::Vertical).build();
    sizer.add(
        &header,
        0,
        SizerFlag::Expand | SizerFlag::Left | SizerFlag::Right | SizerFlag::Top,
        8,
    );
    sizer.add(&list, 1, SizerFlag::Expand | SizerFlag::All, 8);
    sizer.add(&close, 0, SizerFlag::All, 8);
    dlg.set_sizer(sizer, true);
    let dlg_for_close: Dialog = dlg.clone();
    close.on_click(move |_| dlg_for_close.end_modal(ID_OK));
    dlg.show_modal();
}

fn on_relabel(state: &Rc<RefCell<GuiState>>, perm: [u32; 3]) {
    let mut st: std::cell::RefMut<'_, GuiState> = state.borrow_mut();
    let result: DispatchResult = st.dispatch(&Command::Relabel(perm));
    if let Some(line) = result.lines.first() {
        st.set_feedback(line, false);
    }
    st.refresh();
}

/// New Game: a dialog with the disc count and the start and goal pegs (peg 1
/// and peg 3 preselected; feature-spec §4.1). Choosing the same peg for both
/// shows the reason in the dialog, which stays open.
fn on_new_game(state: &Rc<RefCell<GuiState>>) {
    let (frame, current, start_peg, goal_peg): (Frame, u32, usize, usize) = {
        let st: std::cell::Ref<'_, GuiState> = state.borrow();
        (st.frame.clone(), st.disc_count, st.start_peg, st.goal_peg)
    };
    let dlg: Dialog = Dialog::builder(&frame, "New Game").build();
    let discs: SpinCtrl = SpinCtrl::builder(&dlg)
        .with_min_value(1)
        .with_max_value(MAX_DISKS as i32)
        .with_initial_value(current as i32)
        .build();
    let peg_names: Vec<String> = (1..=3).map(|peg| format!("Peg {peg}")).collect();
    let start: Choice = Choice::builder(&dlg)
        .with_choices(peg_names.clone())
        .with_selection(Some(start_peg as u32))
        .build();
    let goal: Choice = Choice::builder(&dlg)
        .with_choices(peg_names)
        .with_selection(Some(goal_peg as u32))
        .build();
    let reason: StaticText = StaticText::builder(&dlg).with_label("").build();
    let ok: Button = Button::builder(&dlg).with_label("OK").build();
    let cancel: Button = Button::builder(&dlg).with_label("Cancel").build();

    let sizer: BoxSizer = BoxSizer::builder(Orientation::Vertical).build();
    /// Add a "label: control" row to the New Game dialog's column.
    fn labelled_row<W: WxWidget>(dlg: &Dialog, sizer: &BoxSizer, label: &str, control: &W) {
        let row: BoxSizer = BoxSizer::builder(Orientation::Horizontal).build();
        let text: StaticText = StaticText::builder(dlg).with_label(label).build();
        row.add(
            &text,
            1,
            SizerFlag::AlignCenterVertical | SizerFlag::Right,
            12,
        );
        row.add(control, 0, SizerFlag::AlignCenterVertical, 0);
        sizer.add_sizer(
            &row,
            0,
            SizerFlag::Expand | SizerFlag::Left | SizerFlag::Right | SizerFlag::Top,
            12,
        );
    }
    labelled_row(&dlg, &sizer, "Discs:", &discs);
    labelled_row(&dlg, &sizer, "Start peg:", &start);
    labelled_row(&dlg, &sizer, "Goal peg:", &goal);
    sizer.add(&reason, 0, SizerFlag::Expand | SizerFlag::All, 12);
    let foot: BoxSizer = BoxSizer::builder(Orientation::Horizontal).build();
    foot.add_stretch_spacer(1);
    foot.add(&cancel, 0, SizerFlag::Right, 6);
    foot.add(&ok, 0, SizerFlag::AlignCenterVertical, 0);
    sizer.add_sizer(
        &foot,
        0,
        SizerFlag::Expand | SizerFlag::Left | SizerFlag::Right | SizerFlag::Bottom,
        12,
    );
    dlg.set_sizer(sizer, true);
    dlg.fit();
    dlg.centre();
    {
        let (d, start, goal, reason): (Dialog, Choice, Choice, StaticText) =
            (dlg.clone(), start.clone(), goal.clone(), reason.clone());
        ok.on_click(move |_| {
            let (start_label, goal_label): (u32, u32) = (
                start.get_selection().unwrap_or(0) + 1,
                goal.get_selection().unwrap_or(2) + 1,
            );
            match presenter::start_goal_error(start_label, goal_label) {
                None => d.end_modal(ID_OK),
                Some(why) => {
                    reason.set_label(why);
                    d.fit();
                }
            }
        });
    }
    {
        let d: Dialog = dlg.clone();
        cancel.on_click(move |_| d.end_modal(ID_CANCEL));
    }
    if dlg.show_modal() != ID_OK {
        return;
    }
    let n: u32 = discs.value().clamp(1, MAX_DISKS as i32) as u32;
    let (chosen_start, chosen_goal): (usize, usize) = (
        start.get_selection().unwrap_or(0) as usize,
        goal.get_selection().unwrap_or(2) as usize,
    );
    maybe_offer_save_before_discard(state);
    let mut st: std::cell::RefMut<'_, GuiState> = state.borrow_mut();
    st.start_peg = chosen_start;
    st.goal_peg = chosen_goal;
    st.new_game(n);
    st.set_feedback("", false);
    st.refresh();
}

fn on_new_game_same(state: &Rc<RefCell<GuiState>>) {
    maybe_offer_save_before_discard(state);
    let mut st: std::cell::RefMut<'_, GuiState> = state.borrow_mut();
    let n: u32 = st.disc_count;
    st.new_game(n);
    st.set_feedback("", false);
    st.refresh();
}

fn on_save(state: &Rc<RefCell<GuiState>>) {
    let (frame, default, won): (Frame, String, bool) = {
        let st: std::cell::Ref<'_, GuiState> = state.borrow();
        (st.frame.clone(), st.default_recipe_name(), st.is_won())
    };
    if !won {
        return;
    }
    let dlg: TextEntryDialog = TextEntryDialog::builder(&frame, "Recipe name:", "Save Recipe")
        .with_default_value(&default)
        .build();
    if dlg.show_modal() != ID_OK {
        return;
    }
    let Some(name) = dlg.get_value() else { return };
    let name: String = name.trim().to_string();
    if name.is_empty() {
        return;
    }
    {
        let mut st: std::cell::RefMut<'_, GuiState> = state.borrow_mut();
        let msg: String = st.save(&name);
        st.saved_current = true;
        st.set_feedback(&msg, false);
        st.refresh();
    }
    // Recipes changed, so rebuild the Recipe menu's per-recipe submenus.
    rebuild_recipe_menu(state);
}

/// Recipe menu → <name> → View: show a saved recipe's steps; under a
/// relabelling, the three-panel rebinding view instead.
fn view_recipe(state: &Rc<RefCell<GuiState>>, name: &str) {
    /// Show `lines` in a MONOSPACE dialog. The rebinding / recipe-show text is laid out as
    /// aligned columns assuming a fixed-width font (like the CLI/TUI); a `MessageDialog` uses
    /// a proportional font, which collapses the columns. A read-only teletype `TextCtrl`
    /// keeps the columns aligned, matching the Python wx.
    fn show_monospace_dialog(parent: &Frame, title: &str, lines: &[String]) {
        let dlg: Dialog = Dialog::builder(parent, title).with_size(640, 460).build();
        let text: TextCtrl = TextCtrl::builder(&dlg)
            .with_style(TextCtrlStyle::MultiLine | TextCtrlStyle::ReadOnly)
            .build();
        if let Some(mono) = monospace_font() {
            text.set_font(&mono);
        }
        text.set_value(&lines.join("\n"));
        let close: Button = Button::builder(&dlg).with_label("Close").build();
        let sizer: BoxSizer = BoxSizer::builder(Orientation::Vertical).build();
        sizer.add(&text, 1, SizerFlag::Expand | SizerFlag::All, 8);
        sizer.add(&close, 0, SizerFlag::All, 8);
        dlg.set_sizer(sizer, true);
        let dlg_for_close: Dialog = dlg.clone();
        close.on_click(move |_| dlg_for_close.end_modal(ID_OK));
        dlg.show_modal();
    }

    let (frame, relabelled, moves): (Frame, bool, Option<Vec<(u32, u32)>>) = {
        let st: std::cell::Ref<'_, GuiState> = state.borrow();
        let moves: Option<Vec<(u32, u32)>> = st.registry.get(name).map(|r| r.default_moves.clone());
        (
            st.frame.clone(),
            st.labelling != Labelling::OneTwoThree,
            moves,
        )
    };
    if relabelled {
        if let Some(moves) = moves {
            let labelling: Labelling = state.borrow().labelling;
            show_rebinding(
                &frame,
                &format!("Recipe '{name}' - rebinding"),
                &moves,
                labelling,
            );
        }
        return;
    }
    let lines: Vec<String> = {
        let mut st: std::cell::RefMut<'_, GuiState> = state.borrow_mut();
        st.dispatch(&Command::Show(name.to_string())).lines
    };
    show_monospace_dialog(&frame, &format!("Recipe '{name}'"), &lines);
}

/// Recipe → Compare Recipes (feature-spec §4.12): two recipe choosers over the
/// comparison. The heading and the renaming table, the two recipes' moves, and
/// the selected step renamed with the summary. The moves are ONE rich text view
/// with two columns: wxDragon has no list box whose rows can be coloured (no
/// `HtmlListBox`), and one view keeps the recipes scrolling together. A click
/// on a row selects that step, which is highlighted. To the right of everything,
/// the roles I, T and G as variables, each recipe's peg for each. Every peg
/// number is in its role's colour, so a peg of the first recipe and its image in
/// the second share a colour. Modal, like View.
fn show_compare_dialog(state: &Rc<RefCell<GuiState>>) {
    /// The comparison of the recipes chosen in `first` and `second`, or the
    /// refusal; `None` when a choice is empty.
    fn chosen(
        state: &Rc<RefCell<GuiState>>,
        first: &Choice,
        second: &Choice,
    ) -> Option<Result<Comparison, &'static str>> {
        let st: std::cell::Ref<'_, GuiState> = state.borrow();
        let a: &Recipe = st.registry.get(&first.get_string_selection()?)?;
        let b: &Recipe = st.registry.get(&second.get_string_selection()?)?;
        Some(compare(a, b))
    }

    /// Append coloured segments to a rich text control. SetDefaultStyle merges,
    /// so a plain piece names the plain colour, or it would keep the last peg's.
    fn append(text: &TextCtrl, segments: &[Segment]) {
        append_on(text, segments, None);
    }

    /// [`append`], each piece on `background` when one is given.
    fn append_on(text: &TextCtrl, segments: &[Segment], background: Option<Colour>) {
        let mono: Option<Font> = monospace_font();
        let bold: Option<Font> = Font::builder()
            .with_point_size(11)
            .with_family(FontFamily::Teletype)
            .with_weight(FontWeight::Bold)
            .build();
        for (piece, colour_label) in segments {
            let mut attr: TextAttr = TextAttr::new();
            if *colour_label == 0 {
                attr.set_text_colour(match background {
                    Some(_) => colour((0, 0, 0)),
                    None => SystemSettings::get_colour(SystemColour::WindowText),
                });
                if let Some(font) = &mono {
                    attr.set_font(font);
                }
            } else {
                attr.set_text_colour(colour(label_rgb(*colour_label as usize - 1)));
                if let Some(font) = &bold {
                    attr.set_font(font);
                }
            }
            attr.set_background_colour(
                background.unwrap_or(SystemSettings::get_colour(SystemColour::Window)),
            );
            text.set_default_style(&attr);
            text.append_text(piece);
        }
    }

    /// Write the two recipes' moves side by side, one line per step under a
    /// header line, each peg number coloured; the line of step `selected`
    /// (0-indexed) is highlighted and scrolled into view.
    fn draw_moves(moves: &TextCtrl, comparison: &Comparison, selected: usize) {
        let lefts: Vec<Vec<Segment>> = comparison_list_segments(comparison, false)
            .into_iter()
            .map(|cell| cell.into_iter().filter(|(text, _)| text != "  *").collect())
            .collect();
        let rights: Vec<Vec<Segment>> = comparison_list_segments(comparison, true);
        let width_of =
            |cell: &[Segment]| -> usize { cell.iter().map(|(text, _)| text.chars().count()).sum() };
        let width: usize = lefts
            .iter()
            .map(|cell| width_of(cell))
            .chain([comparison.first.name.chars().count()])
            .max()
            .unwrap_or(0);
        // A pale row with dark plain text, in place of the theme's highlight,
        // on which no label colour reads.
        let highlight: Colour = colour((228, 228, 228));
        moves.clear();
        append(
            moves,
            &[(
                format!(
                    "  {:<width$} | {}",
                    comparison.first.name, comparison.second.name
                ),
                0,
            )],
        );
        let mut selected_at: i64 = 0;
        for (step, (left, right)) in lefts.iter().zip(&rights).enumerate() {
            append(moves, &[("\n".to_string(), 0)]);
            if step == selected {
                selected_at = moves.get_last_position();
            }
            let mut line: Vec<Segment> = vec![("  ".to_string(), 0)];
            line.extend(left.iter().cloned());
            line.push((format!("{} | ", " ".repeat(width - width_of(left))), 0));
            line.extend(right.iter().cloned());
            append_on(moves, &line, (step == selected).then_some(highlight));
        }
        moves.set_insertion_point(selected_at);
    }

    /// Write step `step` (1-indexed), renamed, and the summary.
    fn draw_step(bottom: &TextCtrl, comparison: &Comparison, step: usize) {
        bottom.clear();
        append(bottom, &renamed_step_segments(comparison, step));
        append(
            bottom,
            &[(format!("\n{}", comparison_summary(comparison)), 0)],
        );
        bottom.set_insertion_point(0);
    }

    /// Redraw everything for the recipes chosen in `first` and `second`.
    fn draw(
        state: &Rc<RefCell<GuiState>>,
        widgets: &(TextCtrl, TextCtrl, TextCtrl, TextCtrl),
        first: &Choice,
        second: &Choice,
    ) {
        let (top, moves, bottom, variables): &(TextCtrl, TextCtrl, TextCtrl, TextCtrl) = widgets;
        top.clear();
        bottom.clear();
        moves.clear();
        variables.clear();
        match chosen(state, first, second) {
            None => {}
            Some(Err(refusal)) => append(top, &[(refusal.to_string(), 0)]),
            Some(Ok(comparison)) => {
                append(
                    top,
                    &[(
                        format!("{}\nRenaming:\n", comparison_heading(&comparison)),
                        0,
                    )],
                );
                let names: [&str; 2] = [&comparison.first.name, &comparison.second.name];
                let width: usize = names[0].chars().count().max("peg 1".len());
                append(
                    top,
                    &[(format!("  {:<width$}   {}\n", names[0], names[1]), 0)],
                );
                for (left, right) in renaming_rows(&comparison) {
                    append(
                        top,
                        &[
                            ("  ".to_string(), 0),
                            (format!("{:<width$}", left.0), left.1),
                            ("   ".to_string(), 0),
                            (format!("{}\n", right.0), right.1),
                        ],
                    );
                }
                top.set_insertion_point(0);
                append(
                    variables,
                    &[(
                        format!("Variables:\n  {:<width$}   {}\n", names[0], names[1]),
                        0,
                    )],
                );
                for (left, right) in binding_rows(&comparison) {
                    append(
                        variables,
                        &[
                            ("  ".to_string(), 0),
                            (format!("{:<width$}", left.0), left.1),
                            ("   ".to_string(), 0),
                            (format!("{}\n", right.0), right.1),
                        ],
                    );
                }
                append(
                    variables,
                    &[(format!("\n{}", ROLE_LEGEND.replace(", ", "\n")), 0)],
                );
                append(
                    variables,
                    &[(format!("\n\n{REBINDING_HEADING}:").replace(" (", "\n("), 0)],
                );
                for (from, to) in hanoigame::recipe::rebinding_rows(&comparison) {
                    append(
                        variables,
                        &[("\n  ".to_string(), 0), from, (" -> ".to_string(), 0), to],
                    );
                }
                variables.set_insertion_point(0);
                draw_moves(moves, &comparison, 0);
                draw_step(bottom, &comparison, 1);
            }
        }
    }

    let (frame, names): (Frame, Vec<String>) = {
        let st: std::cell::Ref<'_, GuiState> = state.borrow();
        (st.frame.clone(), st.registry.names())
    };
    if names.len() < 2 {
        return;
    }
    let dlg: Dialog = Dialog::builder(&frame, "Compare recipes")
        .with_size(720, 600)
        .build();
    let first: Choice = Choice::builder(&dlg)
        .with_choices(names.clone())
        .with_selection(Some(0))
        .build();
    let second: Choice = Choice::builder(&dlg)
        .with_choices(names)
        .with_selection(Some(1))
        .build();
    let with: StaticText = StaticText::builder(&dlg).with_label("with").build();
    let rich = || -> TextCtrl {
        TextCtrl::builder(&dlg)
            .with_style(TextCtrlStyle::MultiLine | TextCtrlStyle::ReadOnly | TextCtrlStyle::Rich2)
            .build()
    };
    let top: TextCtrl = rich();
    top.set_min_size(Size::new(-1, 130));
    let moves: TextCtrl = rich();
    let variables: TextCtrl = rich();
    variables.set_min_size(Size::new(240, -1));
    let bottom: TextCtrl = rich();
    bottom.set_min_size(Size::new(-1, 56));
    let close: Button = Button::builder(&dlg).with_label("Close").build();
    let choosers: BoxSizer = BoxSizer::builder(Orientation::Horizontal).build();
    choosers.add(&first, 1, SizerFlag::Right, 8);
    choosers.add(&with, 0, SizerFlag::AlignCenterVertical, 0);
    choosers.add(&second, 1, SizerFlag::Left, 8);
    let main: BoxSizer = BoxSizer::builder(Orientation::Vertical).build();
    main.add(&top, 0, SizerFlag::Expand, 0);
    main.add(&moves, 1, SizerFlag::Expand | SizerFlag::Top, 8);
    main.add(&bottom, 0, SizerFlag::Expand | SizerFlag::Top, 8);
    // The variables, to the right of everything else.
    let body: BoxSizer = BoxSizer::builder(Orientation::Horizontal).build();
    body.add_sizer(&main, 1, SizerFlag::Expand, 0);
    body.add(&variables, 0, SizerFlag::Expand | SizerFlag::Left, 8);
    let sizer: BoxSizer = BoxSizer::builder(Orientation::Vertical).build();
    sizer.add_sizer(&choosers, 0, SizerFlag::Expand | SizerFlag::All, 8);
    sizer.add_sizer(
        &body,
        1,
        SizerFlag::Expand | SizerFlag::Left | SizerFlag::Right,
        8,
    );
    sizer.add(&close, 0, SizerFlag::All, 8);
    dlg.set_sizer(sizer, true);
    let widgets: (TextCtrl, TextCtrl, TextCtrl, TextCtrl) = (top, moves, bottom, variables);
    for choice in [first, second] {
        let state: Rc<RefCell<GuiState>> = Rc::clone(state);
        let widgets: (TextCtrl, TextCtrl, TextCtrl, TextCtrl) = widgets.clone();
        choice.on_selection_changed(move |_| draw(&state, &widgets, &first, &second));
    }
    {
        let state: Rc<RefCell<GuiState>> = Rc::clone(state);
        let (moves, bottom): (TextCtrl, TextCtrl) = (widgets.1.clone(), widgets.2.clone());
        widgets.1.on_mouse_left_up(move |_| {
            let Some((_, line)) = moves.position_to_xy(moves.get_insertion_point()) else {
                return;
            };
            let Some(Ok(comparison)) = chosen(&state, &first, &second) else {
                return;
            };
            if line < 1 || line as usize > comparison.rows.len() {
                return;
            }
            let step: usize = line as usize - 1;
            draw_moves(&moves, &comparison, step);
            draw_step(&bottom, &comparison, step + 1);
        });
    }
    draw(state, &widgets, &first, &second);
    let dlg_for_close: Dialog = dlg.clone();
    close.on_click(move |_| dlg_for_close.end_modal(ID_OK));
    dlg.show_modal();
}

/// Rebuild the Recipe menu's tail: one submenu per saved recipe (View / Apply),
/// or a disabled placeholder when none are saved. The head (Save, Compare +
/// separator, items 0-2) is kept; everything after is deleted and re-appended. Mirrors
/// `hanoigui.py` _rebuild_recipe_menu — point at the recipe, not a chooser verb.
fn rebuild_recipe_menu(state: &Rc<RefCell<GuiState>>) {
    let st: std::cell::Ref<'_, GuiState> = state.borrow();
    // Delete the stale tail (everything after Save, Compare + separator).
    let items: Vec<MenuItem> = st.recipe_menu.get_menu_items();
    for item in items.iter().skip(3) {
        st.recipe_menu.delete_item(item);
    }
    let names: Vec<String> = st.registry.names();
    // Comparing needs two recipes (feature-spec §4.12).
    st.recipe_compare_item.enable(names.len() >= 2);
    if names.is_empty() {
        if let Some(empty) = st.recipe_menu.append(
            ID_ANY as i32,
            "(no saved recipes yet)",
            "",
            ItemKind::Normal,
        ) {
            empty.enable(false);
        }
        return;
    }
    // Each saved recipe (in registry.names() sorted order) gets a submenu with
    // stable ids: View = ID_RECIPE_BASE + 2i, Apply = +2i+1. Dispatch is via
    // frame.on_menu_selected by id -- MenuItem::on_click is a no-op for menu-bar
    // items (its parent-window handle is null), so the handler decodes the id
    // back to this same sorted index.
    for (i, name) in names.iter().enumerate() {
        let Some(recipe) = st.registry.get(name) else {
            continue;
        };
        let label: String = format!(
            "{name}  ({} discs, peg {} to peg {}, {} moves)",
            recipe.disk_count,
            recipe.start_peg,
            recipe.goal_peg,
            recipe.default_moves.len()
        );
        let base: i32 = ID_RECIPE_BASE + 2 * i as i32;
        let submenu: Menu = Menu::builder().build();
        submenu.append(base, "&View", "Show this recipe's steps", ItemKind::Normal);
        submenu.append(
            base + 1,
            "&Apply",
            "Replay under the current labelling",
            ItemKind::Normal,
        );
        st.recipe_menu.append_submenu(submenu, &label, "");
    }
}

/// Swap the visible board renderer (graphics ↔ text) and re-sync the radios.
fn set_board_mode(state: &Rc<RefCell<GuiState>>, graphics: bool) {
    let mut st: std::cell::RefMut<'_, GuiState> = state.borrow_mut();
    st.graphics_mode = graphics;
    st.board_graphics.show(graphics);
    st.board_text.show(!graphics);
    st.frame.layout();
    st.refresh();
}

/// Show or hide the always-visible move-history panel (View → Move history).
fn toggle_history(state: &Rc<RefCell<GuiState>>) {
    let st: std::cell::Ref<'_, GuiState> = state.borrow();
    st.history_panel.show(st.history_toggle.is_checked());
    st.frame.layout();
}

/// Show the "How to Play" onboarding as a centered modal dialog: a heading, the
/// rules text, a flat-DC legal/illegal diagram, a "Don't show this again"
/// checkbox, and a "Got it" button. Shown once on first run (via `call_after`
/// from `main`) and reopenable from Help; the goal itself lives in the status
/// bar (ui-design-principles ruling 4 — a centered dialog, not an inline panel).
fn show_howto_dialog(state: &Rc<RefCell<GuiState>>) {
    /// Draw the legal/illegal-move teaching figure onto a DC: a smaller disc may
    /// rest on a larger one (left, allowed); a larger disc may never rest on a
    /// smaller one (right, forbidden). Mirrors `hanoigui.py` _LegalMoveDiagram
    /// (flat wxDC fills — wxDragon has no `wxGraphicsContext`).
    fn draw_legal_diagram(dc: &AutoBufferedPaintDC, w: i32, h: i32) {
        // Fill the panel background (AutoBufferedPaintDC must be painted fully).
        let bg: Colour = Colour::rgb(238, 238, 242);
        dc.gradient_fill_linear(DcRect::new(0, 0, w, h), bg, bg, GradientDirection::South);
        dc.set_background_mode(BackgroundMode::Transparent);
        let half: i32 = w / 2;
        draw_diagram_example(dc, 0, half, true);
        draw_diagram_example(dc, half, half, false);
    }

    let (frame, initial): (Frame, bool) = {
        let st: std::cell::Ref<'_, GuiState> = state.borrow();
        (
            st.frame.clone(),
            st.config.read_bool(CONFIG_SHOW_HOWTO, true),
        )
    };
    let dlg: Dialog = Dialog::builder(&frame, "How to Play").build();
    let heading: StaticText = StaticText::builder(&dlg).with_label("How to Play").build();
    if let Some(head_font) = Font::builder()
        .with_point_size(13)
        .with_weight(FontWeight::Bold)
        .build()
    {
        heading.set_font(&head_font);
    }
    let body: StaticText = StaticText::builder(&dlg).with_label(HOWTO_TEXT).build();
    let diagram: Panel = Panel::builder(&dlg).build();
    diagram.set_background_style(BackgroundStyle::Paint);
    diagram.set_min_size(Size::new(300, 108));
    {
        let d: Panel = diagram.clone();
        diagram.on_paint(move |_| {
            let dc: AutoBufferedPaintDC = AutoBufferedPaintDC::new(&d);
            let (w, h): (i32, i32) = dc.get_size();
            draw_legal_diagram(&dc, w, h);
        });
    }
    let dont_show: CheckBox = CheckBox::builder(&dlg)
        .with_label("Don't show this again")
        .build();
    dont_show.set_value(!initial);
    let got_it: Button = Button::builder(&dlg).with_label("Got it").build();

    let text_col: BoxSizer = BoxSizer::builder(Orientation::Vertical).build();
    text_col.add(&heading, 0, SizerFlag::Bottom, 6);
    text_col.add(&body, 0, SizerFlag::AlignLeft, 0);
    let top_row: BoxSizer = BoxSizer::builder(Orientation::Horizontal).build();
    top_row.add_sizer(&text_col, 1, SizerFlag::Expand | SizerFlag::Right, 12);
    top_row.add(&diagram, 0, SizerFlag::AlignCenterVertical, 0);
    let foot_row: BoxSizer = BoxSizer::builder(Orientation::Horizontal).build();
    foot_row.add(&dont_show, 0, SizerFlag::AlignCenterVertical, 0);
    foot_row.add_stretch_spacer(1);
    foot_row.add(&got_it, 0, SizerFlag::AlignCenterVertical, 0);
    let sizer: BoxSizer = BoxSizer::builder(Orientation::Vertical).build();
    sizer.add_sizer(&top_row, 0, SizerFlag::Expand | SizerFlag::All, 12);
    sizer.add_sizer(
        &foot_row,
        0,
        SizerFlag::Expand | SizerFlag::Left | SizerFlag::Right | SizerFlag::Bottom,
        12,
    );
    dlg.set_sizer(sizer, true);
    dlg.fit();
    dlg.centre();
    {
        let d: Dialog = dlg.clone();
        got_it.on_click(move |_| d.end_modal(ID_OK));
    }
    dlg.show_modal();
    // Persist the "don't show again" choice after the dialog closes.
    let st: std::cell::Ref<'_, GuiState> = state.borrow();
    st.config
        .write_bool(CONFIG_SHOW_HOWTO, !dont_show.get_value());
    st.config.flush(false);
}

fn main() {
    /// Recipe menu → <name> → Apply: replay the recipe under the current labelling;
    /// under a relabelling, pop the three-panel rebinding teaching view.
    fn apply_recipe_by_name(state: &Rc<RefCell<GuiState>>, name: &str) {
        if !confirm_leave_review(state) {
            return;
        }
        let (frame, relabelled, moves): (Frame, bool, Option<Vec<(u32, u32)>>) = {
            let st: std::cell::Ref<'_, GuiState> = state.borrow();
            let moves: Option<Vec<(u32, u32)>> =
                st.registry.get(name).map(|r| r.default_moves.clone());
            (
                st.frame.clone(),
                st.labelling != Labelling::OneTwoThree,
                moves,
            )
        };
        let labelling: Labelling = {
            let mut st: std::cell::RefMut<'_, GuiState> = state.borrow_mut();
            let result: DispatchResult = st.dispatch(&Command::Apply(name.to_string()));
            // The move count comes from the recipe, not the apply log (which omits
            // the per-step log under a relabelling, feature-spec §4.8).
            if let Some(count) = moves.as_ref().map(Vec::len) {
                st.set_feedback(&format!("Applied '{name}' \u{2014} {count} moves."), false);
            } else if let Some(last) = result.lines.last() {
                st.set_feedback(last, false);
            }
            st.refresh();
            if st.is_won() {
                st.won_via_apply = true;
            }
            st.labelling
        };
        if relabelled {
            if let Some(moves) = moves {
                show_rebinding(
                    &frame,
                    &format!("Rebinding for '{name}'"),
                    &moves,
                    labelling,
                );
            }
        }
        celebrate_win(state);
    }

    /// Draw the board. `drag_src`/`drag_size`/`drag_x`/`drag_y` describe the disc
    /// currently being dragged (if any): it is omitted from its home peg and drawn
    /// following the cursor.
    #[allow(clippy::too_many_arguments)]
    fn draw_board_dc(
        dc: &AutoBufferedPaintDC,
        w: i32,
        h: i32,
        game: &HanoiGame,
        labelling: Labelling,
        drag_src: Option<usize>,
        drag_size: u32,
        drag_x: i32,
        drag_y: i32,
    ) {
        // Vertical background gradient (top lighter), matching the wxPython renderer's
        // GraphicsContext gradient; the DC can't gradient-fill the rounded pegs/discs, so
        // those stay flat. Transparent text background so the label digits have no box.
        dc.gradient_fill_linear(
            DcRect::new(0, 0, w, h),
            Colour::rgb(45, 52, 68),
            Colour::rgb(20, 26, 38),
            GradientDirection::South,
        );
        dc.set_background_mode(BackgroundMode::Transparent);

        let n: u32 = game.num_disks;
        if n == 0 {
            return;
        }
        let relabelled: bool = labelling != Labelling::OneTwoThree;

        let margin: i32 = 20;
        let label_band_h: i32 = if relabelled { 60 } else { 36 };
        let base_h: i32 = 14;
        let avail_h: i32 = (h - 2 * margin - label_band_h - base_h).max(80);
        // A third of the width left between the margins (at least 80 px).
        let peg_zone_w: f64 = f64::from((w - 2 * margin).max(80)) / 3.0;
        let disc_h: f64 = (f64::from(avail_h) / f64::from(n.max(4)) * 0.92).min(30.0);
        let max_disc_w: f64 = peg_zone_w * 0.92;
        let peg_w: f64 = (max_disc_w * 0.07).max(8.0);
        let peg_h: f64 = f64::from(avail_h) * 0.95;
        let base_y: f64 = f64::from(h - margin - label_band_h - base_h);
        let peg_top_y: f64 = base_y - peg_h;
        let peg_centres: [f64; 3] = board_peg_centres(w);

        // Base bar.
        dc.set_pen(Colour::rgb(90, 64, 38), 1, PenStyle::Solid);
        dc.set_brush(Colour::rgb(150, 110, 70), BrushStyle::Solid);
        dc.draw_rounded_rectangle(margin, base_y as i32, w - 2 * margin, base_h, 4.0);

        // Pegs.
        for &cx in &peg_centres {
            dc.set_pen(Colour::rgb(120, 86, 50), 1, PenStyle::Solid);
            dc.set_brush(Colour::rgb(160, 120, 75), BrushStyle::Solid);
            dc.draw_rounded_rectangle(
                (cx - peg_w / 2.0) as i32,
                peg_top_y as i32,
                peg_w as i32,
                peg_h as i32,
                peg_w / 2.0,
            );
        }

        // Discs (bottom-up), coloured by size.
        for (p, stack) in game.towers.iter().enumerate() {
            let cx: f64 = peg_centres[p];
            for (idx, &size) in stack.iter().enumerate() {
                // Omit the disc currently being dragged from its home peg.
                if drag_src == Some(p) && idx + 1 == stack.len() {
                    continue;
                }
                let dw: f64 = disc_width(size, n, max_disc_w);
                let y: f64 = base_y - (idx as f64 + 1.0) * disc_h * 1.04;
                let rgb: (u8, u8, u8) = disc_rgb(size);
                dc.set_pen(darken(rgb, 0.45), 1, PenStyle::Solid);
                dc.set_brush(colour(rgb), BrushStyle::Solid);
                dc.draw_rounded_rectangle(
                    (cx - dw / 2.0) as i32,
                    y as i32,
                    dw as i32,
                    disc_h as i32,
                    disc_h / 3.0,
                );
            }
        }

        // Active label badges (coloured circles with the label digit, bold + centred).
        let active_label_y: f64 = base_y
            + f64::from(base_h)
            + if relabelled {
                18.0
            } else {
                f64::from(label_band_h) / 2.0
            };
        if let Some(badge_font) = Font::builder()
            .with_point_size(13)
            .with_weight(FontWeight::Bold)
            .build()
        {
            dc.set_font(&badge_font);
        }
        dc.set_text_foreground(Colour::rgb(255, 255, 255));
        for (p, &cx) in peg_centres.iter().enumerate() {
            let label: usize = change_labels_on_pegs(labelling, p);
            let rgb: (u8, u8, u8) = label_rgb(label);
            dc.set_pen(darken(rgb, 0.40), 1, PenStyle::Solid);
            dc.set_brush(colour(rgb), BrushStyle::Solid);
            dc.draw_circle(cx as i32, active_label_y as i32, 14);
            let text: String = (label + 1).to_string();
            let (tw, th): (i32, i32) = dc.get_text_extent(&text);
            dc.draw_text(&text, cx as i32 - tw / 2, active_label_y as i32 - th / 2);
        }

        // Default 1-2-3 reference row when relabelled (smaller, neutral, centred).
        if relabelled {
            let ref_y: f64 = active_label_y + 26.0;
            if let Some(ref_font) = Font::builder().with_point_size(10).build() {
                dc.set_font(&ref_font);
            }
            dc.set_text_foreground(Colour::rgb(170, 178, 195));
            for (p, &cx) in peg_centres.iter().enumerate() {
                let text: String = (p + 1).to_string();
                let (tw, th): (i32, i32) = dc.get_text_extent(&text);
                dc.draw_text(&text, cx as i32 - tw / 2, ref_y as i32 - th / 2);
            }
        }

        // The dragged disc follows the cursor, drawn on top in its size colour (as
        // if lifted off its peg).
        if drag_src.is_some() {
            let dw: f64 = disc_width(drag_size, n, max_disc_w);
            let rgb: (u8, u8, u8) = disc_rgb(drag_size);
            dc.set_pen(darken(rgb, 0.45), 1, PenStyle::Solid);
            dc.set_brush(colour(rgb), BrushStyle::Solid);
            dc.draw_rounded_rectangle(
                (f64::from(drag_x) - dw / 2.0) as i32,
                (f64::from(drag_y) - disc_h / 2.0) as i32,
                dw as i32,
                disc_h as i32,
                disc_h / 3.0,
            );
        }
    }

    let _ = wxdragon::main(|_| {
        // Load the shared UI definition (the board panel + move hint) from the
        // baked XRC. The menu bar is built in code below (see the module docs).
        let res: XmlResource = XmlResource::get();
        res.init_all_handlers();
        if let Err(e) = res.load_from_string(XRC_DATA) {
            eprintln!("failed to load hanoi.xrc: {e}");
            return;
        }

        // Per-user preference store (the "show How-to-Play on launch" flag), named
        // so it is stable across runs.
        let config: Config =
            Config::new("hanoi-wx", Some("hanoi"), None, None, ConfigStyle::empty());
        let show_howto_on_start: bool = config.read_bool(CONFIG_SHOW_HOWTO, true);

        let frame: Frame = Frame::builder().with_title("Towers of Hanoi").build();

        // --- Menu bar, built in code (the shared XRC stays untouched) ---
        // The menu bar is built in code and dispatched by id through
        // frame.on_menu_selected (below) -- MenuItem::on_click is a no-op for
        // menu-bar items. Only the handles refresh() needs are kept: the six
        // Relabel items (active-bullet + Tier-2 enable), the Save item (enable),
        // and the two View check items (checked state); everything else is
        // dispatched purely by its id.
        let game_menu: Menu = Menu::builder().build();
        game_menu.append(
            ID_NEW,
            "&New Game…\tCtrl+N",
            "Start a new game",
            ItemKind::Normal,
        );
        game_menu.append(
            ID_NEW_SAME,
            "New Game (Same &Size)\tCtrl+Shift+N",
            "Start a new game with the same disc count",
            ItemKind::Normal,
        );
        game_menu.append_separator();
        game_menu.append(ID_EXIT, "&Quit\tCtrl+Q", "Quit", ItemKind::Normal);

        let relabel_menu: Menu = Menu::builder().build();
        let relabel_items: Vec<MenuItem> = RELABEL_PERMS
            .iter()
            .enumerate()
            .map(|(i, perm)| {
                relabel_menu
                    .append(
                        ID_RELABEL_BASE + i as i32,
                        &format!("{} {} {}", perm[0], perm[1], perm[2]),
                        "Relabel the pegs to this order",
                        ItemKind::Normal,
                    )
                    .expect("relabel item")
            })
            .collect();

        let recipe_menu_build: Menu = Menu::builder().build();
        let recipe_save_item: MenuItem = recipe_menu_build
            .append(
                ID_SAVE,
                "&Save Current Solution\tCtrl+S",
                "Save the just-won solution as a reusable recipe",
                ItemKind::Normal,
            )
            .expect("Save");
        let recipe_compare_item: MenuItem = recipe_menu_build
            .append(
                ID_COMPARE,
                "&Compare Recipes…",
                "Set two saved recipes side by side, with the peg renaming",
                ItemKind::Normal,
            )
            .expect("Compare");
        recipe_menu_build.append_separator();
        // The per-recipe submenus are filled by rebuild_recipe_menu once the
        // state exists.

        let view_menu: Menu = Menu::builder().build();
        let style_menu: Menu = Menu::builder().build();
        style_menu.append(
            ID_STYLE_TEXT,
            "&Text",
            "Show the board as monospace text",
            ItemKind::Radio,
        );
        style_menu.append(
            ID_STYLE_GRAPHICS,
            "&Graphics",
            "Show the graphical board",
            ItemKind::Radio,
        );
        view_menu.append_submenu(style_menu, "Board &Style", "");
        view_menu.append_separator();
        let history_toggle: MenuItem = view_menu
            .append(
                ID_HISTORY_TOGGLE,
                "Move &history\tCtrl+H",
                "Show the running list of moves in default 1-2-3 labels",
                ItemKind::Check,
            )
            .expect("history toggle");
        // How-to-Play is a dialog now (Help menu), not a toggled View item.

        let help_menu: Menu = Menu::builder().build();
        help_menu.append(
            ID_HELP_HOWTO,
            "How to &Play",
            "Show the goal and the rules",
            ItemKind::Normal,
        );
        help_menu.append_separator();
        help_menu.append(ID_ABOUT, "&About", "About this program", ItemKind::Normal);

        let menu_bar: MenuBar = MenuBar::builder()
            .append(game_menu, "&Game")
            .append(relabel_menu, "&Relabel pegs")
            .append(recipe_menu_build, "&Recipe")
            .append(view_menu, "&View")
            .append(help_menu, "&Help")
            .build();
        frame.set_menu_bar(menu_bar);
        // Re-fetch the Recipe menu as a borrowed handle for later rebuilds.
        let recipe_menu: Menu = frame
            .get_menu_bar()
            .and_then(|mb| mb.get_menu(2))
            .expect("Recipe menu");
        if let Some(mb) = frame.get_menu_bar() {
            mb.check_item(ID_STYLE_GRAPHICS, true); // graphics is the default board
        }
        history_toggle.check(true);

        // Field 0 = goal line; field 1 = moves counter. Action results go to the
        // feedback line under the board (ui-design-principles ruling 8).
        frame
            .create_status_bar(2, 0, ID_ANY as i32, "")
            .set_status_widths(&[-1, 140]);

        // --- Board panel + move hint from the shared XRC ---
        let panel: Panel = res
            .load_panel(Some(&frame), "HanoiPanel")
            .expect("HanoiPanel in hanoi.xrc");

        // The board_slot is an empty placeholder panel in the XRC; put the two
        // board widgets (one shown at a time) inside it.
        let board_slot: Panel = panel
            .find_child_by_xrc_name("board_slot")
            .expect("board_slot in hanoi.xrc");
        let board_graphics: Panel = Panel::builder(&board_slot).build();
        board_graphics.set_background_style(BackgroundStyle::Paint);
        let board_text: TextCtrl = TextCtrl::builder(&board_slot)
            .with_style(TextCtrlStyle::MultiLine | TextCtrlStyle::ReadOnly)
            .build();
        // The text board is ASCII art: its columns line up only in a fixed-width
        // font (and `centred_board_text` pads by the character width).
        if let Some(mono) = monospace_font() {
            board_text.set_font(&mono);
        }
        board_text.show(false); // graphics is the default view
        let slot_sizer: BoxSizer = BoxSizer::builder(Orientation::Vertical).build();
        slot_sizer.add(&board_graphics, 1, SizerFlag::Expand, 0);
        slot_sizer.add(&board_text, 1, SizerFlag::Expand, 0);
        board_slot.set_sizer(slot_sizer, true);

        let move_hint: StaticText = panel
            .find_child_by_xrc_name("move_hint")
            .expect("move_hint in hanoi.xrc");
        let feedback: StaticText = panel
            .find_child_by_xrc_name("feedback")
            .expect("feedback in hanoi.xrc");
        let feedback_colour: Colour = feedback.get_foreground_color();

        // Tier 3: HIDE the XRC recipe sidebar (list + Save/Apply/Show + its static
        // box) -- recipes move to the Recipe menu. wxDragon has no sizer
        // hide/detach, but wxWidgets reclaims a hidden window's sizer space on the
        // next Layout (no wxRESERVE_SPACE_EVEN_IF_HIDDEN on these XRC items), so
        // hiding every window in the Recipes box collapses the slot. We hide
        // rather than destroy: destroying left the StaticBoxSizer holding freed
        // pointers, which GTK then dereferenced in its idle size-allocate -> a
        // segfault at launch. The shared XRC still defines these controls for the
        // other wx front-ends.
        {
            let recipe_list: ListBox = panel
                .find_child_by_xrc_name("recipe_list")
                .expect("recipe_list in hanoi.xrc");
            // The wxStaticBox is the items' parent on modern wxWidgets; hiding it
            // removes the box frame/label. Guard against ever hiding the panel.
            if let Some(bp) = recipe_list.get_parent() {
                if bp.handle_ptr() != panel.handle_ptr() {
                    bp.hide();
                }
            }
            recipe_list.hide();
            for name in ["recipe_save", "recipe_apply", "recipe_show"] {
                if let Some(b) = panel.find_child_by_xrc_name::<Button>(name) {
                    b.hide();
                }
            }
            panel.layout();
        }

        // --- Tier-1 always-visible move-history panel (frame child) ---
        let history_panel: Panel = Panel::builder(&frame).build();
        let history_title: StaticText = StaticText::builder(&history_panel)
            .with_label("Move history")
            .build();
        if let Some(bold) = Font::builder().with_weight(FontWeight::Bold).build() {
            history_title.set_font(&bold);
        }
        let history_header: StaticText = StaticText::builder(&history_panel).with_label("").build();
        // The header's width is fixed at the widest it can get (a four-digit
        // count at the largest disc count), so the panel, and the board beside
        // it, keep their size while the count changes ("1 move" is narrower
        // than "0 moves"). wxDragon has no no-autoresize style; the sizer
        // lays the header out at this minimum width either way.
        history_header.set_min_size(Size::new(
            history_header
                .get_text_extent(&history_header_text(9999, (1u64 << MAX_DISKS) - 1))
                .width,
            -1,
        ));
        let history_list: ListBox = ListBox::builder(&history_panel).build();
        if let Some(mono) = monospace_font() {
            history_list.set_font(&mono);
        }
        history_list.set_min_size(Size::new(240, 220));
        // Clicking a move shows the board as it was after it (wired below, once
        // the shared state exists); "Back to current" returns to the live game.
        let history_back: Button = Button::builder(&history_panel)
            .with_label("Back to current")
            .build();
        history_back.enable(false);
        let history_sizer: BoxSizer = BoxSizer::builder(Orientation::Vertical).build();
        history_sizer.add(&history_title, 0, SizerFlag::All, 6);
        history_sizer.add(
            &history_header,
            0,
            SizerFlag::Left | SizerFlag::Right | SizerFlag::Bottom,
            6,
        );
        history_sizer.add(
            &history_list,
            1,
            SizerFlag::Expand | SizerFlag::Left | SizerFlag::Right | SizerFlag::Bottom,
            6,
        );
        history_sizer.add(
            &history_back,
            0,
            SizerFlag::Left | SizerFlag::Right | SizerFlag::Bottom,
            6,
        );
        history_panel.set_sizer(history_sizer, true);

        // --- Frame layout: [board panel | history]. (How-to-Play is a centered
        // modal dialog now, shown on first run via call_after below and
        // reopenable from Help -- not an inline panel above the board.) ---
        let row: BoxSizer = BoxSizer::builder(Orientation::Horizontal).build();
        row.add(&panel, 1, SizerFlag::Expand, 0);
        row.add(
            &history_panel,
            0,
            SizerFlag::Expand | SizerFlag::Top | SizerFlag::Bottom | SizerFlag::Right,
            6,
        );
        let frame_sizer: BoxSizer = BoxSizer::builder(Orientation::Vertical).build();
        frame_sizer.add_sizer(&row, 1, SizerFlag::Expand, 0);
        frame.set_sizer(frame_sizer, true);
        // Size the client area, never the whole frame: on Wayland the title bar
        // is drawn by GTK and wx learns its size only after the frame is mapped,
        // so a frame size given up front is corrected after the first moves and
        // the board visibly shrinks.
        frame.set_client_size(Size::new(1040, 610));

        let state: Rc<RefCell<GuiState>> = Rc::new(RefCell::new(GuiState {
            registry: RecipeRegistry::new(),
            game: HanoiGame::new(DEFAULT_DISKS),
            labelling: Labelling::OneTwoThree,
            recorder: Recorder::new(),
            disc_count: DEFAULT_DISKS,
            start_peg: 0,
            goal_peg: 2,
            graphics_mode: true,
            won_once: false,
            won_via_apply: false,
            saved_current: false,
            frame: frame.clone(),
            board_text: board_text.clone(),
            board_graphics: board_graphics.clone(),
            move_hint: move_hint.clone(),
            feedback,
            feedback_colour,
            pending_from: None,
            relabel_items: relabel_items.clone(),
            recipe_menu,
            recipe_save_item,
            recipe_compare_item,
            config,
            history_panel: history_panel.clone(),
            history_header: history_header.clone(),
            history_list: history_list.clone(),
            history_back: history_back.clone(),
            review: None,
            history_toggle,
            drag_src: None,
            drag_size: 0,
            drag_x: 0,
            drag_y: 0,
        }));

        // History review: a history row shows the board after that move.
        {
            let st: Rc<RefCell<GuiState>> = state.clone();
            history_list.on_selection_changed(move |_| on_history_select(&st));
        }
        {
            let st: Rc<RefCell<GuiState>> = state.clone();
            history_back.on_click(move |_| on_history_back(&st));
        }

        // Graphics board paint handler.
        {
            let st: Rc<RefCell<GuiState>> = state.clone();
            let panel_clone: Panel = board_graphics.clone();
            board_graphics.on_paint(move |_| {
                let dc: AutoBufferedPaintDC = AutoBufferedPaintDC::new(&panel_clone);
                let (w, h): (i32, i32) = dc.get_size();
                let s: std::cell::Ref<'_, GuiState> = st.borrow();
                draw_board_dc(
                    &dc,
                    w,
                    h,
                    s.board(),
                    s.labelling,
                    s.drag_src,
                    s.drag_size,
                    s.drag_x,
                    s.drag_y,
                );
            });
        }

        // Disc drag-drop (spike): press picks up the top disc of the nearest peg,
        // motion moves it, release drops on the nearest peg and dispatches through
        // the engine (on_move, which validates + reports an illegal drop). No
        // mouse capture -- wxDragon exposes no capture-lost handler, and the board
        // panel fills the drag area. The keyboard move is the mouse-free path.
        {
            let st: Rc<RefCell<GuiState>> = state.clone();
            board_graphics.on_mouse_left_down(move |ev: WindowEventData| {
                let WindowEventData::MouseButton(e) = ev else {
                    return;
                };
                let Some(pos) = e.get_position() else { return };
                let mut s: std::cell::RefMut<'_, GuiState> = st.borrow_mut();
                if s.board().check_win_condition() {
                    return;
                }
                let peg: usize = nearest_board_peg(pos.x, s.board_graphics.get_size().width);
                if let Some(&top) = s.board().towers[peg].last() {
                    s.drag_src = Some(peg);
                    s.drag_size = top;
                    s.drag_x = pos.x;
                    s.drag_y = pos.y;
                    s.board_graphics.refresh(true, None);
                }
            });
        }
        {
            let st: Rc<RefCell<GuiState>> = state.clone();
            board_graphics.on_mouse_motion(move |ev: WindowEventData| {
                let WindowEventData::MouseMotion(e) = ev else {
                    return;
                };
                let mut s: std::cell::RefMut<'_, GuiState> = st.borrow_mut();
                if s.drag_src.is_none() {
                    return;
                }
                if let Some(pos) = e.get_position() {
                    s.drag_x = pos.x;
                    s.drag_y = pos.y;
                    s.board_graphics.refresh(true, None);
                }
            });
        }
        {
            let st: Rc<RefCell<GuiState>> = state.clone();
            board_graphics.on_mouse_left_up(move |ev: WindowEventData| {
                let WindowEventData::MouseButton(e) = ev else {
                    return;
                };
                let (src, target): (usize, usize) = {
                    let mut s: std::cell::RefMut<'_, GuiState> = st.borrow_mut();
                    let Some(src) = s.drag_src.take() else { return };
                    let Some(pos) = e.get_position() else { return };
                    let target: usize = nearest_board_peg(pos.x, s.board_graphics.get_size().width);
                    s.board_graphics.refresh(true, None); // snap back to true state
                    (src, target)
                };
                if target != src {
                    let labelling: Labelling = st.borrow().labelling;
                    let from_label: u32 = (change_labels_on_pegs(labelling, src) + 1) as u32;
                    let to_label: u32 = (change_labels_on_pegs(labelling, target) + 1) as u32;
                    on_move(&st, from_label, to_label);
                }
            });
        }

        // The keyboard move (ui-design-principles ruling 7): type the from-peg
        // number, then the to-peg number; Esc cancels. The frame's char hook
        // sees the keys before any child control; other keys go on.
        {
            let st: Rc<RefCell<GuiState>> = state.clone();
            frame.on_char_hook(move |ev: WindowEventData| on_key(&st, &ev));
        }

        // Menu dispatch: ONE handler on the frame catches every menu command by
        // id. MenuItem::on_click is a no-op for menu-bar items (it binds on the
        // item's parent *window*, which is null for a code-built menu), so all
        // menu actions -- static and the dynamic per-recipe items -- route here.
        {
            let st: Rc<RefCell<GuiState>> = state.clone();
            let frame_for_menu: Frame = frame.clone();
            frame.on_menu_selected(move |ev: MenuEventData| {
                let id: i32 = ev.get_id();
                match id {
                    ID_NEW => on_new_game(&st),
                    ID_NEW_SAME => on_new_game_same(&st),
                    ID_EXIT => frame_for_menu.close(true),
                    ID_ABOUT => {
                        MessageDialog::builder(
                            &frame_for_menu,
                            "Towers of Hanoi\n\nA teaching tool: solve small, relabel pegs, \
                             replay. Shares its model and dispatcher with the CLI and TUI \
                             front-ends.",
                            "About Towers of Hanoi",
                        )
                        .build()
                        .show_modal();
                    }
                    ID_STYLE_TEXT => set_board_mode(&st, false),
                    ID_STYLE_GRAPHICS => set_board_mode(&st, true),
                    ID_HISTORY_TOGGLE => toggle_history(&st),
                    ID_HELP_HOWTO => show_howto_dialog(&st),
                    ID_SAVE => on_save(&st),
                    ID_COMPARE => show_compare_dialog(&st),
                    _ if (ID_RELABEL_BASE..ID_RELABEL_BASE + RELABEL_PERMS.len() as i32)
                        .contains(&id) =>
                    {
                        on_relabel(&st, RELABEL_PERMS[(id - ID_RELABEL_BASE) as usize]);
                    }
                    _ if id >= ID_RECIPE_BASE => {
                        // ID_RECIPE_BASE + 2i = View, +2i+1 = Apply, i indexing
                        // registry.names() (sorted, same order as rebuild).
                        let offset: i32 = id - ID_RECIPE_BASE;
                        let i: usize = (offset / 2) as usize;
                        let is_apply: bool = offset % 2 == 1;
                        let name: Option<String> = st.borrow().registry.names().into_iter().nth(i);
                        if let Some(name) = name {
                            if is_apply {
                                apply_recipe_by_name(&st, &name);
                            } else {
                                view_recipe(&st, &name);
                            }
                        }
                    }
                    _ => {}
                }
            });
        }

        // How-to-Play is a dialog now (built in show_howto_dialog), so there are
        // no inline-panel controls to wire here.

        rebuild_recipe_menu(&state);
        state.borrow().refresh();
        frame.show(true);
        frame.centre();
        // First-run How-to-Play: the frame is up, so show the centered modal now
        // (show_modal runs a nested loop, then the main loop starts). Reopen from
        // Help. (wxDragon's call_after requires Send, which the Rc state is not,
        // so this is shown directly rather than deferred like the C++/Python wx.)
        if show_howto_on_start {
            show_howto_dialog(&state);
        }
    });
}
