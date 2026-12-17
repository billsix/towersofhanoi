# Copyright (c) 2025 William Emerison Six
#
# This program is free software; you can redistribute it and/or
# modify it under the terms of the GNU General Public License
# as published by the Free Software Foundation; either version 2
# of the License, or (at your option) any later version.
#
# This program is distributed in the hope that it will be useful,
# but WITHOUT ANY WARRANTY; without even the implied warranty of
# MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
# GNU General Public License for more details.
#
# You should have received a copy of the GNU General Public License
# along with this program; if not, write to the Free Software
# Foundation, Inc., 59 Temple Place - Suite 330,
# Boston, MA 02111-1307, USA.

"""Plain stdin/stdout front-end for HanoiGame.

Thin wrapper around `engine.GameSession`: reads a line, parses it, hands
the parsed command to the session, prints whatever lines come back. The
disc-count prompt and post-win save prompt are frontend-specific and
live here.

At an interactive terminal, `readline` tab-completion is installed (command
verbs at the start of a line; saved-recipe names after ``apply ``/``show ``).
When driven from an injected stream (pipes, tests) the reads fall back to
`stream.readline()` unchanged, so scripted I/O stays byte-for-byte identical.

On a colour terminal the board's peg labels are coloured by label and a recipe
comparison's peg numbers by role, as the GUIs draw them (feature-spec §3 and
§4.12); piped output, ``TERM=dumb`` and ``NO_COLOR`` keep it plain.
"""

import os
import sys
from typing import TextIO

from . import presenter
from .commands import Command, completions, parse
from .engine import DispatchResult, GameSession
from .presenter import Segment
from .recipe import RecipeRegistry

MAX_DISKS: int = 10

# Tier-1 onboarding for the learner who does not know the puzzle (feature-spec
# §3.5 / §6.1): the goal, the one rule, and -- stated in text, not enforced --
# that relabel/save are the post-win "reuse a solved stack" tools.
HOWTO: str = """\
How to play — move the whole stack of discs onto the goal peg (peg 3 unless
you chose another when the game started).
  * Move one disc at a time (the top disc of a peg): '1 -> 3' (or '1 3', '13').
  * Never place a larger disc on a smaller one.
Type 'history' for your moves so far, 'help' for every command.
Relabelling pegs and saving a recipe are the "solve small, relabel, replay"
tools -- most useful once you have won your first game."""


def _is_interactive(in_: TextIO) -> bool:
    """Return whether we are reading from the real interactive terminal.

    Only then do `input()`/`readline` editing and completion apply; an injected
    or piped stream is not interactive, so its I/O path stays untouched.

    Args:
        in_: The stream the caller reads from.
    """
    if in_ is not sys.stdin:
        return False
    try:
        return sys.stdin.isatty()
    except (OSError, ValueError):
        return False


def _completions(buffer: str, text: str, registry: RecipeRegistry) -> list[str]:
    """Readline-side adapter over the shared `commands.completions`.

    Supplies the recipe names from `registry`; the candidate logic itself
    lives in `commands.completions` so the CLI and the curses TUI share one
    copy and can't drift.

    Args:
        buffer: The whole line being edited (`readline.get_line_buffer()`).
        text: The partial word `readline` wants completions for.
        registry: The recipe store, queried for names on the load side.

    Returns:
        The matching completion candidates, in display order.
    """
    return completions(buffer, text, registry.names())


def _install_completion(registry: RecipeRegistry, in_: TextIO) -> None:
    """Install the readline tab-completer, but only at a real terminal.

    A no-op when `readline` is unavailable or the input is not interactive, so
    the scripted/piped path never touches readline. Binds Tab for both GNU
    readline and macOS's libedit.

    Args:
        registry: The recipe store the completer reads names from (shared, so
            names saved mid-session complete on later lines).
        in_: The input stream; completion is installed only if it is the
            interactive terminal.
    """
    if not _is_interactive(in_):
        return
    try:
        import readline
    except ImportError:
        return

    def completer(text: str, state: int) -> str | None:
        """readline completion hook: the `state`-th match, or None."""
        options: list[str] = _completions(
            readline.get_line_buffer(),
            text,
            registry,
        )
        return options[state] if state < len(options) else None

    readline.set_completer(completer)
    if "libedit" in (readline.__doc__ or ""):
        readline.parse_and_bind("bind ^I rl_complete")
    else:
        readline.parse_and_bind("tab: complete")


