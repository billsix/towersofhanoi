// Copyright (c) 2025-2026 William Emerison Six
// SPDX-License-Identifier: GPL-2.0-or-later

//! Terminal-UI front-end for the Towers of Hanoi game.
//!
//! Same command grammar and dispatcher as the CLI — the user types `1 -> 3`,
//! `relabel 1 3 2`, `apply foo`, `help`, `quit`, … into a prompt at the bottom
//! of the screen. The coloured board is drawn above; the most recent
//! result/error sits just above the prompt. (Rust port of the ncurses
//! `python/src/hanoigame/hanoigame.py`, kept in sync — curses becomes
//! `ratatui` + `crossterm`, which redraw immediately rather than mutating a
//! window cell by cell.)
//!
//! The pure render functions ([`draw_play`] and its helpers) are exercised
//! headlessly by a `TestBackend`; the event loop needs a real terminal and is
//! verified interactively on the host.

use crossterm::event::{self, Event, KeyCode, KeyEventKind, KeyModifiers};
use ratatui::{
    layout::{Alignment, Constraint, Layout, Rect},
    style::{Color, Modifier, Style},
    text::{Line, Span},
    widgets::Paragraph,
    DefaultTerminal, Frame,
};

use hanoigame::commands::{parse, Command};
use hanoigame::engine::{DispatchResult, GameSession};
use hanoigame::presenter::{
    self, change_labels_on_pegs, format_goal, parse_new_game, peg_color, Labelling, Segment,
    NEW_GAME_PEG_HINT,
};
use hanoigame::recipe::RecipeRegistry;

const MAX_DISKS: u32 = 10;
const MSG_AREA_LINES: usize = 6;
const HINT_AREA_LINES: usize = 2;

const DEFAULT_HINT: [&str; 2] = [
    "Move: type 'from -> to' (e.g. '1 -> 3')",
    "Other: relabel | apply | show | list | history | help | quit",
];

/// Tier-1 onboarding shown in the message area when a game starts (feature-spec
/// §3.5 / §6.1): the goal, the one rule, and the new-learner pointers. A few
/// lines so it fits `MSG_AREA_LINES`; the first move replaces it.
const HOWTO_LINES: [&str; 3] = [
    "How to play: move the whole stack onto the goal peg, one disc at a time",
    "(the top disc of a peg); never put a larger disc on a smaller one.",
    "Type a move ('1 3'), 'history' for your moves, 'help' for all commands.",
];

// --- Colour ----------------------------------------------------------------

/// The foreground colour for the peg at `tower_index` under `labelling` — the
/// colour follows the peg's *label* (so "label 1 is the green peg" survives a
/// relabelling), matching the curses `peg_color` pair numbers: green, yellow
/// and magenta, the terminal's nearest to the GUIs' green, orange and purple.
fn peg_fg(labelling: Labelling, tower_index: usize) -> Color {
    match peg_color(labelling, tower_index) {
        5 => Color::Green,
        3 => Color::Yellow,
        6 => Color::Magenta,
        _ => Color::White,
    }
}

/// Plain message lines as one-segment lines, for the message area and pager.
fn plain_lines(lines: &[String]) -> Vec<Vec<Segment>> {
    lines
        .iter()
        .map(|line: &String| -> Vec<Segment> { vec![(line.clone(), 0)] })
        .collect()
}

/// One message line as a ratatui line. A plain line is drawn in `plain`; a
/// coloured one (a recipe comparison) draws each peg number bold in its label's
/// colour (feature-spec §4.12) and the rest in white, so the yellow of colour 2
/// stands apart from the yellow message text.
fn segment_line(segments: &[Segment], plain: Color) -> Line<'static> {
    let coloured: bool = segments.iter().any(|(_, label)| *label > 0);
    let base: Color = if coloured { Color::White } else { plain };
    Line::from(
        segments
            .iter()
            .map(|(text, label): &Segment| -> Span<'static> {
                let style: Style = if *label == 0 {
                    Style::default().fg(base)
                } else {
                    Style::default()
                        .fg(peg_fg(Labelling::OneTwoThree, *label as usize - 1))
                        .add_modifier(Modifier::BOLD)
                };
                Span::styled(text.clone(), style)
            })
            .collect::<Vec<Span<'static>>>(),
    )
}

