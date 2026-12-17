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

"""End-to-end tests driving the CLI (`hanoicli.run`) over canned I/O."""

import io

import pytest

from hanoigame.commands import COMMAND_VERBS
from hanoigame.hanoicli import _completions, run
from hanoigame.recipe import Recipe, RecipeRegistry


def _drive(input_text: str) -> str:
    """Run the CLI against the given canned input. Return all stdout."""
    out: io.StringIO = io.StringIO()
    run(io.StringIO(input_text), out)
    return out.getvalue()


# Optimal 3-disc moves from peg 1 to peg 3 under the default labelling.
WIN_3_OPTIMAL: list[str] = ["1 3", "1 2", "3 2", "1 3", "2 1", "2 3", "1 3"]

# Optimal 2-disc moves from peg 1 to peg 3 under the default labelling.
WIN_2_OPTIMAL: list[str] = ["1 2", "1 3", "2 3"]


def _script(*chunks: str) -> str:
    """Join input lines with newlines (and a trailing newline)."""
    return "\n".join(chunks) + "\n"


# --- Basic gameplay (preserved from step 2) ------------------------------


def test_winning_3_disc_sequence_optimal() -> None:
    """A minimal 3-disc solve reports the win and an optimality note."""
    # Skip the save prompt with '-'; decline play-again.
    output: str = _drive(_script("3", *WIN_3_OPTIMAL, "-", "n"))
    assert "Congratulations — you solved it in 7 moves!" in output
    assert "Optimal — the fewest possible for 3 discs." in output


def test_winning_with_extra_moves_reports_diff() -> None:
    """A non-minimal solve reports how many moves over the minimum it took."""
    # Same solution but with two wasted moves at the start.
    moves: list[str] = ["1 2", "2 1", *WIN_3_OPTIMAL]
    output: str = _drive(_script("3", *moves, "-", "n"))
    assert "Congratulations — you solved it in 9 moves!" in output
    assert "That is 2 more than the optimal 7 for 3 discs." in output


def test_recipe_teaching_shown_only_on_first_win() -> None:
    """The recipe-discovery teaching appears on the first win of the session,
    not on later wins; the congratulation still shows on every win."""
    # Win a 2-disc game, decline the save, play again, win again, skip, stop.
    output: str = _drive(
        _script("2", *WIN_2_OPTIMAL, "-", "y", "2", *WIN_2_OPTIMAL, "-", "n")
    )
    teaching: str = (
        "You can save this solution as a recipe and replay it on a new game"
    )
    assert output.count(teaching) == 1
    assert output.count("Congratulations — you solved it in 3 moves!") == 2


def test_howto_and_goal_shown_for_the_learner() -> None:
    """The learner sees onboarding (the one rule) and an always-present goal
    line with a running move count (feature-spec §3.5 / §6.1)."""
    output: str = _drive(_script("3", "quit"))
    assert "How to play" in output
    assert "Never place a larger disc on a smaller one." in output
    assert "Goal: move all 3 discs from peg 1 to peg 3" in output
    assert "Moves: 0" in output  # the legend's running count


def test_history_command_lists_the_running_tally() -> None:
    """`history` prints the numbered default-space tally and a live count."""
    output: str = _drive(_script("3", "1 3", "1 2", "history", "quit"))
    assert "History — 2 moves" in output
    assert "1. 1 -> 3" in output
    assert "2. 1 -> 2" in output


def test_illegal_move_empty_source() -> None:
    """Moving from an empty peg is rejected with an explanation."""
    output: str = _drive(_script("3", "2 1", "quit"))
    assert "Peg 2 is empty" in output


def test_illegal_move_larger_on_smaller() -> None:
    """Placing a larger disc on a smaller one is rejected."""
    output: str = _drive(_script("3", "1 3", "1 3", "quit"))
    assert "larger on smaller" in output


def test_quit_at_disc_prompt_exits_cleanly() -> None:
    """Quitting at the disc-count prompt exits with a goodbye."""
    assert "Bye." in _drive("quit\n")


def test_eof_at_disc_prompt_exits_cleanly() -> None:
    """EOF at the disc-count prompt exits with a goodbye."""
    assert "Bye." in _drive("")


def test_relabel_changes_label_digits_in_render() -> None:
    """A relabel command changes the label digits shown in the render."""
    output: str = _drive(_script("3", "relabel 3 2 1", "quit"))
    assert "  3         2         1  " in output


