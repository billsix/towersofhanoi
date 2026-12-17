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

"""wxPython front-end for HanoiGame.

Organized around the learner's journey (feature-spec.md §3.5, Apple-HIG
progressive disclosure), in three tiers:

- **Tier 1 — always visible:** the board (text or 2D-graphics; moves by
  dragging a disc, or by typing the from- and to-peg numbers), an
  always-present goal line in the status bar, a dismissible "How to Play"
  panel (shown on first run, reopenable from the Help menu), and an
  always-visible move-history panel (every move this game in the default
  1-2-3 physical labels).
- **Tier 2 — unlocked at the first win (for the session):** the Relabel pegs
  menu and saving a recipe. Gated before then by disabling the menus ("dim,
  don't remove").
- **Tier 3 — in the Recipe menu, out of the workspace:** each saved recipe is a
  submenu that expands to View / Apply, plus the three-panel rebinding view.

New Game / disc count and board style live on the menu bar; per-action feedback
and the moves counter live on the two-field status bar. Same
`engine.GameSession` dispatcher as the CLI and curses, so behaviour stays
consistent across all front-ends.

The redesign is programmatic (recipe sidebar hidden, Recipe/View menu items and
the history/goal/how-to panels built in Python) so the shared `ui/hanoi.xrc` —
also loaded by the C++ and Rust wx front-ends — is untouched in this oracle
phase; fanning the flow out to the other UIs (and settling the shared XRC form)
is a separate task.
"""

import html
import importlib.resources
from collections.abc import Callable, Sequence

import wx
import wx.html
import wx.xrc

from .board_renderers import (
    LABEL_COLOURS,
    SELECTED_ROW_BACKGROUND,
    SELECTED_ROW_TEXT,
    BoardRenderer,
    GraphicsBoardRenderer,
    TextBoardRenderer,
)
from .commands import ApplyCmd, MoveCmd, RelabelCmd, ShowCmd
from .engine import DispatchResult, GameSession
from .hanoimodel import HanoiGame
from .presenter import (
    HOWTO_TEXT,
    Labelling,
    change_labels_on_pegs,
    format_goal,
    format_move_tally,
    format_win_celebration,
    start_goal_error,
)
from .recipe import (
    REBINDING_HEADING,
    ROLE_LEGEND,
    Comparison,
    Recipe,
    RecipeRegistry,
    Segment,
    binding_rows,
    compare,
    comparison_heading,
    comparison_list_segments,
    comparison_summary,
    rebinding,
    rebinding_rows,
    rebound_moves,
    renamed_step_segments,
    renaming_rows,
)

MAX_DISKS: int = 10
# The frame's client area at start (the window less its title bar, menu bar
# and borders), widened to the layout's minimum if that is larger.
INITIAL_CLIENT_SIZE: wx.Size = wx.Size(1100, 600)
DEFAULT_DISKS: int = 3

ALL_RELABEL_PERMUTATIONS: tuple[tuple[int, int, int], ...] = (
    (1, 2, 3),
    (1, 3, 2),
    (2, 1, 3),
    (2, 3, 1),
    (3, 1, 2),
    (3, 2, 1),
)

# Config (wx.Config) key: show the How-to-Play panel on launch. Set False by
# the panel's "Don't show this again" checkbox; re-shown any time from Help.
CONFIG_SHOW_HOWTO: str = "show_howto_on_start"

_DISC_FILL: wx.Colour = wx.Colour(210, 210, 215)
_DISC_EDGE: wx.Colour = wx.Colour(30, 30, 40)
_OK_ACCENT: wx.Colour = wx.Colour(40, 150, 60)
_NO_ACCENT: wx.Colour = wx.Colour(200, 55, 55)


class ColouredHtmlListBox(wx.html.SimpleHtmlListBox):
    """An HTML list box whose selected row stays readable in label colours.

    The theme's highlight (blue on most desktops) hides the label colours, so
    the selected row is drawn on a pale background with dark plain text
    instead; the coloured peg numbers keep their colours.
    """

    def __init__(self, parent: wx.Window) -> None:
        """Make the list box under `parent`, with the pale selection.

        Args:
            parent: The parent window.
        """
        super().__init__(parent)
        self.SetSelectionBackground(SELECTED_ROW_BACKGROUND)

    def GetSelectedTextColour(self, colFg: wx.Colour) -> wx.Colour:  # noqa: N802, N803
        """The colour of a piece of text on the selected row.

        wx asks for each piece of the row with that piece's own colour: a
        label colour stays, and plain text turns dark. wx calls this override
        by its own name (`wxHtmlListBox`), so the name and parameter keep
        wx's spelling.

        Args:
            colFg: The colour the text would have unselected.

        Returns:
            `colFg` when it is a label colour, else the dark text colour.
        """
        return colFg if colFg in LABEL_COLOURS else SELECTED_ROW_TEXT


def segments_html(segments: Sequence[Segment], colours: Sequence[str]) -> str:
    """A list row of coloured segments as HTML, in a fixed-width font.

    A segment with colour label 0 is plain text; one with label `n` is bold,
    in `colours[n - 1]`. An empty row is a non-breaking space, so it keeps the
    height of a line.

    Args:
        segments: The row's ``(text, colour label)`` pieces.
        colours: The HTML colours of labels 1, 2 and 3.

    Returns:
        The row's HTML.

    Examples:
        >>> segments_html([("1: ", 0), ("2", 1), (" -> ", 0), ("<", 0)],
        ...               ["#0000ff", "#ffff00", "#ff0000"])
        '<tt>1: <b><font color="#0000ff">2</font></b> -&gt; &lt;</tt>'
        >>> segments_html([], ["#0000ff", "#ffff00", "#ff0000"])
        '<tt>&nbsp;</tt>'
    """
    pieces: list[str] = [
        html.escape(text, quote=False)
        if label == 0
        else f'<b><font color="{colours[label - 1]}">'
        f"{html.escape(text, quote=False)}</font></b>"
        for text, label in segments
    ]
    return f"<tt>{''.join(pieces) or '&nbsp;'}</tt>"


def history_header_text(count: int, optimal: int) -> str:
    """The move-history panel's count line.

    >>> history_header_text(1, 7)
    '1 move · optimal 7 (default 1-2-3 labels)'
    >>> history_header_text(2, 7)
    '2 moves · optimal 7 (default 1-2-3 labels)'
    """
    noun: str = "move" if count == 1 else "moves"
    return f"{count} {noun} · optimal {optimal} (default 1-2-3 labels)"


class _LegalMoveDiagram(wx.Panel):
    """A small figure teaching the one rule: a smaller disc may rest on a
    larger one (left, allowed); a larger disc may never rest on a smaller one
    (right, forbidden). It illustrates the *rule*, not a screenshot of the app
    — the live board is the app's own best picture (Apple-HIG active
    assistance: teach the thing, point at the real object)."""

    def __init__(self, parent: wx.Window) -> None:
        """Build a fixed-size drawing panel and bind its paint handler."""
        super().__init__(parent, size=wx.Size(300, 108))
        self.SetMinSize(wx.Size(300, 108))
        self.Bind(wx.EVT_PAINT, self._on_paint)

    def _on_paint(self, _evt: wx.PaintEvent) -> None:
        """Draw the allowed example (left half) and forbidden one (right)."""
        dc: wx.PaintDC = wx.PaintDC(self)
        gc: wx.GraphicsContext | None = wx.GraphicsContext.Create(dc)
        if gc is None:
            return
        width: int = self.GetClientSize().width
        half: float = width / 2.0
        self._draw_example(gc, 0.0, half, legal=True)
        self._draw_example(gc, half, half, legal=False)

    def _draw_example(
        self,
        gc: wx.GraphicsContext,
        x0: float,
        width: float,
        *,
        legal: bool,
    ) -> None:
        """Draw one two-disc stack centred in [x0, x0+width]: wide-under-narrow
        when `legal`, else narrow-under-wide struck through, with a caption."""
        cx: float = x0 + width / 2.0
        disc_h: float = 16.0
        top_y: float = 42.0
        big_w: float = 78.0
        small_w: float = 42.0
        bottom_w: float = big_w if legal else small_w
        upper_w: float = small_w if legal else big_w
        accent: wx.Colour = _OK_ACCENT if legal else _NO_ACCENT

        gc.SetPen(wx.Pen(_DISC_EDGE, 1))
        gc.SetBrush(wx.Brush(_DISC_FILL))
        w: float
        y: float
        for w, y in ((bottom_w, top_y + disc_h), (upper_w, top_y)):
            gc.DrawRoundedRectangle(cx - w / 2.0, y, w, disc_h, 4.0)

        if not legal:
            gc.SetPen(wx.Pen(accent, 3))
            gc.StrokeLine(
                cx - big_w / 2.0,
                top_y - 4.0,
                cx + big_w / 2.0,
                top_y + disc_h + 4.0,
            )

        caption: str = (
            "✓  smaller on larger" if legal else "✗  larger on smaller"
        )
        gc.SetFont(gc.CreateFont(self.GetFont(), accent))
        text_w: float
        text_w, _th, _d, _e = gc.GetFullTextExtent(caption)
        gc.DrawText(caption, cx - text_w / 2.0, 84.0)