// --- Board -----------------------------------------------------------------

/// Build the coloured board as styled lines: cyan discs, white pegs/base, and
/// the active label row (plus a default-reference row when relabelled) coloured
/// per peg. Empty for a 0-disc game. Mirrors the curses `_draw_board`.
fn board_lines(session: &GameSession) -> Vec<Line<'static>> {
    /// Coalesce a row of `(char, colour)` cells into a styled [`Line`], merging
    /// adjacent cells that share a colour into one span.
    fn row_to_line(cells: Vec<(char, Color)>) -> Line<'static> {
        let mut spans: Vec<Span<'static>> = Vec::new();
        let mut run: String = String::new();
        let mut run_color: Color = Color::White;
        for (ch, color) in cells {
            if !run.is_empty() && color != run_color {
                spans.push(Span::styled(
                    std::mem::take(&mut run),
                    Style::default().fg(run_color),
                ));
            }
            if run.is_empty() {
                run_color = color;
            }
            run.push(ch);
        }
        if !run.is_empty() {
            spans.push(Span::styled(run, Style::default().fg(run_color)));
        }
        Line::from(spans)
    }

    let n: usize = session.num_disks() as usize;
    if n == 0 {
        return Vec::new();
    }
    let labelling: Labelling = session.labelling;
    let relabelled: bool = labelling != Labelling::OneTwoThree;
    let rows: usize = n + 3 + usize::from(relabelled);
    let mut grid: Vec<Vec<(char, Color)>> =
        vec![vec![(' ', Color::White); presenter::total_width(n)]; rows];

    // Vertical pegs (rows 0..=n), white.
    for peg in 0..3 {
        let cx: usize = presenter::peg_center_x(n, peg);
        for row in grid.iter_mut().take(n + 1) {
            row[cx] = ('|', Color::White);
        }
    }

    // Discs, cyan.
    let pvw: usize = presenter::peg_visual_width(n);
    for (peg, stack) in session.game.towers.iter().enumerate() {
        let cx: usize = presenter::peg_center_x(n, peg);
        for (i, &size) in stack.iter().enumerate() {
            let row: usize = n - i;
            let start: usize = cx - pvw / 2 + presenter::padding_left(n, size as usize);
            for col in start..start + presenter::disk_char_width(size as usize) {
                grid[row][col] = ('*', Color::Cyan);
            }
        }
    }

    // Base line, white.
    for cell in grid[n + 1].iter_mut() {
        *cell = ('=', Color::White);
    }

    // Active labels, coloured per peg.
    for peg in 0..3 {
        let cx: usize = presenter::peg_center_x(n, peg);
        let digit: char = digit_char(change_labels_on_pegs(labelling, peg) + 1);
        grid[n + 2][cx] = (digit, peg_fg(labelling, peg));
    }

    // Default-reference row when relabelled.
    if relabelled {
        for peg in 0..3 {
            let cx: usize = presenter::peg_center_x(n, peg);
            grid[n + 3][cx] = (digit_char(peg + 1), peg_fg(Labelling::OneTwoThree, peg));
        }
    }

    grid.into_iter().map(row_to_line).collect()
}

/// A single digit `d` (1..=9) as its character.
fn digit_char(d: usize) -> char {
    char::from_digit(d as u32, 10).expect("label digit is 1..=9")
}

// --- Rendering --------------------------------------------------------------

