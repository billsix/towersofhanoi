// Copyright (c) 2025-2026 William Emerison Six
// SPDX-License-Identifier: GPL-2.0-or-later

//! Plain stdin/stdout front-end for the Towers of Hanoi game.
//!
//! A thin wrapper around [`hanoigame::GameSession`]: read a line, parse it, hand
//! the command to the session, print the lines that come back. The disc-count
//! prompt and the post-win save prompt are front-end-specific and live here.
//! (Rust port of `python/src/hanoigame/hanoicli.py`, kept in sync.)
//!
//! The game loop reads lines through the [`LineReader`] trait, so it serves both
//! modes from one body (as the Python's `_read_line` did): a [`StreamReader`]
//! over any `BufRead`/`Write` for pipes and tests (byte-for-byte scripted I/O),
//! and a [`RustylineReader`] at a real terminal for line editing + Tab
//! completion (command verbs at the start of a line; saved-recipe names after
//! `apply `/`show `). The completion logic itself ([`completions`]) is pure and
//! unit-tested.
//!
//! On a colour terminal the board's peg labels are coloured by label and a
//! recipe comparison's peg numbers by role, as the GUIs draw them (feature-spec
//! §3 and §4.12); piped output, `TERM=dumb` and `NO_COLOR` keep it plain.

use std::io::{BufRead, IsTerminal, Write};

use hanoigame::commands::{completions, parse, Command};
use hanoigame::engine::{DispatchResult, GameSession};
use hanoigame::presenter::{
    format_goal, format_win_celebration, parse_new_game, render_segments, Segment,
    NEW_GAME_PEG_HINT,
};
use hanoigame::recipe::RecipeRegistry;

const MAX_DISKS: u32 = 10;

/// Reads one line of input for the game loop, writing the `prompt` where the
/// mode requires it. `recipe_names` feeds tab-completion (ignored by the
/// non-interactive reader).
trait LineReader {
    fn read(
        &mut self,
        prompt: &str,
        out: &mut dyn Write,
        recipe_names: &[String],
    ) -> Option<String>;
}

/// The scripted / piped reader: write the prompt to `out`, read a line from the
/// stream, strip the trailing newline; `None` on EOF. No completion.
struct StreamReader<'a, R: BufRead> {
    input: &'a mut R,
}

impl<R: BufRead> LineReader for StreamReader<'_, R> {
    fn read(&mut self, prompt: &str, out: &mut dyn Write, _names: &[String]) -> Option<String> {
        let _ = write!(out, "{prompt}");
        let _ = out.flush();
        let mut line: String = String::new();
        match self.input.read_line(&mut line) {
            Ok(0) | Err(_) => None,
            Ok(_) => Some(line.trim_end_matches('\n').to_string()),
        }
    }
}

/// The interactive reader: rustyline line editing + history, with Tab
/// completion refreshed from the current recipe names each prompt. rustyline
/// prints the prompt itself, so `out` is unused here.
struct RustylineReader {
    editor: rustyline::Editor<HanoiHelper, rustyline::history::DefaultHistory>,
}

impl LineReader for RustylineReader {
    fn read(
        &mut self,
        prompt: &str,
        _out: &mut dyn Write,
        recipe_names: &[String],
    ) -> Option<String> {
        if let Some(helper) = self.editor.helper_mut() {
            helper.recipe_names = recipe_names.to_vec();
        }
        match self.editor.readline(prompt) {
            Ok(line) => {
                let _ = self.editor.add_history_entry(line.as_str());
                Some(line)
            }
            // Ctrl-D (Eof) and Ctrl-C (Interrupted) both end input, like the stream EOF.
            Err(_) => None,
        }
    }
}

/// rustyline helper providing Tab completion via [`completions`]; the other
/// helper traits are no-ops.
struct HanoiHelper {
    recipe_names: Vec<String>,
}

impl rustyline::completion::Completer for HanoiHelper {
    type Candidate = rustyline::completion::Pair;

