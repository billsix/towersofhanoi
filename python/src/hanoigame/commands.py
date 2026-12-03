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

"""Shared input grammar for the Hanoi game front-ends.

A `parse(line)` returns a typed Command (or ParseError) so that CLI, curses,
and wxWidgets front-ends can dispatch identically. Pure: no I/O, no state.
"""

from collections.abc import Iterable
from dataclasses import dataclass


@dataclass(frozen=True)
class MoveCmd:
    """Move the top disc from `from_label` to `to_label` (1-indexed labels
    under the current Labelling)."""

    from_label: int
    to_label: int


@dataclass(frozen=True)
class RelabelCmd:
    """Set the Labelling so that physical pegs 0,1,2 carry these
    1-indexed labels (a permutation of 1,2,3)."""

    labels: tuple[int, int, int]


@dataclass(frozen=True)
class SaveCmd:
    """Save the most recently won game's moves as a named recipe."""

    name: str


@dataclass(frozen=True)
class ApplyCmd:
    """Replay a named recipe, translated through the current labelling."""

    name: str


@dataclass(frozen=True)
class ShowCmd:
    """Print the contents of a named recipe (each move, in order)."""

    name: str


@dataclass(frozen=True)
class CompareCmd:
    """Set two saved recipes side by side under the peg renaming.

    The engine splits `names` into the two recipe names, since a name may hold
    spaces.
    """

    names: str


@dataclass(frozen=True)
class ListCmd:
    """List all saved recipes."""


@dataclass(frozen=True)
class HistoryCmd:
    """Show the running move history (the numbered default-space tally)."""


@dataclass(frozen=True)
class HelpCmd:
    """Show help text."""


@dataclass(frozen=True)
class QuitCmd:
    """Quit the game."""


@dataclass(frozen=True)
class EmptyCmd:
    """Blank input — front-end may redraw and re-prompt."""


@dataclass(frozen=True)
class ParseError:
    """Input couldn't be parsed; `message` explains why."""

    message: str


Command = (
    MoveCmd
    | RelabelCmd
    | SaveCmd
    | ApplyCmd
    | ShowCmd
    | CompareCmd
    | ListCmd
    | HistoryCmd
    | HelpCmd
    | QuitCmd
    | EmptyCmd
    | ParseError
)


# The keyword commands `parse` recognises at the start of a line, in the order
# they appear in HELP_TEXT. The single source of truth for tab-completion (see
# `completions` below). Moves use the `<from> -> <to>` syntax, not a keyword,
# so there is no "move" verb here.
COMMAND_VERBS: tuple[str, ...] = (
    "relabel",
    "save",
    "apply",
    "show",
    "compare",
    "list",
    "history",
    "help",
    "quit",
)


HELP_TEXT: str = """\
Commands:
  <from> -> <to>   move a disc, e.g. '1 -> 3' (also accepts '1 3' or '13')
  relabel a b c    rename pegs so physical pegs 1,2,3 show as a,b,c
                   (a,b,c must be a permutation of 1,2,3)
  save <name>      save the just-won solution as a recipe
  apply <name>     replay a saved recipe under the current labelling
  show <name>      print the moves in a saved recipe
  compare <a> <b>  set two saved recipes side by side, with the peg renaming
  list             list saved recipes
  history          show the running move list this game (also: 'moves')
  help             show this help
  quit             quit the game"""


def completions(buffer: str, text: str, names: Iterable[str]) -> list[str]:
    """Tab-completion candidates for `text`, given the whole input line.

    Shared by every front-end's completer (the readline CLI and the curses
    TUI) so they can't drift: command verbs while still on the first token,
    saved-recipe `names` after ``apply ``/``show ``/``compare `` (the load
    side).
    Deliberately nothing after other verbs — notably ``save ``, so completion
    never suggests overwriting an existing recipe. Pure: no I/O, no readline.

    Args:
        buffer: The whole line being edited (leading space is ignored).
        text: The partial word being completed (the token under the cursor).
        names: The saved-recipe names, offered only on the load side.

    Returns:
        The matching candidates, in the order `names`/`COMMAND_VERBS` yield
        them.

    Examples:
        Command verbs while on the first token; saved names after apply/show;
        nothing after save:

        >>> completions("ap", "ap", ["other", "solve-2"])
        ['apply']
        >>> completions("apply so", "so", ["other", "solve-2"])
        ['solve-2']
        >>> completions("save so", "so", ["other", "solve-2"])
        []
    """
    stripped: str = buffer.lstrip()
    if stripped.startswith(("apply ", "show ", "compare ")):
        return [name for name in names if name.startswith(text)]
    if " " in stripped:
        return []
    return [verb for verb in COMMAND_VERBS if verb.startswith(text)]