/// Render the whole play screen: status row, centred board, message area, hint
/// area, and the input prompt with the current buffer. Pure (no terminal), so
/// it renders to any backend — exercised headlessly in the tests.
fn draw_play(
    f: &mut Frame,
    session: &GameSession,
    msg_lines: &[Vec<Segment>],
    hint: &[&str],
    input: &str,
) {
    /// The one-line status, led by the always-present Tier-1 goal line; the move
    /// count carries the optimal 2^N-1 alongside it (the always-visible history
    /// indicator -- the full numbered tally is the `history` command).
    /// (feature-spec §3.5/§6.1.)
    fn status_line(session: &GameSession) -> String {
        let a: usize = change_labels_on_pegs(session.labelling, 0) + 1;
        let b: usize = change_labels_on_pegs(session.labelling, 1) + 1;
        let c: usize = change_labels_on_pegs(session.labelling, 2) + 1;
        format!(
            " {}    Moves: {}/{}    Labelling: {a} {b} {c}    Recipes: {} ",
            format_goal(session.num_disks(), session.start_peg(), session.goal_peg()),
            session.current_moves(),
            session.min_moves(),
            session.registry.len()
        )
    }

    let [status, valid, board, messages, hints, prompt]: [Rect; 6] = Layout::vertical([
        Constraint::Length(1),
        Constraint::Length(1),
        Constraint::Min(1),
        Constraint::Length(MSG_AREA_LINES as u16),
        Constraint::Length(HINT_AREA_LINES as u16),
        Constraint::Length(1),
    ])
    .areas(f.area());

    f.render_widget(
        Paragraph::new(status_line(session)).style(Style::default().fg(Color::Yellow)),
        status,
    );
    // The currently-legal moves in the current labels (feature-spec §4.4), like the
    // CLI/wx/Tauri surface — so the TUI isn't the one front-end without a moves hint.
    f.render_widget(
        Paragraph::new(session.valid_moves_str()).style(Style::default().fg(Color::Cyan)),
        valid,
    );
    f.render_widget(
        Paragraph::new(board_lines(session)).alignment(Alignment::Center),
        board,
    );

    let visible: Vec<Line> = msg_lines
        .iter()
        .rev()
        .take(MSG_AREA_LINES)
        .rev()
        .map(|segments: &Vec<Segment>| -> Line { segment_line(segments, Color::Yellow) })
        .collect();
    f.render_widget(Paragraph::new(visible), messages);

    // Bottom-align the hint within its area (pad with blank lines on top).
    let shown: Vec<&str> = hint
        .iter()
        .rev()
        .take(HINT_AREA_LINES)
        .rev()
        .copied()
        .collect();
    let mut hint_lines: Vec<Line> = vec![Line::from(""); HINT_AREA_LINES - shown.len()];
    hint_lines.extend(shown.iter().map(|h| {
        Line::from(Span::styled(
            (*h).to_string(),
            Style::default().fg(Color::Gray),
        ))
    }));
    f.render_widget(Paragraph::new(hint_lines), hints);

    f.render_widget(Paragraph::new(format!("> {input}")), prompt);
}

/// Render the modal New Game prompt on a clean screen: the disc count, the
/// optional start and goal pegs (feature-spec §4.1), and in red the reason the
/// last answer was refused, if any.
fn draw_disc_prompt(f: &mut Frame, input: &str, reason: &str) {
    let lines: Vec<Line<'static>> = vec![
        Line::from(""),
        Line::from(Span::styled(
            " Towers of Hanoi — type 'help' for commands.",
            Style::default().fg(Color::Yellow),
        )),
        Line::from(""),
        Line::from(format!(" How many discs? (1-{MAX_DISKS}, or 'quit')")),
        Line::from(format!(" ({NEW_GAME_PEG_HINT})")),
        Line::from(Span::styled(
            format!(" {reason}"),
            Style::default().fg(Color::Red),
        )),
        Line::from(format!("> {input}")),
    ];
    f.render_widget(Paragraph::new(lines), f.area());
}

// --- Input ------------------------------------------------------------------

/// A key the UI cares about.
enum Key {
    Char(char),
    Enter,
    Backspace,
    Up,
    Down,
    PageUp,
    PageDown,
    Home,
    End,
    Tab,
    /// Ctrl-C or Esc — treated as cancel/EOF.
    Interrupt,
    Other,
}