    fn complete(
        &self,
        line: &str,
        pos: usize,
        _ctx: &rustyline::Context<'_>,
    ) -> rustyline::Result<(usize, Vec<Self::Candidate>)> {
        // The current word runs from the last space before the cursor to `pos`.
        let start: usize = line[..pos].rfind(' ').map_or(0, |i| i + 1);
        let word: &str = &line[start..pos];
        let pairs: Vec<rustyline::completion::Pair> = completions(line, word, &self.recipe_names)
            .into_iter()
            .map(|s| rustyline::completion::Pair {
                display: s.clone(),
                replacement: s,
            })
            .collect();
        Ok((start, pairs))
    }
}

impl rustyline::hint::Hinter for HanoiHelper {
    type Hint = String;
}
impl rustyline::highlight::Highlighter for HanoiHelper {}
impl rustyline::validate::Validator for HanoiHelper {}
impl rustyline::Helper for HanoiHelper {}

/// Tier-1 onboarding for the learner who does not know the puzzle (feature-spec
/// §3.5 / §6.1): the goal, the one rule, and -- stated in text, not enforced --
/// that relabel/save are the post-win "reuse a solved stack" tools.
const HOWTO: &str = "\
How to play — move the whole stack of discs onto the goal peg (peg 3 unless
you chose another when the game started).
  * Move one disc at a time (the top disc of a peg): '1 -> 3' (or '1 3', '13').
  * Never place a larger disc on a smaller one.
Type 'history' for your moves so far, 'help' for every command.
Relabelling pegs and saving a recipe are the \"solve small, relabel, replay\"
tools -- most useful once you have won your first game.";

/// The ANSI codes for the label palette (feature-spec §3): colour 1 green, 2
/// yellow, 3 magenta, the terminal's nearest to the GUIs' green, orange and
/// purple, bold so they read on light and dark backgrounds.
const ANSI_BY_COLOUR: [&str; 3] = ["\x1b[1;32m", "\x1b[1;33m", "\x1b[1;35m"];
const ANSI_RESET: &str = "\x1b[0m";

/// Whether to colour output to a terminal: not when `TERM` is `dumb` or
/// `NO_COLOR` is set to anything (<https://no-color.org>).
fn wants_colour(is_terminal: bool) -> bool {
    is_terminal
        && std::env::var("TERM").map_or(true, |term: String| term != "dumb")
        && std::env::var("NO_COLOR").map_or(true, |value: String| value.is_empty())
}

/// A line of segments as text, coloured with ANSI codes when `colour` is set.
fn ansi_line(segments: &[Segment], colour: bool) -> String {
    segments
        .iter()
        .map(|(text, label): &Segment| -> String {
            if colour && *label > 0 {
                format!("{}{text}{ANSI_RESET}", ANSI_BY_COLOUR[*label as usize - 1])
            } else {
                text.clone()
            }
        })
        .collect()
}

/// Render the current board plus the running move count to `output`, with the
/// Tier-1 goal line above it, the peg labels coloured when `colour` is set.
fn print_board<W: Write>(session: &GameSession, output: &mut W, colour: bool) {
    let _ = writeln!(
        output,
        "{}",
        format_goal(session.num_disks(), session.start_peg(), session.goal_peg())
    );
    for segments in render_segments(&session.game, session.labelling) {
        let _ = writeln!(output, "{}", ansi_line(&segments, colour));
    }
    let _ = writeln!(output, "Moves: {}", session.game.current_moves);
}

