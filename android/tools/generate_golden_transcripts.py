"""Generate the golden transcripts every Android engine is tested against.

Each transcript is a scripted session driven through the Python engine
(`python/src/hanoigame/`, the behaviour oracle): the input steps and, after each
one, everything the engine says and the state it is left in. The Kotlin test
`android/engine-testkit/src/main/kotlin/com/github/billsix/hanoi/engine/testkit/GoldenTranscriptContract.kt`
replays the same steps through `HanoiEngine` and compares the output exactly.

Regenerate (from the repository root, with any Python 3.10+; the engine modules
used here need nothing outside the standard library)::

    PYTHONPATH=python/src python3 android/tools/generate_golden_transcripts.py

The files are written to `android/engine-testkit/src/main/resources/golden/`,
one `<name>.transcript` per scenario in `SCENARIOS`, and are checked in. Run
this again whenever the Python engine's behaviour or wording changes, or when a
scenario is added; a run that changes nothing leaves `git diff` empty.

File format, one record per line, told apart by the first character:

- ``#``: a comment.
- ``!``: a directive: ``!new <discs> [<start> <goal>]`` starts a game (from
  peg 1 to peg 3 unless the two peg numbers say otherwise), ``!save <name>`` saves
  the current moves as a recipe, ``!truncate <count>`` continues from an
  earlier move, ``!board-after <count>`` reviews the board after that move.
- ``>``: a line of the text command grammar, written ``>|<text>|``.
- ``=``: one expected output line of the step above it, written ``=|<text>|``.

The bars keep leading and trailing spaces visible and safe from editors.

After ``!new``, ``!truncate`` and every command, the output ends with the state:
the board with its ``Moves:`` legend, the valid-moves line, the move tally, and
either ``[in progress]`` or ``[won]`` with the win celebration. The celebration
teaches recipes on the first win of a transcript only, as the text front-end
(`python/src/hanoigame/hanoicli.py`) does across the games of one run.
"""

import pathlib
from dataclasses import dataclass, field

from hanoigame import presenter
from hanoigame.commands import Command, parse
from hanoigame.engine import DispatchResult, GameSession
from hanoigame.recipe import Recipe, RecipeRegistry

GOLDEN_DIR: pathlib.Path = (
    pathlib.Path(__file__).resolve().parents[1]
    / "engine-testkit"
    / "src"
    / "main"
    / "resources"
    / "golden"
)


@dataclass
class Driver:
    """One scripted session: a recipe registry and the game in progress.

    Attributes:
        registry: The recipes saved so far in this transcript.
        session: The game in progress, or None before the first ``!new``.
        won_before: Whether a win has been seen earlier in this transcript.
        win_is_first: Whether the current win is the transcript's first; None
            while the game is not won.
    """

    registry: RecipeRegistry = field(default_factory=RecipeRegistry)
    session: GameSession | None = None
    won_before: bool = False
    win_is_first: bool | None = None

    def current(self) -> GameSession:
        """Return the game in progress.

        Raises:
            ValueError: If the scenario has not started a game yet.
        """
        if self.session is None:
            raise ValueError("a scenario must start with '!new <discs>'")
        return self.session

    def state_lines(self) -> list[str]:
        """Describe the session's state after a step.

        Returns:
            The board with its legend, the valid-moves line, the move tally and
            the win state, as transcript output lines.
        """
        session: GameSession = self.current()
        if not session.is_won():
            self.win_is_first = None
        elif self.win_is_first is None:
            self.win_is_first = not self.won_before
            self.won_before = True
        lines: list[str] = [
            "[board]",
            *presenter.render_with_legend(session.game, session.labelling),
            session.valid_moves_str(),
            "[history]",
            *presenter.format_move_tally(session.recorder.default_moves),
        ]
        if self.win_is_first is None:
            return [*lines, "[in progress]"]
        return [
            *lines,
            "[won]",
            *presenter.format_win_celebration(
                session.num_disks,
                session.current_moves,
                session.min_moves(),
                first_win=self.win_is_first,
            ),
        ]

    def run(self, step: str) -> list[str]:
        """Run one step and return its expected output lines.

        Args:
            step: A directive (``!new 3``) or a text command (anything else).

        Raises:
            ValueError: If a directive is not one this driver knows.
        """
        if not step.startswith("!"):
            session: GameSession = self.current()
            command: Command = parse(step)
            result: DispatchResult = session.dispatch(command)
            return [
                *result.lines,
                *session.move_teaching_lines(command, result),
                *(["[quit]"] if result.quit else []),
                *self.state_lines(),
            ]
        verb: str
        argument: str
        verb, _, argument = step.partition(" ")
        match verb:
            case "!new":
                numbers: list[int] = [int(word) for word in argument.split()]
                pegs: list[int] = numbers[1:] or [1, 3]
                self.session = GameSession(
                    numbers[0],
                    self.registry,
                    start_peg=pegs[0] - 1,
                    goal_peg=pegs[1] - 1,
                )
                return self.state_lines()
            case "!save":
                message: str = self.current().save_recipe(argument)
                recipes: list[str] = [
                    recipe_line(self.registry.get(name))
                    for name in self.registry.names()
                ]
                return [message, "[recipes]", *recipes]
            case "!truncate":
                self.current().truncate_to(int(argument))
                return self.state_lines()
            case "!board-after":
                session = self.current()
                return presenter.render(
                    session.state_after(int(argument)),
                    session.labelling,
                )
            case _:
                raise ValueError(f"unknown directive: {step!r}")


