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

"""UI-agnostic rendering and labelling for HanoiGame.

This module owns the board layout maths, the peg-relabelling enum, and the
pure-text `render()` that turns a game state into ASCII lines. Curses uses
the layout helpers and the labelling table directly so it can colour cells
itself; the CLI front-end (step 2) consumes `render()` output unchanged.
"""

from collections.abc import Sequence
from enum import Enum, auto

from .hanoimodel import HanoiGame

# --- Labelling --------------------------------------------------------------


class Labelling(Enum):
    """The six ways the three pegs can be labelled 1, 2, 3.

    Each member names the 1-indexed labels worn by physical pegs 0, 1, 2 in
    order — e.g. `ONE_THREE_TWO` labels peg 0 as 1, peg 1 as 3, peg 2 as 2.
    """

    ONE_TWO_THREE = auto()
    ONE_THREE_TWO = auto()
    TWO_ONE_THREE = auto()
    TWO_THREE_ONE = auto()
    THREE_ONE_TWO = auto()
    THREE_TWO_ONE = auto()


_LABEL_ORDER: dict[Labelling, tuple[int, int, int]] = {
    Labelling.ONE_TWO_THREE: (0, 1, 2),
    Labelling.ONE_THREE_TWO: (0, 2, 1),
    Labelling.TWO_ONE_THREE: (1, 0, 2),
    Labelling.TWO_THREE_ONE: (1, 2, 0),
    Labelling.THREE_ONE_TWO: (2, 0, 1),
    Labelling.THREE_TWO_ONE: (2, 1, 0),
}


_LABELLING_BY_TUPLE: dict[tuple[int, int, int], Labelling] = {
    (1, 2, 3): Labelling.ONE_TWO_THREE,
    (1, 3, 2): Labelling.ONE_THREE_TWO,
    (2, 1, 3): Labelling.TWO_ONE_THREE,
    (2, 3, 1): Labelling.TWO_THREE_ONE,
    (3, 1, 2): Labelling.THREE_ONE_TWO,
    (3, 2, 1): Labelling.THREE_TWO_ONE,
}


def change_labels_on_pegs(labelling: Labelling, tower_index: int) -> int:
    """Return the 0-indexed label currently attached to `tower_index`.

    Args:
        labelling: The active labelling.
        tower_index: 0-indexed physical peg.

    Returns:
        The 0-indexed label on that peg under `labelling`.

    Examples:
        The default maps peg i to label i; ONE_THREE_TWO swaps pegs 1 and 2:

        >>> change_labels_on_pegs(Labelling.ONE_TWO_THREE, 1)
        1
        >>> change_labels_on_pegs(Labelling.ONE_THREE_TWO, 1)
        2
        >>> change_labels_on_pegs(Labelling.ONE_THREE_TWO, 2)
        1
    """
    return _LABEL_ORDER[labelling][tower_index]


def labelling_for(labels: Sequence[int]) -> Labelling | None:
    """Find the labelling under which pegs 0, 1, 2 carry `labels`.

    Args:
        labels: The 1-indexed labels for physical pegs 0, 1, 2 in order.

    Returns:
        The matching `Labelling`, or None if `labels` isn't a permutation of
        (1, 2, 3).

    Examples:
        >>> labelling_for((1, 3, 2)) is Labelling.ONE_THREE_TWO
        True
        >>> labelling_for((1, 1, 1)) is None  # not a permutation
        True
        >>> labelling_for((4, 1, 2)) is None
        True
    """
    return _LABELLING_BY_TUPLE.get(tuple(labels))


def label_to_tower(labelling: Labelling, label: int) -> int | None:
    """Find which physical peg currently carries a 1-indexed label.

    Inverse of `change_labels_on_pegs`.

    Args:
        labelling: The active labelling.
        label: The 1-indexed label to locate.

    Returns:
        The 0-indexed physical peg wearing `label`, or None if `label` is out
        of the 1..3 range.

    Examples:
        >>> label_to_tower(Labelling.ONE_THREE_TWO, 3)  # peg wearing label 3
        1
        >>> label_to_tower(Labelling.ONE_THREE_TWO, 4) is None
        True
    """
    if not 1 <= label <= 3:
        return None
    target: int = label - 1
    tower_index: int
    lbl: int
    for tower_index, lbl in enumerate(_LABEL_ORDER[labelling]):
        if lbl == target:
            return tower_index
    return None


