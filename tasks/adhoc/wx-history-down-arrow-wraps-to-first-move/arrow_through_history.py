"""Step through the wx move-history list, printing the selection each step.

Makes three moves, then selects rows 1, 2 and 3 in turn as Down does: it sets
the selection and sends the list's selection event, so the frame reacts as it
does to a key. After each step it prints the selected row, which should be the
row just chosen; -1 means the frame cleared the selection, and the next Down
then starts again from the first row.

(xdotool keys and clicks did not reach the list under Xvfb, so the script sends
the event the key would produce.)

Run headless from the Python subproject:

    cd python
    A=$(realpath ../tasks/adhoc/wx-history-down-arrow-wraps-to-first-move)
    make shell-exec PODMAN_RUN_FLAGS="--cgroups=disabled -v $A:/adhoc:z" \\
        SCRIPT=/adhoc/run.sh
"""

# ruff: noqa: T201

import time

import wx

from hanoigame.hanoigui import HanoiFrame

# Answer every modal dialog at once, so nothing waits for a click.
wx.Dialog.ShowModal = lambda self: wx.ID_OK  # type: ignore[method-assign]


def settle() -> None:
    """Let GTK deliver the event and the frame redraw."""
    end: float = time.monotonic() + 0.3
    while time.monotonic() < end:
        wx.SafeYield()
        wx.MilliSleep(20)


app: wx.App = wx.App()
frame: HanoiFrame = HanoiFrame()
frame.Show()
settle()
move: tuple[int, int]
for move in [(0, 2), (0, 1), (2, 1)]:
    frame._on_board_drop(*move)
settle()
history: wx.ListBox = frame._history_list
print(f"after 3 moves: selected row {history.GetSelection()}", flush=True)
row: int
for row in range(history.GetCount()):
    history.SetSelection(row)
    event: wx.CommandEvent = wx.CommandEvent(wx.wxEVT_LISTBOX, history.GetId())
    event.SetInt(row)
    event.SetEventObject(history)
    history.GetEventHandler().ProcessEvent(event)
    settle()
    print(
        f"chose row {row}: selected row {history.GetSelection()},"
        f" reviewing {frame._review_count}",
        flush=True,
    )
frame.Destroy()