/// Prompt until a valid disc count, optionally followed by a start and a goal
/// peg (`3 2 1`), is given. Returns `(discs, start_peg, goal_peg)` with the
/// pegs 0-indexed (a bare count is peg 1 to peg 3); `None` on EOF or quit.
fn prompt_disc_count<W: Write>(
    reader: &mut dyn LineReader,
    names: &[String],
    output: &mut W,
) -> Option<(u32, usize, usize)> {
    loop {
        let line: String = reader.read(
            &format!("How many discs? (1-{MAX_DISKS}; {NEW_GAME_PEG_HINT}; or 'quit'): "),
            output,
            names,
        )?;
        let s: String = line.trim().to_lowercase();
        if matches!(s.as_str(), "quit" | "q" | "exit") {
            return None;
        }
        match parse_new_game(&s, MAX_DISKS) {
            Ok(choice) => return Some(choice),
            Err(reason) => {
                let _ = writeln!(output, "{reason}");
            }
        }
    }
}

/// Play one game to a win, quit, or EOF. Returns whether to play again.
fn play_game<W: Write>(
    reader: &mut dyn LineReader,
    registry: &mut RecipeRegistry,
    (n, start_peg, goal_peg): (u32, usize, usize),
    first_win: bool,
    output: &mut W,
    colour: bool,
) -> Option<bool> {
    /// After a win, offer to save the solution as a recipe.
    fn prompt_save<W: Write>(
        reader: &mut dyn LineReader,
        session: &mut GameSession,
        output: &mut W,
    ) {
        let default: String = session.default_recipe_name();
        let names: Vec<String> = session.registry.names();
        let prompt: String = format!(
            "\nSave this solution as a recipe? Enter to save as '{default}', a name \
             to rename, or '-' to skip: "
        );
        let Some(line) = reader.read(&prompt, output, &names) else {
            return;
        };
        let name: &str = line.trim();
        if name == "-" {
            return;
        }
        let name: &str = if name.is_empty() {
            default.as_str()
        } else {
            name
        };
        let _ = writeln!(output, "{}", session.save_recipe(name));
    }

    let mut session: GameSession<'_> = GameSession::with_pegs(n, registry, start_peg, goal_peg)
        .expect("parse_new_game only returns a valid peg pair");

    while !session.is_won() {
        let _ = writeln!(output);
        print_board(&session, output, colour);
        let _ = writeln!(output, "{}", session.valid_moves_str());
        let names: Vec<String> = session.registry.names();
        let Some(line) = reader.read("> ", output, &names) else {
            return None;
        };
        let cmd: Command = parse(&line);
        let result: DispatchResult = session.dispatch(&cmd);
        if colour && !result.segments.is_empty() {
            for segments in &result.segments {
                let _ = writeln!(output, "{}", ansi_line(segments, true));
            }
        } else {
            for line in &result.lines {
                let _ = writeln!(output, "{line}");
            }
        }
        for line in session.move_teaching_lines(&cmd, &result) {
            let _ = writeln!(output, "{line}");
        }
        if result.quit {
            return None;
        }
    }

    let _ = writeln!(output);
    print_board(&session, output, colour);
    let _ = writeln!(output);
    for line in format_win_celebration(
        session.num_disks() as usize,
        u64::from(session.current_moves()),
        session.min_moves(),
        first_win,
    ) {
        let _ = writeln!(output, "{line}");
    }

    prompt_save(reader, &mut session, output);

    let names: Vec<String> = session.registry.names();
    Some(match reader.read("\nPlay again? (y/n): ", output, &names) {
        Some(again) => again.trim().to_lowercase().starts_with('y'),
        None => false,
    })
}

/// The game loop: greet, then prompt for a disc count and play until the user
/// quits or EOFs, colouring the output when `colour` is set. Returns the
/// process exit code (always `0`).
fn game_loop<W: Write>(reader: &mut dyn LineReader, output: &mut W, colour: bool) -> i32 {
    let _ = writeln!(output, "Towers of Hanoi");
    let _ = writeln!(output, "{HOWTO}");
    let mut registry: RecipeRegistry = RecipeRegistry::new();
    let mut won_before: bool = false;
    loop {
        let names: Vec<String> = registry.names();
        let Some(choice) = prompt_disc_count(reader, &names, output) else {
            let _ = writeln!(output, "Bye.");
            return 0;
        };
        match play_game(reader, &mut registry, choice, !won_before, output, colour) {
            None => {
                let _ = writeln!(output, "Bye.");
                return 0;
            }
            Some(play_again) => {
                won_before = true;
                if !play_again {
                    let _ = writeln!(output, "Bye.");
                    return 0;
                }
            }
        }
    }
}