# --- Colours (referenced by curses; harmless to ignore from CLI) -----------

# Curses init_pair numbers used in hanoigame.py: labels 1, 2, 3 are green,
# yellow and magenta, the terminal's nearest to the GUIs' green, orange and
# purple (feature-spec §3).
COLOR_GREEN: int = 5
COLOR_YELLOW: int = 3
COLOR_MAGENTA: int = 6

# Colour follows the *label*, not the physical peg, so the student can keep
# tracking "label 1 is the green peg" after relabelling.
_PEG_COLOR_BY_LABEL: tuple[int, int, int] = (
    COLOR_GREEN,
    COLOR_YELLOW,
    COLOR_MAGENTA,
)


def peg_color(labelling: Labelling, tower_index: int) -> int:
    """Curses colour-pair number for the peg at `tower_index` under `labelling`.

    Args:
        labelling: The active labelling.
        tower_index: 0-indexed physical peg.

    Returns:
        The curses `init_pair` number whose colour tracks that peg's label.

    Examples:
        Colour tracks the label, not the peg, so label 1 keeps its colour
        after relabelling (peg 0 under default, peg 1 under TWO_ONE_THREE):

        >>> peg_color(Labelling.ONE_TWO_THREE, 0) == peg_color(
        ...     Labelling.TWO_ONE_THREE, 1
        ... )
        True
    """
    return _PEG_COLOR_BY_LABEL[change_labels_on_pegs(labelling, tower_index)]


# --- Layout maths ----------------------------------------------------------

PEG_GAP: int = 5


def peg_visual_width(num_disks: int) -> int:
    """Return the character width of a peg sized for `num_disks` discs.

    Args:
        num_disks: The game's disc count.

    Returns:
        The peg's visual width in characters.

    Examples:
        >>> peg_visual_width(3)
        5
        >>> peg_visual_width(5)
        9
    """
    return num_disks * 2 - 1


def peg_gap() -> int:
    """Return the fixed gap, in characters, between adjacent pegs.

    Returns:
        The peg gap width.

    Examples:
        >>> peg_gap()
        5
    """
    return PEG_GAP


def total_width(num_disks: int) -> int:
    """Return the full board width in characters for `num_disks` discs.

    Args:
        num_disks: The game's disc count.

    Returns:
        The board width spanning all three pegs and the gaps between them.

    Examples:
        >>> total_width(3)   # (5 + 5) * 3 - 5
        25
        >>> total_width(5)
        37
    """
    return (peg_visual_width(num_disks) + peg_gap()) * 3 - peg_gap()


def disk_char_width(size: int) -> int:
    """Return the character width of a disc of the given size.

    Args:
        size: The disc's size (1-indexed).

    Returns:
        The disc's width in characters.

    Examples:
        >>> [disk_char_width(size) for size in (1, 2, 3)]
        [1, 3, 5]
    """
    return size * 2 - 1


def padding_left(num_disks: int, size: int) -> int:
    """Return the left padding that centres a disc within a peg column.

    Args:
        num_disks: The game's disc count (sets the peg width).
        size: The disc's size.

    Returns:
        The number of blank characters to the left of the disc.

    Examples:
        >>> [padding_left(3, size) for size in (1, 2, 3)]
        [2, 1, 0]
    """
    return (peg_visual_width(num_disks) - disk_char_width(size)) // 2


def peg_center_x(num_disks: int, tower_index: int) -> int:
    """Column (0-indexed) of the centre of `tower_index`.

    Args:
        num_disks: The game's disc count.
        tower_index: 0-indexed physical peg.

    Returns:
        The centre column within a board of `total_width(num_disks)` columns.

    Examples:
        >>> [peg_center_x(3, tower) for tower in (0, 1, 2)]
        [2, 12, 22]
        >>> [peg_center_x(5, tower) for tower in (0, 1, 2)]
        [4, 18, 32]
    """
    return (
        tower_index * (peg_visual_width(num_disks) + peg_gap())
        + peg_visual_width(num_disks) // 2
    )