def test_relabel_appends_default_reference_row() -> None:
    """When the user relabels, every subsequent board redraw should show
    two label rows: the active labels on top, and the default '1 2 3'
    reference underneath so the user can see which physical peg is which."""
    output: str = _drive(_script("3", "relabel 3 2 1", "quit"))
    # Both rows present in the post-relabel render.
    assert "  3         2         1  " in output
    assert "  1         2         3  " in output


def test_default_reference_row_absent_under_default_labelling() -> None:
    """No reference row when the active labelling is already default."""
    output: str = _drive(_script("3", "quit"))
    # The default label row appears once (the active labels). Counting all
    # occurrences in the printed board renders for the single 3-disc
    # prompt should give exactly 1.
    assert output.count("  1         2         3  ") == 1


def test_help_lists_commands() -> None:
    """The help command lists the available commands."""
    output: str = _drive(_script("3", "help", "quit"))
    assert "Commands:" in output
    assert "relabel" in output


def test_parse_error_is_surfaced() -> None:
    """An unparseable command surfaces the parse error to the user."""
    output: str = _drive(_script("3", "wat", "quit"))
    assert "unrecognised command" in output


def test_invalid_disc_count_reprompts() -> None:
    """Out-of-range or non-numeric disc counts re-prompt the user."""
    output: str = _drive("0\n11\nfoo\n3\nquit\n")
    assert output.count("Please enter a number from 1 to 10.") == 3


# --- Recipes -------------------------------------------------------------


def test_save_only_works_after_winning() -> None:
    """Saving mid-game is rejected — saving only works after a win."""
    output: str = _drive(_script("3", "save mid-game", "quit"))
    assert "Save only works after winning" in output


def test_post_win_prompt_saves_named_recipe() -> None:
    """The post-win prompt saves the solution under the given name."""
    output: str = _drive(_script("2", *WIN_2_OPTIMAL, "win-2", "n"))
    assert "Saved recipe 'win-2'." in output


def test_post_win_dash_skips_save() -> None:
    """Typing '-' at the post-win prompt skips saving."""
    output: str = _drive(_script("2", *WIN_2_OPTIMAL, "-", "n"))
    assert "Saved recipe" not in output
    assert "Congratulations — you solved it in" in output


def test_post_win_empty_saves_default_name() -> None:
    """Pressing Enter (empty) at the post-win prompt saves as 'solve-<n>'."""
    output: str = _drive(_script("2", *WIN_2_OPTIMAL, "", "n"))
    assert "Saved recipe 'solve-2-1to3'." in output


def test_list_shows_saved_recipe_with_disc_count_and_moves() -> None:
    """`list` shows a saved recipe with its disc count and move count."""
    output: str = _drive(
        _script("2", *WIN_2_OPTIMAL, "win-2", "y", "2", "list", "quit")
    )
    assert "win-2" in output
    assert "(2 discs, peg 1 to peg 3, 3 moves)" in output


def test_list_when_empty_says_so() -> None:
    """`list` with no saved recipes says so."""
    output: str = _drive(_script("3", "list", "quit"))
    assert "No recipes saved yet." in output


def test_apply_unknown_recipe_errors() -> None:
    """Applying an unknown recipe name reports the error."""
    output: str = _drive(_script("3", "apply ghost", "quit"))
    assert "No recipe named 'ghost'" in output


def test_apply_replays_recipe_on_fresh_game() -> None:
    """Save a 2-disc solution, then start another 2-disc game and apply it
    instead of typing the moves. The game should win without any manual
    moves."""
    output: str = _drive(
        _script(
            "2",
            *WIN_2_OPTIMAL,
            "two",
            "y",
            "2",
            "apply two",
            "-",
            "n",
        )
    )
    # Apply step lines, then the win banner from the second game.
    assert "Applying recipe 'two' (3 moves):" in output
    assert "  step 1: 1 -> 2" in output
    assert "  step 2: 1 -> 3" in output
    assert "  step 3: 2 -> 3" in output
    # Two wins reported (one from manual play, one from the apply).
    assert output.count("Congratulations — you solved it in 3 moves!") == 2