/// Run over any `BufRead`/`Write` pair (pipes, tests) — the scripted path, no
/// line editing or completion. Returns the process exit code.
pub fn run<R: BufRead, W: Write>(input: &mut R, output: &mut W) -> i32 {
    run_with_colour(input, output, false)
}

/// [`run`], colouring the output when `colour` is set.
pub fn run_with_colour<R: BufRead, W: Write>(input: &mut R, output: &mut W, colour: bool) -> i32 {
    let mut reader: StreamReader<'_, R> = StreamReader { input };
    game_loop(&mut reader, output, colour)
}

fn main() {
    /// Run at a real terminal with rustyline line editing + Tab completion.
    fn run_interactive() -> i32 {
        let mut editor: rustyline::Editor<HanoiHelper, rustyline::history::DefaultHistory> =
            match rustyline::Editor::<HanoiHelper, rustyline::history::DefaultHistory>::new() {
                Ok(editor) => editor,
                Err(_) => {
                    // readline init failed — fall back to the plain stream path.
                    let stdin: std::io::Stdin = std::io::stdin();
                    let stdout: std::io::Stdout = std::io::stdout();
                    let colour: bool = wants_colour(stdout.is_terminal());
                    return run_with_colour(&mut stdin.lock(), &mut stdout.lock(), colour);
                }
            };
        editor.set_helper(Some(HanoiHelper {
            recipe_names: Vec::new(),
        }));
        let mut reader: RustylineReader = RustylineReader { editor };
        let stdout: std::io::Stdout = std::io::stdout();
        let colour: bool = wants_colour(stdout.is_terminal());
        game_loop(&mut reader, &mut stdout.lock(), colour)
    }

    if std::io::stdin().is_terminal() {
        std::process::exit(run_interactive());
    }
    let stdin: std::io::Stdin = std::io::stdin();
    let stdout: std::io::Stdout = std::io::stdout();
    let colour: bool = wants_colour(stdout.is_terminal());
    std::process::exit(run_with_colour(
        &mut stdin.lock(),
        &mut stdout.lock(),
        colour,
    ));
}

#[cfg(test)]
mod tests {
    use super::*;

    // Ported from python/tests/test_hanoicli.py.

    const WIN_3_OPTIMAL: [&str; 7] = ["1 3", "1 2", "3 2", "1 3", "2 1", "2 3", "1 3"];
    const WIN_2_OPTIMAL: [&str; 3] = ["1 2", "1 3", "2 3"];

    fn script(chunks: &[&str]) -> String {
        let mut s = chunks.join("\n");
        s.push('\n');
        s
    }

    fn drive(input_text: &str) -> String {
        let mut input = input_text.as_bytes();
        let mut output: Vec<u8> = Vec::new();
        run(&mut input, &mut output);
        String::from_utf8(output).expect("utf-8 output")
    }

    #[test]
    fn winning_3_disc_sequence_optimal() {
        let mut chunks = vec!["3"];
        chunks.extend(WIN_3_OPTIMAL);
        chunks.extend(["-", "n"]);
        let out = drive(&script(&chunks));
        assert!(out.contains("Congratulations — you solved it in 7 moves!"));
        assert!(out.contains("Optimal — the fewest possible for 3 discs."));
    }

    #[test]
    fn winning_with_extra_moves_reports_diff() {
        let mut chunks = vec!["3", "1 2", "2 1"];
        chunks.extend(WIN_3_OPTIMAL);
        chunks.extend(["-", "n"]);
        let out = drive(&script(&chunks));
        assert!(out.contains("Congratulations — you solved it in 9 moves!"));
        assert!(out.contains("That is 2 more than the optimal 7 for 3 discs."));
    }