def min_cols(num_disks: int) -> int:
    """Minimum terminal width curses needs to draw the board with padding.

    Args:
        num_disks: The game's disc count.

    Returns:
        The minimum column count.

    Examples:
        >>> min_cols(3)   # total_width(3) + 4
        29
    """
    return total_width(num_disks) + 4


# --- Pure text rendering ---------------------------------------------------


def render(game: HanoiGame, labelling: Labelling) -> list[str]:
    """Render the board top-to-bottom as plain ASCII lines.

    Layout:
      rows 0..num_disks       — peg verticals, with discs overlaid
      row  num_disks + 1      — base line
      row  num_disks + 2      — peg labels under the active labelling
      row  num_disks + 3      — default '1 2 3' reference (only when the
                                active labelling differs from default)

    Total: num_disks + 3 lines under the default labelling, num_disks + 4
    when relabelled. Each line is `total_width(num_disks)` characters wide.
    Empty for a 0-disc game.

    Args:
        game: The game whose state is drawn.
        labelling: The labelling that sets the peg-label row.

    Returns:
        The board as a list of equal-width ASCII lines (empty for a 0-disc
        game).

    Examples:
        A fresh 3-disc board -- discs stacked on peg 1, the base line, and the
        label row (shown with ``repr`` so the trailing spaces stay stable):

        >>> game: HanoiGame = HanoiGame(num_disks=3)
        >>> for line in render(game, Labelling.ONE_TWO_THREE):
        ...     print(repr(line))
        '  |         |         |  '
        '  *         |         |  '
        ' ***        |         |  '
        '*****       |         |  '
        '========================='
        '  1         2         3  '

        A zero-disc game renders to nothing:

        >>> render(HanoiGame(num_disks=0), Labelling.ONE_TWO_THREE)
        []
    """

    def default_label_row(num_disks: int) -> str:
        """A line showing the default '1 2 3' labelling at peg-centre columns.

        Used as a second label row under the active labelling whenever the
        user has relabelled, so they can see both the current labels and the
        physical peg numbers underneath them.

        Args:
            num_disks: The game's disc count.

        Returns:
            A `total_width(num_disks)`-wide string with '1', '2', '3' at the peg
            centres and spaces elsewhere.
        """
        row: list[str] = [" "] * total_width(num_disks)
        p_idx: int
        for p_idx in range(3):
            row[peg_center_x(num_disks, p_idx)] = str(p_idx + 1)
        return "".join(row)

    n: int = game.num_disks
    if n == 0:
        return []
    width: int = total_width(n)
    grid: list[list[str]] = [[" "] * width for _ in range(n + 3)]

    # Vertical pegs (rows 0..n)
    p_idx: int
    row: int
    for p_idx in range(3):
        cx: int = peg_center_x(n, p_idx)
        for row in range(n + 1):
            grid[row][cx] = "|"

    # Discs — bottom of stack sits on row n; each next disc one row up
    # `peg`/`size` (and the `i, ch` targets below) stay inferred: the disc/peg
    # element type comes from HanoiGame.towers, not annotated here.
    pvw: int = peg_visual_width(n)
    for p_idx, peg in enumerate(game.towers):
        cx = peg_center_x(n, p_idx)
        for i, size in enumerate(peg):
            row = n - i
            disc_str: str = "*" * disk_char_width(size)
            start: int = cx - pvw // 2 + padding_left(n, size)
            for j, ch in enumerate(disc_str):
                grid[row][start + j] = ch

    # Base line
    grid[n + 1] = ["="] * width

    # Peg labels under the active labelling
    for p_idx in range(3):
        cx = peg_center_x(n, p_idx)
        grid[n + 2][cx] = str(change_labels_on_pegs(labelling, p_idx) + 1)

    lines: list[str] = ["".join(row) for row in grid]
    # Append the default reference row when the user has relabelled.
    if labelling != Labelling.ONE_TWO_THREE:
        lines.append(default_label_row(n))
    return lines


