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

"""Front-end-agnostic game session and command dispatcher.

`GameSession` owns one in-progress game (board state, current labelling,
move recorder) plus a pointer to the cross-game `RecipeRegistry`.
`dispatch(cmd)` turns any parsed `Command` into a `DispatchResult` with
display lines and a quit flag — frontends just have to render the lines
and respect quit.

This is what the CLI, curses, and (eventually) wxWidgets front-ends share,
so behaviour stays consistent across them.
"""

from dataclasses import dataclass, field

from .commands import (
    HELP_TEXT,
    ApplyCmd,
    Command,
    CompareCmd,
    EmptyCmd,
    HelpCmd,
    HistoryCmd,
    ListCmd,
    MoveCmd,
    ParseError,
    QuitCmd,
    RelabelCmd,
    SaveCmd,
    ShowCmd,
)
from .hanoimodel import HanoiGame, ValidMove
from .presenter import (
    Labelling,
    Segment,
    change_labels_on_pegs,
    default_recipe_name,
    format_move_tally,
    labelling_for,
    labels_to_towers,
)
from .recipe import (
    Recipe,
    RecipeRegistry,
    Recorder,
    StepResult,
    apply_iter,
    compare,
    format_comparison_segments,
    format_rebinding_table,
    replay_default_moves,
)


@dataclass
class DispatchResult:
    """The fallout from `GameSession.dispatch`. The frontend renders `lines`
    in its message area and breaks its loop if `quit` is True. When `segments`
    is not empty it holds the same lines with their peg numbers coloured
    (today only a comparison), for a front-end that draws colour."""

    lines: list[str] = field(default_factory=list)
    quit: bool = False
    segments: list[list[Segment]] = field(default_factory=list)


