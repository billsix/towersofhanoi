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

"""Board renderers for the wxPython front-end.

Two strategies behind a common interface:

- TextBoardRenderer wraps the original wx.TextCtrl rendering, using
  `presenter.render()` so the GUI's text view stays in lock-step with
  CLI and curses output.
- GraphicsBoardRenderer paints the board directly with
  wx.GraphicsContext — rounded-rect pegs and gradient discs, antialiased,
  no SVG assets.

A future renderer (OpenGL is the next planned subclass) just implements
`widget()` + `update()`; the frame's `_swap_renderer()` handles the
rest.
"""

from abc import ABC, abstractmethod
from collections.abc import Callable

import wx

from . import presenter
from .hanoimodel import HanoiGame
from .presenter import Labelling, change_labels_on_pegs


class BoardRenderer(ABC):
    """Strategy interface. HanoiFrame owns one renderer at a time and
    swaps subclasses via View → Board Style."""

    def __init__(self, parent: wx.Window) -> None:
        """Create a renderer hosted in `parent`.

        Declares the constructor contract every renderer shares (each
        subclass builds its own widget in `parent`), so `HanoiFrame` can
        construct any `type[BoardRenderer]` with a parent window.

        Args:
            parent: The wx window that will host this renderer's widget.
        """

    @abstractmethod
    def widget(self) -> wx.Window:
        """The wx.Window to insert into the layout slot. Owned by the
        renderer; destroyed when the renderer is discarded."""

    @abstractmethod
    def update(self, game: HanoiGame, labelling: Labelling) -> None:
        """Re-render after game state or labelling changes."""