class HanoiFrame(wx.Frame):
    """The main application window: board, controls, menu, and status bar.

    Owns the cross-game `RecipeRegistry` and the current `GameSession`, and
    swaps between the text and graphics board renderers on demand.
    """

    def __init__(self) -> None:
        """Build the menu bar, status bar, panel, and start a default game."""
        super().__init__(None, title="Towers of Hanoi")
        self.registry = RecipeRegistry()
        # Assigned by `_new_game`, which __init__ calls below before the frame
        # is ever shown, so every handler sees a live session — hence the
        # attribute is declared non-Optional.
        self.session: GameSession
        self.disc_count_value = DEFAULT_DISKS
        self.start_peg_value: int = 0  # 0-indexed; peg 1
        self.goal_peg_value: int = 2  # 0-indexed; peg 3
        # The keyboard move (ui-design-principles ruling 7): the from-peg
        # label typed first, waiting for the to-peg label; None when idle.
        self._pending_from: int | None = None
        # Tier-2 gating (feature-spec §3.5): relabel + recipes unlock at the
        # first win and stay unlocked for the rest of the session.
        self._won_once: bool = False
        # Win pop-up lines held while a rebinding dialog opened by the winning
        # move/apply is still up; shown when it closes (None: nothing held).
        self._pending_win_lines: list[str] | None = None
        # Save-on-discard (feature-spec §4.9; the win-celebration UX doc):
        # whether the current won solution was already saved, and whether it was
        # reached by replaying a recipe (then there is nothing new to save).
        # Both reset per game in `_new_game`.
        self._solution_saved: bool = False
        self._won_via_apply: bool = False
        # The always-visible Tier-1 move-history panel, built in `_build_ui`.
        self._history_panel: wx.Panel | None = None
        self._history_list: wx.ListBox | None = None
        self._history_header: wx.StaticText | None = None
        self._history_back: wx.Button | None = None
        # History review (clicking a history row): how many moves the board is
        # showing, or None for the live game. While set, the board and dragging
        # show the state after that many moves, and a
        # move first asks to delete the later moves (`_confirm_leave_review`).
        self._review_count: int | None = None
        # Tier-1 onboarding: the goal line lives in the status bar (set by
        # `_update_goal`); "How to Play" is a centered modal dialog
        # (`_show_howto_dialog`), shown once on first run and reopenable from
        # the Help menu.
        self._config: wx.ConfigBase = wx.ConfigBase.Get()
        # Menu-bar positions of the Tier-2 menus `_refresh` enables/disables.
        self._relabel_menu_pos: int = -1
        self._recipe_menu_pos: int = -1
        # Saved-recipe names currently reflected in the Recipe menu, so
        # `_refresh` rebuilds its submenus only when the set actually changed.
        self._recipe_menu_names: list[str] = []
        # The open Compare Recipes dialog, kept for the headless smoke test.
        self._compare_dlg: wx.Dialog | None = None
        self._compare_view: (
            tuple[
                list[wx.StaticText],
                list[wx.html.SimpleHtmlListBox],
                wx.TextCtrl,
                wx.StaticText,
            ]
            | None
        ) = None
        self._compare_bindings: list[wx.StaticText] = []
        self._build_menu_bar()
        self.CreateStatusBar(2)
        # Field 0 = the persistent goal line; field 1 is fixed-width for the
        # moves counter at the right. Action results go to the feedback line
        # under the board instead (ui-design-principles ruling 8).
        self.SetStatusWidths([-1, 140])
        self._build_ui()
        self._new_game(DEFAULT_DISKS)
        # Show the first-run How-to-Play dialog after the frame is up and the
        # event loop is running (CallAfter defers past Show()), so the modal is
        # centered over a painted window.
        wx.CallAfter(self._maybe_show_howto)

    # --- UI construction --------------------------------------------------

    def _load_hanoi_xrc(self) -> wx.xrc.XmlResource:
        """Load hanoi.xrc into the global XmlResource exactly once, and return
        it. Both the menu bar and the panel are defined there; loading the file
        twice would duplicate XRC ids, so this is guarded and shared."""
        res: wx.xrc.XmlResource = wx.xrc.XmlResource.Get()
        if not getattr(self, "_xrc_loaded", False):
            with importlib.resources.as_file(
                importlib.resources.files("hanoigame").joinpath("hanoi.xrc")
            ) as xrc_path:
                res.Load(str(xrc_path))
            self._xrc_loaded = True
        return res

    def _build_menu_bar(self) -> None:
        """Load the menu bar from XRC and bind every item by XRCID."""
        # The menu-bar STRUCTURE (menus, items, accelerators, radio groups)
        # lives in hanoi.xrc; here we only load it, bind each item by XRCID,
        # and cache the few MenuItems _refresh() toggles (the relabel radios
        # and the board-style radios).
        res: wx.xrc.XmlResource = self._load_hanoi_xrc()
        menubar: wx.MenuBar = res.LoadMenuBar("main_menubar")
        self.SetMenuBar(menubar)

        xrcid: Callable[..., int] = wx.xrc.XRCID
        self.Bind(wx.EVT_MENU, self._on_new_game_prompt, id=xrcid("wxID_NEW"))
        self.Bind(
            wx.EVT_MENU,
            self._on_new_game_same,
            id=xrcid("game_new_same"),
        )
        self.Bind(wx.EVT_MENU, lambda _e: self.Close(), id=xrcid("wxID_EXIT"))
        self.Bind(wx.EVT_MENU, self._on_about, id=xrcid("wxID_ABOUT"))
        self.Bind(
            wx.EVT_MENU,
            lambda _e: self._swap_renderer(TextBoardRenderer),
            id=xrcid("style_text"),
        )
        self.Bind(
            wx.EVT_MENU,
            lambda _e: self._swap_renderer(GraphicsBoardRenderer),
            id=xrcid("style_graphics"),
        )
        self.style_text_item = menubar.FindItemById(xrcid("style_text"))
        self.style_graphics_item = menubar.FindItemById(xrcid("style_graphics"))

        # Relabel: one NORMAL menu item per permutation (not radio — see the XRC
        # comment on why). Fetch each MenuItem and its base label (so _refresh
        # can mark the active one), and bind it to the handler.
        self.relabel_menu_items: dict[tuple[int, int, int], wx.MenuItem] = {}
        self.relabel_base_labels: dict[tuple[int, int, int], str] = {}
        labels: tuple[int, int, int]
        for labels in ALL_RELABEL_PERMUTATIONS:
            item_id: int = xrcid(f"relabel_{labels[0]}_{labels[1]}_{labels[2]}")
            item: wx.MenuItem = menubar.FindItemById(item_id)
            self.relabel_menu_items[labels] = item
            self.relabel_base_labels[labels] = item.GetItemLabel()
            self.Bind(
                wx.EVT_MENU,
                lambda _evt, lab=labels: self._on_relabel_menu(lab),
                id=item_id,
            )

        # Recipe menu (Tier 3, feature-spec §3.5) — recipes live here, not in
        # the main workspace. "Save Current Solution" (Ctrl+S) is the fixed
        # head; below a separator, `_rebuild_recipe_menu` lists each SAVED
        # recipe as a submenu expanding to View / Apply, so the user points at
        # the recipe itself rather than an abstract "Apply…/Show…/List…" verb
        # that then pops a chooser (tasks/recipe-menu-direct-recipes.md). Built
        # programmatically so the shared ui/hanoi.xrc (also loaded by the
        # C++/Rust wx front-ends) is untouched this phase.
        self._recipe_menu: wx.Menu = wx.Menu()
        self._recipe_save_item: wx.MenuItem = self._recipe_menu.Append(
            wx.ID_ANY,
            "&Save Current Solution\tCtrl+S",
            "Save the just-won solution as a reusable recipe",
        )
        self._recipe_compare_item: wx.MenuItem = self._recipe_menu.Append(
            wx.ID_ANY,
            "&Compare Recipes…",
            "Set two saved recipes side by side, with the peg renaming",
        )
        self._recipe_menu.AppendSeparator()
        # Insert Recipe after Relabel: Game, Relabel, Recipe, View, Help.
        self._relabel_menu_pos = menubar.FindMenu("Relabel pegs")
        self._recipe_menu_pos = self._relabel_menu_pos + 1
        menubar.Insert(self._recipe_menu_pos, self._recipe_menu, "&Recipe")
        self.Bind(wx.EVT_MENU, self._on_save, id=self._recipe_save_item.GetId())
        self.Bind(
            wx.EVT_MENU,
            lambda _e: self._show_compare_dialog(),
            id=self._recipe_compare_item.GetId(),
        )
        self._rebuild_recipe_menu()

        # View menu: add the always-visible move-history toggle to the existing
        # (XRC) View menu. (How-to-Play is a dialog now, not a toggled panel, so
        # it lives only on the Help menu below.)
        view_pos: int = menubar.FindMenu("View")
        view_menu: wx.Menu = menubar.GetMenu(view_pos)
        view_menu.AppendSeparator()
        self._history_toggle: wx.MenuItem = view_menu.AppendCheckItem(
            wx.ID_ANY,
            "Move &history\tCtrl+H",
            "Show the running list of moves in default 1-2-3 labels",
        )
        self._history_toggle.Check(True)
        self.Bind(
            wx.EVT_MENU,
            self._on_toggle_history,
            id=self._history_toggle.GetId(),
        )

        # Help → How to Play: reopen the Tier-1 onboarding dialog at any time
        # (recognition over recall — the learner never has to remember how to
        # summon it). Added programmatically so the shared ui/hanoi.xrc Help
        # menu (also used by the C++/Rust wx front-ends) is untouched here.
        help_pos: int = menubar.FindMenu("Help")
        if help_pos >= 0:
            help_menu: wx.Menu = menubar.GetMenu(help_pos)
            self._help_howto_item: wx.MenuItem = help_menu.Insert(
                0,
                wx.ID_ANY,
                "How to &Play",
                "Show the goal and the rules of the game",
            )
            help_menu.InsertSeparator(1)
            self.Bind(
                wx.EVT_MENU,
                self._on_help_howto,
                id=self._help_howto_item.GetId(),
            )

    def _build_ui(self) -> None:
        """Lay out the window: the XRC board panel (recipe sidebar hidden),
        wrapped with the Tier-1 onboarding (goal + How to play) above it and the
        always-visible move-history panel to its right."""
        res: wx.xrc.XmlResource = self._load_hanoi_xrc()
        self.panel = res.LoadPanel(self, "HanoiPanel")

        # Named controls from the XRC panel.
        self.board_slot = wx.xrc.XRCCTRL(self, "board_slot")
        self.move_hint: wx.StaticText = wx.xrc.XRCCTRL(self, "move_hint")
        self.feedback: wx.StaticText = wx.xrc.XRCCTRL(self, "feedback")
        # Type the from-peg number, then the to-peg number, to move without
        # the mouse (the frame sees the keys before any child control).
        self.Bind(wx.EVT_CHAR_HOOK, self._on_key)

        # Tier 3: hide the in-panel recipe sidebar — recipes move to the Recipe
        # menu (feature-spec §3.5). The shared XRC still defines these controls
        # for the other wx front-ends, so we only hide them here.
        self._hide_recipe_sidebar()

        # board_slot holds whichever BoardRenderer is active. Graphics is the
        # default — text view remains under View → Board Style for parity with
        # the CLI / curses output.
        self.board_slot.SetSizer(wx.BoxSizer(wx.VERTICAL))
        self.board_renderer: BoardRenderer = GraphicsBoardRenderer(
            self.board_slot
        )
        self.board_slot.GetSizer().Add(
            self.board_renderer.widget(),
            proportion=1,
            flag=wx.EXPAND,
        )
        self.style_graphics_item.Check(True)
        self._wire_board_interaction()

        # Frame layout: [board panel | history panel]. (How-to-Play is a
        # centered modal dialog now, shown on first run from __init__ and
        # reopenable from Help — not an inline panel pinned above the board.)
        self._history_panel = self._build_history_panel()
        row: wx.BoxSizer = wx.BoxSizer(wx.HORIZONTAL)
        row.Add(self.panel, proportion=1, flag=wx.EXPAND)
        row.Add(
            self._history_panel,
            proportion=0,
            flag=wx.EXPAND | wx.TOP | wx.BOTTOM | wx.RIGHT,
            border=6,
        )
        frame_sizer: wx.BoxSizer = wx.BoxSizer(wx.VERTICAL)
        frame_sizer.Add(row, proportion=1, flag=wx.EXPAND)
        self.SetSizer(frame_sizer)
        # Size the client area, never the whole frame: on Wayland the title
        # bar is drawn by GTK and wx learns its size only after the frame is
        # mapped, so a frame size given up front is corrected after the first
        # moves and the board visibly shrinks. The client area is at least
        # the layout's minimum, which on Wayland exceeds the default width.
        minimum: wx.Size = frame_sizer.GetMinSize()
        self.SetMinClientSize(minimum)
        self.SetClientSize(
            wx.Size(
                max(INITIAL_CLIENT_SIZE.width, minimum.width),
                max(INITIAL_CLIENT_SIZE.height, minimum.height),
            )
        )
        self.Center()

    def _hide_recipe_sidebar(self) -> None:
        """Collapse the XRC panel's right-hand recipe sidebar (list + buttons);
        recipes move to the Recipe menu. The widgets stay defined in the shared
        XRC for the other wx UIs, so here we only hide the whole Recipes box."""
        recipe_list: wx.Window = wx.xrc.XRCCTRL(self, "recipe_list")
        box_sizer: wx.Sizer | None = recipe_list.GetContainingSizer()
        if box_sizer is None:
            return
        if isinstance(box_sizer, wx.StaticBoxSizer):
            box_sizer.GetStaticBox().Hide()
        top: wx.Sizer | None = self.panel.GetSizer()
        if top is None:
            return
        row_item: wx.SizerItem | None = top.GetItem(0)
        row: wx.Sizer | None = row_item.GetSizer() if row_item else None
        if row is not None:
            row.Hide(box_sizer, recursive=True)
        self.panel.Layout()

    def _maybe_show_howto(self) -> None:
        """Show the How-to-Play dialog on launch unless the user chose 'don't
        show again'. Called via `wx.CallAfter` from `__init__`."""
        if self._config.ReadBool(CONFIG_SHOW_HOWTO, True):
            self._show_howto_dialog()

    def _show_howto_dialog(self) -> None:
        """Show the 'How to Play' onboarding as a centered modal dialog: a
        heading, the rules text, a small legal/illegal-move diagram, a 'Don't
        show this again' checkbox, and a 'Got it' button. Shown once on first
        run and reopenable from Help → How to Play; the goal itself lives in the
        status bar (feature-spec §3.5 onboarding; ui-design-principles ruling 4
        — a centered dialog, not an inline panel)."""
        dlg: wx.Dialog = wx.Dialog(
            self,
            title="How to Play",
            style=wx.DEFAULT_DIALOG_STYLE,
        )
        heading: wx.StaticText = wx.StaticText(dlg, label="How to Play")
        heading_font: wx.Font = heading.GetFont()
        heading_font.MakeBold()
        heading_font.SetPointSize(heading_font.GetPointSize() + 2)
        heading.SetFont(heading_font)

        body: wx.StaticText = wx.StaticText(dlg, label=HOWTO_TEXT)
        diagram: _LegalMoveDiagram = _LegalMoveDiagram(dlg)

        dont_show: wx.CheckBox = wx.CheckBox(dlg, label="Don't show this again")
        dont_show.SetValue(not self._config.ReadBool(CONFIG_SHOW_HOWTO, True))
        # 'Got it' uses wx.ID_OK so it closes the modal.
        got_it: wx.Button = wx.Button(dlg, wx.ID_OK, "Got it")

        text_col: wx.BoxSizer = wx.BoxSizer(wx.VERTICAL)
        text_col.Add(heading, proportion=0, flag=wx.BOTTOM, border=6)
        text_col.Add(body, proportion=0)
        top_row: wx.BoxSizer = wx.BoxSizer(wx.HORIZONTAL)
        top_row.Add(
            text_col,
            proportion=1,
            flag=wx.EXPAND | wx.RIGHT,
            border=12,
        )
        top_row.Add(diagram, proportion=0, flag=wx.ALIGN_CENTER_VERTICAL)

        foot_row: wx.BoxSizer = wx.BoxSizer(wx.HORIZONTAL)
        foot_row.Add(dont_show, proportion=0, flag=wx.ALIGN_CENTER_VERTICAL)
        foot_row.AddStretchSpacer()
        foot_row.Add(got_it, proportion=0)

        dlg_sizer: wx.BoxSizer = wx.BoxSizer(wx.VERTICAL)
        dlg_sizer.Add(top_row, proportion=0, flag=wx.EXPAND | wx.ALL, border=12)
        dlg_sizer.Add(
            foot_row,
            proportion=0,
            flag=wx.EXPAND | wx.LEFT | wx.RIGHT | wx.BOTTOM,
            border=12,
        )
        dlg.SetSizerAndFit(dlg_sizer)
        dlg.Center()
        dlg.ShowModal()
        # Persist the 'don't show again' choice after the dialog closes.
        self._config.WriteBool(CONFIG_SHOW_HOWTO, not dont_show.GetValue())
        self._config.Flush()
        dlg.Destroy()

    def _build_history_panel(self) -> wx.Panel:
        """Tier-1 always-visible move history: every move this game in the
        default 1-2-3 (physical) labels, with a live count vs the optimal
        2^N-1. Populated by `_update_history` from `recorder.default_moves`."""
        panel: wx.Panel = wx.Panel(self)
        mono: wx.Font = wx.Font(
            12,
            wx.FONTFAMILY_TELETYPE,
            wx.FONTSTYLE_NORMAL,
            wx.FONTWEIGHT_NORMAL,
        )
        title: wx.StaticText = wx.StaticText(panel, label="Move history")
        title_font: wx.Font = title.GetFont()
        title_font.MakeBold()
        title.SetFont(title_font)
        # The header's width is fixed at the widest it can get (a four-digit
        # count at the largest disc count) and longer text is ellipsized, so
        # the panel, and the board beside it, keep their size while the count
        # changes ("1 move" is narrower than "0 moves").
        self._history_header = wx.StaticText(
            panel,
            label="",
            style=wx.ST_NO_AUTORESIZE | wx.ST_ELLIPSIZE_END,
        )
        self._history_header.SetMinSize(
            wx.Size(
                self._history_header.GetTextExtent(
                    history_header_text(9999, 2**MAX_DISKS - 1)
                ).width,
                -1,
            )
        )
        self._history_list = wx.ListBox(panel)
        self._history_list.SetFont(mono)
        # Clicking a move (or arrowing through them) shows the board as it was
        # after that move; "Back to current" returns to the live game.
        self._history_list.Bind(wx.EVT_LISTBOX, self._on_history_select)
        self._history_back = wx.Button(panel, label="Back to current")
        self._history_back.Bind(wx.EVT_BUTTON, self._on_history_back)
        self._history_back.Enable(False)
        row_h: int = max(1, self._history_list.GetCharHeight())
        self._history_list.SetMinSize(wx.Size(240, row_h * 12 + 8))
        sizer: wx.BoxSizer = wx.BoxSizer(wx.VERTICAL)
        sizer.Add(title, proportion=0, flag=wx.ALL, border=6)
        sizer.Add(
            self._history_header,
            proportion=0,
            flag=wx.LEFT | wx.RIGHT | wx.BOTTOM,
            border=6,
        )
        sizer.Add(
            self._history_list,
            proportion=1,
            flag=wx.EXPAND | wx.LEFT | wx.RIGHT | wx.BOTTOM,
            border=6,
        )
        sizer.Add(
            self._history_back,
            proportion=0,
            flag=wx.LEFT | wx.RIGHT | wx.BOTTOM,
            border=6,
        )
        panel.SetSizer(sizer)
        return panel

    def _on_history_select(self, _evt: wx.CommandEvent) -> None:
        """Review the board as it was after the selected move; selecting the
        last move is the live game, so it leaves review."""
        assert self._history_list is not None  # bound in _build_history_panel
        row: int = self._history_list.GetSelection()
        if row == wx.NOT_FOUND:
            return
        total: int = len(self.session.recorder.default_moves)
        self._review_count = row + 1 if row + 1 < total else None
        if self._review_count is not None:
            self._set_status(
                f"Reviewing move {self._review_count} of {total}. "
                "Make a move to continue from here, or Back to current."
            )
        else:
            self._set_status("")
        self._refresh()

    def _on_history_back(self, _evt: wx.CommandEvent) -> None:
        """Leave review and show the live game again."""
        self._review_count = None
        self._set_status("")
        self._refresh()

    def _confirm_leave_review(self) -> bool:
        """Before a move or an apply while reviewing, ask whether to continue
        from the reviewed move, deleting every later one.

        Returns:
            True when the caller may go on (not reviewing, or the student
            agreed and the later moves were deleted); False when the student
            said no and stays in review.
        """
        if self._review_count is None:
            return True
        count: int = self._review_count
        total: int = len(self.session.recorder.default_moves)
        later: str = (
            f"move {count + 1}"
            if count + 1 == total
            else f"moves {count + 1}–{total}"
        )
        with wx.MessageDialog(
            self,
            f"Continue from move {count}? This deletes {later}.",
            "Continue from here?",
            wx.YES_NO | wx.ICON_QUESTION,
        ) as dlg:
            if dlg.ShowModal() != wx.ID_YES:
                return False
        self.session.truncate_to(count)
        self._review_count = None
        # The game changed, so a saved or replayed win no longer describes it.
        self._solution_saved = False
        self._won_via_apply = False
        return True

    def _shown_game(self) -> HanoiGame:
        """The game the board shows: the reviewed state, or the live game."""
        if self._review_count is None:
            return self.session.game
        return self.session.state_after(self._review_count)

    # --- Event handlers --------------------------------------------------

    def _on_new_game_prompt(self, _evt: wx.CommandEvent) -> None:
        """Ask for a disc count and the start and goal pegs, then start.

        The pegs default to 1 and 3; choosing the same peg for both is
        refused with the reason and the dialog stays open (feature-spec §4.1).
        """
        dlg: wx.Dialog = wx.Dialog(self, title="New Game")
        discs: wx.SpinCtrl = wx.SpinCtrl(
            dlg,
            min=1,
            max=MAX_DISKS,
            initial=self.disc_count_value,
        )
        peg_names: list[str] = ["Peg 1", "Peg 2", "Peg 3"]
        start: wx.Choice = wx.Choice(dlg, choices=peg_names)
        start.SetSelection(self.start_peg_value)
        goal: wx.Choice = wx.Choice(dlg, choices=peg_names)
        goal.SetSelection(self.goal_peg_value)
        reason: wx.StaticText = wx.StaticText(dlg, label="")
        grid: wx.FlexGridSizer = wx.FlexGridSizer(cols=2, vgap=8, hgap=12)
        label: str
        control: wx.Window
        for label, control in (
            ("Discs:", discs),
            ("Start peg:", start),
            ("Goal peg:", goal),
        ):
            grid.Add(
                wx.StaticText(dlg, label=label),
                flag=wx.ALIGN_CENTER_VERTICAL,
            )
            grid.Add(control, flag=wx.EXPAND)
        buttons: wx.StdDialogButtonSizer = dlg.CreateStdDialogButtonSizer(
            wx.OK | wx.CANCEL
        )

        def on_ok(event: wx.CommandEvent) -> None:
            """Close on a valid choice; show why otherwise."""
            why: str | None = start_goal_error(
                start.GetSelection() + 1,
                goal.GetSelection() + 1,
            )
            if why is None:
                event.Skip()
            else:
                reason.SetLabel(why)
                dlg.Layout()
                dlg.Fit()

        dlg.Bind(wx.EVT_BUTTON, on_ok, id=wx.ID_OK)
        column: wx.BoxSizer = wx.BoxSizer(wx.VERTICAL)
        column.Add(grid, flag=wx.ALL, border=12)
        column.Add(reason, flag=wx.LEFT | wx.RIGHT, border=12)
        column.Add(buttons, flag=wx.EXPAND | wx.ALL, border=12)
        dlg.SetSizerAndFit(column)
        dlg.Center()
        answer: int = dlg.ShowModal()
        if answer == wx.ID_OK:
            self.disc_count_value = discs.GetValue()
            self.start_peg_value = start.GetSelection()
            self.goal_peg_value = goal.GetSelection()
        dlg.Destroy()
        if answer != wx.ID_OK:
            return
        self._maybe_offer_save_before_discard()
        self._new_game(self.disc_count_value)
        # Silent: the user just picked the disc count; the board renders
        # the result. Nothing to tell them they don't already know.
        self._set_status("")

    def _on_new_game_same(self, _evt: wx.CommandEvent) -> None:
        """Restart with the same disc count as the current game."""
        self._maybe_offer_save_before_discard()
        self._new_game(self.disc_count_value)
        self._set_status("")

    def _on_about(self, _evt: wx.CommandEvent) -> None:
        """Show the About box (a stock message dialog)."""
        wx.MessageBox(
            "Towers of Hanoi\n"
            "\n"
            "A teaching tool for solving Hanoi by hand: solve small, "
            "relabel pegs, replay.\n"
            "\n"
            "Shared model + dispatcher with the CLI and curses frontends.",
            "About Towers of Hanoi",
            wx.OK | wx.ICON_INFORMATION,
        )

    def _wire_board_interaction(self) -> None:
        """If the active board renderer supports disc dragging, point its drop
        callback at `_on_board_drop` (the keyboard move, `_on_key`, is the
        mouse-free path)."""
        set_cb: Callable[[Callable[[int, int], None]], None] | None = getattr(
            self.board_renderer,
            "set_move_callback",
            None,
        )
        if set_cb is not None:
            set_cb(self._on_board_drop)

    def _on_board_drop(self, from_peg: int, to_peg: int) -> None:
        """Drop handler: physical pegs -> current labels -> the same dispatch
        path as the keyboard move (illegal-move popup, rebinding dialog,
        win)."""
        from_label: int = (
            change_labels_on_pegs(self.session.labelling, from_peg) + 1
        )
        to_label: int = (
            change_labels_on_pegs(self.session.labelling, to_peg) + 1
        )
        self._on_move(from_label, to_label)

    def _on_key(self, evt: wx.KeyEvent) -> None:
        """The keyboard move: a peg number picks the from-peg, the next one
        moves to that peg (through `_on_move`, like a drop); Esc cancels.
        Every other key goes on to the focused control."""
        key: int = evt.GetKeyCode()
        match key:
            case wx.WXK_ESCAPE if self._pending_from is not None:
                self._pending_from = None
                self._show_move_hint()
            case _ if ord("1") <= key <= ord("3") or (
                wx.WXK_NUMPAD1 <= key <= wx.WXK_NUMPAD3
            ):
                label: int = (
                    key - ord("0") if key <= ord("9") else key - wx.WXK_NUMPAD0
                )
                pending: int | None = self._pending_from
                self._pending_from = None
                if pending is None:
                    self._pending_from = label
                elif pending != label:
                    self._on_move(pending, label)
                self._show_move_hint()
            case _:
                evt.Skip()

    def _show_move_hint(self) -> None:
        """The how-to-move line under the board, or the pending from-peg."""
        self.move_hint.SetLabel(
            "Drag a top disc onto another peg, or type the from-peg number,"
            " then the to-peg number (Esc cancels)."
            if self._pending_from is None
            else f"From peg {self._pending_from}: type the to-peg number"
            " (Esc cancels)."
        )

    def _on_move(self, from_label: int, to_label: int) -> None:
        """Dispatch a move (a drop or the keyboard); on success under a
        relabelling, show the single-move rebinding dialog, then refresh and
        check for a win."""
        if not self._confirm_leave_review():
            self._refresh()  # snap a dragged disc back onto the reviewed board
            return
        relabelled: bool = self.session.labelling != Labelling.ONE_TWO_THREE
        result: DispatchResult = self.session.dispatch(
            MoveCmd(from_label, to_label)
        )
        if result.lines:
            # Illegal-move message — its first line on the feedback line in
            # the error colour, the full text in a popup so the explanation
            # isn't lost.
            self._set_status(result.lines[0], refused=True)
            if len(result.lines) > 1:
                wx.MessageBox(
                    "\n".join(result.lines),
                    "Illegal move",
                    wx.OK | wx.ICON_WARNING,
                )
        else:
            self._set_status(f"Moved {from_label} → {to_label}.")
            # Teaching step: under a relabelling, show the same three-panel
            # rebinding for the single move the user just made, so they are
            # forced to see typed-label -> physical-peg. See
            # tasks/record-recipe-bindings-and-show-rebinding.md.
            if relabelled:
                self._show_rebinding_dialog(
                    title="Rebinding for your move",
                    intro=(
                        "You typed this move in the current (relabelled) "
                        "labels.\nHere is how each label maps to a physical "
                        "peg right now, and where your move actually went."
                    ),
                    left_header="Your move",
                    moves=[(from_label, to_label)],
                )
        self._refresh()
        if self.session.is_won():
            # A winning move is legal, so under a relabelling it opened the
            # rebinding dialog.
            self._on_win(opened_view=relabelled)

    def _on_relabel_menu(self, labels: tuple[int, int, int]) -> None:
        """Apply a relabel chosen from the menu and refresh the board."""
        # Surface the confirmation in the status bar (was silent) — so a menu
        # click gives visible feedback that the relabelling took, and so it's
        # obvious if the handler ever fails to fire.
        result: DispatchResult = self.session.dispatch(RelabelCmd(labels))
        if result.lines:
            self._set_status(result.lines[0])
        self._refresh()

    def _apply_recipe_by_name(self, name: str) -> None:
        """Replay `name`; under a relabelling, show the three-panel rebinding
        dialog for the whole recipe (the teaching moment, feature-spec §4.8)."""
        if not self._confirm_leave_review():
            return
        relabelled: bool = self.session.labelling != Labelling.ONE_TWO_THREE
        recipe: Recipe | None = self.session.registry.get(name)
        result: DispatchResult = self.session.dispatch(ApplyCmd(name))
        # The board (and, under a relabelling, the rebinding dialog below)
        # already show what happened, so the status bar just summarises to a
        # move count -- taken from the recipe, not by parsing the apply log
        # (which omits the per-step log under relabelling, feature-spec §4.8).
        if recipe is not None:
            self._set_status(
                f"Applied '{name}' — {len(recipe.default_moves)} moves."
            )
        elif result.lines:
            self._set_status(result.lines[-1])
        # Teaching step: when the recipe was replayed under a relabelling, pop
        # up the three-panel local->global rebinding so the student sees why the
        # recorded solution's labels change. See
        # tasks/record-recipe-bindings-and-show-rebinding.md.
        if relabelled and recipe is not None:
            self._show_rebinding_dialog(
                title=f"Rebinding for '{name}'",
                intro=(
                    "This recipe is written in labels 1, 2, 3. Because you "
                    "relabelled,\neach move is rebound to a physical peg — "
                    "the same solution, new labels."
                ),
                left_header="Recipe moves",
                moves=recipe.default_moves,
            )
        self._refresh()
        if self.session.is_won():
            self._won_via_apply = True
            self._on_win(opened_view=relabelled and recipe is not None)

    def _show_rebinding_dialog(
        self,
        *,
        title: str,
        intro: str,
        left_header: str,
        moves: Sequence[tuple[int, int]],
    ) -> None:
        """Three-panel teaching view of moves made/replayed under a
        relabelling: the moves in their typed/stored labels (left), the
        label→peg rebinding key (middle), and the same moves rebound onto
        physical pegs (right). Left and right are monospace scroll lists that
        line up move-for-move — selecting a move on one side selects AND
        scrolls the other to match. Non-modal and in-session only (nothing
        persisted); a single dialog is reused so repeated moves don't pile up
        windows. Used for both `apply` (a whole recipe) and a single move."""
        # One reusable rebinding window: a fresh apply/move closes the previous
        # one instead of stacking dialogs (a plain move fires this on every
        # relabelled move, so stacking would bury the board in popups). The
        # handle is tracked lazily via getattr — no __init__ change needed — and
        # is None whenever none is open. Destroy() raises if the user already
        # closed it, hence the guard.
        prev: wx.Dialog | None = getattr(self, "_rebinding_dlg", None)
        if prev is not None:
            try:
                prev.Destroy()
            except RuntimeError:
                pass
            self._rebinding_dlg = None

        labelling: Labelling = self.session.labelling
        left_items: list[str] = [
            f"{i}: {a} → {b}" for i, (a, b) in enumerate(moves, 1)
        ]
        right_items: list[str] = [
            f"{i}: {fp} → {tp}"
            for i, (fp, tp) in enumerate(rebound_moves(moves, labelling), 1)
        ]

        def key_lines(selected: int | None) -> list[str]:
            """The label→peg key, marking the two bindings that move
            `selected` (a row index) uses with ▶; unmarked when None."""
            used: tuple[int, ...] = (
                moves[selected] if selected is not None else ()
            )
            return [
                f"{'▶' if label in used else ' '} label {label} → peg {peg}"
                for label, peg in rebinding(labelling)
            ]

        # Layout (the three panels + Close) is RebindingDialog in hanoi.xrc;
        # here we only fetch the named controls and fill in the dynamic bits:
        # title, intro, the left header text, the key, the two lists, fonts,
        # the scroll-sync, and Close.
        dlg: wx.Dialog = self._load_hanoi_xrc().LoadDialog(
            self,
            "RebindingDialog",
        )
        dlg.SetTitle(title)
        mono: wx.Font = wx.Font(
            12,
            wx.FONTFAMILY_TELETYPE,
            wx.FONTSTYLE_NORMAL,
            wx.FONTWEIGHT_NORMAL,
        )
        xrcctrl = wx.xrc.XRCCTRL
        xrcctrl(dlg, "rebind_intro").SetLabel(intro)
        xrcctrl(dlg, "rebind_left_header").SetLabel(left_header)
        key_text: wx.StaticText = xrcctrl(dlg, "rebind_key")
        key_text.SetFont(mono)
        key_text.SetLabel("\n".join(key_lines(None)))

        left_lb: wx.ListBox = xrcctrl(dlg, "rebind_left")
        right_lb: wx.ListBox = xrcctrl(dlg, "rebind_right")
        listbox: wx.ListBox
        items: list[str]
        for listbox, items in ((left_lb, left_items), (right_lb, right_items)):
            listbox.SetFont(mono)
            listbox.Set(items)
            row_h: int = max(1, listbox.GetCharHeight())
            listbox.SetMinSize((210, row_h * 10 + 8))

        # Selecting a move selects the matching row on the other side and
        # marks the two key bindings it uses. Both lists have the same
        # number of rows, so the same index is the same move.
        self._link_lists(
            dlg,
            left_lb,
            right_lb,
            lambda i: key_text.SetLabel("\n".join(key_lines(i))),
        )

        def _close(_evt: wx.Event) -> None:
            """Forget and destroy the reusable rebinding dialog, then show a
            win pop-up that waited for it."""
            self._rebinding_dlg = None
            dlg.Destroy()
            if self._pending_win_lines is not None:
                lines: list[str] = self._pending_win_lines
                self._pending_win_lines = None
                self._show_win_dialog(lines)

        dlg.Bind(wx.EVT_BUTTON, _close, id=wx.ID_CLOSE)
        dlg.Bind(wx.EVT_CLOSE, _close)
        dlg.Fit()
        dlg.Show()
        self._rebinding_dlg = dlg

    def _view_recipe(self, name: str) -> None:
        """Show a saved recipe (Recipe menu → <name> → View): the three-panel
        rebinding view when the pegs are relabelled (the method's showpiece —
        recipe moves, the label→peg key, the rebound moves), else the plain
        step list."""
        recipe: Recipe | None = self.session.registry.get(name)
        relabelled: bool = self.session.labelling != Labelling.ONE_TWO_THREE
        if relabelled and recipe is not None:
            self._show_rebinding_dialog(
                title=f"Recipe '{name}' — rebinding",
                intro=(
                    "This recipe is written in labels 1, 2, 3. Under your "
                    "relabelling,\neach move rebinds to a physical peg — the "
                    "same solution, new labels."
                ),
                left_header="Recipe moves",
                moves=recipe.default_moves,
            )
            return
        result: DispatchResult = self.session.dispatch(ShowCmd(name))
        self._show_recipe_dialog(f"Recipe '{name}'", result.lines)

    def _rebuild_recipe_menu(self) -> None:
        """Rebuild the Recipe menu's tail: one submenu per saved recipe (each
        'View' / 'Apply'), or a disabled placeholder when none are saved. The
        head (Save, Compare + separator, indices 0-2) is kept; everything after
        it is deleted and re-appended. Called whenever the saved set changes,
        so the menu mirrors the registry — point-at-the-object instead of a
        chooser."""
        items: list[wx.MenuItem] = list(self._recipe_menu.GetMenuItems())
        stale: wx.MenuItem
        for stale in items[3:]:
            self._recipe_menu.Delete(stale)
        names: list[str] = self.registry.names()
        # Comparing needs two recipes (feature-spec §4.12).
        self._recipe_compare_item.Enable(len(names) >= 2)
        if not names:
            empty: wx.MenuItem = self._recipe_menu.Append(
                wx.ID_ANY,
                "(no saved recipes yet)",
            )
            empty.Enable(False)
            self._recipe_menu_names = []
            return
        name: str
        for name in names:
            recipe: Recipe | None = self.registry.get(name)
            assert recipe is not None  # name came from registry.names()
            submenu: wx.Menu = wx.Menu()
            view_item: wx.MenuItem = submenu.Append(
                wx.ID_ANY,
                "&View",
                "Show this recipe's steps",
            )
            apply_item: wx.MenuItem = submenu.Append(
                wx.ID_ANY,
                "&Apply",
                "Replay under the current labelling",
            )
            self._recipe_menu.AppendSubMenu(
                submenu,
                f"{name}  ({recipe.disk_count} discs, "
                f"peg {recipe.start_peg} to peg {recipe.goal_peg}, "
                f"{len(recipe.default_moves)} moves)",
            )
            self.Bind(
                wx.EVT_MENU,
                lambda _e, n=name: self._view_recipe(n),
                id=view_item.GetId(),
            )
            self.Bind(
                wx.EVT_MENU,
                lambda _e, n=name: self._apply_recipe_by_name(n),
                id=apply_item.GetId(),
            )
        self._recipe_menu_names = list(names)

    def _show_recipe_dialog(self, title: str, lines: list[str]) -> None:
        """Scrollable list of lines (a recipe's steps, or the recipe list) in
        the RecipeDialog layout from hanoi.xrc. Non-modal so the user can keep
        playing (or open a second recipe to compare) while it's on screen; a
        `wx.MessageBox` chokes on the multi-hundred-step recipes a large game
        can produce."""
        dlg: wx.Dialog = self._load_hanoi_xrc().LoadDialog(self, "RecipeDialog")
        dlg.SetTitle(title)
        listbox: wx.ListBox = wx.xrc.XRCCTRL(dlg, "recipe_steps")
        listbox.SetFont(
            wx.Font(
                12,
                wx.FONTFAMILY_TELETYPE,
                wx.FONTSTYLE_NORMAL,
                wx.FONTWEIGHT_NORMAL,
            )
        )
        listbox.Set(list(lines))
        # Size the listbox to show ~10 rows; the dialog scrolls past that.
        # GetCharHeight is the line-height in the listbox's font.
        row_h: int = max(1, listbox.GetCharHeight())
        listbox.SetMinSize((360, row_h * 10 + 8))

        dlg.Bind(wx.EVT_BUTTON, lambda _e: dlg.Destroy(), id=wx.ID_CLOSE)
        dlg.Bind(wx.EVT_CLOSE, lambda _e: dlg.Destroy())
        dlg.Fit()
        dlg.Show()

    def _link_lists(
        self,
        dlg: wx.Dialog,
        left: wx.ListBox | wx.html.SimpleHtmlListBox,
        right: wx.ListBox | wx.html.SimpleHtmlListBox,
        on_select: Callable[[int], None],
    ) -> None:
        """Make two lists of the same length select and scroll together.

        Selecting a row in one selects the same row in the other and calls
        `on_select` with its index; scrolling one (wheel, scrollbar, keyboard)
        scrolls the other to the same top row. The rebinding and compare
        dialogs use it.

        Args:
            dlg: The dialog holding both lists; the scroll poll stops when it
                is destroyed.
            left: One list: a `wx.ListBox` or a `wx.html.SimpleHtmlListBox`.
            right: The other list, with as many rows.
            on_select: Called with the selected row's index.
        """

        def top(listbox: wx.ListBox | wx.html.SimpleHtmlListBox) -> int:
            """The first visible row of `listbox`."""
            if isinstance(listbox, wx.html.SimpleHtmlListBox):
                return listbox.GetVisibleBegin()
            return listbox.GetTopItem()

        def set_top(
            listbox: wx.ListBox | wx.html.SimpleHtmlListBox,
            row: int,
        ) -> None:
            """Scroll `listbox` so `row` is its first visible row."""
            if isinstance(listbox, wx.html.SimpleHtmlListBox):
                listbox.ScrollToRow(row)
            else:
                listbox.SetFirstItem(row)

        # Programmatic SetSelection does not fire EVT_LISTBOX, so there is no
        # feedback loop.
        def sync(
            src: wx.ListBox | wx.html.SimpleHtmlListBox,
            dst: wx.ListBox | wx.html.SimpleHtmlListBox,
        ) -> Callable[[wx.CommandEvent], None]:
            """Build the selection handler that mirrors `src` onto `dst`."""

            def handler(_evt: wx.CommandEvent) -> None:
                """Select `dst`'s matching row and report the index."""
                i: int = src.GetSelection()
                if i == wx.NOT_FOUND:
                    return
                dst.SetSelection(i)
                set_top(dst, top(src))
                on_select(i)

            return handler

        left.Bind(wx.EVT_LISTBOX, sync(left, right))
        right.Bind(wx.EVT_LISTBOX, sync(right, left))

        # A native GTK/Cocoa list box doesn't report every scroll as a wx
        # event, so poll the top row: whichever list's top row moved since the
        # last tick leads, and the other follows.
        tops: list[int] = [top(left), top(right)]
        scroll_timer: wx.Timer = wx.Timer(dlg)

        def follow_scroll(_evt: wx.TimerEvent) -> None:
            """Copy the scrolled list's top row onto the other list."""
            now: list[int] = [top(left), top(right)]
            if now[0] != tops[0]:
                set_top(right, now[0])
            elif now[1] != tops[1]:
                set_top(left, now[1])
            tops[:] = [top(left), top(right)]

        dlg.Bind(wx.EVT_TIMER, follow_scroll, scroll_timer)
        scroll_timer.Start(100)

        def stop_timer(evt: wx.WindowDestroyEvent) -> None:
            """Stop polling before the dialog goes, however it is destroyed."""
            if evt.GetEventObject() is dlg:
                scroll_timer.Stop()
            evt.Skip()

        dlg.Bind(wx.EVT_WINDOW_DESTROY, stop_timer)

    def _show_compare_dialog(
        self,
        first_name: str | None = None,
        second_name: str | None = None,
    ) -> None:
        """Recipe → Compare Recipes: two recipe choosers over the comparison
        (feature-spec §4.12). The renaming is a small table; the two recipes'
        moves are two lists that select and scroll together; the selected
        step, renamed, is shown under them. To the right of everything, the
        roles I, T and G as variables, each recipe's peg for each. Every peg
        number is drawn in its role's colour, so a peg of the first recipe
        and its image in the second share a colour. Non-modal, like View.

        Args:
            first_name: The recipe chosen first; the first saved one if None.
            second_name: The recipe chosen second; the second saved one if
                None.
        """
        names: list[str] = self.registry.names()
        if len(names) < 2:
            return
        dlg: wx.Dialog = wx.Dialog(
            self,
            title="Compare recipes",
            style=wx.DEFAULT_DIALOG_STYLE | wx.RESIZE_BORDER,
        )
        first: wx.Choice = wx.Choice(dlg, choices=names)
        second: wx.Choice = wx.Choice(dlg, choices=names)
        first.SetStringSelection(first_name or names[0])
        second.SetStringSelection(second_name or names[1])
        mono: wx.Font = wx.Font(
            12,
            wx.FONTFAMILY_TELETYPE,
            wx.FONTSTYLE_NORMAL,
            wx.FONTWEIGHT_NORMAL,
        )
        bold: wx.Font = mono.Bold()
        heading: wx.StaticText = wx.StaticText(dlg, label="")
        # The renaming table: a header row with the two recipe names, then
        # one row per peg of the first recipe.
        table: wx.FlexGridSizer = wx.FlexGridSizer(cols=2, vgap=2, hgap=24)
        table_cells: list[wx.StaticText] = [
            wx.StaticText(dlg, label="") for _ in range(8)
        ]
        cell: wx.StaticText
        for cell in table_cells:
            cell.SetFont(mono)
            table.Add(cell)
        # The roles as variables, laid out like the renaming table.
        bindings: wx.FlexGridSizer = wx.FlexGridSizer(cols=2, vgap=2, hgap=24)
        binding_cells: list[wx.StaticText] = [
            wx.StaticText(dlg, label="") for _ in range(8)
        ]
        for cell in binding_cells:
            cell.SetFont(mono)
            bindings.Add(cell)
        # The renaming in the first recipe's letters: role, arrow, role.
        rebindings: wx.FlexGridSizer = wx.FlexGridSizer(cols=3, vgap=2, hgap=6)
        rebinding_cells: list[wx.StaticText] = [
            wx.StaticText(dlg, label="") for _ in range(9)
        ]
        for cell in rebinding_cells:
            cell.SetFont(bold)
            rebindings.Add(cell)
        list_headers: list[wx.StaticText] = [
            wx.StaticText(dlg, label="") for _ in range(2)
        ]
        # HTML list boxes, so each peg number in a row can have its colour.
        lists: list[wx.html.SimpleHtmlListBox] = [
            ColouredHtmlListBox(dlg) for _ in range(2)
        ]
        listbox: wx.html.SimpleHtmlListBox
        for listbox in lists:
            listbox.SetMinSize((220, max(1, listbox.GetCharHeight()) * 14 + 8))
        html_colours: list[str] = [
            colour.GetAsString(wx.C2S_HTML_SYNTAX) for colour in LABEL_COLOURS
        ]
        step_line: wx.TextCtrl = wx.TextCtrl(
            dlg,
            style=wx.TE_READONLY | wx.TE_RICH2 | wx.BORDER_NONE,
        )
        step_line.SetFont(mono)
        step_line.SetBackgroundColour(dlg.GetBackgroundColour())
        plain_colour: wx.Colour = step_line.GetForegroundColour()
        summary: wx.StaticText = wx.StaticText(dlg, label="")
        # The comparison on show; None when the two recipes cannot be compared.
        shown: list[Comparison | None] = [None]

        def show_step(i: int) -> None:
            """Write step `i` (0-indexed), renamed, under the lists."""
            step_line.Clear()
            comparison: Comparison | None = shown[0]
            if comparison is None:
                return
            piece: str
            colour_label: int
            for piece, colour_label in renamed_step_segments(comparison, i + 1):
                # SetDefaultStyle merges, so a plain piece names the plain
                # colour, or it would keep the last peg's colour.
                step_line.SetDefaultStyle(
                    wx.TextAttr(plain_colour, font=mono)
                    if colour_label == 0
                    else wx.TextAttr(LABEL_COLOURS[colour_label - 1], font=bold)
                )
                step_line.AppendText(piece)

        def fill(
            cells: list[wx.StaticText],
            names: tuple[str, str],
            rows: list[tuple[Segment, Segment]],
        ) -> None:
            """Write a two-column table: the names in bold, then coloured rows.

            Args:
                cells: The table's eight cells, row by row.
                names: The two recipe names, the header row.
                rows: Three rows of two coloured segments.
            """
            cells[0].SetLabel(names[0])
            cells[1].SetLabel(names[1])
            cells[0].SetFont(bold)
            cells[1].SetFont(bold)
            row_index: int
            row: tuple[Segment, Segment]
            for row_index, row in enumerate(rows):
                column: int
                segment: Segment
                for column, segment in enumerate(row):
                    target: wx.StaticText = cells[2 + 2 * row_index + column]
                    target.SetLabel(segment[0])
                    target.SetForegroundColour(LABEL_COLOURS[segment[1] - 1])

        def show() -> None:
            """Redraw the comparison of the two chosen recipes."""
            a: Recipe | None = self.registry.get(first.GetStringSelection())
            b: Recipe | None = self.registry.get(second.GetStringSelection())
            if a is None or b is None:
                return
            try:
                comparison: Comparison = compare(a, b)
            except ValueError as error:
                shown[0] = None
                heading.SetLabel(str(error))
                for cell in [*table_cells, *binding_cells, *rebinding_cells]:
                    cell.SetLabel("")
                for listbox in lists:
                    listbox.Clear()
                step_line.Clear()
                summary.SetLabel("")
                dlg.Layout()
                return
            shown[0] = comparison
            heading.SetLabel(comparison_heading(comparison))
            fill(table_cells, (a.name, b.name), renaming_rows(comparison))
            fill(binding_cells, (a.name, b.name), binding_rows(comparison))
            row_index: int
            pair: tuple[Segment, Segment]
            for row_index, pair in enumerate(rebinding_rows(comparison)):
                role: wx.StaticText
                segment: Segment
                for role, segment in zip(
                    rebinding_cells[3 * row_index : 3 * row_index + 3 : 2],
                    pair,
                    strict=True,
                ):
                    role.SetLabel(segment[0])
                    role.SetForegroundColour(LABEL_COLOURS[segment[1] - 1])
                rebinding_cells[3 * row_index + 1].SetLabel("->")
            list_headers[0].SetLabel(a.name)
            list_headers[1].SetLabel(b.name)
            side: int
            for side in range(2):
                rows: list[list[Segment]] = comparison_list_segments(
                    comparison,
                    side == 1,
                )
                if side == 0:
                    # The `*` marking a differing step shows on the right only.
                    rows = [
                        [segment for segment in cells if segment != ("  *", 0)]
                        for cells in rows
                    ]
                lists[side].Set(
                    [segments_html(cells, html_colours) for cells in rows]
                )
            lists[0].SetSelection(0)
            lists[1].SetSelection(0)
            show_step(0)
            summary.SetLabel(comparison_summary(comparison))
            dlg.Layout()

        self._link_lists(dlg, lists[0], lists[1], show_step)
        first.Bind(wx.EVT_CHOICE, lambda _e: show())
        second.Bind(wx.EVT_CHOICE, lambda _e: show())
        choosers: wx.BoxSizer = wx.BoxSizer(wx.HORIZONTAL)
        choosers.Add(first, 1, wx.RIGHT, 8)
        choosers.Add(
            wx.StaticText(dlg, label="with"),
            0,
            wx.ALIGN_CENTER_VERTICAL,
        )
        choosers.Add(second, 1, wx.LEFT, 8)
        columns: wx.BoxSizer = wx.BoxSizer(wx.HORIZONTAL)
        i: int
        for i in range(2):
            column: wx.BoxSizer = wx.BoxSizer(wx.VERTICAL)
            column.Add(list_headers[i], 0, wx.BOTTOM, 4)
            column.Add(lists[i], 1, wx.EXPAND)
            columns.Add(column, 1, wx.EXPAND | (wx.RIGHT if i == 0 else 0), 8)
        main: wx.BoxSizer = wx.BoxSizer(wx.VERTICAL)
        main.Add(choosers, 0, wx.EXPAND | wx.ALL, 8)
        main.Add(heading, 0, wx.LEFT | wx.RIGHT | wx.BOTTOM, 8)
        main.Add(
            wx.StaticText(dlg, label="Renaming:"),
            0,
            wx.LEFT | wx.RIGHT,
            8,
        )
        main.Add(table, 0, wx.LEFT | wx.RIGHT | wx.BOTTOM, 16)
        main.Add(columns, 1, wx.EXPAND | wx.LEFT | wx.RIGHT, 8)
        main.Add(step_line, 0, wx.EXPAND | wx.LEFT | wx.RIGHT | wx.TOP, 8)
        main.Add(summary, 0, wx.LEFT | wx.RIGHT | wx.TOP, 8)
        # The variables column, to the right of everything else.
        variables: wx.BoxSizer = wx.BoxSizer(wx.VERTICAL)
        variables.Add(wx.StaticText(dlg, label="Variables:"), 0, wx.BOTTOM, 4)
        variables.Add(bindings, 0, wx.LEFT | wx.BOTTOM, 8)
        legend: wx.StaticText = wx.StaticText(
            dlg,
            label=ROLE_LEGEND.replace(", ", "\n"),
        )
        variables.Add(legend, 0, wx.LEFT | wx.BOTTOM, 8)
        variables.Add(
            wx.StaticText(
                dlg,
                label=f"{REBINDING_HEADING}:".replace(" (", "\n("),
            ),
            0,
            wx.TOP | wx.BOTTOM,
            4,
        )
        variables.Add(rebindings, 0, wx.LEFT, 8)
        body: wx.BoxSizer = wx.BoxSizer(wx.HORIZONTAL)
        body.Add(main, 1, wx.EXPAND)
        body.Add(variables, 0, wx.TOP | wx.LEFT | wx.RIGHT, 16)
        sizer: wx.BoxSizer = wx.BoxSizer(wx.VERTICAL)
        sizer.Add(body, 1, wx.EXPAND)
        sizer.Add(wx.Button(dlg, wx.ID_CLOSE), 0, wx.ALIGN_CENTER | wx.ALL, 8)
        dlg.SetSizer(sizer)
        dlg.Bind(wx.EVT_BUTTON, lambda _e: dlg.Destroy(), id=wx.ID_CLOSE)
        dlg.Bind(wx.EVT_CLOSE, lambda _e: dlg.Destroy())
        show()
        dlg.Fit()
        dlg.Show()
        self._compare_dlg = dlg
        self._compare_view = (table_cells, lists, step_line, summary)
        self._compare_bindings = binding_cells

    def _on_toggle_history(self, _evt: wx.CommandEvent) -> None:
        """Show or hide the always-visible move-history panel (View menu)."""
        if self._history_panel is not None:
            self._history_panel.Show(self._history_toggle.IsChecked())
            self.Layout()

    def _on_help_howto(self, _evt: wx.CommandEvent) -> None:
        """Help → How to Play: reopen the onboarding dialog at any time."""
        self._show_howto_dialog()

    def _update_history(self) -> None:
        """Repopulate the always-visible move-history panel from the recorder.

        Every move this game (typed or applied) in the default 1-2-3 (physical)
        labels, with a live count vs the optimal 2^N-1; resets with a new game
        (the recorder's lifetime). Called from `_refresh`, so it tracks every
        command. The selected row is the move the board shows: the reviewed
        move, or the last move in the live game, so Up and Down step on from
        it.
        """
        if self._history_list is None or self._history_header is None:
            return
        moves: list[tuple[int, int]] = list(self.session.recorder.default_moves)
        self._history_list.Set(format_move_tally(moves))
        if moves:
            self._history_list.SetSelection(
                len(moves) - 1
                if self._review_count is None
                else self._review_count - 1
            )
        if self._history_back is not None:
            self._history_back.Enable(self._review_count is not None)
        self._history_header.SetLabel(
            history_header_text(len(moves), self.session.min_moves())
        )

    def _update_goal(self) -> None:
        """Set the persistent goal line in the status bar (field 0) for the
        current disc count. The full rules live in the How-to-Play panel, so
        this stays terse."""
        self.SetStatusText(
            format_goal(
                self.session.num_disks,
                self.session.start_peg,
                self.session.goal_peg,
            ),
            0,
        )

    # --- State helpers ---------------------------------------------------

    def _new_game(self, n: int) -> None:
        """Start a fresh `n`-disc game (keep the registry) and refresh.

        The start and goal pegs are the last ones chosen in New Game.
        """
        self.session = GameSession(
            num_disks=n,
            registry=self.registry,
            start_peg=self.start_peg_value,
            goal_peg=self.goal_peg_value,
        )
        self._review_count = None
        self._solution_saved = False
        self._won_via_apply = False
        self._pending_win_lines = None  # a held pop-up belongs to the old game
        self._refresh()

    def _on_win(self, opened_view: bool) -> None:
        """Handle a win (the teaching hinge, feature-spec §3.5/§4.9): unlock
        Tier 2, note the result in the status bar, and show the win pop-up on
        EVERY win (the recipe teaching in it on the first win only). When a
        relabelled winning move/apply opens the §4.8 rebinding dialog, the
        pop-up waits until that dialog closes, so the two never compete. The
        save is offered later, at the new-game boundary
        (`_maybe_offer_save_before_discard`); the rationale is in the UX doc
        `win-celebration-and-recipe-discovery-ux.md`. `_refresh` sets the
        drag and menu state (dragging off, Tier-2 on).

        Args:
            opened_view: The winning move/apply just opened the rebinding
                dialog; the pop-up then waits for it to close.
        """
        first_win: bool = not self._won_once
        self._won_once = True
        self._refresh()  # unlock the Tier-2 menus
        lines: list[str] = format_win_celebration(
            self.session.num_disks,
            self.session.current_moves,
            self.session.min_moves(),
            first_win=first_win,
        )
        if lines:
            self._set_status(lines[0])
        if opened_view:
            self._pending_win_lines = lines
        else:
            self._show_win_dialog(lines)

    def _show_win_dialog(self, lines: list[str]) -> None:
        """Show the win pop-up as a centered modal: the first line as a bold
        heading, the rest (the result, plus the recipe teaching on the first
        win) as body, and a single 'Got it' button. No Save here — the save is
        offered at the new-game boundary."""
        dlg: wx.Dialog = wx.Dialog(
            self,
            title="You solved it!",
            style=wx.DEFAULT_DIALOG_STYLE,
        )
        heading: wx.StaticText = wx.StaticText(dlg, label=lines[0])
        heading_font: wx.Font = heading.GetFont()
        heading_font.MakeBold()
        heading_font.SetPointSize(heading_font.GetPointSize() + 2)
        heading.SetFont(heading_font)
        body: wx.StaticText = wx.StaticText(dlg, label="\n".join(lines[1:]))
        got_it: wx.Button = wx.Button(dlg, wx.ID_OK, "Got it")
        got_it.SetDefault()

        foot_row: wx.BoxSizer = wx.BoxSizer(wx.HORIZONTAL)
        foot_row.AddStretchSpacer()
        foot_row.Add(got_it, proportion=0)

        dlg_sizer: wx.BoxSizer = wx.BoxSizer(wx.VERTICAL)
        dlg_sizer.Add(heading, proportion=0, flag=wx.ALL, border=12)
        dlg_sizer.Add(
            body,
            proportion=0,
            flag=wx.LEFT | wx.RIGHT | wx.BOTTOM,
            border=12,
        )
        dlg_sizer.Add(
            foot_row,
            proportion=0,
            flag=wx.EXPAND | wx.LEFT | wx.RIGHT | wx.BOTTOM,
            border=12,
        )
        dlg.SetSizerAndFit(dlg_sizer)
        dlg.Center()
        dlg.ShowModal()
        dlg.Destroy()

    def _maybe_offer_save_before_discard(self) -> None:
        """At a discard point (new game), if the finished game was won by hand
        and not yet saved, offer to save its solution as a recipe first — the
        save-before-you-close pattern (ux doc). No-op otherwise (not won, won by
        replaying a recipe, or already saved)."""
        if (
            not self.session.is_won()
            or self._won_via_apply
            or self._solution_saved
        ):
            return
        with wx.MessageDialog(
            self,
            "Save your solution as a recipe before starting over?",
            "Save solution?",
            wx.YES_NO | wx.ICON_QUESTION,
        ) as dlg:
            if dlg.ShowModal() == wx.ID_YES:
                self._save_recipe_with_prompt()

    def _on_save(self, _evt: wx.CommandEvent) -> None:
        """Prompt for a name and save the just-won solution as a recipe."""
        # Button is only enabled when won; no need to re-check.
        self._save_recipe_with_prompt()

    def _save_recipe_with_prompt(self) -> None:
        """Show the name dialog (default `solve-<n>-<start>to<goal>`) and save
        on OK."""
        dlg: wx.TextEntryDialog
        with wx.TextEntryDialog(
            self,
            "Recipe name:",
            "Save Recipe",
            value=self.session.default_recipe_name(),
        ) as dlg:
            if dlg.ShowModal() != wx.ID_OK:
                return
            name: str = dlg.GetValue().strip()
            if not name:
                return
            msg: str = self.session.save_recipe(name)
            self._solution_saved = True
            self._set_status(msg)
            self._refresh()

    def _swap_renderer(self, renderer_cls: type[BoardRenderer]) -> None:
        """Tear down the current board renderer and install a new one in
        the same slot. Game state is unchanged; the new renderer gets a
        fresh `update()` so it shows the current board immediately."""
        if isinstance(self.board_renderer, renderer_cls):
            return
        sizer: wx.Sizer = self.board_slot.GetSizer()
        sizer.Clear(delete_windows=True)
        self.board_renderer = renderer_cls(self.board_slot)
        sizer.Add(self.board_renderer.widget(), proportion=1, flag=wx.EXPAND)
        self.board_slot.Layout()
        self.board_renderer.update(self.session.game, self.session.labelling)
        self._wire_board_interaction()

    def _refresh(self) -> None:
        """Redraw the board and re-sync all control state to the session.

        Updates the renderer, the drag state, the moves counter, the active
        relabel-menu bullet, and the recipe list — after any command.
        """
        shown: HanoiGame = self._shown_game()
        self.board_renderer.update(shown, self.session.labelling)
        won: bool = shown.check_win_condition()
        self.SetStatusText(f"Moves: {shown.current_moves}", 1)

        # Disc dragging is off once the board shown is solved.
        set_inter: Callable[[bool], None] | None = getattr(
            self.board_renderer,
            "set_interactive",
            None,
        )
        if set_inter is not None:
            set_inter(not won)

        current_labels: tuple[int, ...] = tuple(
            change_labels_on_pegs(self.session.labelling, i) + 1
            for i in range(3)
        )
        # Mark the active relabel item with a leading bullet (these are normal
        # menu items, not radios — see the XRC comment; a radio's checked state
        # is unreliable on wxGTK and, worse, swallows clicks on the item it
        # thinks is already active). Rewriting the label is display-only and
        # never emits an event, so the current peg-order is always shown and
        # every click always fires.
        labels: tuple[int, int, int]
        item: wx.MenuItem
        for labels, item in self.relabel_menu_items.items():
            base: str = self.relabel_base_labels[labels]
            marker: str = "●  " if labels == current_labels else "     "
            item.SetItemLabel(marker + base)
            item.Enable(self._won_once)

        # Tier-2 gating (dim, don't remove): the Relabel and Recipe menus are
        # disabled until the first win, then stay enabled for the session.
        menubar: wx.MenuBar = self.GetMenuBar()
        if self._relabel_menu_pos >= 0:
            menubar.EnableTop(self._relabel_menu_pos, self._won_once)
        if self._recipe_menu_pos >= 0:
            menubar.EnableTop(self._recipe_menu_pos, self._won_once)
        # A won game from any pegs can be saved (feature-spec §4.5).
        self._recipe_save_item.Enable(won)
        # Keep the Recipe menu's per-recipe submenus in sync with the registry;
        # recipes change only on save, so rebuild only when the set differs.
        if self.registry.names() != self._recipe_menu_names:
            self._rebuild_recipe_menu()

        self._update_history()
        self._update_goal()
        self.panel.Layout()
        self.Layout()

    def _set_status(self, text: str, *, refused: bool = False) -> None:
        """Show `text` on the feedback line under the board.

        A refused action is drawn in the error colour, anything else in the
        default text colour (ui-design-principles ruling 8). An empty text
        keeps the line's height, so the board does not move.
        """
        error: wx.Colour = (
            wx.Colour(255, 120, 120)
            if wx.SystemSettings.GetAppearance().IsDark()
            else wx.Colour(190, 0, 0)
        )
        self.feedback.SetForegroundColour(error if refused else wx.NullColour)
        self.feedback.SetLabel(text or " ")
        self.feedback.Refresh()


def main() -> None:
    app: wx.App = wx.App()
    # Names the per-user wx.Config store (the "show How-to-Play on launch"
    # preference) so it is stable across runs rather than keyed off argv[0].
    app.SetVendorName("hanoi")
    app.SetAppName("hanoi-gui")
    frame: HanoiFrame = HanoiFrame()
    frame.Show()
    app.MainLoop()


if __name__ == "__main__":
    main()