/// Block until a key press, classified as a [`Key`].
fn read_key() -> std::io::Result<Key> {
    loop {
        if let Event::Key(k) = event::read()? {
            if k.kind != KeyEventKind::Press {
                continue;
            }
            let key: Key = match k.code {
                KeyCode::Char('c' | 'C') if k.modifiers.contains(KeyModifiers::CONTROL) => {
                    Key::Interrupt
                }
                KeyCode::Esc => Key::Interrupt,
                KeyCode::Enter => Key::Enter,
                KeyCode::Backspace => Key::Backspace,
                KeyCode::Up => Key::Up,
                KeyCode::Down => Key::Down,
                KeyCode::PageUp => Key::PageUp,
                KeyCode::PageDown => Key::PageDown,
                KeyCode::Home => Key::Home,
                KeyCode::End => Key::End,
                KeyCode::Tab => Key::Tab,
                KeyCode::Char(c) => Key::Char(c),
                _ => Key::Other,
            };
            return Ok(key);
        }
    }
}

/// Draw `draw(frame, input)` repeatedly while the user edits a line; return the
/// submitted line on Enter, or `None` on Ctrl-C/Esc.
fn read_line_on<F, C>(
    terminal: &mut DefaultTerminal,
    initial: &str,
    draw: F,
    complete: C,
) -> std::io::Result<Option<String>>
where
    F: Fn(&mut Frame, &str),
    C: Fn(&str) -> String,
{
    let mut input: String = String::from(initial);
    loop {
        terminal.draw(|f| draw(f, &input))?;
        match read_key()? {
            Key::Char(c) => input.push(c),
            Key::Backspace => {
                input.pop();
            }
            Key::Tab => input = complete(&input),
            Key::Enter => return Ok(Some(input)),
            Key::Interrupt => return Ok(None),
            _ => {}
        }
    }
}

/// Page through `lines` full-screen until the user closes it.
fn pager(terminal: &mut DefaultTerminal, lines: &[Vec<Segment>]) -> std::io::Result<()> {
    /// Render the full-screen pager for output taller than the message area.
    fn draw_pager(f: &mut Frame, lines: &[Vec<Segment>], top: usize) {
        let area: Rect = f.area();
        let view_h: usize = area.height.saturating_sub(1) as usize;
        let mut shown: Vec<Line> = lines
            .iter()
            .skip(top)
            .take(view_h)
            .map(|segments: &Vec<Segment>| -> Line { segment_line(segments, Color::Reset) })
            .collect();
        while shown.len() < view_h {
            shown.push(Line::from(""));
        }
        shown.push(Line::from(Span::styled(
            "[Up/Down PgUp/PgDn Home/End scroll - q or Enter to close]",
            Style::default().fg(Color::Gray),
        )));
        f.render_widget(Paragraph::new(shown), area);
    }

    let mut top: usize = 0;
    loop {
        terminal.draw(|f| draw_pager(f, lines, top))?;
        let view_h: usize = terminal.size()?.height.saturating_sub(1) as usize;
        let maxtop: usize = lines.len().saturating_sub(view_h);
        match read_key()? {
            Key::Char('q' | 'Q') | Key::Enter | Key::Interrupt => return Ok(()),
            Key::Down | Key::Char('j') => top = (top + 1).min(maxtop),
            Key::Up | Key::Char('k') => top = top.saturating_sub(1),
            Key::PageDown | Key::Char(' ') => top = (top + view_h).min(maxtop),
            Key::PageUp => top = top.saturating_sub(view_h),
            Key::Home => top = 0,
            Key::End => top = maxtop,
            _ => {}
        }
    }
}

// --- Top-level flow ---------------------------------------------------------

