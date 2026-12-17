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

"""Recipes — saved sequences of moves the user can replay.

Recipes are stored in **default-label space** — i.e., 1-indexed physical
peg numbers (the labels that would have been visible under the default
ONE_TWO_THREE labelling). This makes a recipe independent of whatever
labelling was active when it was captured: the same physical sequence
gets the same recipe regardless of how the user had relabelled at the
time.

    1. Solve 2 discs from 1 to 3 under default labelling, save the recipe.
       Stored as ((1,2),(1,3),(2,3)) — same as what was typed.

    2. Or: relabel to (1,3,2) first, then solve 2 discs by typing
       '1 -> 3', '1 -> 2', '3 -> 2' (which under that labelling is the
       physical sequence (0,1),(0,2),(1,2)). Saved recipe is still
       ((1,2),(1,3),(2,3)) — the *physical* moves, normalised back to
       default labels.

At apply time, the recipe's default-space values are interpreted as labels
under the *current* labelling. So a recipe captured "1 -> 3" replayed under
labelling (1,3,2) finds the physical pegs that are *currently* labelled 1
and 3 — that's the relabel-and-replay teaching moment.

The model (HanoiGame) stays oblivious to recipes; the Recorder lives beside
it and is fed by the front-end after each successful move. The front-end
is responsible for translating user-typed labels into default space before
calling `record` — the helper `labels_to_towers` from `presenter` does the
work.
"""

from collections.abc import Iterator, Sequence
from dataclasses import dataclass, field
from typing import Optional

from .hanoimodel import HanoiGame, ValidMove
from .presenter import Labelling, Segment, label_to_tower, labels_to_towers


@dataclass(frozen=True)
class Recipe:
    """A saved sequence of moves in default-label space (1-indexed).

    Attributes:
        name: The recipe's identifier, used as the registry key.
        disk_count: Disc count of the game when the recipe was captured.
        default_moves: The move sequence as ``(from, to)`` pairs of 1-indexed
            physical peg numbers (default-label space).
        start_peg: The 1-indexed physical peg the solved game started on.
        goal_peg: The 1-indexed physical peg the solved game ended on. Both are
            shown with the recipe; apply never uses them to remap.
    """

    name: str
    disk_count: int
    default_moves: tuple[tuple[int, int], ...]
    start_peg: int = 1
    goal_peg: int = 3


@dataclass
class Recorder:
    """Frontend-side log of moves, stored in default-label space.

    The frontend converts user-typed labels to default space before calling
    `record` — usually with `labels_to_towers(labelling, from, to)` plus a
    +1 to each physical index.

    Attributes:
        default_moves: Accumulated moves as ``(from, to)`` pairs of 1-indexed
            physical peg numbers.

    Examples:
        >>> rec: Recorder = Recorder()
        >>> rec.record(1, 3)
        >>> rec.record(1, 2)
        >>> rec.to_recipe("two-moves", disk_count=2).default_moves
        ((1, 3), (1, 2))
        >>> rec.reset()
        >>> rec.default_moves
        []
    """

    default_moves: list[tuple[int, int]] = field(default_factory=list)

    def record(self, from_default: int, to_default: int) -> None:
        """Record a move expressed as 1-indexed physical pegs.

        The values are the labels that would have been visible under the
        default labelling.

        Args:
            from_default: Source peg, 1-indexed in default-label space.
            to_default: Destination peg, 1-indexed in default-label space.
        """
        self.default_moves.append((from_default, to_default))

    def reset(self) -> None:
        """Discard all recorded moves, resetting to an empty log."""
        self.default_moves.clear()

    def truncate(self, count: int) -> None:
        """Keep only the first `count` recorded moves, dropping the rest.

        Args:
            count: How many moves to keep (0 keeps none).

        Examples:
            >>> rec: Recorder = Recorder([(1, 3), (1, 2), (3, 2)])
            >>> rec.truncate(1)
            >>> rec.default_moves
            [(1, 3)]
        """
        del self.default_moves[count:]

    def to_recipe(
        self,
        name: str,
        disk_count: int,
        start_peg: int = 1,
        goal_peg: int = 3,
    ) -> Recipe:
        """Freeze the recorded moves into a named `Recipe`.

        Args:
            name: Identifier for the new recipe.
            disk_count: Disc count to record on the recipe.
            start_peg: The 1-indexed peg the game started on.
            goal_peg: The 1-indexed peg the game was won on.

        Returns:
            A `Recipe` holding a snapshot of the moves recorded so far.

        Examples:
            >>> rec: Recorder = Recorder()
            >>> rec.record(2, 3)
            >>> r: Recipe = rec.to_recipe("x", 1, start_peg=2, goal_peg=3)
            >>> r.default_moves, r.start_peg, r.goal_peg
            (((2, 3),), 2, 3)
        """
        return Recipe(
            name=name,
            disk_count=disk_count,
            default_moves=tuple(self.default_moves),
            start_peg=start_peg,
            goal_peg=goal_peg,
        )