    #[test]
    fn illegal_moves_are_explained() {
        assert!(drive(&script(&["3", "2 1", "quit"])).contains("Peg 2 is empty"));
        assert!(drive(&script(&["3", "1 3", "1 3", "quit"])).contains("larger on smaller"));
    }

    #[test]
    fn quit_and_eof_exit_cleanly() {
        assert!(drive("quit\n").contains("Bye."));
        assert!(drive("").contains("Bye."));
    }

    #[test]
    fn relabel_shows_both_label_rows() {
        let out = drive(&script(&["3", "relabel 3 2 1", "quit"]));
        assert!(out.contains("  3         2         1  "));
        assert!(out.contains("  1         2         3  "));
    }

    #[test]
    fn default_reference_row_absent_under_default() {
        let out = drive(&script(&["3", "quit"]));
        assert_eq!(out.matches("  1         2         3  ").count(), 1);
    }

    #[test]
    fn help_and_parse_error() {
        let help = drive(&script(&["3", "help", "quit"]));
        assert!(help.contains("Commands:") && help.contains("relabel"));
        assert!(drive(&script(&["3", "wat", "quit"])).contains("unrecognised command"));
    }

    #[test]
    fn invalid_disc_count_reprompts() {
        let out = drive("0\n11\nfoo\n3\nquit\n");
        assert_eq!(
            out.matches("Please enter a number from 1 to 10.").count(),
            3
        );
    }

    #[test]
    fn compare_shows_the_renaming_and_matching_moves() {
        // Two optimal 2-disc solves from different pegs match move for move
        // under the renaming from their start and goal pegs (feature-spec §4.12).
        let out: String = drive(&script(&[
            "2",
            "1 2",
            "1 3",
            "2 3",
            "",
            "y",
            "2 2 1",
            "2 3",
            "2 1",
            "3 1",
            "",
            "y",
            "2",
            "compare solve-2-1to3 solve-2-2to1",
            "compare solve-2-1to3",
            "compare solve-2-1to3 ghost",
            "quit",
        ]));
        assert!(out.contains(
            "Comparing 'solve-2-1to3' (peg 1 to peg 3) with 'solve-2-2to1' (peg 2 to peg 1), 2 discs:"
        ));
        assert!(out.contains("  Renaming:\n    solve-2-1to3   solve-2-2to1\n"));
        assert!(out.contains("    peg 1          peg 2\n"));
        assert!(out.contains("    peg 3          peg 1\n"));
        assert!(out.contains("  1: 1 -> 2      1: 2 -> 3\n"));
        assert!(out.contains("  Every move matches under the renaming."));
        assert!(out.contains("compare needs two recipe names"));
        assert!(out.contains("No two saved recipes are named in 'solve-2-1to3 ghost'."));
    }

    #[test]
    fn colour_marks_labels_and_compare_pegs() {
        // With colour on, the board's label row and the comparison's peg numbers
        // carry their label's ANSI colour (feature-spec §3, §4.12); off, none.
        let input: String = script(&[
            "2",
            "1 2",
            "1 3",
            "2 3",
            "",
            "y",
            "2 2 1",
            "2 3",
            "2 1",
            "3 1",
            "",
            "y",
            "2",
            "compare solve-2-1to3 solve-2-2to1",
            "quit",
        ]);
        let mut coloured_out: Vec<u8> = Vec::new();
        run_with_colour(&mut input.as_bytes(), &mut coloured_out, true);
        let coloured: String = String::from_utf8(coloured_out).expect("utf-8 output");
        let green: &str = "\x1b[1;32m";
        let reset: &str = "\x1b[0m";
        assert!(coloured.contains(&format!("{green}1{reset}")));
        assert!(coloured.contains(&format!(
            "    {green}peg 1{reset}          {green}peg 2{reset}\n"
        )));
        assert!(!drive(&input).contains("\x1b["));
    }