# The ANSI codes for the label palette (feature-spec §3): colour 1 green, 2
# yellow, 3 magenta, the terminal's nearest to the GUIs' green, orange and
# purple, bold so they read on light and dark backgrounds.
ANSI_BY_COLOUR: tuple[str, str, str] = (
    "\x1b[1;32m",
    "\x1b[1;33m",
    "\x1b[1;35m",
)
ANSI_RESET: str = "\x1b[0m"


def wants_colour(out: TextIO) -> bool:
    """Whether to colour what is written to `out`.

    Only a terminal gets colour, and not when ``TERM`` is ``dumb`` or
    ``NO_COLOR`` is set to anything (https://no-color.org).

    Args:
        out: The output stream.

    Returns:
        True when `out` is a colour terminal.

    Examples:
        >>> import io
        >>> wants_colour(io.StringIO())
        False
    """
    return (
        out.isatty()
        and os.environ.get("TERM") != "dumb"
        and not os.environ.get("NO_COLOR")
    )


def ansi_line(segments: list[Segment], colour: bool) -> str:
    """A line of segments as text, coloured with ANSI codes when asked.

    Args:
        segments: The line's pieces, each with its colour (0 plain, 1-3 the
            label palette).
        colour: Whether to add the ANSI codes.

    Returns:
        The line, without its newline.

    Examples:
        >>> ansi_line([("I = ", 0), ("1", 1)], colour=False)
        'I = 1'
        >>> ansi_line([("I = ", 0), ("1", 1)], colour=True)
        'I = \\x1b[1;32m1\\x1b[0m'
    """
    return "".join(
        text
        if not colour or label == 0
        else f"{ANSI_BY_COLOUR[label - 1]}{text}{ANSI_RESET}"
        for text, label in segments
    )