def recipe_line(recipe: Recipe | None) -> str:
    """Describe one saved recipe on a line.

    Args:
        recipe: The recipe; never None for a name the registry listed.

    Returns:
        ``<name> discs=<n> pegs=<start>><goal> moves=<from>><to>,...``.

    Raises:
        ValueError: If `recipe` is None.
    """
    if recipe is None:
        raise ValueError("the registry listed a name it does not hold")
    moves: str = ",".join(f"{a}>{b}" for a, b in recipe.default_moves)
    return (
        f"{recipe.name} discs={recipe.disk_count} "
        f"pegs={recipe.start_peg}>{recipe.goal_peg} moves={moves}"
    )


def transcript(name: str, description: str, steps: list[str]) -> str:
    """Run a scenario through the Python engine and render its transcript.

    Args:
        name: The scenario's name (its file name without the extension).
        description: One line saying what the scenario covers.
        steps: The directives and text commands, in order.

    Returns:
        The transcript file's whole text.
    """
    driver: Driver = Driver()
    lines: list[str] = [
        f"# {name}: {description}",
        "# Generated by android/tools/generate_golden_transcripts.py from the"
        " Python engine; do not edit.",
    ]
    step: str
    for step in steps:
        lines.append(step if step.startswith("!") else f">|{step}|")
        lines.extend(f"=|{line}|" for line in driver.run(step))
    return "\n".join(lines) + "\n"


SOLVE_2: list[str] = ["1 2", "1 3", "2 3"]
SOLVE_3: list[str] = ["1 3", "1 2", "3 2", "1 3", "2 1", "2 3", "1 3"]

