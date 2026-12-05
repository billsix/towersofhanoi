"""Headless smoke for the wxPython GUI (learning-flow tiers + drag-drop).

A manual, display-dependent check of the window wiring that the
format/type-check/test gates can't reach — NOT auto-wired into any gate (it
needs an X display; run it under Xvfb). Run it from the Python subproject:

    cd python
    podman run --rm --entrypoint /bin/bash \
      -v "$PWD":/hanoi-python:Z -v "$PWD/../ui":/ui:Z hanoi-python \
      -c 'dnf install -y xorg-x11-server-Xvfb >/dev/null 2>&1; \
          cd /hanoi-python && pip install -e . --no-index --no-deps -q; \
          xvfb-run -a python tools/gui_smoke.py'

Prints "SMOKE OK <history-count>" on success. Exercises the hidden recipe
sidebar, the programmatic Recipe/View menus, the Tier-2 win-unlock, the
always-visible history panel, the status-bar goal line, the board drop ->
engine-dispatch path, and the rebinding dialog's linked lists. Modal dialogs
(How-to-Play, the win pop-up) are stubbed to return OK at
once, since ShowModal would block this no-loop harness.
"""

import wx
import wx.xrc

from hanoigame.board_renderers import GraphicsBoardRenderer
from hanoigame.hanoigui import HanoiFrame
from hanoigame.recipe import Recipe

# This harness runs no event loop, so a modal dialog (the first-run
# How-to-Play, the win pop-up) would block it forever. Make
# every modal return OK at once; the maintainer's on-display run checks them.
wx.Dialog.ShowModal = lambda self: wx.ID_OK  # type: ignore[method-assign]
wx.MessageDialog.ShowModal = lambda self: wx.ID_OK  # type: ignore[method-assign]

app: wx.App = wx.App()
frame: HanoiFrame = HanoiFrame()

# Before any win, Tier 2 is gated.
assert not frame._won_once, "Tier 2 should start locked"

# Drag-drop plumbing: the graphics renderer exposes a wired drop callback.
assert isinstance(frame.board_renderer, GraphicsBoardRenderer)
assert frame.board_renderer._move_callback is not None, "drop callback wired"

# A board drop (physical peg 0 -> peg 1) dispatches a legal move on the fresh
# 3-disc game (top disc from peg 1 to peg 2), as the keyboard move does.
before: int = len(list(frame.session.recorder.default_moves))
frame._on_board_drop(0, 1)
after: int = len(list(frame.session.recorder.default_moves))
assert after == before + 1, (before, after)

# A 1-disc game wins in one dropped move — exercises the win/unlock path.
frame._new_game(1)
frame._on_board_drop(0, 2)
assert frame._won_once, "first win should unlock Tier 2"

# A saved recipe becomes a Recipe-menu submenu (View/Apply), not a chooser.
frame.session.save_recipe("smoke")
frame._refresh()
assert "smoke" in frame._recipe_menu_names, frame._recipe_menu_names

# Tier-2 now available: relabel (no dialog) then refresh.
frame._on_relabel_menu((2, 1, 3))
frame._refresh()

# The three-panel rebinding dialog: selecting a move on the left selects the
# same row on the right and marks the two key bindings that move uses.
frame._show_rebinding_dialog(
    title="smoke",
    intro="smoke",
    left_header="Recipe moves",
    moves=[(1, 2), (1, 3), (2, 3)],
)
rebind_dlg: wx.Dialog = frame._rebinding_dlg
left_lb: wx.ListBox = wx.xrc.XRCCTRL(rebind_dlg, "rebind_left")
right_lb: wx.ListBox = wx.xrc.XRCCTRL(rebind_dlg, "rebind_right")
key_lbl: wx.StaticText = wx.xrc.XRCCTRL(rebind_dlg, "rebind_key")
left_lb.SetSelection(1)
select_evt: wx.CommandEvent = wx.CommandEvent(wx.wxEVT_LISTBOX, left_lb.GetId())
select_evt.SetEventObject(left_lb)
left_lb.GetEventHandler().ProcessEvent(select_evt)
assert right_lb.GetSelection() == 1, right_lb.GetSelection()
marked: list[str] = [
    line for line in key_lbl.GetLabel().splitlines() if line.startswith("▶")
]
assert len(marked) == 2 and "label 1" in marked[0] and "label 3" in marked[1], (
    marked
)
# Replacing the dialog (the next apply) must stop the old one's scroll timer.
frame._show_rebinding_dialog(
    title="smoke2",
    intro="smoke2",
    left_header="Recipe moves",
    moves=[(1, 2)],
)

# History review: clicking a history row shows the board after that move;
# a move while reviewing asks first. "No" (the stub returns OK, not YES)
# keeps the game; "Yes" deletes the later moves and makes the new move.
frame._new_game(2)
frame._on_board_drop(0, 1)  # 1. small disc 1 -> 2
frame._on_board_drop(0, 2)  # 2. big disc 1 -> 3
assert frame._history_list is not None
frame._history_list.SetSelection(0)
history_evt: wx.CommandEvent = wx.CommandEvent(
    wx.wxEVT_LISTBOX,
    frame._history_list.GetId(),
)
frame._history_list.GetEventHandler().ProcessEvent(history_evt)
assert frame._review_count == 1, frame._review_count
assert frame._shown_game().towers == [[2], [1], []], frame._shown_game().towers
frame._on_board_drop(1, 2)  # asked; the stub answers OK (not YES): no change
assert len(frame.session.recorder.default_moves) == 2
assert frame._review_count == 1
wx.MessageDialog.ShowModal = lambda self: wx.ID_YES  # type: ignore[method-assign]
frame._on_board_drop(1, 2)  # yes: keep move 1, then small disc 2 -> 3
wx.MessageDialog.ShowModal = lambda self: wx.ID_OK  # type: ignore[method-assign]
assert frame._review_count is None
assert frame.session.recorder.default_moves == [(1, 2), (2, 3)], (
    frame.session.recorder.default_moves
)
frame._on_history_back(None)