def run(in_: TextIO, out: TextIO) -> int:
    """Programmatic entry point — pass any pair of streams.

    Loops over games, prompting for a disc count and playing until the user
    quits or EOFs.

    Args:
        in_: The stream commands are read from.
        out: The stream all output is written to.

    Returns:
        The process exit code (always ``0``).
    """
    colour: bool = wants_colour(out)

    def _read_line(prompt: str, in_: TextIO, out: TextIO) -> str | None:
        """Read one line of input, with terminal editing when interactive.

        At an interactive terminal the read goes through `input()` so `readline`
        line-editing and tab-completion fire; otherwise it writes `prompt` to
        `out` and reads `in_` exactly as before, keeping scripted output
        identical.

        Args:
            prompt: The prompt to display before reading.
            in_: The stream the line is read from.
            out: The stream the prompt is written to (non-interactive path).

        Returns:
            The line with its trailing newline stripped, or ``None`` on EOF.
        """
        if _is_interactive(in_):
            out.flush()
            try:
                return input(prompt)
            except EOFError:
                return None
        out.write(prompt)
        out.flush()
        line: str = in_.readline()
        if not line:  # EOF
            return None
        return line.rstrip("\n")

    def _play_game(
        n: int,
        start_peg: int,
        goal_peg: int,
        registry: RecipeRegistry,
        in_: TextIO,
        out: TextIO,
        *,
        first_win: bool,
    ) -> bool | None:
        """Play one game to a win, quit, or EOF.

        Args:
            n: The number of discs to start with.
            start_peg: The 0-indexed peg the discs start on.
            goal_peg: The 0-indexed peg the game is won on.
            registry: The recipe store shared across games.
            in_: The stream commands are read from.
            out: The stream the board and messages are written to.
            first_win: True when no game has been won yet this run (gates the
                one-time recipe teaching in the win celebration).

        Returns:
            ``None`` if the user left without winning (quit or EOF mid-game);
            otherwise the game was won and the bool is whether to play again.
        """

        def _prompt_save(
            session: GameSession,
            in_: TextIO,
            out: TextIO,
        ) -> None:
            """After a win, offer to save this solution as a recipe.

            Pressing Enter accepts the default name
            ``solve-<n>-<start>to<goal>`` (matching the GUI, so the user needn't
            invent one); typing a name saves under it; typing ``-`` (or EOF)
            skips saving.

            Args:
                session: The won session whose solution may be saved.
                in_: The stream the name is read from.
                out: The stream the prompt and result are written to.
            """
            default: str = session.default_recipe_name()
            line: str | None = _read_line(
                f"\nSave this solution as a recipe? "
                f"Enter to save as '{default}', a name to rename, "
                f"or '-' to skip: ",
                in_,
                out,
            )
            if line is None:
                return
            name: str = line.strip()
            if name == "-":
                return
            if not name:
                name = default
            out.write(session.save_recipe(name) + "\n")

        def _print_board(session: GameSession, out: TextIO) -> None:
            """Render the current board plus the running move count to ``out``.

            Args:
                session: The live game session to render.
                out: The stream board lines are written to.
            """
            # Tier-1 goal line above the board; the running move count is the
            # legend's trailing "Moves: N" line, so it is not repeated here.
            out.write(
                presenter.format_goal(
                    session.num_disks,
                    session.start_peg,
                    session.goal_peg,
                )
                + "\n"
            )
            segments: list[Segment]
            for segments in presenter.render_segments(
                session.game,
                session.labelling,
            ):
                out.write(ansi_line(segments, colour) + "\n")
            out.write(f"Moves: {session.game.current_moves}\n")

        session: GameSession = GameSession(
            num_disks=n,
            registry=registry,
            start_peg=start_peg,
            goal_peg=goal_peg,
        )

        while not session.is_won():
            out.write("\n")
            _print_board(session, out)
            out.write(session.valid_moves_str() + "\n")
            line: str | None = _read_line("> ", in_, out)
            if line is None:  # EOF
                return None
            cmd: Command = parse(line)
            result: DispatchResult = session.dispatch(cmd)
            output_line: str
            for output_line in (
                [ansi_line(segments, colour) for segments in result.segments]
                if colour and result.segments
                else result.lines
            ):
                out.write(output_line + "\n")
            # After a plain move under a relabelling, print the same
            # three-column rebinding table `apply` shows — so a hand move
            # teaches the local->global mapping too. Empty otherwise (see
            # move_teaching_lines).
            teaching_line: str
            for teaching_line in session.move_teaching_lines(cmd, result):
                out.write(teaching_line + "\n")
            if result.quit:
                return None

        # Won
        out.write("\n")
        _print_board(session, out)
        out.write("\n")
        celebration: list[str] = presenter.format_win_celebration(
            session.num_disks,
            session.current_moves,
            session.min_moves(),
            first_win=first_win,
        )
        line_out: str
        for line_out in celebration:
            out.write(line_out + "\n")

        _prompt_save(session, in_, out)

        again: str | None = _read_line("\nPlay again? (y/n): ", in_, out)
        if again is None:
            return False
        return again.strip().lower().startswith("y")

    def _prompt_disc_count(
        in_: TextIO,
        out: TextIO,
    ) -> tuple[int, int, int] | None:
        """Prompt until a valid disc count (and optional start/goal) is given.

        A bare count starts the default game, from peg 1 to peg 3; a count
        followed by two pegs (``3 2 1``) starts on the first and is won on
        the second.

        Args:
            in_: The stream the answer is read from.
            out: The stream the prompt is written to.

        Returns:
            ``(discs, start_peg, goal_peg)`` with the pegs 0-indexed, or
            ``None`` if the user EOFs or quits.
        """
        while True:
            line: str | None = _read_line(
                f"How many discs? (1-{MAX_DISKS}; "
                f"{presenter.NEW_GAME_PEG_HINT}; or 'quit'): ",
                in_,
                out,
            )
            if line is None:  # EOF
                return None
            s: str = line.strip().lower()
            if s in ("quit", "q", "exit"):
                return None
            choice: tuple[int, int, int] | str = presenter.parse_new_game(
                s,
                MAX_DISKS,
            )
            if isinstance(choice, tuple):
                return choice
            out.write(choice + "\n")

    out.write("Towers of Hanoi\n")
    out.write(HOWTO + "\n")
    registry: RecipeRegistry = RecipeRegistry()
    _install_completion(registry, in_)
    won_before: bool = False
    while True:
        choice: tuple[int, int, int] | None = _prompt_disc_count(in_, out)
        if choice is None:
            out.write("Bye.\n")
            return 0
        play_again: bool | None = _play_game(
            *choice,
            registry,
            in_,
            out,
            first_win=not won_before,
        )
        if play_again is None:  # left without winning
            out.write("Bye.\n")
            return 0
        won_before = True  # a win happened this game
        if not play_again:
            out.write("Bye.\n")
            return 0


def main() -> None:
    """Console-script entry point: run the game on real stdin/stdout."""
    sys.exit(run(sys.stdin, sys.stdout))


if __name__ == "__main__":
    main()