    #[test]
    fn disc_prompt_takes_a_start_and_goal_peg() {
        // One disc from peg 2 (the centre) to peg 1: the tower stands on peg 2,
        // one move wins, and Enter saves it under a name that carries both pegs.
        let out = drive(&script(&["1 2 1", "2 1", "", "n"]));
        assert!(out.contains("Goal: move the disc from peg 2 to peg 1"));
        assert!(out.contains("Congratulations — you solved it in 1 move!"));
        assert!(out.contains("Saved recipe 'solve-1-2to1'."));
    }

    #[test]
    fn same_start_and_goal_peg_is_refused() {
        let out = drive(&script(&["2 2 2", "quit"]));
        assert!(out.contains("The start and goal pegs must be different pegs."));
    }

    #[test]
    fn save_only_works_after_winning() {
        let out = drive(&script(&["3", "save mid-game", "quit"]));
        assert!(out.contains("Save only works after winning"));
    }

    #[test]
    fn post_win_save_named_default_and_skip() {
        let mut named = vec!["2"];
        named.extend(WIN_2_OPTIMAL);
        named.extend(["win-2", "n"]);
        assert!(drive(&script(&named)).contains("Saved recipe 'win-2'."));

        let mut dash = vec!["2"];
        dash.extend(WIN_2_OPTIMAL);
        dash.extend(["-", "n"]);
        let out = drive(&script(&dash));
        assert!(!out.contains("Saved recipe"));
        assert!(out.contains("Congratulations — you solved it in"));

        let mut empty = vec!["2"];
        empty.extend(WIN_2_OPTIMAL);
        empty.extend(["", "n"]);
        assert!(drive(&script(&empty)).contains("Saved recipe 'solve-2-1to3'."));
    }

    #[test]
    fn list_and_apply_and_show() {
        let mut chunks = vec!["2"];
        chunks.extend(WIN_2_OPTIMAL);
        chunks.extend(["win-2", "y", "2", "list", "quit"]);
        let out = drive(&script(&chunks));
        assert!(out.contains("win-2"));
        assert!(out.contains("(2 discs, peg 1 to peg 3, 3 moves)"));

        assert!(drive(&script(&["3", "list", "quit"])).contains("No recipes saved yet."));
        assert!(drive(&script(&["3", "apply ghost", "quit"])).contains("No recipe named 'ghost'"));
        assert!(drive(&script(&["3", "show ghost", "quit"])).contains("No recipe named 'ghost'"));
    }

    #[test]
    fn apply_replays_recipe_on_fresh_game() {
        let mut chunks = vec!["2"];
        chunks.extend(WIN_2_OPTIMAL);
        chunks.extend(["two", "y", "2", "apply two", "-", "n"]);
        let out = drive(&script(&chunks));
        assert!(out.contains("Applying recipe 'two' (3 moves):"));
        assert!(out.contains("  step 1: 1 -> 2"));
        assert!(out.contains("  step 2: 1 -> 3"));
        assert!(out.contains("  step 3: 2 -> 3"));
        assert_eq!(
            out.matches("Congratulations — you solved it in 3 moves!")
                .count(),
            2
        );
    }

    #[test]
    fn show_prints_recipe_steps() {
        let mut chunks = vec!["2"];
        chunks.extend(WIN_2_OPTIMAL);
        chunks.extend(["two", "y", "2", "show two", "quit"]);
        let out = drive(&script(&chunks));
        assert!(out.contains("Recipe 'two' (2 discs, peg 1 to peg 3, 3 moves):"));
        assert!(out.contains("  step 1: 1 -> 2"));
        assert!(out.contains("  step 3: 2 -> 3"));
    }