# One piece of a coloured line: its text and the colour label (1, 2 or 3) it is
# drawn in, or 0 for the default colour. The labels' palette is green, orange,
# purple (feature-spec §3).
Segment = tuple[str, int]


def colour_label_digits(line: str) -> list[Segment]:
    """Split a line into segments, each digit 1-3 coloured as its label.

    Colour follows the label, and a peg-label row prints the labels
    themselves, so each digit is drawn in its own label's colour.

    Args:
        line: A line of text, such as a board's peg-label row.

    Returns:
        The line as segments: runs of other characters plain (colour 0), each
        digit 1, 2 or 3 its own segment in that colour.

    Examples:
        >>> colour_label_digits("  2    1  ")
        [('  ', 0), ('2', 2), ('    ', 0), ('1', 1), ('  ', 0)]
        >>> colour_label_digits("")
        []
    """
    segments: list[Segment] = []
    char: str
    for char in line:
        colour: int = int(char) if char in "123" else 0
        if colour == 0 and segments and segments[-1][1] == 0:
            segments[-1] = (segments[-1][0] + char, 0)
        else:
            segments.append((char, colour))
    return segments


def render_segments(
    game: HanoiGame,
    labelling: Labelling,
) -> list[list[Segment]]:
    """`render`, with each peg label coloured by its label.

    The same lines as `render`; the peg-label rows (the active labelling and,
    when relabelled, the default reference row) are split by
    `colour_label_digits`, every other line is one plain segment.

    Args:
        game: The game whose state is drawn.
        labelling: The labelling that sets the peg-label row.

    Returns:
        One list of segments per line of `render`.

    Examples:
        >>> game: HanoiGame = HanoiGame(num_disks=1)
        >>> render_segments(game, Labelling.ONE_TWO_THREE)[-1]
        [('1', 1), ('     ', 0), ('2', 2), ('     ', 0), ('3', 3)]
    """
    lines: list[str] = render(game, labelling)
    return [
        colour_label_digits(line) if index > game.num_disks + 1 else [(line, 0)]
        for index, line in enumerate(lines)
    ]


def render_with_legend(game: HanoiGame, labelling: Labelling) -> list[str]:
    """Same as `render`, but with a 'Moves: N' status line appended.

    Args:
        game: The game whose state is drawn.
        labelling: The labelling that sets the peg-label row.

    Returns:
        The `render` output with a trailing ``Moves: <count>`` line.
    """
    lines: list[str] = render(game, labelling)
    lines.append(f"Moves: {game.current_moves}")
    return lines


def format_move_tally(moves: Sequence[tuple[int, int]]) -> list[str]:
    """Numbered running move list in the default 1-2-3 (physical) labelling.

    Each move is a ``(from, to)`` pair of 1-indexed *physical* pegs as recorded
    by `recipe.Recorder` (default-label space — the ground truth beneath any
    relabelling), so the list is independent of whatever labelling was active
    when each move was made. Shared by every front-end's move-history view so
    they present the tally identically.

    Args:
        moves: The recorded moves so far, in order (e.g.
            `recorder.default_moves`).

    Returns:
        One ``"<n>. <from> -> <to>"`` line per move, in order; empty when there
        are no moves.

    Examples:
        >>> format_move_tally([(1, 3), (1, 2), (3, 2)])
        ['1. 1 -> 3', '2. 1 -> 2', '3. 3 -> 2']
        >>> format_move_tally([])
        []
    """
    return [
        f"{index}. {from_peg} -> {to_peg}"
        for index, (from_peg, to_peg) in enumerate(moves, 1)
    ]


# --- How to Play ------------------------------------------------------------