def replay_default_moves(
    num_disks: int,
    moves: Sequence[tuple[int, int]],
    start_peg: int = 0,
    goal_peg: int = 2,
) -> HanoiGame:
    """Replay recorded moves on a fresh game: the board after those moves.

    This is how a front-end shows "the board as it was after move k" when
    the student reviews the move history: replay the first k moves.

    Args:
        num_disks: The disc count of the game the moves came from.
        moves: Moves in default-label space (1-indexed physical pegs), as a
            `Recorder` stores them; each must be legal in turn.
        start_peg: The 0-indexed peg the game's disks started on.
        goal_peg: The 0-indexed peg the game is won on.

    Returns:
        A new game in the state after every move in `moves`.

    Raises:
        ValueError: If a move is not legal at its point in the replay.

    Examples:
        >>> game: HanoiGame = replay_default_moves(2, [(1, 2), (1, 3)])
        >>> game.towers, game.current_moves
        ([[], [1], [2]], 2)
        >>> replay_default_moves(2, []).towers
        [[2, 1], [], []]
        >>> replay_default_moves(1, [(2, 1)], start_peg=1, goal_peg=0).towers
        [[1], [], []]
    """
    game: HanoiGame = HanoiGame(
        num_disks=num_disks,
        start_peg=start_peg,
        goal_peg=goal_peg,
    )
    from_default: int
    to_default: int
    for from_default, to_default in moves:
        legal: list[ValidMove] = [
            vm
            for vm in game.move_options()
            if (vm.move.from_peg, vm.move.to_peg)
            == (from_default - 1, to_default - 1)
        ]
        if not legal:
            raise ValueError(
                f"illegal move {from_default} -> {to_default} in replay"
            )
        legal[0].action()
    return game


@dataclass
class RecipeRegistry:
    """In-memory recipe store, scoped to a single CLI session.

    Attributes:
        _by_name: Saved recipes keyed by their name.

    Examples:
        >>> reg: RecipeRegistry = RecipeRegistry()
        >>> reg.save(Recipe(name="foo", disk_count=2, default_moves=((1, 3),)))
        >>> reg.get("bar") is None
        True
        >>> reg.names()
        ['foo']
        >>> "foo" in reg
        True
        >>> len(reg)
        1
    """

    _by_name: dict[str, Recipe] = field(default_factory=dict)

    def save(self, recipe: Recipe) -> None:
        """Store `recipe`, replacing any existing recipe of the same name.

        Args:
            recipe: The recipe to save.
        """
        self._by_name[recipe.name] = recipe

    def get(self, name: str) -> Recipe | None:
        """Look up a recipe by name.

        Args:
            name: The recipe name to fetch.

        Returns:
            The matching `Recipe`, or None if no recipe has that name.
        """
        return self._by_name.get(name)

    def names(self) -> list[str]:
        """Return all saved recipe names.

        Returns:
            The recipe names, sorted alphabetically.
        """
        return sorted(self._by_name.keys())

    def __len__(self) -> int:
        """Return the number of saved recipes."""
        return len(self._by_name)

    def __contains__(self, name: str) -> bool:
        """Return whether a recipe with the given name is saved.

        Args:
            name: The recipe name to test for.

        Returns:
            True if a recipe of that name exists, otherwise False.
        """
        return name in self._by_name


@dataclass(frozen=True)
class StepResult:
    """One move's worth of `apply_iter` output.

    Attributes:
        from_label: The recipe's stored source value (default-label space).
        to_label: The recipe's stored destination value (default-label space).
        from_peg: 0-indexed physical peg the move actually hit, or None if the
            move could not be resolved to a peg.
        to_peg: 0-indexed physical destination peg, or None if unresolved.
        error: Failure message, or None if the move was applied successfully.
    """

    from_label: int
    to_label: int
    from_peg: int | None
    to_peg: int | None
    error: str | None

    @property
    def ok(self) -> bool:
        """Return whether the move succeeded (no error was recorded)."""
        return self.error is None