def test_bill_worked_example_via_cli() -> None:
    """The pedagogical moment: a 2-disc-from-1-to-3 recipe, applied to a
    3-disc game after swapping labels 2 and 3, reproduces the first
    'recursive' step — top two discs land on physical peg 1 (which is now
    labelled 3 under the swap, so the board shows the small two stacked on
    the peg labelled 3)."""
    script: str = _script(
        # Game 1: solve 2 discs and save under the default labelling.
        "2",
        *WIN_2_OPTIMAL,
        "solve-2-from-1-to-3",
        "y",
        # Game 2: 3 discs, swap labels 2 and 3, apply the recipe.
        "3",
        "relabel 1 3 2",
        "apply solve-2-from-1-to-3",
        "quit",
    )
    output: str = _drive(script)
    assert "Applying recipe 'solve-2-from-1-to-3'" in output
    assert "Done." in output
    # Under a relabelling the three-panel table already lists every move, so
    # the per-step "step N:" log is omitted (it duplicated the Rebound column).
    assert "step 1:" not in output
    # After the apply: physical peg 0 holds disc 3 (alone), physical peg 1
    # holds discs 2 and 1 (stacked correctly). Under labelling ONE_THREE_TWO
    # the label row reads "1 3 2".
    expected_board: list[str] = [
        "  |         |         |  ",
        "  |         |         |  ",
        "  |         *         |  ",
        "*****      ***        |  ",
        "=========================",
        "  1         3         2  ",
    ]
    line: str
    for line in expected_board:
        assert line in output, f"missing board line: {line!r}"


def test_show_prints_recipe_steps() -> None:
    """`show` prints a recipe's header and every step in order."""
    output: str = _drive(
        _script(
            "2",
            *WIN_2_OPTIMAL,
            "two",
            "y",
            "2",
            "show two",
            "quit",
        )
    )
    assert "Recipe 'two' (2 discs, peg 1 to peg 3, 3 moves):" in output
    assert "  step 1: 1 -> 2" in output
    assert "  step 2: 1 -> 3" in output
    assert "  step 3: 2 -> 3" in output


def test_show_unknown_recipe_errors() -> None:
    """Showing an unknown recipe name reports the error."""
    output: str = _drive(_script("3", "show ghost", "quit"))
    assert "No recipe named 'ghost'" in output


# --- Tab-completion (the pure completer logic) ---------------------------


def test_completions_verbs_at_line_start() -> None:
    """On the first token, completion offers matching command verbs."""
    registry: RecipeRegistry = RecipeRegistry()
    assert set(_completions("", "", registry)) == set(COMMAND_VERBS)
    assert _completions("ap", "ap", registry) == ["apply"]
    assert _completions("s", "s", registry) == ["save", "show"]


def test_completions_recipe_names_after_apply_and_show() -> None:
    """After 'apply '/'show ', completion offers matching recipe names."""
    registry: RecipeRegistry = RecipeRegistry()
    registry.save(Recipe(name="solve-2", disk_count=2, default_moves=()))
    registry.save(Recipe(name="other", disk_count=3, default_moves=()))
    # registry.names() is sorted, so completions come back sorted.
    assert _completions("apply ", "", registry) == ["other", "solve-2"]
    assert _completions("apply so", "so", registry) == ["solve-2"]
    assert _completions("show ot", "ot", registry) == ["other"]


def test_completions_no_recipe_names_after_save() -> None:
    """'save ' must NOT complete existing names (no overwrite invitation)."""
    registry: RecipeRegistry = RecipeRegistry()
    registry.save(Recipe(name="solve-2", disk_count=2, default_moves=()))
    assert _completions("save so", "so", registry) == []
    assert _completions("save ", "", registry) == []


def test_recipe_captured_under_relabel_replays_under_default() -> None:
    """A recipe captured while a non-default labelling is active should
    represent the *physical* moves, not the labels the user typed. So a
    recipe that looks like '3 -> 2, 3 -> 1, 2 -> 1' to the user under
    labelling (3,2,1) — which physically is the standard left-to-right
    solve — should replay successfully on a fresh default-labelling game.

    Without normalisation, the recipe would store '(3,2),(3,1),(2,1)' and
    replay under default would route to the wrong physical pegs and fail.
    """
    script: str = _script(
        # Game 1: relabel so physical pegs 1,2,3 show as 3,2,1. Then play
        # the symmetric "3 -> 1" solve which physically is the standard
        # left-to-right sweep, landing on physical peg 2 (= the win state).
        "2",
        "relabel 3 2 1",
        "3 2",
        "3 1",
        "2 1",
        "captured-under-relabel",
        "y",
        # Game 2: default labelling. Apply the recipe. The save step
        # normalised it to physical-space, so the same physical moves run
        # and the game wins.
        "2",
        "apply captured-under-relabel",
        "-",
        "n",
    )
    output: str = _drive(script)
    # Two solves for 2 discs: one manual under the relabel, one via apply.
    assert output.count("Congratulations — you solved it in 3 moves!") == 2


