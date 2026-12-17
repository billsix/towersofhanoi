"""Run the wxPython game and print every size change while a person plays it.

For a platform the sandbox cannot run (macOS): start the game with this script
instead of ``hanoi-gui``, make the first moves with the mouse, and read the
terminal. Each line is a window whose size changed, with the move count at
that moment; the frame's line names the window itself. Nothing is printed for a
window whose size did not change.

From the repository's ``python/`` directory, with the package installed
(``pip install -e .``) in a Python that has wxPython::

    python ../tasks/adhoc/wx-window-grows-during-early-moves/trace_sizes.py
"""

# ruff: noqa: T201 -- this script's output is what it prints.

import wx
from hanoigame.hanoigui import HanoiFrame


def descendants(window: wx.Window) -> list[wx.Window]:
    """Every descendant of `window`, depth first."""
    return [
        descendant
        for child in window.GetChildren()
        for descendant in [child, *descendants(child)]
    ]


def describe(window: wx.Window) -> str:
    """A short name for a window: its wx name, class, and label."""
    return (
        f"{window.GetName()}<{type(window).__name__}>"
        f" {window.GetLabel()[:30]!r}"
    )


app: wx.App = wx.App()
frame: HanoiFrame = HanoiFrame()
# Window id -> last size seen; wxPython makes a new wrapper per call, so a
# window is keyed by its id.
last: dict[int, tuple[int, int]] = {}


def watch(window: wx.Window) -> None:
    """Print `window`'s size whenever it changes."""

    def on_size(evt: wx.SizeEvent) -> None:
        size: tuple[int, int] = tuple(evt.GetSize().Get())
        previous: tuple[int, int] | None = last.get(window.GetId())
        if previous is not None and previous != size:
            moves: int = frame.session.game.current_moves
            print(
                f"after {moves} moves: {describe(window)} {previous} -> {size}",
                flush=True,
            )
        last[window.GetId()] = size
        evt.Skip()

    window.Bind(wx.EVT_SIZE, on_size)


window: wx.Window
for window in [frame, *descendants(frame)]:
    watch(window)
frame.Show()
app.MainLoop()
