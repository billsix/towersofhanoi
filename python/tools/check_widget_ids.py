"""Report Dear ImGui widgets of the OpenGL front-end that share an ID.

Dear ImGui tells widgets apart by ID, made from the label and the scope the
widget is in. Of two widgets with one ID, only the first takes clicks, and Dear
ImGui warns only about a pair under the pointer. This looks at every widget of
every frame instead.

It runs ``tools/gl_smoke.py``, which plays a game, saves and applies a recipe,
compares two and reviews the history, with a check behind each function that
draws a widget, and then opens every dialog. So that the items of a menu are
drawn with nobody to open it, a menu or a combo box is replaced by an ID scope
named by its label. A real menu is a scope too, and only one menu of a level is
open at a time, so two widgets clash in this check when they would clash in the
program. A widget that the run never reaches is not seen.

A manual check, like the smoke run: it needs an X display with OpenGL 3.3
(``Xvfb :99 -screen 0 1280x800x24``, outside the container).

    cd python
    podman run --rm --entrypoint /bin/bash \
      -e DISPLAY=:99 -v /tmp/.X11-unix:/tmp/.X11-unix \
      -e PYGLFW_LIBRARY=/usr/lib64/libglfw.so.3 \
      -v "$PWD":/hanoi-python:Z hanoi-python \
      -c 'cd /hanoi-python && \
          PYTHONPATH=src python tools/check_widget_ids.py'

Prints the pairs it finds and exits 1, or "WIDGET IDS OK" and exits 0. With
``--labels`` it also lists every label it saw, to show what the run reached.
"""

import functools
import pathlib
import runpy
import sys
from collections.abc import Callable
from typing import Any

from imgui_bundle import imgui
from imgui_bundle.python_backends.glfw_backend import GlfwRenderer

# The functions of the module that draw one widget each, with its label first.
WIDGETS: tuple[str, ...] = (
    "button",
    "checkbox",
    "input_text",
    "menu_item_simple",
    "selectable",
    "small_button",
)
# The modal dialogs of the window, by the name each is opened with.
DIALOGS: tuple[str, ...] = (
    "Illegal move",
    "Save recipe",
    "You solved it!",
    "Save solution?",
    "How to Play",
    "Continue from here?",
)


def main() -> int:
    """Put a check behind each widget function, and run the smoke run."""
    # The label of each widget ID in the frame being drawn, the IDs already
    # reported, and the count of widgets seen in the whole run.
    labels: dict[int, str] = {}
    reported: set[int] = set()
    seen: set[str] = set()
    count: dict[str, int] = {"frames": 0, "widgets": 0}

    def see(identifier: int, label: str) -> None:
        """Record one widget, and report it when its ID is taken."""
        count["widgets"] += 1
        seen.add(label)
        if identifier not in labels:
            labels[identifier] = label
        elif identifier not in reported:
            reported.add(identifier)
            print(
                f'two widgets have the same ID: "{labels[identifier]}"'
                f' and "{label}"',
            )
        else:
            pass  # reported in an earlier frame

    def watched(draw: Callable[..., Any]) -> Callable[..., Any]:
        @functools.wraps(draw)
        def drawn(label: str, *positional: Any, **named: Any) -> Any:
            # The ID a widget takes from its label. The last item's ID after
            # drawing is an earlier item's in a window that skips its items.
            see(imgui.get_id(label), label)
            return draw(label, *positional, **named)

        return drawn

    name: str
    for name in WIDGETS:
        setattr(imgui, name, watched(getattr(imgui, name)))

    def open_menu(label: str, enabled: bool = True) -> bool:
        """Stand in for ``begin_menu``: the menu's ID, then a scope."""
        see(imgui.get_id(label), label)
        imgui.push_id(label)
        return True

    imgui.begin_menu = open_menu
    imgui.end_menu = imgui.pop_id

    def open_combo(label: str, preview: str, flags: int = 0) -> bool:
        """Stand in for ``begin_combo``, which holds items as a menu does."""
        see(imgui.get_id(label), label)
        imgui.push_id(label)
        return True

    imgui.begin_combo = open_combo
    imgui.end_combo = imgui.pop_id

    new_frame: Callable[[], None] = imgui.new_frame

    def start_frame() -> None:
        labels.clear()
        count["frames"] += 1
        new_frame()

    imgui.new_frame = start_frame

    smoke: pathlib.Path = (
        pathlib.Path(__file__).resolve().parent / "gl_smoke.py"
    )
    arguments: list[str] = sys.argv[1:]
    sys.argv = [str(smoke)]
    # The smoke run saves through the program's functions, so it never draws
    # the dialogs that ask. Its last step before closing the window is to shut
    # the renderer down: just before that, open every dialog, one over the
    # other, and draw them. The smoke run is a flat script, so its names are
    # the caller's globals.
    shutdown: Callable[[GlfwRenderer], None] = GlfwRenderer.shutdown

    def dialogs_then_shutdown(renderer: GlfwRenderer) -> None:
        script: dict[str, Any] = sys._getframe(1).f_globals
        dialog: str
        for dialog in DIALOGS:
            script["app"].popups_to_open.append(dialog)
            script["run_frames"](script["app"], renderer, 3)
        shutdown(renderer)

    GlfwRenderer.shutdown = dialogs_then_shutdown
    try:
        runpy.run_path(str(smoke), run_name="__main__")
    except SystemExit as stop:
        print(f"the smoke run stopped with {stop.code}")
        return 1

    print(
        f"{count['frames']} frames, {count['widgets']} widgets seen,"
        f" {len(seen)} different labels",
    )
    if "--labels" in arguments:
        print("\n".join(sorted(seen)))
    if count["widgets"] == 0:
        print("no widget was drawn, so nothing was checked")
        return 1
    if reported:
        return 1
    print("WIDGET IDS OK")
    return 0


if __name__ == "__main__":
    sys.exit(main())
