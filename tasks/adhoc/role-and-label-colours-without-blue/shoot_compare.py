"""Screenshot the wx Compare Recipes dialog with its third step selected.

Saves two 2-disc recipes (peg 1 to 3, and peg 1 to 2), opens the comparison,
selects step 3 in both lists, and writes the screen to the PNG named on the
command line. Run headless from the Python subproject:

    cd python
    A=$(realpath ../tasks/adhoc/role-and-label-colours-without-blue)
    make shell-exec PODMAN_RUN_FLAGS="--cgroups=disabled -v $A:/adhoc:z" \\
        SCRIPT=/adhoc/run_shoot.sh
"""

# ruff: noqa: T201

import sys
import time

import wx

from hanoigame.hanoigui import HanoiFrame
from hanoigame.recipe import Recipe

# Answer every modal dialog at once, so nothing waits for a click.
wx.Dialog.ShowModal = lambda self: wx.ID_OK  # type: ignore[method-assign]


def settle() -> None:
    """Let GTK draw."""
    end: float = time.monotonic() + 0.5
    while time.monotonic() < end:
        wx.SafeYield()
        wx.MilliSleep(20)


app: wx.App = wx.App()
frame: HanoiFrame = HanoiFrame()
frame.Show()
frame.registry.save(Recipe("a", 2, ((1, 2), (1, 3), (2, 3)), 1, 3))
frame.registry.save(Recipe("b", 2, ((1, 3), (1, 2), (3, 2)), 1, 2))
frame._show_compare_dialog("a", "b")
settle()
dialog: wx.Dialog = frame._compare_dlg
lists: list[wx.html.SimpleHtmlListBox] = [
    child
    for child in dialog.GetChildren()
    if isinstance(child, wx.html.SimpleHtmlListBox)
]
for listbox in lists:
    listbox.SetSelection(2)
    listbox.Refresh()
dialog.Raise()
settle()
rect: wx.Rect = dialog.GetScreenRect()
screen: wx.ScreenDC = wx.ScreenDC()
bitmap: wx.Bitmap = wx.Bitmap(rect.width, rect.height)
memory: wx.MemoryDC = wx.MemoryDC(bitmap)
memory.Blit(0, 0, rect.width, rect.height, screen, rect.x, rect.y)
memory.SelectObject(wx.NullBitmap)
bitmap.SaveFile(sys.argv[1], wx.BITMAP_TYPE_PNG)
print("wrote", sys.argv[1], rect.width, rect.height)
frame.Destroy()