def apply_iter(
    recipe: Recipe,
    game: HanoiGame,
    labelling: Labelling,
) -> Iterator[StepResult]:
    """Replay `recipe` against `game` under `labelling`.

    The recipe's stored default-space labels are interpreted as labels under
    `labelling`. Iteration stops after the first failure so the caller can
    surface the partial progress.

    No disk-count check: a recipe captured at one size may legitimately apply
    to a larger game (that's the whole point — using small solutions as
    sub-routines). Move legality is the gatekeeper, not size.

    Args:
        recipe: The saved move sequence to replay.
        game: The game to mutate as legal moves are applied.
        labelling: The labelling used to reinterpret the recipe's labels.

    Yields:
        One `StepResult` per move attempted, in order.
    """

    def _explain_illegal(
        game: HanoiGame,
        from_peg: int,
        to_peg: int,
        from_label: int,
        to_label: int,
    ) -> str:
        """Build a human-readable reason a recipe move is illegal in this state.

        Args:
            game: The current game, inspected to diagnose the illegality.
            from_peg: 0-indexed source physical peg.
            to_peg: 0-indexed destination physical peg.
            from_label: The move's source value in default-label space.
            to_label: The move's destination value in default-label space.

        Returns:
            A sentence explaining why the move cannot be applied.
        """
        step: str = f"recipe move '{from_label} -> {to_label}'"
        if not game.towers[from_peg]:
            return (
                f"{step}: peg {from_label} (physical {from_peg + 1}) is empty."
            )
        if (
            game.towers[to_peg]
            and game.towers[from_peg][-1] > game.towers[to_peg][-1]
        ):
            return (
                f"{step}: would put disc {game.towers[from_peg][-1]} on disc "
                f"{game.towers[to_peg][-1]} — larger on smaller."
            )
        return f"{step}: illegal in current state."

    from_label: int
    to_label: int
    for from_label, to_label in recipe.default_moves:
        physical: tuple[int, int] | None = labels_to_towers(
            labelling,
            from_label,
            to_label,
        )
        if physical is None:
            yield StepResult(
                from_label=from_label,
                to_label=to_label,
                from_peg=None,
                to_peg=None,
                error=(
                    f"Recipe move '{from_label} -> {to_label}' uses a label "
                    "that doesn't exist under the current labelling."
                ),
            )
            return
        fp, tp = physical

        action = None
        for vm in game.move_options():
            if vm.move.from_peg == fp and vm.move.to_peg == tp:
                action = vm.action
                break

        if action is None:
            yield StepResult(
                from_label=from_label,
                to_label=to_label,
                from_peg=fp,
                to_peg=tp,
                error=_explain_illegal(game, fp, tp, from_label, to_label),
            )
            return

        action()
        yield StepResult(
            from_label=from_label,
            to_label=to_label,
            from_peg=fp,
            to_peg=tp,
            error=None,
        )


def apply(
    recipe: Recipe,
    game: HanoiGame,
    labelling: Labelling,
) -> list[StepResult]:
    """Exhaust `apply_iter` and return all results.

    The eager convenience over `apply_iter` (the streaming form the engine uses
    so it can surface partial progress). Currently exercised by the tests rather
    than a frontend, but kept as a public API.

    Args:
        recipe: The saved move sequence to replay.
        game: The game to mutate as legal moves are applied.
        labelling: The labelling used to reinterpret the recipe's labels.

    Returns:
        Every `StepResult` produced by replaying the recipe.
    """
    return list(apply_iter(recipe, game, labelling))


# --- The rebinding: recipe's local labels -> global (physical) pegs ---------
#
# The teaching moment (see tasks/record-recipe-bindings-and-show-rebinding.md):
# a recipe's moves are written in its own labels 1,2,3. Replaying under a
# relabelling reinterprets each label as "the peg currently wearing it", so
# label l lands on physical peg label_to_tower(labelling, l) + 1. A student
# must SEE that local->global rebinding when a recipe is replayed in a
# relabelled context -- it is why the sub-solution's labels change.


def rebinding(labelling: Labelling) -> tuple[tuple[int, int], ...]:
    """Map each recipe label 1..3 to the 1-indexed physical peg it resolves to.

    Identity ((1,1),(2,2),(3,3)) under ONE_TWO_THREE.

    Args:
        labelling: The labelling to resolve the recipe labels through.

    Returns:
        One ``(label, peg)`` pair per label 1..3, with `peg` 1-indexed.

    Examples:
        >>> rebinding(Labelling.ONE_TWO_THREE)  # identity
        ((1, 1), (2, 2), (3, 3))
        >>> rebinding(Labelling.ONE_THREE_TWO)  # labels 2 and 3 swap pegs
        ((1, 1), (2, 3), (3, 2))
    """
    pairs: list[tuple[int, int]] = []
    label: int
    for label in (1, 2, 3):
        peg: Optional[int] = label_to_tower(labelling, label)
        assert peg is not None  # a label in 1..3 always resolves to a peg
        pairs.append((label, peg + 1))
    return tuple(pairs)


def format_rebinding(labelling: Labelling) -> list[str]:
    """Human-readable rebinding lines for the text (CLI/curses) frontends.

    Args:
        labelling: The active labelling.

    Returns:
        The rebinding explanation lines, or an empty list under the default
        labelling (there is no rebinding to show).
    """
    if labelling == Labelling.ONE_TWO_THREE:
        return []
    body: str = ",  ".join(
        f"label {label} -> peg {peg}" for label, peg in rebinding(labelling)
    )
    return [
        "  Rebinding (this recipe's labels -> physical pegs, because you "
        "relabelled):",
        f"    {body}",
        "    Each move below is the recorded label, rebound to the peg after "
        "'->'.",
    ]