class TextBoardRenderer(BoardRenderer):
    """ASCII view via wx.TextCtrl + presenter.render. Identical output to
    CLI and curses; the only frontend-shared option."""

    def __init__(self, parent: wx.Window) -> None:
        """Create the monospaced, read-only text control.

        Args:
            parent: The wx window to host the text control.
        """
        self._text = wx.TextCtrl(
            parent,
            style=wx.TE_MULTILINE | wx.TE_READONLY | wx.HSCROLL,
        )
        self._text.SetFont(
            wx.Font(
                12,
                wx.FONTFAMILY_TELETYPE,
                wx.FONTSTYLE_NORMAL,
                wx.FONTWEIGHT_NORMAL,
            )
        )
        self._text.Bind(wx.EVT_SIZE, self._on_size)
        self._game: HanoiGame | None = None
        self._labelling: Labelling | None = None

    def widget(self) -> wx.Window:
        """Return the read-only text control this renderer draws into."""
        return self._text

    def update(self, game: HanoiGame, labelling: Labelling) -> None:
        """Store the new game/labelling and redraw the text view."""
        self._game = game
        self._labelling = labelling
        self._redraw()

    def _on_size(self, evt: wx.SizeEvent) -> None:
        """Re-centre the board when the control is resized."""
        evt.Skip()
        if self._game is not None:
            self._redraw()

    def _redraw(self) -> None:
        """Render the board centred in the current control size."""
        if self._game is None or self._labelling is None:
            self._text.SetValue("")
            return
        lines: list[str] = presenter.render(self._game, self._labelling)
        if not lines:
            self._text.SetValue("")
            return
        panel_w_px: int
        panel_h_px: int
        panel_w_px, panel_h_px = self._text.GetSize()
        char_w: int = max(1, self._text.GetCharWidth())
        line_h: int = max(1, self._text.GetCharHeight())
        visible_cols: int = max(1, panel_w_px // char_w)
        visible_rows: int = max(1, panel_h_px // line_h)
        line_width: int = len(lines[0])
        h_pad: int = max(0, (visible_cols - line_width) // 2)
        centred: list[str] = [(" " * h_pad + line) for line in lines]
        # -1 of slack so the bottom line isn't sitting under the scrollbar.
        v_pad: int = max(0, visible_rows - len(centred) - 1)
        self._text.SetValue("\n" * v_pad + "\n".join(centred))


# Label badge colours (the small numbered circles below each peg) follow
# the *label* (feature-spec §3): green, orange, purple, darker shades of the
# Okabe-Ito colour-blind-safe set, with no blue, so they stay readable on a
# light or dark list, on a selected row and on the board. Comparisons colour
# the roles I, T, G with the same three. Discs do NOT follow the label; see
# `_DISC_COLOURS` below.
LABEL_COLOURS: list[wx.Colour] = [
    wx.Colour(0, 134, 98),
    wx.Colour(173, 119, 0),
    wx.Colour(163, 97, 134),
]
# The background and text of a selected row in a coloured list: pale and
# dark, in place of the theme's highlight, on which no label colour reads.
SELECTED_ROW_BACKGROUND: wx.Colour = wx.Colour(228, 228, 228)
SELECTED_ROW_TEXT: wx.Colour = wx.Colour(0, 0, 0)

# Disc colour follows disc *size* (identity), not the peg it sits on, so
# moving a disc never changes its appearance. Ten colours so a 10-disc
# game stays readable; cycles harmlessly past that.
_DISC_COLOURS: list[wx.Colour] = [
    wx.Colour(232, 80, 80),
    wx.Colour(232, 145, 70),
    wx.Colour(235, 200, 75),
    wx.Colour(170, 210, 80),
    wx.Colour(85, 195, 130),
    wx.Colour(75, 170, 220),
    wx.Colour(100, 130, 220),
    wx.Colour(160, 110, 220),
    wx.Colour(220, 110, 200),
    wx.Colour(185, 145, 110),
]

_REFERENCE_LABEL_COLOUR: wx.Colour = wx.Colour(170, 178, 195)

_BG_TOP: wx.Colour = wx.Colour(45, 52, 68)
_BG_BOTTOM: wx.Colour = wx.Colour(20, 26, 38)
_PEG_LIGHT: wx.Colour = wx.Colour(200, 162, 110)
_PEG_DARK: wx.Colour = wx.Colour(120, 86, 50)
_BASE_FILL: wx.Colour = wx.Colour(150, 110, 70)
_BASE_EDGE: wx.Colour = wx.Colour(90, 64, 38)
_SHADOW: wx.Colour = wx.Colour(0, 0, 0, 90)


class GraphicsBoardRenderer(BoardRenderer):
    """Procedurally-drawn 2D board. wx.Panel + EVT_PAINT + GraphicsContext;
    no SVG assets — discs and pegs are rounded rectangles with linear
    gradients, plus a manual shadow per disc."""

    def __init__(self, parent: wx.Window) -> None:
        """Create the paint panel and bind its paint/resize events.

        Args:
            parent: The wx window to host the board panel.
        """
        self._panel = wx.Panel(parent)
        self._panel.SetBackgroundStyle(wx.BG_STYLE_PAINT)
        self._panel.Bind(wx.EVT_PAINT, self._on_paint)
        self._panel.Bind(wx.EVT_SIZE, self._on_size)
        self._game: HanoiGame | None = None
        self._labelling: Labelling | None = None
        # Drag-and-drop: pick up a peg's top disc and drop it on another peg.
        # The move dispatches through the shared engine via `_move_callback`;
        # the frame's keyboard move is the mouse-free path.
        self._move_callback: Callable[[int, int], None] | None = None
        self._interactive: bool = True
        self._drag_src: int | None = None
        self._drag_size: int = 0
        self._drag_pos: tuple[float, float] = (0.0, 0.0)
        # Board geometry from the last paint, for mouse hit-testing.
        self._centres: list[float] = []
        self._base_y: float = 0.0
        self._disc_h: float = 0.0
        self._max_disc_w: float = 0.0
        self._n: int = 0
        self._panel.Bind(wx.EVT_LEFT_DOWN, self._on_left_down)
        self._panel.Bind(wx.EVT_MOTION, self._on_motion)
        self._panel.Bind(wx.EVT_LEFT_UP, self._on_left_up)
        self._panel.Bind(wx.EVT_MOUSE_CAPTURE_LOST, self._on_capture_lost)

    def widget(self) -> wx.Window:
        """Return the panel this renderer paints onto."""
        return self._panel

    # --- Drag-and-drop (spike) ----------------------------------------

    def set_move_callback(self, callback: Callable[[int, int], None]) -> None:
        """Register the drop handler: `callback(from_peg, to_peg)` with
        **physical** peg indices (0,1,2). The GUI converts to current labels
        and dispatches through the engine."""
        self._move_callback = callback

    def set_interactive(self, interactive: bool) -> None:
        """Enable/disable disc dragging (e.g. off once the game is won)."""
        self._interactive = interactive
        if not interactive:
            self._end_drag()

    def _peg_at(self, x: float) -> int:
        """The physical peg (0,1,2) whose centre is nearest `x` — forgiving
        drop targeting, the decided behaviour for the spike."""
        centres: list[float] = self._centres
        if not centres:
            return 0
        return min(range(len(centres)), key=lambda i: abs(x - centres[i]))

    def _end_drag(self) -> None:
        """Clear any in-progress drag and release the mouse capture."""
        self._drag_src = None
        if self._panel.HasCapture():
            self._panel.ReleaseMouse()

    def _on_left_down(self, evt: wx.MouseEvent) -> None:
        """Pick up the top disc of the peg under the cursor, if any."""
        if not self._interactive or self._game is None:
            evt.Skip()
            return
        peg: int = self._peg_at(float(evt.GetX()))
        stack: list[int] = self._game.towers[peg]
        if not stack:
            evt.Skip()
            return
        self._drag_src = peg
        self._drag_size = stack[-1]
        self._drag_pos = (float(evt.GetX()), float(evt.GetY()))
        if not self._panel.HasCapture():
            self._panel.CaptureMouse()
        self._panel.Refresh()

    def _on_motion(self, evt: wx.MouseEvent) -> None:
        """While dragging, move the picked-up disc with the cursor."""
        if self._drag_src is None:
            evt.Skip()
            return
        self._drag_pos = (float(evt.GetX()), float(evt.GetY()))
        self._panel.Refresh()

    def _on_left_up(self, evt: wx.MouseEvent) -> None:
        """Drop: dispatch a move to the nearest peg (if not the source)."""
        if self._drag_src is None:
            evt.Skip()
            return
        src: int = self._drag_src
        target: int = self._peg_at(float(evt.GetX()))
        self._end_drag()
        self._panel.Refresh()  # snap back to the true board state
        if target != src and self._move_callback is not None:
            self._move_callback(src, target)

    def _on_capture_lost(self, _evt: wx.MouseCaptureLostEvent) -> None:
        """Abandon the drag if the capture is lost (required by wx)."""
        self._drag_src = None
        self._panel.Refresh()

    def update(self, game: HanoiGame, labelling: Labelling) -> None:
        """Store the new game/labelling and request a repaint."""
        self._game = game
        self._labelling = labelling
        self._panel.Refresh()

    def _on_size(self, _evt: wx.SizeEvent) -> None:
        """Repaint on resize so the board rescales to the panel."""
        self._panel.Refresh()

    def _on_paint(self, _evt: wx.PaintEvent) -> None:
        """Paint the background, then the board if a game is loaded."""
        dc: wx.AutoBufferedPaintDC = wx.AutoBufferedPaintDC(self._panel)
        gc: wx.GraphicsContext = wx.GraphicsContext.Create(dc)
        if not gc:
            # Fall back to a flat background if GC creation fails.
            dc.SetBackground(wx.Brush(_BG_BOTTOM))
            dc.Clear()
            return
        self._paint_background(gc)
        if (
            self._game is not None
            and self._labelling is not None
            and self._game.num_disks > 0
        ):
            self._paint_game(gc, self._game, self._labelling)

    # --- Painting ------------------------------------------------------

    def _paint_background(self, gc: wx.GraphicsContext) -> None:
        """Fill the panel with the vertical background gradient."""
        w: int
        h: int
        w, h = self._panel.GetSize()
        bg: wx.GraphicsBrush = gc.CreateLinearGradientBrush(
            0,
            0,
            0,
            h,
            _BG_TOP,
            _BG_BOTTOM,
        )
        gc.SetBrush(bg)
        gc.SetPen(wx.TRANSPARENT_PEN)
        path: wx.GraphicsPath = gc.CreatePath()
        path.AddRectangle(0, 0, w, h)
        gc.DrawPath(path)

    def _paint_game(
        self,
        gc: wx.GraphicsContext,
        game: HanoiGame,
        labelling: Labelling,
    ) -> None:
        """Draw the base, pegs, discs, and label badges for `game`.

        Args:
            gc: The graphics context to draw into.
            game: The game whose towers are drawn.
            labelling: The active peg labelling, drawn as badges (with a
                default 1-2-3 reference row when it differs from default).
        """
        n: int = game.num_disks
        w: int
        h: int
        w, h = self._panel.GetSize()

        # When the user has relabelled, add a small default-1-2-3
        # reference row below the active labelling — same affordance the
        # text presenter uses (default_label_row).
        has_reference: bool = labelling != Labelling.ONE_TWO_THREE

        margin: int = 20
        label_band_h: int = 60 if has_reference else 36
        base_h: int = 14

        avail_w: int = max(80, w - 2 * margin)
        avail_h: int = max(80, h - 2 * margin - label_band_h - base_h)
        peg_zone_w: float = avail_w / 3

        disc_h: float = min(avail_h / max(n, 4) * 0.92, 30)
        max_disc_w: float = peg_zone_w * 0.92
        peg_w: float = max(8, max_disc_w * 0.07)
        peg_h: float = avail_h * 0.95

        base_y: int = h - margin - label_band_h - base_h
        peg_top_y: float = base_y - peg_h

        peg_centres: list[float] = [
            margin + peg_zone_w * (i + 0.5) for i in range(3)
        ]

        # Remember the geometry so the mouse handlers can hit-test pegs and
        # size the dragged disc (drag-and-drop spike).
        self._centres = peg_centres
        self._base_y = float(base_y)
        self._disc_h = disc_h
        self._max_disc_w = max_disc_w
        self._n = n

        # Base bar across the full width.
        self._draw_rounded_fill(
            gc,
            margin,
            base_y,
            w - 2 * margin,
            base_h,
            _BASE_FILL,
            _BASE_EDGE,
            radius=4,
        )

        # Pegs — vertical rounded rects with a left-to-right gradient so
        # they read as cylinders.
        cx: float
        for cx in peg_centres:
            peg_brush: wx.GraphicsBrush = gc.CreateLinearGradientBrush(
                cx - peg_w / 2,
                0,
                cx + peg_w / 2,
                0,
                _PEG_DARK,
                _PEG_LIGHT,
            )
            gc.SetBrush(peg_brush)
            gc.SetPen(wx.Pen(_PEG_DARK, 1))
            path: wx.GraphicsPath = gc.CreatePath()
            path.AddRoundedRectangle(
                cx - peg_w / 2,
                peg_top_y,
                peg_w,
                peg_h,
                peg_w / 2,
            )
            gc.DrawPath(path)

        # Discs — drawn bottom-up so shadows from upper discs sit on
        # top of the disc beneath them. Colour is by disc *size* so a
        # disc keeps its identity as it moves between pegs.
        p_idx: int
        peg: list[int]
        for p_idx, peg in enumerate(game.towers):
            cx = peg_centres[p_idx]
            stack_idx: int
            size: int
            for stack_idx, size in enumerate(peg):
                # The disc being dragged is drawn at the cursor, not on its peg.
                if self._drag_src == p_idx and stack_idx == len(peg) - 1:
                    continue
                disc_w: float = self._disc_width(size, n, max_disc_w)
                y: float = base_y - (stack_idx + 1) * disc_h * 1.04
                self._draw_disc(
                    gc,
                    cx,
                    y,
                    disc_w,
                    disc_h,
                    self._disc_colour(size),
                )

        # The disc currently being dragged follows the cursor.
        if self._drag_src is not None:
            drag_w: float = self._disc_width(self._drag_size, n, max_disc_w)
            dx: float
            dy: float
            dx, dy = self._drag_pos
            self._draw_disc(
                gc,
                dx,
                dy - disc_h / 2,
                drag_w,
                disc_h,
                self._disc_colour(self._drag_size),
            )

        # Active label badges — colour mirrors the curses peg colour for
        # this label, so the colour ↔ label binding stays legible across
        # frontends.
        active_label_y: float = (
            base_y + base_h + (18 if has_reference else label_band_h / 2)
        )
        badge_font: wx.Font = wx.Font(
            13,
            wx.FONTFAMILY_DEFAULT,
            wx.FONTSTYLE_NORMAL,
            wx.FONTWEIGHT_BOLD,
        )
        for p_idx, cx in enumerate(peg_centres):
            label: int = change_labels_on_pegs(labelling, p_idx)
            self._draw_label_badge(
                gc,
                cx,
                active_label_y,
                label + 1,
                LABEL_COLOURS[label],
                badge_font,
            )

        # Default 1-2-3 reference row, only when the active labelling
        # differs from default. Small, neutral; just a reminder that the
        # leftmost physical peg is still "peg 1" underneath.
        if has_reference:
            ref_y: float = active_label_y + 26
            ref_font: wx.Font = wx.Font(
                10,
                wx.FONTFAMILY_DEFAULT,
                wx.FONTSTYLE_NORMAL,
                wx.FONTWEIGHT_NORMAL,
            )
            gc.SetFont(ref_font, _REFERENCE_LABEL_COLOUR)
            for p_idx, cx in enumerate(peg_centres):
                text: str = str(p_idx + 1)
                extents: tuple[float, float, float, float] = gc.GetTextExtent(
                    text
                )
                tw: float
                th: float
                tw, th = extents[0], extents[1]
                gc.DrawText(text, cx - tw / 2, ref_y - th / 2)

    # --- Drawing helpers ----------------------------------------------

    @staticmethod
    def _disc_colour(size: int) -> wx.Colour:
        """Colour by disc size, so a disc keeps its colour as it moves."""
        return _DISC_COLOURS[(size - 1) % len(_DISC_COLOURS)]

    @staticmethod
    def _disc_width(size: int, n: int, max_w: float) -> float:
        """Linear interpolation so the smallest disc is always 1/3 the
        width of the largest — visible difference without being tiny."""
        if n <= 1:
            return max_w
        smallest = max_w / 3
        return smallest + (max_w - smallest) * (size - 1) / (n - 1)

    @staticmethod
    def _draw_rounded_fill(
        gc: wx.GraphicsContext,
        x: float,
        y: float,
        w: float,
        h: float,
        fill: wx.Colour,
        edge: wx.Colour,
        radius: float = 4,
    ) -> None:
        """Draw a filled, edged rounded rectangle (the base bar)."""
        gc.SetBrush(wx.Brush(fill))
        gc.SetPen(wx.Pen(edge, 1))
        path: wx.GraphicsPath = gc.CreatePath()
        path.AddRoundedRectangle(x, y, w, h, radius)
        gc.DrawPath(path)

    def _draw_disc(
        self,
        gc: wx.GraphicsContext,
        cx: float,
        y: float,
        w: float,
        h: float,
        colour: wx.Colour,
    ) -> None:
        """Draw one disc: a drop shadow, then a gradient rounded rect."""
        # Shadow first.
        gc.SetBrush(wx.Brush(_SHADOW))
        gc.SetPen(wx.TRANSPARENT_PEN)
        shadow_path: wx.GraphicsPath = gc.CreatePath()
        shadow_path.AddRoundedRectangle(cx - w / 2 + 2, y + 4, w, h, h / 3)
        gc.DrawPath(shadow_path)

        # Vertical light-to-dark gradient: top is brighter so the disc
        # reads as a 3D cylinder lit from above.
        light: wx.Colour = self._lighten(colour, 0.30)
        dark: wx.Colour = self._darken(colour, 0.22)
        brush: wx.GraphicsBrush = gc.CreateLinearGradientBrush(
            cx,
            y,
            cx,
            y + h,
            light,
            dark,
        )
        gc.SetBrush(brush)
        gc.SetPen(wx.Pen(self._darken(colour, 0.45), 1))
        path: wx.GraphicsPath = gc.CreatePath()
        path.AddRoundedRectangle(cx - w / 2, y, w, h, h / 3)
        gc.DrawPath(path)

    def _draw_label_badge(
        self,
        gc: wx.GraphicsContext,
        cx: float,
        cy: float,
        text_num: int,
        colour: wx.Colour,
        font: wx.Font,
    ) -> None:
        """Draw a coloured circular badge with a centred number."""
        r: int = 14
        gc.SetBrush(wx.Brush(_SHADOW))
        gc.SetPen(wx.TRANSPARENT_PEN)
        shadow_path: wx.GraphicsPath = gc.CreatePath()
        shadow_path.AddCircle(cx + 1, cy + 2, r)
        gc.DrawPath(shadow_path)

        gc.SetBrush(wx.Brush(colour))
        gc.SetPen(wx.Pen(self._darken(colour, 0.40), 1))
        path: wx.GraphicsPath = gc.CreatePath()
        path.AddCircle(cx, cy, r)
        gc.DrawPath(path)

        gc.SetFont(font, wx.WHITE)
        text: str = str(text_num)
        extents: tuple[float, float, float, float] = gc.GetTextExtent(text)
        tw: float
        th: float
        tw, th = extents[0], extents[1]
        gc.DrawText(text, cx - tw / 2, cy - th / 2)

    @staticmethod
    def _lighten(c: wx.Colour, amount: float) -> wx.Colour:
        """Blend `c` toward white by `amount` (0..1)."""
        return wx.Colour(
            int(c.Red() + (255 - c.Red()) * amount),
            int(c.Green() + (255 - c.Green()) * amount),
            int(c.Blue() + (255 - c.Blue()) * amount),
        )

    @staticmethod
    def _darken(c: wx.Colour, amount: float) -> wx.Colour:
        """Blend `c` toward black by `amount` (0..1)."""
        return wx.Colour(
            int(c.Red() * (1 - amount)),
            int(c.Green() * (1 - amount)),
            int(c.Blue() * (1 - amount)),
        )