def parse(line: str) -> Command:
    """Parse one line of user input into a Command. Never raises.

    Examples:
        The keyword commands carry their recipe name; ``list`` is bare and
        case-insensitive:

        >>> parse("save my 3-disc solve")
        SaveCmd(name='my 3-disc solve')
        >>> parse("apply foo")
        ApplyCmd(name='foo')
        >>> parse("show foo")
        ShowCmd(name='foo')
        >>> parse("LIST")
        ListCmd()

        A keyword missing its required name is a ParseError (never raised):

        >>> isinstance(parse("save"), ParseError)
        True
        >>> isinstance(parse("apply"), ParseError)
        True
        >>> isinstance(parse("show"), ParseError)
        True

        ``compare`` keeps every word after it; the engine splits the names:

        >>> parse("compare solve-3-1to3 my solve")
        CompareCmd(names='solve-3-1to3 my solve')
        >>> isinstance(parse("compare solve-3-1to3"), ParseError)
        True
    """

    def _move_or_error(a: int, b: int) -> Command:
        """Return a `MoveCmd` for labels `a`->`b`, or a `ParseError`.

        Args:
            a: 1-indexed source peg label.
            b: 1-indexed destination peg label.

        Returns:
            A `MoveCmd` when both labels are in 1..3 and differ, else a
            `ParseError` explaining the problem.
        """
        if not (1 <= a <= 3 and 1 <= b <= 3):
            return ParseError(
                f"move labels must be 1, 2, or 3 — got {a} and {b}"
            )
        if a == b:
            return ParseError(f"can't move from peg {a} to itself")
        return MoveCmd(a, b)

    s: str = line.strip()
    if not s:
        return EmptyCmd()

    lower: str = s.lower()
    if lower in ("quit", "q", "exit"):
        return QuitCmd()
    if lower in ("help", "h", "?"):
        return HelpCmd()
    if lower == "list":
        return ListCmd()
    if lower in ("history", "moves"):
        return HistoryCmd()

    # Move with explicit arrow: "1 -> 3", "1->3", with any internal spacing.
    if "->" in s:
        a: str
        b: str
        a, _, b = s.partition("->")
        a, b = a.strip(), b.strip()
        if a.isdigit() and b.isdigit():
            return _move_or_error(int(a), int(b))
        return ParseError(
            f"couldn't parse move {s!r} — expected '<from> -> <to>', "
            "e.g. '1 -> 3'"
        )

    # Bare two-digit move shorthand: "13" -> 1 to 3
    if s.isdigit() and len(s) == 2:
        return _move_or_error(int(s[0]), int(s[1]))

    parts: list[str] = s.split()

    # Spaced two-token move: "1 3"
    if len(parts) == 2 and parts[0].isdigit() and parts[1].isdigit():
        return _move_or_error(int(parts[0]), int(parts[1]))

    head: str = parts[0].lower()

    if head == "relabel":
        if len(parts) != 4 or not all(p.isdigit() for p in parts[1:]):
            return ParseError(
                "relabel takes three labels, e.g. 'relabel 2 1 3'"
            )
        # A fixed 3-tuple (not a generator) so the type is tuple[int, int, int],
        # matching RelabelCmd.labels; len(parts) == 4 is guaranteed just above.
        labels: tuple[int, int, int] = (
            int(parts[1]),
            int(parts[2]),
            int(parts[3]),
        )
        if sorted(labels) != [1, 2, 3]:
            return ParseError(
                f"relabel needs a permutation of 1,2,3 — got {labels}"
            )
        return RelabelCmd(labels)

    if head == "save":
        if len(parts) < 2:
            return ParseError(
                "save needs a recipe name, e.g. 'save my-3-disc-solve'"
            )
        return SaveCmd(" ".join(parts[1:]))

    if head == "apply":
        if len(parts) < 2:
            return ParseError(
                "apply needs a recipe name, e.g. 'apply my-3-disc-solve'"
            )
        return ApplyCmd(" ".join(parts[1:]))

    if head == "show":
        if len(parts) < 2:
            return ParseError(
                "show needs a recipe name, e.g. 'show my-3-disc-solve'"
            )
        return ShowCmd(" ".join(parts[1:]))

    if head == "compare":
        if len(parts) < 3:
            return ParseError(
                "compare needs two recipe names, e.g. "
                "'compare solve-3-1to3 solve-3-2to1'"
            )
        return CompareCmd(" ".join(parts[1:]))

    return ParseError(
        f"unrecognised command: {s!r}. Type 'help' for the command list."
    )