# name -> (description, steps)
SCENARIOS: dict[str, tuple[str, list[str]]] = {
    "start-and-goal-pegs": (
        "a game from peg 2 to peg 1: the tower starts in the centre, the win is"
        " on peg 1, and its recipe records both pegs",
        [
            "!new 2 2 1",
            "2 3",
            "2 1",
            "3 1",
            "!save centre",
            "!new 1",
            "1 3",
            "!save one",
        ],
    ),
    "solve-3-optimal": (
        "a full 3-disc solve in every move syntax, with history and help",
        [
            "!new 3",
            "",
            "history",
            "1 3",
            "1 -> 2",
            "3->2",
            "13",
            "  2   1  ",
            "2 ->3",
            "moves",
            "1-> 3",
            "HISTORY",
            "help",
            "?",
            "quit",
            "Q",
        ],
    ),
    "illegal-moves": (
        "every rejection: range, same peg, empty source, larger on smaller,"
        " and input that does not parse",
        [
            "!new 3",
            "2 1",
            "3 -> 2",
            "1 3",
            "1 3",
            "1 -> 3",
            "3 3",
            "22",
            "1 -> 1",
            "4 1",
            "0 3",
            "44",
            "12 3",
            "99999999999999999999 -> 1",
            "007 -> 1",
            "1 -> wat",
            "-> 3",
            "save a->b",
            "wat",
            "move 1 3",
            "1 2 3",
            "123",
            "it's",
            'say "hi"',
            'say "hi" it\'s',
            "back\\slash",
            "tab\there",
            "relabel",
            "relabel 1 2",
            "relabel 1 2 3 4",
            "relabel 1 1 1",
            "relabel 1 2 4",
            "relabel 03 02 99999999999999999999",
            "relabel a b c",
            "relabel-now 1 2 3",
            "save",
            "save mid-game",
            "SAVE Mixed Case  Name",
            "apply",
            "apply ghost",
            "apply it's",
            "show",
            "show ghost",
            "list",
            "list extra",
            "exit",
        ],
    ),
    "relabelling": (
        "all six labellings, moves typed under each, and the single-move"
        " rebinding table",
        [
            "!new 3",
            "relabel 1 3 2",
            "1 2",
            "1 3",
            "2 1",
            "relabel 2 1 3",
            "2 3",
            "3 2",
            "relabel 2 3 1",
            "1 3",
            "relabel 3 1 2",
            "3 1",
            "2 3",
            "relabel 3 2 1",
            "1 2",
            "RELABEL 1 2 3",
            "1 3",
            "history",
        ],
    ),
    "recipe-record-and-apply": (
        "solve 2 discs, save, then solve 3 discs by relabelling and applying"
        " the 2-disc recipe twice; list, show, overwrite",
        [
            "!new 2",
            "list",
            *SOLVE_2,
            "!save solve-2",
            "list",
            "show solve-2",
            "!new 3",
            "relabel 1 3 2",
            "apply solve-2",
            "relabel 1 2 3",
            "1 3",
            "relabel 2 1 3",
            "apply solve-2",
            "history",
            "!save solve-3",
            "!save a longer name",
            "list",
            "show solve-3",
            "show a longer name",
            "!new 2",
            "apply solve-2",
            "!save solve-2",
            "!new 1",
            "1 3",
            "!save one",
            "show one",
            "list",
        ],
    ),
    "apply-stops": (
        "a recipe that stops part-way: an empty source, larger on smaller,"
        " under the default labelling and under a relabelling",
        [
            "!new 2",
            *SOLVE_2,
            "!save two",
            "!new 1",
            "apply two",
            "history",
            "!new 3",
            "1 3",
            "apply two",
            "!new 3",
            "relabel 3 2 1",
            "apply two",
            "!new 3",
            "relabel 2 1 3",
            "apply two",
            "history",
        ],
    ),
    "history-review-and-truncate": (
        "the tally, the board after an earlier move, and continuing from an"
        " earlier move, which un-wins a won game",
        [
            "!new 2",
            "history",
            "1 2",
            "2 1",
            *SOLVE_2,
            "history",
            "!board-after 0",
            "!board-after 1",
            "!board-after 2",
            "!board-after 5",
            "!truncate 4",
            "history",
            "relabel 3 2 1",
            "!board-after 1",
            "1 3",
            "!truncate 0",
            "relabel 1 2 3",
            *SOLVE_2,
        ],
    ),
    "compare-recipes": (
        "two recipes of one disc count side by side under the peg renaming,"
        " a refusal for different disc counts, and names that are not saved",
        [
            "!new 2",
            *SOLVE_2,
            "!save from-1",
            "!new 2 2 1",
            "2 3",
            "2 1",
            "3 1",
            "!save from-2",
            "compare from-1 from-2",
            "!new 1",
            "1 3",
            "!save one",
            "compare from-1 one",
            "compare from-1",
            "compare from-1 ghost",
        ],
    ),
    "captured-under-a-relabelling": (
        "a recipe recorded under a relabelling holds physical moves and"
        " replays under the default labelling; the teaching shows once",
        [
            "!new 2",
            "relabel 3 2 1",
            "3 2",
            "3 1",
            "2 1",
            "!save captured-under-relabel",
            "show captured-under-relabel",
            "!new 2",
            "apply captured-under-relabel",
            "3 1",
            "1 3",
            "!new 3",
            *SOLVE_3,
            "!save solve-3",
            "list",
        ],
    ),
}


def main() -> None:
    """Write every scenario's transcript, replacing the files already there."""
    GOLDEN_DIR.mkdir(parents=True, exist_ok=True)
    stale: pathlib.Path
    for stale in GOLDEN_DIR.glob("*.transcript"):
        stale.unlink()
    name: str
    description: str
    steps: list[str]
    for name, (description, steps) in SCENARIOS.items():
        path: pathlib.Path = GOLDEN_DIR / f"{name}.transcript"
        path.write_text(transcript(name, description, steps), encoding="utf-8")
        print(f"wrote {path.relative_to(GOLDEN_DIR.parents[4])}")


if __name__ == "__main__":
    main()