# The keyboard move: a peg number, then another, moves through _on_move;
# Esc cancels a pending from-peg.
def press_key(code: int) -> None:
    """Send one key press to the frame's keyboard-move handler."""
    key_evt: wx.KeyEvent = wx.KeyEvent(wx.wxEVT_CHAR_HOOK)
    key_evt.SetKeyCode(code)
    frame._on_key(key_evt)


frame._new_game(2)
press_key(ord("1"))
assert frame._pending_from == 1, frame._pending_from
press_key(wx.WXK_ESCAPE)
assert frame._pending_from is None
press_key(ord("1"))
press_key(ord("2"))
assert frame.session.recorder.default_moves == [(1, 2)], (
    frame.session.recorder.default_moves
)

# The View history toggle and the drag interactivity switch must not raise.
frame._history_toggle.Check(False)
frame._on_toggle_history(None)
frame.board_renderer.set_interactive(False)
frame.board_renderer.set_interactive(True)

# How-to-Play is a centered modal dialog (stubbed above).

# Goal line now lives in status-bar field 0.
assert "Goal: move all" in frame.GetStatusBar().GetStatusText(0)

assert frame._history_list is not None
# New Game with another start and goal (feature-spec §4.1): the pegs keep
# their places, the status-bar goal names both, and the won game (peg 2 to
# peg 1) can be saved under a default name that carries the pegs.
frame.start_peg_value, frame.goal_peg_value = 1, 0
frame._new_game(1)
# Every win shows the pop-up, whatever the pegs (count the calls).
win_popups: list[list[str]] = []
frame._show_win_dialog = win_popups.append  # type: ignore[method-assign]
assert frame.session.game.towers == [[], [1], []], frame.session.game.towers
assert frame.GetStatusBar().GetStatusText(0) == (
    "Goal: move the disc from peg 2 to peg 1"
), frame.GetStatusBar().GetStatusText(0)
# The feedback line under the board (ui-design-principles ruling 8): a
# refused move shows its reason in the error colour, and the next result
# goes back to the default colour.
frame._on_board_drop(0, 2)  # peg 1 is empty
refused_colour: wx.Colour = frame.feedback.GetForegroundColour()
assert frame.feedback.GetLabel().strip(), "a refusal is shown"
frame._on_board_drop(1, 0)
assert frame.feedback.GetForegroundColour() != refused_colour
assert frame.feedback.GetLabel().strip(), "the win line is shown"
assert frame.session.is_won()
assert frame._recipe_save_item.IsEnabled(), "a win from any pegs saves"
assert frame.session.default_recipe_name() == "solve-1-2to1"
assert len(win_popups) == 1, win_popups  # a later win, other pegs
# Compare (feature-spec §4.12): enabled with two recipes; the dialog shows the
# renaming worked out from the two recipes' pegs.
frame.session.save_recipe(frame.session.default_recipe_name())
frame.registry.save(Recipe("solve-1-1to3", 1, ((1, 3),), 1, 3))
frame._refresh()
assert frame._recipe_compare_item.IsEnabled()
frame._show_compare_dialog("solve-1-1to3", "solve-1-2to1")
assert frame._compare_view is not None
table_cells, compare_lists, step_line, compare_summary = frame._compare_view
renaming_table: list[str] = [cell.GetLabel() for cell in table_cells]
assert renaming_table == [
    "solve-1-1to3",
    "solve-1-2to1",
    "peg 1",
    "peg 2",
    "peg 2",
    "peg 3",
    "peg 3",
    "peg 1",
], renaming_table
# The rows are HTML, each peg number bold in its colour label's colour.
left_row: str = compare_lists[0].GetString(0)
right_row: str = compare_lists[1].GetString(0)
assert compare_lists[0].GetCount() == compare_lists[1].GetCount() == 1
assert left_row.startswith("<tt>1: <b><font color=")
assert "3</font>" in left_row
assert (
    right_row.startswith("<tt>1: <b><font color=") and "1</font>" in right_row
)
assert step_line.GetValue() == (
    "Step 1: 'solve-1-1to3' 1 -> 3, renamed 2 -> 1; 'solve-1-2to1' 2 -> 1."
), step_line.GetValue()
assert compare_summary.GetLabel() == "Every move matches under the renaming."
# The roles as variables, to the right: each recipe's peg for I, T and G.
bindings: list[str] = [cell.GetLabel() for cell in frame._compare_bindings]
assert bindings == [
    "solve-1-1to3",
    "solve-1-2to1",
    "I = 1",
    "I = 2",
    "T = 2",
    "T = 3",
    "G = 3",
    "G = 1",
], bindings

print("SMOKE OK", frame._history_list.GetCount())