class GameSession:
    """One in-progress game plus the cross-game recipe registry.

    Mutates `self.labelling` on `RelabelCmd`, mutates `self.game` on
    successful moves and applies, mutates `self.recorder` on every
    successful move (typed or applied).
    """

    def __init__(
        self,
        num_disks: int,
        registry: RecipeRegistry,
        start_peg: int = 0,
        goal_peg: int = 2,
    ) -> None:
        """Start a fresh game under the default labelling.

        Args:
            num_disks: Number of disks to start the game with.
            registry: The cross-game recipe store (shared, not owned).
            start_peg: The 0-indexed physical peg the disks start on (default
                0, the user's peg 1).
            goal_peg: The 0-indexed physical peg to move them all to (default
                2, the user's peg 3).

        Raises:
            ValueError: If the start and goal pegs are the same.
        """
        self.game = HanoiGame(
            num_disks=num_disks,
            start_peg=start_peg,
            goal_peg=goal_peg,
        )
        self.labelling: Labelling = Labelling.ONE_TWO_THREE
        self.recorder = Recorder()
        self.registry = registry

    # --- Read-only helpers ------------------------------------------------

    @property
    def num_disks(self) -> int:
        """The number of disks the current game started with."""
        return self.game.num_disks

    @property
    def start_peg(self) -> int:
        """The 0-indexed physical peg this game's disks started on."""
        return self.game.start_peg

    @property
    def goal_peg(self) -> int:
        """The 0-indexed physical peg this game is won on."""
        return self.game.goal_peg

    def default_recipe_name(self) -> str:
        """The default name for saving this game's solution (feature-spec
        §4.5): its disk count and its 1-indexed start and goal pegs.

        Examples:
            >>> GameSession(2, RecipeRegistry()).default_recipe_name()
            'solve-2-1to3'
            >>> GameSession(
            ...     3, RecipeRegistry(), start_peg=1, goal_peg=2
            ... ).default_recipe_name()
            'solve-3-2to3'
        """
        return default_recipe_name(
            self.num_disks,
            self.start_peg + 1,
            self.goal_peg + 1,
        )

    @property
    def current_moves(self) -> int:
        """How many moves have been made in the current game."""
        return self.game.current_moves

    def is_won(self) -> bool:
        """Return whether the current game has been solved."""
        return self.game.check_win_condition()

    def min_moves(self) -> int:
        """Return the optimal move count for this game (2**n - 1)."""
        return (2**self.num_disks) - 1

    def state_after(self, count: int) -> HanoiGame:
        """The board as it was after the first `count` moves of this game.

        Used to review the move history; the session itself is unchanged.

        Args:
            count: How many of the recorded moves to replay (0 = the start).

        Examples:
            >>> session: GameSession = GameSession(2, RecipeRegistry())
            >>> for cmd in (MoveCmd(1, 2), MoveCmd(1, 3), MoveCmd(2, 3)):
            ...     _ = session.dispatch(cmd)
            >>> session.state_after(1).towers
            [[2], [1], []]
            >>> session.is_won(), session.state_after(3).check_win_condition()
            (True, True)
        """
        return replay_default_moves(
            self.num_disks,
            self.recorder.default_moves[:count],
            self.start_peg,
            self.goal_peg,
        )

    def truncate_to(self, count: int) -> None:
        """Continue this game from move `count`: drop every later move.

        The board and the move history go back to their state after the
        first `count` moves; a won game becomes unwon if the win came later.

        Args:
            count: How many of the recorded moves to keep.

        Examples:
            >>> session: GameSession = GameSession(1, RecipeRegistry())
            >>> _ = session.dispatch(MoveCmd(1, 3))
            >>> session.is_won()
            True
            >>> session.truncate_to(0)
            >>> session.is_won(), session.current_moves
            (False, 0)
            >>> session.recorder.default_moves
            []
        """
        self.game = self.state_after(count)
        self.recorder.truncate(count)

    def valid_moves_str(self) -> str:
        """Return a sorted 'Valid moves: a -> b, ...' line in current labels."""
        pairs: list[str] = []
        vm: ValidMove
        for vm in self.game.move_options():
            f: int = change_labels_on_pegs(self.labelling, vm.move.from_peg) + 1
            t: int = change_labels_on_pegs(self.labelling, vm.move.to_peg) + 1
            pairs.append(f"{f} -> {t}")
        pairs.sort()
        return (
            "Valid moves: " + ", ".join(pairs) if pairs else "No valid moves."
        )

    def move_teaching_lines(
        self,
        cmd: Command,
        result: "DispatchResult",
    ) -> list[str]:
        """Extra teaching lines a TEXT frontend should print after a plain
        move: the three-column rebinding table for that single move, but only
        when the move actually happened (a `MoveCmd` whose dispatch produced no
        lines — an illegal move produces an error line) AND a relabelling is
        active. Empty otherwise, including under the default labelling.

        This lives beside dispatch rather than inside `_handle_move` on purpose:
        the GUI treats a non-empty `result.lines` from a move as an *error* and
        pops an "Illegal move" box, so folding teaching text into the move's
        lines would misfire there. The GUI instead shows its own dialog; the CLI
        and curses frontends call this to get the same table inline.
        """
        if not isinstance(cmd, MoveCmd) or result.lines:
            return []
        return format_rebinding_table(
            [(cmd.from_label, cmd.to_label)],
            self.labelling,
            left_header="Move (your labels)",
        )

    # --- Recipe save (post-win, frontend triggers explicitly) -------------

    def save_recipe(self, name: str) -> str:
        """Save the current move sequence under `name`. Returns a one-line
        confirmation. Caller is responsible for not calling this mid-game.
        The recipe records the game's start and goal pegs (1-indexed)."""
        overwrote = name in self.registry
        self.registry.save(
            self.recorder.to_recipe(
                name,
                disk_count=self.num_disks,
                start_peg=self.start_peg + 1,
                goal_peg=self.goal_peg + 1,
            )
        )
        if overwrote:
            return f"Overwrote recipe {name!r}."
        return f"Saved recipe {name!r}."

    # --- Dispatch ---------------------------------------------------------

    def dispatch(self, cmd: Command) -> DispatchResult:
        """Route a parsed command to its handler.

        Args:
            cmd: Any parsed `Command` (move, relabel, apply, show, list,
                save, help, quit, empty, or a parse error).

        Returns:
            A `DispatchResult` with the display `lines` and the `quit` flag
            the front-end should honour.
        """
        if isinstance(cmd, MoveCmd):
            return DispatchResult(lines=self._handle_move(cmd))
        if isinstance(cmd, RelabelCmd):
            return DispatchResult(lines=self._handle_relabel(cmd))
        if isinstance(cmd, ApplyCmd):
            return DispatchResult(lines=self._handle_apply(cmd))
        if isinstance(cmd, ShowCmd):
            return DispatchResult(lines=self._handle_show(cmd))
        if isinstance(cmd, CompareCmd):
            segments: list[list[Segment]] = self._handle_compare(cmd)
            return DispatchResult(
                lines=["".join(text for text, _ in line) for line in segments],
                segments=segments,
            )
        if isinstance(cmd, ListCmd):
            return DispatchResult(lines=self._handle_list())
        if isinstance(cmd, HistoryCmd):
            return DispatchResult(lines=self._handle_history())
        if isinstance(cmd, SaveCmd):
            return DispatchResult(
                lines=[
                    "Save only works after winning a game. "
                    "Keep playing — you'll be prompted to name the recipe "
                    "when you finish."
                ]
            )
        if isinstance(cmd, HelpCmd):
            return DispatchResult(lines=HELP_TEXT.splitlines())
        if isinstance(cmd, QuitCmd):
            return DispatchResult(quit=True)
        if isinstance(cmd, EmptyCmd):
            return DispatchResult()
        if isinstance(cmd, ParseError):
            return DispatchResult(lines=[cmd.message])
        return DispatchResult(lines=[f"Unhandled command: {cmd!r}"])

    # --- Per-command handlers --------------------------------------------

    def _handle_move(self, cmd: MoveCmd) -> list[str]:
        """Apply one typed move; record it if legal.

        Returns:
            An empty list on success (nothing to tell the player beyond the
            redrawn board), or a one-line explanation if the move is illegal.
        """
        physical: tuple[int, int] | None = labels_to_towers(
            self.labelling,
            cmd.from_label,
            cmd.to_label,
        )
        if physical is None:
            return [f"Label out of range: {cmd.from_label}, {cmd.to_label}."]
        fp: int
        tp: int
        fp, tp = physical

        vm: ValidMove
        for vm in self.game.move_options():
            if vm.move.from_peg == fp and vm.move.to_peg == tp:
                vm.action()
                # Recipe stores moves in default-label space (= physical+1).
                self.recorder.record(fp + 1, tp + 1)
                return []

        if not self.game.towers[fp]:
            return [f"Peg {cmd.from_label} is empty — nothing to move."]
        if (
            self.game.towers[tp]
            and self.game.towers[fp][-1] > self.game.towers[tp][-1]
        ):
            top_from: int = self.game.towers[fp][-1]
            top_to: int = self.game.towers[tp][-1]
            return [
                f"Can't put disc {top_from} on disc {top_to} "
                "— larger on smaller."
            ]
        return ["Invalid move."]

    def _handle_relabel(self, cmd: RelabelCmd) -> list[str]:
        """Set the current labelling from a relabel command.

        Returns:
            A one-line confirmation, or an error if the labels aren't a
            permutation of 1,2,3.
        """
        new_labelling: Labelling | None = labelling_for(cmd.labels)
        if new_labelling is None:
            return [f"No labelling matches {cmd.labels}."]
        self.labelling = new_labelling
        a: int
        b: int
        c: int
        a, b, c = cmd.labels
        return [f"Relabelled: physical pegs 1,2,3 now show as {a},{b},{c}."]

    def _handle_apply(self, cmd: ApplyCmd) -> list[str]:
        """Replay a saved recipe under the current labelling.

        Returns:
            The application log: a header; then either the three-column
            rebinding table (when relabelled -- it already shows every move,
            so the per-step log is omitted) or a per-step ``step N: from ->
            to`` log (default labelling); and a final ``Done.`` status.
        """
        recipe: Recipe | None = self.registry.get(cmd.name)
        if recipe is None:
            return [
                f"No recipe named {cmd.name!r}. "
                "Try 'list' to see saved recipes."
            ]
        lines: list[str] = [
            f"Applying recipe {recipe.name!r} "
            f"({len(recipe.default_moves)} moves):"
        ]
        # Teaching step: when replayed under a relabelling, show the three-panel
        # rebinding as aligned columns -- the recipe's own-label moves, the
        # label->peg key, and the moves rebound onto physical pegs. Empty under
        # the default labelling. The GUI shows the same three panels as scroll
        # lists. See tasks/record-recipe-bindings-and-show-rebinding.md.
        table: list[str] = format_rebinding_table(
            recipe.default_moves,
            self.labelling,
        )
        show_table: bool = bool(table)
        if show_table:
            lines.append("")
            lines.extend(table)
            lines.append("")
        step: int
        result: StepResult
        for step, result in enumerate(
            apply_iter(recipe, self.game, self.labelling),
            start=1,
        ):
            if result.ok:
                # When the three-panel table is shown it already lists every
                # recipe move (left) and its rebound physical move (right), so
                # a per-step "from -> to" log just repeats the right column --
                # omit it under a relabelling, keep it otherwise (then it is
                # the only move output). The move is recorded either way (the
                # running tally depends on it).
                if not show_table:
                    lines.append(
                        f"  step {step}: {result.from_label} -> "
                        f"{result.to_label}"
                    )
                # A successful step always carries concrete pegs (see
                # StepResult / apply_iter); narrow the Optional for the checker.
                assert result.from_peg is not None
                assert result.to_peg is not None
                self.recorder.record(result.from_peg + 1, result.to_peg + 1)
            else:
                lines.append(f"  step {step}: stopped — {result.error}")
                return lines
        lines.append("Done.")
        return lines

    def _handle_show(self, cmd: ShowCmd) -> list[str]:
        """Return a recipe's moves as display lines (or a not-found line)."""
        recipe: Recipe | None = self.registry.get(cmd.name)
        if recipe is None:
            return [
                f"No recipe named {cmd.name!r}. "
                "Try 'list' to see saved recipes."
            ]
        n_moves: int = len(recipe.default_moves)
        plural: str = "" if n_moves == 1 else "s"
        lines: list[str] = [
            f"Recipe {recipe.name!r} ({recipe.disk_count} discs, "
            f"peg {recipe.start_peg} to peg {recipe.goal_peg}, "
            f"{n_moves} move{plural}):"
        ]
        i: int
        a: int
        b: int
        for i, (a, b) in enumerate(recipe.default_moves, 1):
            lines.append(f"  step {i}: {a} -> {b}")
        return lines

    def split_compare_names(self, names: str) -> tuple[str, str] | None:
        """Split the words after ``compare`` into two saved recipe names.

        A name may hold spaces, so every split at a space is tried; the first
        whose halves both name saved recipes wins.

        Args:
            names: The words after ``compare``.

        Returns:
            The two names, or None when no split names two saved recipes.
        """
        words: list[str] = names.split()
        i: int
        for i in range(1, len(words)):
            first: str = " ".join(words[:i])
            second: str = " ".join(words[i:])
            if first in self.registry and second in self.registry:
                return (first, second)
        return None

    def _handle_compare(self, cmd: CompareCmd) -> list[list[Segment]]:
        """Return two recipes side by side, coloured (or why they cannot
        be, plain)."""
        pair: tuple[str, str] | None = self.split_compare_names(cmd.names)
        if pair is None:
            return [
                [
                    (
                        f"No two saved recipes are named in {cmd.names!r}. "
                        "Try 'list' to see saved recipes.",
                        0,
                    ),
                ],
            ]
        first: Recipe | None = self.registry.get(pair[0])
        second: Recipe | None = self.registry.get(pair[1])
        # split_compare_names checked that both names are saved.
        assert first is not None and second is not None
        try:
            return format_comparison_segments(compare(first, second))
        except ValueError as error:
            return [[(str(error), 0)]]

    def _handle_list(self) -> list[str]:
        """Return one summary line per saved recipe (or a 'none yet' line)."""
        if len(self.registry) == 0:
            return ["No recipes saved yet."]
        lines: list[str] = ["Saved recipes:"]
        width: int = max(len(n) for n in self.registry.names())
        name: str
        for name in self.registry.names():
            recipe: Recipe | None = self.registry.get(name)
            # `name` came from registry.names(), so the lookup always hits.
            assert recipe is not None
            lines.append(
                f"  {name:<{width}}  "
                f"({recipe.disk_count} discs, "
                f"peg {recipe.start_peg} to peg {recipe.goal_peg}, "
                f"{len(recipe.default_moves)} moves)"
            )
        return lines

    def _handle_history(self) -> list[str]:
        """Return the running move history: a header with the live count vs the
        optimal 2^N-1, then the numbered default-space (physical 1-2-3) move
        tally -- every move this game, resetting with a new game. The text-UI
        form of the always-visible Tier-1 history (feature-spec §4.11, §6.1)."""
        moves: list[tuple[int, int]] = list(self.recorder.default_moves)
        count: int = len(moves)
        noun: str = "move" if count == 1 else "moves"
        header: str = (
            f"History — {count} {noun} "
            f"(optimal {self.min_moves()}, default 1-2-3 labels):"
        )
        tally: list[str] = format_move_tally(moves)
        return [header, *(tally or ["  (no moves yet)"])]