    #[test]
    fn overwriting_recipe_name_says_so() {
        let mut chunks = vec!["2"];
        chunks.extend(WIN_2_OPTIMAL);
        chunks.extend(["dup", "y", "2"]);
        chunks.extend(WIN_2_OPTIMAL);
        chunks.extend(["dup", "n"]);
        let out = drive(&script(&chunks));
        assert!(out.contains("Saved recipe 'dup'."));
        assert!(out.contains("Overwrote recipe 'dup'."));
    }

    #[test]
    fn howto_and_goal_shown_for_the_learner() {
        let out = drive(&script(&["3", "quit"]));
        assert!(out.contains("How to play"));
        assert!(out.contains("Never place a larger disc on a smaller one."));
        assert!(out.contains("Goal: move all 3 discs from peg 1 to peg 3"));
    }

    #[test]
    fn history_command_lists_the_running_tally() {
        let out = drive(&script(&["3", "1 3", "1 2", "history", "quit"]));
        assert!(out.contains("History — 2 moves"));
        assert!(out.contains("1. 1 -> 3"));
        assert!(out.contains("2. 1 -> 2"));
    }

    #[test]
    fn bill_worked_example_via_cli() {
        let mut chunks = vec!["2"];
        chunks.extend(WIN_2_OPTIMAL);
        chunks.extend([
            "solve-2-from-1-to-3",
            "y",
            "3",
            "relabel 1 3 2",
            "apply solve-2-from-1-to-3",
            "quit",
        ]);
        let out = drive(&script(&chunks));
        assert!(out.contains("Applying recipe 'solve-2-from-1-to-3'"));
        assert!(out.contains("Done."));
        // Under a relabelling the three-panel table already lists every move,
        // so the per-step "step N:" log is omitted (feature-spec §4.8).
        assert!(!out.contains("step 1:"));
        for line in [
            "  |         |         |  ",
            "  |         *         |  ",
            "*****      ***        |  ",
            "=========================",
            "  1         3         2  ",
        ] {
            assert!(out.contains(line), "missing board line: {line:?}");
        }
    }

    #[test]
    fn recipe_captured_under_relabel_replays_under_default() {
        let chunks = [
            "2",
            "relabel 3 2 1",
            "3 2",
            "3 1",
            "2 1",
            "captured-under-relabel",
            "y",
            "2",
            "apply captured-under-relabel",
            "-",
            "n",
        ];
        let out = drive(&script(&chunks));
        assert_eq!(
            out.matches("Congratulations — you solved it in 3 moves!")
                .count(),
            2
        );
    }

    #[test]
    fn completions_verbs_at_line_start() {
        let names: Vec<String> = Vec::new();
        let all: std::collections::HashSet<String> =
            completions("", "", &names).into_iter().collect();
        let expected: std::collections::HashSet<String> = hanoigame::commands::COMMAND_VERBS
            .iter()
            .map(|v| v.to_string())
            .collect();
        assert_eq!(all, expected);
        assert_eq!(completions("ap", "ap", &names), vec!["apply".to_string()]);
        assert_eq!(
            completions("s", "s", &names),
            vec!["save".to_string(), "show".to_string()]
        );
    }

    #[test]
    fn completions_recipe_names_after_apply_and_show() {
        // The caller passes registry.names(), which is sorted.
        let names = vec!["other".to_string(), "solve-2".to_string()];
        assert_eq!(
            completions("apply ", "", &names),
            vec!["other".to_string(), "solve-2".to_string()]
        );
        assert_eq!(
            completions("apply so", "so", &names),
            vec!["solve-2".to_string()]
        );
        assert_eq!(
            completions("show ot", "ot", &names),
            vec!["other".to_string()]
        );
    }

    #[test]
    fn completions_none_after_save() {
        let names = vec!["solve-2".to_string()];
        assert_eq!(completions("save so", "so", &names), Vec::<String>::new());
        assert_eq!(completions("save ", "", &names), Vec::<String>::new());
    }
}