def rebound_moves(
    moves: Sequence[tuple[int, int]],
    labelling: Labelling,
) -> tuple[tuple[int, int], ...]:
    """Rewrite each move onto the 1-indexed physical pegs it lands on.

    Each move is a ``(from_label, to_label)`` pair. Pure (no game state);
    identity under ONE_TWO_THREE. Used for both a recipe's stored moves and a
    single just-typed move.

    Args:
        moves: The moves to rebind, as ``(from_label, to_label)`` pairs.
        labelling: The labelling to resolve the labels through.

    Returns:
        The moves rewritten as ``(from_peg, to_peg)`` pairs of 1-indexed
        physical pegs.

    Examples:
        >>> rebound_moves(((1, 2), (1, 3), (2, 3)), Labelling.ONE_TWO_THREE)
        ((1, 2), (1, 3), (2, 3))
        >>> rebound_moves(((1, 2), (1, 3), (2, 3)), Labelling.ONE_THREE_TWO)
        ((1, 3), (1, 2), (3, 2))
        >>> rebound_moves([(2, 3)], Labelling.ONE_THREE_TWO)  # a single move
        ((3, 2),)
    """
    out: list[tuple[int, int]] = []
    from_label: int
    to_label: int
    for from_label, to_label in moves:
        fp: Optional[int] = label_to_tower(labelling, from_label)
        tp: Optional[int] = label_to_tower(labelling, to_label)
        assert fp is not None and tp is not None  # labels are 1..3
        out.append((fp + 1, tp + 1))
    return tuple(out)


def format_rebinding_table(
    moves: Sequence[tuple[int, int]],
    labelling: Labelling,
    left_header: str = "Recipe (its labels)",
) -> list[str]:
    """Render three aligned text columns.

    The text-frontend equivalent of the GUI's three-panel rebinding view::

        <left_header> | Rebinding (label -> peg) | Rebound (physical pegs)

    Left and right run one row per move and line up move-for-move; the middle is
    the 3-row label->peg key. Empty under the default labelling. `left_header`
    lets a single typed move say "Move (your labels)" while a recipe keeps the
    default -- the same table serves both `apply` and a plain move.

    Args:
        moves: The moves to display, as ``(from_label, to_label)`` pairs.
        labelling: The active labelling.
        left_header: Heading for the left column.

    Returns:
        The rendered table lines, or an empty list under the default labelling.
    """
    if labelling == Labelling.ONE_TWO_THREE:
        return []
    left: list[str] = [f"{i}: {a} -> {b}" for i, (a, b) in enumerate(moves, 1)]
    mid: list[str] = [
        f"label {label} -> peg {peg}" for label, peg in rebinding(labelling)
    ]
    right: list[str] = [
        f"{i}: {fp} -> {tp}"
        for i, (fp, tp) in enumerate(rebound_moves(moves, labelling), 1)
    ]
    lhdr, mhdr, rhdr = left_header, "Rebinding", "Rebound (pegs)"

    def cell(col: list[str], i: int, width: int) -> str:
        """Return `col[i]` left-justified to `width`, or blank padding.

        Args:
            col: The column of cell strings.
            i: Row index into `col`.
            width: Field width to pad to.

        Returns:
            The cell at row `i` padded to `width`, or `width` spaces if `i` is
            past the end of `col`.
        """
        return (col[i] if i < len(col) else "").ljust(width)

    lw: int = max([len(lhdr), *(len(s) for s in left)])
    mw: int = max([len(mhdr), *(len(s) for s in mid)])
    lines: list[str] = [
        f"  {lhdr.ljust(lw)}   {mhdr.ljust(mw)}   {rhdr}",
        f"  {'-' * lw}   {'-' * mw}   {'-' * len(rhdr)}",
    ]
    i: int
    for i in range(max(len(left), len(mid), len(right))):
        lines.append(
            f"  {cell(left, i, lw)}   {cell(mid, i, mw)}   {cell(right, i, 0)}"
        )
    return lines


# --- Compare two recipes (feature-spec §4.12) --------------------------------
# Two solves of the same tower from different pegs are one recipe with the pegs
# renamed. The renaming follows from the start and goal pegs alone: start to
# start, goal to goal, the third peg to the third peg. Each move of the first
# recipe is renamed and set beside the second recipe's move of the same step.


@dataclass(frozen=True)
class ComparisonRow:
    """One step of a comparison.

    Attributes:
        step: The 1-indexed step number.
        first: The first recipe's move at this step, or None past its end.
        renamed: `first` with both pegs renamed, or None past its end.
        second: The second recipe's move at this step, or None past its end.
        matches: Whether `renamed` and `second` are the same move.
    """

    step: int
    first: tuple[int, int] | None
    renamed: tuple[int, int] | None
    second: tuple[int, int] | None
    matches: bool