# The onboarding text every GUI shows in its How-to-Play dialog (feature-spec
# §3.5): the goal, the two rules, and the method.
HOWTO_TEXT: str = (
    "Move the whole stack of discs from peg 1 to peg 3.\n"
    "• Move one disc at a time — always the top disc of a peg.\n"
    "• Never place a larger disc on a smaller one.\n"
    "\n"
    "The method this teaches: solve a SMALL stack, then RELABEL the pegs to\n"
    'reuse that solution for a bigger stack — "solve small, relabel,'
    ' replay."\n'
    "Relabelling and saved recipes unlock after your first win.\n"
    "\n"
    "New Game also lets you start the stack on any peg and choose any other\n"
    "peg as the goal; peg 1 to peg 3 is the default. A solution from any\n"
    "pegs can be saved as a recipe."
)


def format_goal(num_disks: int, start_peg: int, goal_peg: int) -> str:
    """The Tier-1 goal line, naming the game's start and goal pegs.

    Args:
        num_disks: The game's disc count.
        start_peg: The 0-indexed peg the discs started on.
        goal_peg: The 0-indexed peg they must all reach.

    Returns:
        The line, with the pegs 1-indexed as the user sees them.

    Examples:
        >>> format_goal(3, 0, 2)
        'Goal: move all 3 discs from peg 1 to peg 3'
        >>> format_goal(1, 1, 0)
        'Goal: move the disc from peg 2 to peg 1'
    """
    if num_disks == 1:
        return (
            f"Goal: move the disc from peg {start_peg + 1} "
            f"to peg {goal_peg + 1}"
        )
    return (
        f"Goal: move all {num_disks} discs from peg {start_peg + 1} "
        f"to peg {goal_peg + 1}"
    )


def parse_new_game(text: str, max_disks: int) -> tuple[int, int, int] | str:
    """Read a text UI's New Game answer: a disc count, optionally two pegs.

    A bare count is the default game, from peg 1 to peg 3; ``"3 2 1"`` is
    three discs from peg 2 to peg 1.

    Args:
        text: The line the user typed (the caller handles ``quit``).
        max_disks: The largest disc count the UI accepts.

    Returns:
        ``(discs, start_peg, goal_peg)`` with the pegs 0-indexed, or a
        one-line reason the answer was refused.

    Examples:
        >>> parse_new_game("3", 8)
        (3, 0, 2)
        >>> parse_new_game(" 4 2 1 ", 8)
        (4, 1, 0)
        >>> parse_new_game("3 1 1", 8)
        'The start and goal pegs must be different pegs.'
        >>> parse_new_game("9", 8)
        'Please enter a number from 1 to 8.'
    """
    words: list[str] = text.split()
    if len(words) not in (1, 3) or not all(w.isdigit() for w in words):
        return f"Please enter a number from 1 to {max_disks}."
    start_label: int = int(words[1]) if len(words) == 3 else 1
    goal_label: int = int(words[2]) if len(words) == 3 else 3
    reason: str | None = start_goal_error(start_label, goal_label)
    if reason is not None:
        return reason
    discs: int = int(words[0])
    if not 1 <= discs <= max_disks:
        return f"Please enter a number from 1 to {max_disks}."
    return discs, start_label - 1, goal_label - 1


# The New Game prompt's hint for the text UIs (feature-spec §4.1).
NEW_GAME_PEG_HINT: str = (
    "add a start and goal peg, like '3 2 1', to change them from 1 and 3"
)


def start_goal_error(start_label: int, goal_label: int) -> str | None:
    """Why a New Game start/goal choice is refused, or None if it is fine.

    Args:
        start_label: The start peg as the user typed it (1, 2 or 3).
        goal_label: The goal peg as the user typed it (1, 2 or 3).

    Returns:
        A one-line reason, or None for a valid pair.

    Examples:
        >>> start_goal_error(2, 1) is None
        True
        >>> start_goal_error(2, 2)
        'The start and goal pegs must be different pegs.'
        >>> start_goal_error(0, 3)
        'Pegs are numbered 1, 2 and 3.'
    """
    if start_label not in (1, 2, 3) or goal_label not in (1, 2, 3):
        return "Pegs are numbered 1, 2 and 3."
    if start_label == goal_label:
        return "The start and goal pegs must be different pegs."
    return None


# --- Win celebration / recipe discovery ------------------------------------