/// Modally ask for a disc count, optionally followed by a start and a goal peg
/// (`3 2 1`). Returns `(discs, start_peg, goal_peg)` with the pegs 0-indexed;
/// `None` to quit.
fn prompt_disc_count(
    terminal: &mut DefaultTerminal,
) -> std::io::Result<Option<(u32, usize, usize)>> {
    let mut reason: String = String::new();
    loop {
        let Some(line) = read_line_on(
            terminal,
            "",
            |f, input| draw_disc_prompt(f, input, &reason),
            |s| s.to_string(),
        )?
        else {
            return Ok(None);
        };
        let s: String = line.trim().to_lowercase();
        if matches!(s.as_str(), "quit" | "q" | "exit") {
            return Ok(None);
        }
        match parse_new_game(&s, MAX_DISKS) {
            Ok(choice) => return Ok(Some(choice)),
            Err(why) => reason = why,
        }
    }
}

/// Play one game to a win or exit. Returns whether to play again.
fn play_game(
    terminal: &mut DefaultTerminal,
    (n, start_peg, goal_peg): (u32, usize, usize),
    first_win: bool,
    registry: &mut RecipeRegistry,
) -> std::io::Result<Option<bool>> {
    /// Tab-completion for the TUI prompt: complete the token under the cursor against
    /// the shared `commands::completions` candidates (command verbs, or recipe names
    /// after `apply `/`show `). One candidate fills in fully; several fill to their
    /// longest common prefix; none leaves `input` unchanged. Mirrors the CLI's
    /// readline completion so the two front-ends behave the same.
    fn complete_line(input: &str, recipe_names: &[String]) -> String {
        let text: &str = input.rsplit(' ').next().unwrap_or("");
        let cands: Vec<String> = hanoigame::commands::completions(input, text, recipe_names);
        if cands.is_empty() {
            return input.to_string();
        }
        let fill: String = if cands.len() == 1 {
            cands[0].clone()
        } else {
            let mut prefix: String = cands[0].clone();
            for c in &cands[1..] {
                while !c.starts_with(&prefix) {
                    prefix.pop();
                }
            }
            prefix
        };
        let base: &str = input.strip_suffix(text).unwrap_or(input);
        format!("{base}{fill}")
    }

    let mut session: GameSession<'_> = GameSession::with_pegs(n, registry, start_peg, goal_peg)
        .expect("parse_new_game only returns a valid peg pair");
    // Open with the Tier-1 onboarding in the message area; the first move's
    // feedback replaces it.
    let mut msg: Vec<Vec<Segment>> = HOWTO_LINES
        .iter()
        .map(|s| vec![(s.to_string(), 0)])
        .collect();

    while !session.is_won() {
        let Some(line) = read_line_on(
            terminal,
            "",
            |f, input| draw_play(f, &session, &msg, &DEFAULT_HINT, input),
            |input| complete_line(input, &session.registry.names()),
        )?
        else {
            return Ok(None);
        };
        let cmd: Command = parse(&line);
        let result: DispatchResult = session.dispatch(&cmd);
        if result.quit {
            return Ok(None);
        }
        // A comparison comes coloured (result.segments); draw that form.
        let mut show: Vec<Vec<Segment>> = if result.segments.is_empty() {
            plain_lines(&result.lines)
        } else {
            result.segments.clone()
        };
        show.extend(plain_lines(&session.move_teaching_lines(&cmd, &result)));
        if show.len() > MSG_AREA_LINES {
            pager(terminal, &show)?;
            msg = Vec::new();
        } else {
            msg = show;
        }
    }

    // Won.
    let mut banner: Vec<String> = hanoigame::presenter::format_win_celebration(
        session.num_disks() as usize,
        u64::from(session.current_moves()),
        session.min_moves(),
        first_win,
    );

    let save_hint: [&str; 1] =
        ["Save this solution? Edit the name and press Enter, or clear it to skip."];
    let name: Option<String> = read_line_on(
        terminal,
        // Prefilled with the default recipe name (disc count and pegs).
        &session.default_recipe_name(),
        |f, input| draw_play(f, &session, &plain_lines(&banner), &save_hint, input),
        |s| s.to_string(),
    )?;
    if let Some(name) = name {
        let name: &str = name.trim();
        if !name.is_empty() {
            banner.push(session.save_recipe(name));
        }
    }

    let again_hint: [&str; 1] = ["Play again? (y/n)"];
    let again: Option<String> = read_line_on(
        terminal,
        "",
        |f, input| draw_play(f, &session, &plain_lines(&banner), &again_hint, input),
        |s| s.to_string(),
    )?;
    Ok(Some(
        matches!(again, Some(a) if a.trim().to_lowercase().starts_with('y')),
    ))
}