@dataclass(frozen=True)
class Comparison:
    """Two recipes of one disc count, set side by side under a peg renaming.

    Attributes:
        first: The recipe on the left.
        second: The recipe on the right.
        renaming: ``renaming[p - 1]`` is the peg that peg `p` of `first`
            becomes in `second` (1-indexed).
        rows: One row per step, as many as the longer recipe has moves.
    """

    first: Recipe
    second: Recipe
    renaming: tuple[int, int, int]
    rows: tuple[ComparisonRow, ...]

    def colour_of(self, peg: int, renamed: bool) -> int:
        """The colour label of a peg in the comparison: its role's colour.

        A peg's role in its recipe is I (initial, the start peg), T
        (temporary, the third peg) or G (goal), coloured 1, 2 and 3 in every
        comparison. The renaming maps each role of `first` to the same role of
        `second`, so a peg and its image share a colour.

        Args:
            peg: A 1-indexed peg number.
            renamed: Whether `peg` is in the renamed or second column, so
                named in `second`.

        Returns:
            The colour label 1, 2 or 3 (the palette of labels 1, 2, 3).

        Examples:
            >>> a: Recipe = Recipe("a", 2, ((1, 2), (1, 3), (2, 3)), 2, 1)
            >>> c: Comparison = compare(a, a)
            >>> [c.colour_of(peg, renamed=False) for peg in (1, 2, 3)]
            [3, 1, 2]
        """
        return role_pegs(self.second if renamed else self.first).index(peg) + 1

    @property
    def differing(self) -> int:
        """The number of rows whose moves do not match."""
        return sum(1 for row in self.rows if not row.matches)


# The roles of the three pegs in a recipe, in colour order: I (initial, the
# start peg), T (temporary, the third peg), G (goal).
ROLES: tuple[str, str, str] = ("I", "T", "G")
ROLE_LEGEND: str = "I = initial, T = temporary, G = goal"
# The heading over `rebinding_rows`: the renaming read in the variables.
REBINDING_HEADING: str = "Rebinding (in the first recipe's letters)"


def role_pegs(recipe: Recipe) -> tuple[int, int, int]:
    """The pegs bound to the roles I, T and G by a recipe.

    Args:
        recipe: A recipe.

    Returns:
        Its start peg, its third peg and its goal peg.

    Examples:
        >>> role_pegs(Recipe("b", 2, ((2, 3), (2, 1), (3, 1)), 2, 1))
        (2, 3, 1)
    """
    return (
        recipe.start_peg,
        6 - recipe.start_peg - recipe.goal_peg,
        recipe.goal_peg,
    )


def peg_renaming(
    first_start: int,
    first_goal: int,
    second_start: int,
    second_goal: int,
) -> tuple[int, int, int]:
    """The renaming that turns the first pair of pegs into the second.

    Args:
        first_start: The first recipe's 1-indexed start peg.
        first_goal: The first recipe's 1-indexed goal peg.
        second_start: The second recipe's 1-indexed start peg.
        second_goal: The second recipe's 1-indexed goal peg.

    Returns:
        ``renaming[p - 1]`` for each peg `p` = 1, 2, 3.

    Examples:
        >>> peg_renaming(1, 3, 1, 3)  # the same pegs: nothing renamed
        (1, 2, 3)
        >>> peg_renaming(1, 3, 2, 1)  # 1 -> 2, 3 -> 1, so 2 -> 3
        (2, 3, 1)
    """
    first_third: int = 6 - first_start - first_goal
    second_third: int = 6 - second_start - second_goal
    image: dict[int, int] = {
        first_start: second_start,
        first_goal: second_goal,
        first_third: second_third,
    }
    return (image[1], image[2], image[3])


def compare(first: Recipe, second: Recipe) -> Comparison:
    """Set two recipes of the same disc count side by side.

    Args:
        first: The recipe on the left.
        second: The recipe on the right.

    Returns:
        The renaming and one row per step.

    Raises:
        ValueError: If the disc counts differ; the message is the line to
            show the player.

    Examples:
        >>> a: Recipe = Recipe("a", 2, ((1, 2), (1, 3), (2, 3)), 1, 3)
        >>> b: Recipe = Recipe("b", 2, ((2, 3), (2, 1), (3, 1)), 2, 1)
        >>> c: Comparison = compare(a, b)
        >>> c.renaming, c.differing
        ((2, 3, 1), 0)
        >>> c.rows[0].first, c.rows[0].renamed, c.rows[0].matches
        ((1, 2), (2, 3), True)
        >>> c.colour_of(3, renamed=True)  # peg 3 of b is peg 2 of a
        2
    """
    if first.disk_count != second.disk_count:
        raise ValueError(COMPARE_SAME_DISC_COUNT)
    renaming: tuple[int, int, int] = peg_renaming(
        first.start_peg,
        first.goal_peg,
        second.start_peg,
        second.goal_peg,
    )

    def at(
        moves: tuple[tuple[int, int], ...],
        i: int,
    ) -> tuple[int, int] | None:
        """Return `moves[i]`, or None past the end.

        Args:
            moves: A recipe's moves.
            i: A 0-indexed step.

        Returns:
            The move, or None.
        """
        return moves[i] if i < len(moves) else None

    rows: list[ComparisonRow] = []
    i: int
    for i in range(max(len(first.default_moves), len(second.default_moves))):
        a: tuple[int, int] | None = at(first.default_moves, i)
        renamed: tuple[int, int] | None = (
            None if a is None else (renaming[a[0] - 1], renaming[a[1] - 1])
        )
        b: tuple[int, int] | None = at(second.default_moves, i)
        rows.append(
            ComparisonRow(
                i + 1,
                a,
                renamed,
                b,
                renamed is not None and renamed == b,
            )
        )
    return Comparison(first, second, renaming, tuple(rows))