def default_recipe_name(num_disks: int, start_peg: int, goal_peg: int) -> str:
    """The default name offered when saving a just-won solution.

    Every front-end prefills its save affordance with this (feature-spec §4.5),
    so the common case is a single confirmation.

    Args:
        num_disks: The disk count of the solved game.
        start_peg: The 1-indexed peg the game started on.
        goal_peg: The 1-indexed peg the game was won on.

    Returns:
        The canonical default name ``solve-<N>-<start>to<goal>``.

    Examples:
        >>> default_recipe_name(3, 1, 3)
        'solve-3-1to3'
        >>> default_recipe_name(2, 2, 1)
        'solve-2-2to1'
    """
    return f"solve-{num_disks}-{start_peg}to{goal_peg}"


def format_win_celebration(
    num_disks: int,
    moves: int,
    min_moves: int,
    first_win: bool,
) -> list[str]:
    """The win celebration + recipe-discovery message shown on winning.

    Realizes the "win is the teaching hinge" of the learning flow (feature-spec
    §3.5/§4.9): on *every* win it congratulates and reports the result; on the
    player's *first* win of the session it additionally teaches what recipes are
    and the "solve small, relabel, replay" method, so a novice discovers the
    save-a-recipe affordance instead of missing the quietly unlocked Tier-2
    menu. The save control itself (a button, or the ``save <name>`` command) is
    each front-end's to present, prefilled with `default_recipe_name`; this
    helper is the shared *wording*, so every UI reads identically.

    Args:
        num_disks: The disk count of the solved game.
        moves: How many moves the player took.
        min_moves: The optimal count (``2 ** num_disks - 1``).
        first_win: True on the player's first win of the session (adds the
            one-time recipe teaching); on a later win only the congratulation +
            result are returned (the save offer stays, presented by the UI).

    Returns:
        The message as display lines.

    Examples:
        A first win that is optimal teaches the recipe idea:

        >>> for line in format_win_celebration(3, 7, 7, first_win=True):
        ...     print(line)
        Congratulations — you solved it in 7 moves!
        Optimal — the fewest possible for 3 discs.
        You can save this solution as a recipe and replay it on a new game —
        even a bigger stack — by relabelling the pegs.
        That is the method: "solve small, relabel, replay".

        A later, non-optimal win: congratulation + how far off, no re-teaching:

        >>> for line in format_win_celebration(3, 9, 7, first_win=False):
        ...     print(line)
        Congratulations — you solved it in 9 moves!
        That is 2 more than the optimal 7 for 3 discs.
    """
    noun: str = "move" if moves == 1 else "moves"
    lines: list[str] = [f"Congratulations — you solved it in {moves} {noun}!"]
    if moves == min_moves:
        lines.append(f"Optimal — the fewest possible for {num_disks} discs.")
    else:
        extra: int = moves - min_moves
        lines.append(
            f"That is {extra} more than the optimal {min_moves} "
            f"for {num_disks} discs."
        )
    if first_win:
        lines.append(
            "You can save this solution as a recipe and replay it on a "
            "new game —"
        )
        lines.append("even a bigger stack — by relabelling the pegs.")
        lines.append('That is the method: "solve small, relabel, replay".')
    return lines


# --- Move translation through the current labelling ------------------------


def labels_to_towers(
    labelling: Labelling,
    from_label: int,
    to_label: int,
) -> tuple[int, int] | None:
    """Translate a typed (from_label, to_label) label pair into peg indices.

    The labels are 1-indexed under `labelling`.

    Args:
        labelling: The active labelling the labels are typed under.
        from_label: 1-indexed source label.
        to_label: 1-indexed destination label.

    Returns:
        The ``(from_peg, to_peg)`` physical tower indices, or None if either
        label is out of range.

    Examples:
        >>> labels_to_towers(Labelling.ONE_THREE_TWO, 1, 3)
        (0, 1)
        >>> labels_to_towers(Labelling.ONE_THREE_TWO, 1, 9) is None
        True
    """
    fp: int | None = label_to_tower(labelling, from_label)
    tp: int | None = label_to_tower(labelling, to_label)
    if fp is None or tp is None:
        return None
    return (fp, tp)
