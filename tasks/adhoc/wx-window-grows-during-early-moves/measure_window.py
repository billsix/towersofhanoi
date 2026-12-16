"""Print, after every move, the window's size as wx, GTK and the server see it.

Unlike measure.py, which compares wx's own idea of each control's size, this
asks the display server (``xwininfo`` on X11) for the toplevel's real size, and
prints the frame sizer's minimum size beside the client size: when the minimum
exceeds the client area, GTK grows the toplevel itself.

Run headless from the Python subproject (run_window.sh installs Xvfb, a window
manager and xwininfo first):

    cd python
    A=$(realpath ../tasks/adhoc/wx-window-grows-during-early-moves)
    make shell-exec PODMAN_RUN_FLAGS="--cgroups=disabled -v $A:/adhoc:z" \
        SCRIPT=/adhoc/run_window.sh
"""

# ruff: noqa: T201 -- this script's output is what it prints.

import os
import subprocess
import time

import wx
from hanoigame.hanoigui import HanoiFrame

wx.Dialog.ShowModal = lambda self: wx.ID_OK  # type: ignore[method-assign]
wx.MessageDialog.ShowModal = lambda self: wx.ID_OK  # type: ignore[method-assign]


def server_size(window: wx.Window) -> str:
    """The toplevel's size from the X server, or '-' off X11."""
    if os.environ.get("GDK_BACKEND") != "x11":
        return "-"
    out: str = subprocess.run(
        ["xwininfo", "-id", str(int(window.GetHandle()))],
        capture_output=True,
        text=True,
        check=False,
    ).stdout
    fields: dict[str, str] = {
        key.strip(): value.strip()
        for key, _, value in (line.partition(":") for line in out.splitlines())
    }
    return f"{fields.get('Width', '?')}x{fields.get('Height', '?')}"


def settle() -> None:
    """Let GTK and the window manager finish any resize."""
    end: float = time.monotonic() + 0.4
    while time.monotonic() < end:
        wx.SafeYield()
        wx.MilliSleep(20)


app: wx.App = wx.App()
frame: HanoiFrame = HanoiFrame()
frame.Show()


def report(step: str) -> None:
    """One line: wx frame size, server size, client size, sizer minimum."""
    settle()
    sizer: wx.Sizer = frame.GetSizer()
    print(
        f"{step:>8}: wx {tuple(frame.GetSize())}"
        f" server {server_size(frame)}"
        f" client {tuple(frame.GetClientSize())}"
        f" sizer-min {tuple(sizer.GetMinSize())}"
        f" best {tuple(frame.GetBestSize())}"
        f" history {tuple(frame._history_panel.GetSize())}"
        f" status {frame.feedback.GetLabel()!r}",
        flush=True,
    )


report("start")
index: int
move: tuple[int, int]
for index, move in enumerate(
    [(0, 2), (0, 1), (2, 1), (0, 2), (1, 0), (1, 2), (0, 2)],
    start=1,
):
    frame._on_board_drop(*move)
    report(f"move {index}")
frame.Destroy()