COMPARE_SAME_DISC_COUNT: str = (
    "Only recipes of the same disc count can be compared."
)


def comparison_heading(comparison: Comparison) -> str:
    """The line naming both recipes, their pegs and the disc count.

    Args:
        comparison: The comparison to describe.

    Returns:
        The heading.
    """
    first: Recipe = comparison.first
    second: Recipe = comparison.second
    return (
        f"Comparing {first.name!r} (peg {first.start_peg} to peg "
        f"{first.goal_peg}) with {second.name!r} (peg {second.start_peg} to "
        f"peg {second.goal_peg}), {first.disk_count} discs:"
    )


def renaming_rows(comparison: Comparison) -> list[tuple[Segment, Segment]]:
    """The renaming as a table: one row per peg of the first recipe.

    A row holds ``peg p`` of the first recipe and the peg it becomes in the
    second, both in the colour of `p`.

    Args:
        comparison: The comparison to draw.

    Returns:
        Three rows, for pegs 1, 2 and 3 of the first recipe.

    Examples:
        >>> a: Recipe = Recipe("a", 2, ((1, 2), (1, 3), (2, 3)), 1, 3)
        >>> b: Recipe = Recipe("b", 2, ((2, 3), (2, 1), (3, 1)), 2, 1)
        >>> renaming_rows(compare(a, b))[0]
        (('peg 1', 1), ('peg 2', 1))
    """
    return [
        (
            (f"peg {peg}", comparison.colour_of(peg, False)),
            (
                f"peg {comparison.renaming[peg - 1]}",
                comparison.colour_of(peg, False),
            ),
        )
        for peg in (1, 2, 3)
    ]


def binding_rows(comparison: Comparison) -> list[tuple[Segment, Segment]]:
    """The roles as variables: one row per role, each recipe's peg for it.

    A row holds ``I = <peg>`` for the first recipe and for the second, both in
    the role's colour, so a reader sees the colours as the variables I, T and
    G, bound to different pegs by each recipe.

    Args:
        comparison: The comparison to draw.

    Returns:
        Three rows, for I, T and G.

    Examples:
        >>> a: Recipe = Recipe("a", 2, ((1, 2), (1, 3), (2, 3)), 1, 3)
        >>> b: Recipe = Recipe("b", 2, ((2, 3), (2, 1), (3, 1)), 2, 1)
        >>> binding_rows(compare(a, b))
        [(('I = 1', 1), ('I = 2', 1)), (('T = 2', 2), ('T = 3', 2)), \
(('G = 3', 3), ('G = 1', 3))]
    """
    firsts: tuple[int, int, int] = role_pegs(comparison.first)
    seconds: tuple[int, int, int] = role_pegs(comparison.second)
    return [
        ((f"{role} = {firsts[k]}", k + 1), (f"{role} = {seconds[k]}", k + 1))
        for k, role in enumerate(ROLES)
    ]


def rebinding_rows(comparison: Comparison) -> list[tuple[Segment, Segment]]:
    """The renaming read in the first recipe's variables, one row per role.

    Each of the first recipe's pegs has a role, I, T or G, and the renaming
    sends it to another peg, which also has a role in the first recipe. A row
    holds the two letters, so ``I -> I, T -> G, G -> T`` says that the second
    recipe is the first with its T and G pegs swapped. Each letter is drawn in
    its own role's colour.

    Args:
        comparison: The comparison to draw.

    Returns:
        Three rows, for the first recipe's I, T and G: the role and the role
        of the peg it becomes.

    Examples:
        >>> a: Recipe = Recipe("a", 2, ((1, 3), (1, 2), (3, 2)), 1, 3)
        >>> b: Recipe = Recipe("b", 2, ((1, 2), (1, 3), (2, 3)), 1, 2)
        >>> rebinding_rows(compare(a, b))
        [(('I', 1), ('I', 1)), (('T', 2), ('G', 3)), (('G', 3), ('T', 2))]
        >>> [pair[1][0] for pair in rebinding_rows(compare(a, a))]
        ['I', 'T', 'G']
    """
    firsts: tuple[int, int, int] = role_pegs(comparison.first)
    return [
        (
            (role, k + 1),
            (
                ROLES[firsts.index(comparison.renaming[firsts[k] - 1])],
                firsts.index(comparison.renaming[firsts[k] - 1]) + 1,
            ),
        )
        for k, role in enumerate(ROLES)
    ]