fn main() -> std::io::Result<()> {
    /// The game loop: prompt for a disc count, play, repeat until the user quits.
    fn app(terminal: &mut DefaultTerminal) -> std::io::Result<()> {
        let mut registry: RecipeRegistry = RecipeRegistry::new();
        let mut won_before: bool = false;
        loop {
            let Some(choice) = prompt_disc_count(terminal)? else {
                return Ok(());
            };
            match play_game(terminal, choice, !won_before, &mut registry)? {
                None => return Ok(()),
                Some(play_again) => {
                    won_before = true;
                    if !play_again {
                        return Ok(());
                    }
                }
            }
        }
    }

    let mut terminal: DefaultTerminal = ratatui::init();
    let result: std::io::Result<()> = app(&mut terminal);
    ratatui::restore();
    result
}

#[cfg(test)]
mod tests {
    use super::*;
    use ratatui::{backend::TestBackend, Terminal};

    /// The whole rendered screen as one string (symbols only).
    fn screen(width: u16, height: u16, draw: impl FnOnce(&mut Frame)) -> String {
        let mut terminal = Terminal::new(TestBackend::new(width, height)).unwrap();
        terminal.draw(|f| draw(f)).unwrap();
        terminal
            .backend()
            .buffer()
            .content()
            .iter()
            .map(ratatui::buffer::Cell::symbol)
            .collect()
    }

    #[test]
    fn board_lines_match_presenter_width() {
        let mut reg = RecipeRegistry::new();
        let session = GameSession::new(3, &mut reg);
        let lines = board_lines(&session);
        // n + 3 rows under the default labelling (no reference row).
        assert_eq!(lines.len(), 3 + 3);
        for line in &lines {
            assert_eq!(line.width(), presenter::total_width(3));
        }
    }

    #[test]
    fn board_lines_empty_for_zero_discs() {
        let mut reg = RecipeRegistry::new();
        let session = GameSession::new(0, &mut reg);
        assert!(board_lines(&session).is_empty());
    }

    #[test]
    fn relabel_adds_reference_row() {
        let mut reg = RecipeRegistry::new();
        let mut session = GameSession::new(3, &mut reg);
        session.labelling = Labelling::ThreeTwoOne;
        assert_eq!(board_lines(&session).len(), 3 + 4);
    }

    #[test]
    fn play_screen_shows_status_board_and_prompt() {
        let mut reg = RecipeRegistry::new();
        let session = GameSession::new(3, &mut reg);
        let content = screen(60, 20, |f| {
            draw_play(
                f,
                &session,
                &plain_lines(&["hello".to_string()]),
                &DEFAULT_HINT,
                "1 -> 3",
            );
        });
        assert!(
            content.contains("Goal: move all 3 discs from peg 1 to peg 3"),
            "goal line missing"
        );
        assert!(content.contains("Moves: 0"), "move count missing");
        assert!(content.contains('*'), "a disc should be drawn");
        assert!(content.contains("hello"), "message missing");
        assert!(content.contains("> 1 -> 3"), "input prompt missing");
        assert!(content.contains("Move: type"), "default hint missing");
    }

    #[test]
    fn disc_prompt_renders() {
        let content = screen(80, 12, |f| draw_disc_prompt(f, "3", ""));
        assert!(content.contains("How many discs?"));
        assert!(content.contains("like '3 2 1'"));
        assert!(content.contains("> 3"));
        let refused = screen(80, 12, |f| {
            draw_disc_prompt(
                f,
                "2 2 2",
                "The start and goal pegs must be different pegs.",
            )
        });
        assert!(refused.contains("must be different pegs"));
    }
}
