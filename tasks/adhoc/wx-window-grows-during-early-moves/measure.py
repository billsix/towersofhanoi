"""Print the wxPython frame size and each control's size after every move.

Run headless from the Python subproject (Xvfb is not in the image, so run.sh
installs it first):

    cd python
    A=$(realpath ../tasks/adhoc/wx-window-grows-during-early-moves)
    make shell-exec PODMAN_RUN_FLAGS="--cgroups=disabled -v $A:/adhoc:z" \
        SCRIPT=/adhoc/run.sh

A line per step: the frame size, then every control whose best size or actual
size changed since the previous step.
"""

# ruff: noqa: T201 -- this script's output is what it prints.

import wx
from hanoigame.hanoigui import HanoiFrame

wx.Dialog.ShowModal = lambda self: wx.ID_OK  # type: ignore[method-assign]
wx.MessageDialog.ShowModal = lambda self: wx.ID_OK  # type: ignore[method-assign]


def controls(window: wx.Window) -> list[wx.Window]:
    """Every descendant of `window`, depth first."""
    return [
        descendant
        for child in window.GetChildren()
        for descendant in [child, *controls(child)]
    ]


def describe(window: wx.Window) -> str:
    """A short name for a control: its wx name, class, and label."""
    return (
        f"{window.GetName()}<{type(window).__name__}>"
        f" {window.GetLabel()[:30]!r}"
    )


app: wx.App = wx.App()
frame: HanoiFrame = HanoiFrame()
frame.Show()
# Control -> (best width, best height, width, height); wxPython makes a new
# wrapper per call, so a control is keyed by its window id (its native handle
# is 0 on Wayland for every control without a GdkWindow of its own).
last: dict[str, tuple[int, int, int, int]] = {}


def report(step: str) -> None:
    """Print the frame size and the controls whose sizes changed."""
    wx.SafeYield()
    print(f"{step:>8}: frame {tuple(frame.GetSize())}")
    window: wx.Window
    for window in controls(frame):
        key: str = f"{describe(window).split(' ')[0]}@{window.GetId()}"
        shape: tuple[int, int, int, int] = (
            *window.GetBestSize().Get(),
            *window.GetSize().Get(),
        )
        if last.get(key, shape) != shape:
            print(
                f"{'':>10}{describe(window)} best+size {last[key]} -> {shape}"
            )
        last[key] = shape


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