def comparison_list_segments(
    comparison: Comparison,
    second: bool,
) -> list[list[Segment]]:
    """One recipe's moves as coloured list rows, one row per step.

    A row is ``<step>: <from> -> <to>`` with each peg number its own segment,
    coloured by `Comparison.colour_of` (the second recipe's pegs in the colour
    of the first-recipe peg that renames to them), ending in a plain ``  *``
    when the step's moves differ under the renaming. It is empty past the end
    of a shorter recipe, so the two lists always line up step for step.

    Args:
        comparison: The comparison to draw.
        second: The second recipe's moves if True, else the first's.

    Returns:
        The rows, as segments.

    Examples:
        >>> a: Recipe = Recipe("a", 2, ((1, 2), (1, 3), (2, 3)), 1, 3)
        >>> b: Recipe = Recipe("b", 2, ((2, 3), (2, 1), (3, 2)), 2, 1)
        >>> comparison_list_segments(compare(a, b), second=True)[2]
        [('3: ', 0), ('3', 2), (' -> ', 0), ('2', 1), ('  *', 0)]
    """
    rows: list[list[Segment]] = []
    row: ComparisonRow
    for row in comparison.rows:
        move: tuple[int, int] | None = row.second if second else row.first
        cell: list[Segment] = (
            []
            if move is None
            else [
                (f"{row.step}: ", 0),
                (str(move[0]), comparison.colour_of(move[0], second)),
                (" -> ", 0),
                (str(move[1]), comparison.colour_of(move[1], second)),
            ]
        )
        rows.append(cell if row.matches else [*cell, ("  *", 0)])
    return rows


def comparison_list(comparison: Comparison, second: bool) -> list[str]:
    """One recipe's moves as plain list rows: `comparison_list_segments`,
    each row's texts joined.

    Args:
        comparison: The comparison to draw.
        second: The second recipe's moves if True, else the first's.

    Returns:
        The rows.

    Examples:
        >>> a: Recipe = Recipe("a", 2, ((1, 2), (1, 3), (2, 3)), 1, 3)
        >>> b: Recipe = Recipe("b", 2, ((2, 3), (2, 1), (3, 2)), 2, 1)
        >>> comparison_list(compare(a, b), second=True)
        ['1: 2 -> 3', '2: 2 -> 1', '3: 3 -> 2  *']
    """
    return [
        "".join(text for text, _ in row)
        for row in comparison_list_segments(comparison, second)
    ]


def renamed_step_segments(comparison: Comparison, step: int) -> list[Segment]:
    """One step of the first recipe renamed, beside the second's move.

    The line a GUI shows under the two lists for the selected step. Each peg
    number is its own segment, coloured by `Comparison.colour_of`.

    Args:
        comparison: The comparison.
        step: A 1-indexed step.

    Returns:
        The line's segments.

    Examples:
        >>> a: Recipe = Recipe("a", 2, ((1, 2), (1, 3), (2, 3)), 1, 3)
        >>> b: Recipe = Recipe("b", 2, ((2, 3), (2, 1), (3, 2)), 2, 1)
        >>> c: Comparison = compare(a, b)
        >>> "".join(text for text, _ in renamed_step_segments(c, 3))
        "Step 3: 'a' 2 -> 3, renamed 3 -> 1; 'b' 3 -> 2 (differs)."
        >>> renamed_step_segments(c, 3)[1:3]
        [('2', 2), (' -> ', 0)]
    """
    row: ComparisonRow = comparison.rows[step - 1]
    first: str = comparison.first.name
    second: str = comparison.second.name

    def move_segments(move: tuple[int, int], renamed: bool) -> list[Segment]:
        """The two coloured pegs of a move, ``<from> -> <to>``.

        Args:
            move: The move.
            renamed: Whether its pegs are named in the second recipe.

        Returns:
            Three segments.
        """
        return [
            (str(move[0]), comparison.colour_of(move[0], renamed)),
            (" -> ", 0),
            (str(move[1]), comparison.colour_of(move[1], renamed)),
        ]

    left: list[Segment] = (
        [(f"Step {step}: {first!r} has no move", 0)]
        if row.first is None or row.renamed is None
        else [
            (f"Step {step}: {first!r} ", 0),
            *move_segments(row.first, False),
            (", renamed ", 0),
            *move_segments(row.renamed, True),
        ]
    )
    right: list[Segment] = (
        [(f"; {second!r} has no move", 0)]
        if row.second is None
        else [(f"; {second!r} ", 0), *move_segments(row.second, True)]
    )
    return [*left, *right, (" (differs)." if not row.matches else ".", 0)]


def comparison_summary(comparison: Comparison) -> str:
    """The line counting the steps that differ.

    Args:
        comparison: The comparison.

    Returns:
        The summary.
    """
    differing: int = comparison.differing
    if differing == 0:
        return "Every move matches under the renaming."
    verb: str = "differs" if differing == 1 else "differ"
    return f"{differing} of {len(comparison.rows)} steps {verb} (marked *)."