def test_overwriting_recipe_name_says_so() -> None:
    """Saving over an existing recipe name reports the overwrite."""
    output: str = _drive(
        _script(
            "2",
            *WIN_2_OPTIMAL,
            "dup",
            "y",
            "2",
            *WIN_2_OPTIMAL,
            "dup",
            "n",
        )
    )
    assert "Saved recipe 'dup'." in output
    assert "Overwrote recipe 'dup'." in output


# --- Choosing the start and goal pegs (feature-spec §4.1) -----------------


def test_disc_prompt_takes_a_start_and_goal_peg() -> None:
    """'1 2 1' is one disc from the centre peg to peg 1: the goal line names
    both pegs, the win is on peg 1, and the saved recipe's name carries both."""
    output: str = _drive(_script("1 2 1", "2 1", "", "n"))
    assert "Goal: move the disc from peg 2 to peg 1" in output
    assert "Congratulations — you solved it in 1 move!" in output
    # A game from any pegs can be saved; the default name carries them.
    assert "Saved recipe 'solve-1-2to1'." in output


def test_same_start_and_goal_peg_is_refused() -> None:
    """A start equal to the goal is refused with a reason and re-prompted."""
    output: str = _drive(_script("2 2 2", "quit"))
    assert "The start and goal pegs must be different pegs." in output
    assert output.count("How many discs?") == 2


# --- Compare two recipes (feature-spec §4.12) ------------------------------


def test_compare_shows_the_renaming_and_matching_moves() -> None:
    """Two optimal 2-disc solves from different pegs compare move for move
    under the renaming worked out from their start and goal pegs."""
    output: str = _drive(
        _script(
            "2",
            *WIN_2_OPTIMAL,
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
        )
    )
    assert (
        "Comparing 'solve-2-1to3' (peg 1 to peg 3) with 'solve-2-2to1' "
        "(peg 2 to peg 1), 2 discs:"
    ) in output
    assert "  Renaming:\n    solve-2-1to3   solve-2-2to1\n" in output
    assert "    peg 1          peg 2\n" in output
    assert "    peg 3          peg 1\n" in output
    assert "  1: 1 -> 2      1: 2 -> 3\n" in output
    assert "  Every move matches under the renaming." in output
    assert "compare needs two recipe names" in output
    assert "No two saved recipes are named in 'solve-2-1to3 ghost'." in output


class _Terminal(io.StringIO):
    """An output stream that says it is a terminal."""

    def isatty(self) -> bool:
        """Claim to be a terminal, so the CLI colours its output."""
        return True


def test_terminal_output_colours_labels_and_compare(
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    """On a colour terminal the board's peg labels and a comparison's peg
    numbers carry their label's ANSI colour (feature-spec §3, §4.12); with
    NO_COLOR set the same session prints no escape codes."""
    script: str = _script(
        "2",
        *WIN_2_OPTIMAL,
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
    )
    monkeypatch.setenv("TERM", "xterm-256color")
    monkeypatch.delenv("NO_COLOR", raising=False)
    out: _Terminal = _Terminal()
    run(io.StringIO(script), out)
    coloured: str = out.getvalue()
    green: str = "\x1b[1;32m"
    reset: str = "\x1b[0m"
    # The label row of a 2-disc board, each label in its own colour.
    assert f"{green}1{reset}" in coloured
    # The renaming table's first row: peg 1 of the first recipe is its
    # initial peg (colour 1), and becomes peg 2, also colour 1.
    assert f"    {green}peg 1{reset}          {green}peg 2{reset}\n" in coloured
    monkeypatch.setenv("NO_COLOR", "1")
    plain_out: _Terminal = _Terminal()
    run(io.StringIO(script), plain_out)
    assert "\x1b[" not in plain_out.getvalue()
    assert "    peg 1          peg 2\n" in plain_out.getvalue()


def test_compare_refuses_different_disc_counts() -> None:
    """Recipes of different disc counts are not compared."""
    output: str = _drive(
        _script(
            "1",
            "1 3",
            "",
            "y",
            "2",
            *WIN_2_OPTIMAL,
            "",
            "y",
            "1",
            "compare solve-1-1to3 solve-2-1to3",
            "quit",
        )
    )
    assert "Only recipes of the same disc count can be compared." in output


def test_completions_recipe_names_after_compare() -> None:
    """After 'compare ', both names complete."""
    registry: RecipeRegistry = RecipeRegistry()
    registry.save(Recipe(name="solve-2", disk_count=2, default_moves=()))
    assert _completions("compare so", "so", registry) == ["solve-2"]
    assert _completions("compare solve-2 so", "so", registry) == ["solve-2"]