def format_comparison(comparison: Comparison) -> list[str]:
    """The comparison as plain text lines, for a front-end without lists.

    The heading, the renaming table, the roles as variables (each recipe's
    peg for I, T and G), the renaming in the first recipe's letters, the two
    recipes' moves in two columns, and the summary. Trailing spaces are
    trimmed.

    Args:
        comparison: The comparison to draw.

    Returns:
        The lines.

    Examples:
        >>> a: Recipe = Recipe("a", 2, ((1, 2), (1, 3), (2, 3)), 1, 3)
        >>> b: Recipe = Recipe("b", 2, ((2, 3), (2, 1), (3, 2)), 2, 1)
        >>> print("\\n".join(format_comparison(compare(a, b))))
        Comparing 'a' (peg 1 to peg 3) with 'b' (peg 2 to peg 1), 2 discs:
          Renaming:
            a       b
            -----   -----
            peg 1   peg 2
            peg 2   peg 3
            peg 3   peg 1
          Variables (I = initial, T = temporary, G = goal):
            a       b
            -----   -----
            I = 1   I = 2
            T = 2   T = 3
            G = 3   G = 1
          Rebinding (in the first recipe's letters):
            I -> T
            T -> G
            G -> I
          a           b
          ---------   ---------
          1: 1 -> 2   1: 2 -> 3
          2: 1 -> 3   2: 2 -> 1
          3: 2 -> 3   3: 3 -> 2  *
          1 of 3 steps differs (marked *).
    """
    return [
        "".join(text for text, _ in line)
        for line in format_comparison_segments(comparison)
    ]


def format_comparison_segments(comparison: Comparison) -> list[list[Segment]]:
    """`format_comparison` as coloured segments, one list per line.

    The same lines, with every peg number in the renaming table, the
    Variables table and the two move columns coloured by
    `Comparison.colour_of`, and each letter of the rebinding by its role, as
    the GUIs draw them (feature-spec §4.12); a text front-end on a colour
    terminal prints these.

    Args:
        comparison: The comparison to draw.

    Returns:
        The lines, as segments.

    Examples:
        >>> a: Recipe = Recipe("a", 2, ((1, 2), (1, 3), (2, 3)), 1, 3)
        >>> b: Recipe = Recipe("b", 2, ((2, 3), (2, 1), (3, 2)), 2, 1)
        >>> lines: list[list[Segment]] = format_comparison_segments(
        ...     compare(a, b),
        ... )
        >>> lines[5]
        [('    ', 0), ('peg 2', 2), ('   ', 0), ('peg 3', 2)]
        >>> lines[-2]
        [('  ', 0), ('3: ', 0), ('2', 2), (' -> ', 0), ('3', 3), ('   ', 0), \
('3: ', 0), ('3', 2), (' -> ', 0), ('2', 1), ('  *', 0)]
    """

    def text(cell: Sequence[Segment]) -> str:
        """The plain text of a cell.

        Args:
            cell: The cell's segments.

        Returns:
            Their texts joined.
        """
        return "".join(piece for piece, _ in cell)

    def trimmed(line: list[Segment]) -> list[Segment]:
        """`line` without empty segments or trailing spaces.

        Args:
            line: A line's segments.

        Returns:
            The segments, the last one's trailing spaces removed (and any
            segment left empty dropped).
        """
        kept: list[Segment] = [segment for segment in line if segment[0]]
        while kept and not kept[-1][0].rstrip():
            kept.pop()
        if kept:
            kept[-1] = (kept[-1][0].rstrip(), kept[-1][1])
        return kept

    def columns(
        left: list[list[Segment]],
        right: list[list[Segment]],
        indent: str,
    ) -> list[list[Segment]]:
        """Two columns under the two recipe names, with a rule.

        Args:
            left: The first column's rows.
            right: The second column's rows.
            indent: The spaces before each line.

        Returns:
            The header, the rule and one line per row, trimmed.
        """
        names: tuple[str, str] = (comparison.first.name, comparison.second.name)
        widths: tuple[int, int] = (
            max(len(text(cell)) for cell in [[(names[0], 0)], *left]),
            max(
                len(text(cell).removesuffix("  *"))
                for cell in [[(names[1], 0)], *right]
            ),
        )
        rows: list[tuple[list[Segment], list[Segment]]] = [
            ([(names[0], 0)], [(names[1], 0)]),
            ([("-" * widths[0], 0)], [("-" * widths[1], 0)]),
            *zip(left, right),
        ]
        return [
            trimmed(
                [
                    (indent, 0),
                    *a,
                    (" " * (widths[0] - len(text(a))) + "   ", 0),
                    *b,
                ],
            )
            for a, b in rows
        ]

    renaming: list[tuple[Segment, Segment]] = renaming_rows(comparison)
    bindings: list[tuple[Segment, Segment]] = binding_rows(comparison)
    return [
        [(comparison_heading(comparison), 0)],
        [("  Renaming:", 0)],
        *columns(
            [[left] for left, _ in renaming],
            [[right] for _, right in renaming],
            indent="    ",
        ),
        [(f"  Variables ({ROLE_LEGEND}):", 0)],
        *columns(
            [[left] for left, _ in bindings],
            [[right] for _, right in bindings],
            indent="    ",
        ),
        [(f"  {REBINDING_HEADING}:", 0)],
        *[
            [("    ", 0), left, (" -> ", 0), right]
            for left, right in rebinding_rows(comparison)
        ],
        *columns(
            [
                [segment for segment in row if segment != ("  *", 0)]
                for row in comparison_list_segments(comparison, False)
            ],
            comparison_list_segments(comparison, True),
            indent="  ",
        ),
        [(f"  {comparison_summary(comparison)}", 0)],
    ]
