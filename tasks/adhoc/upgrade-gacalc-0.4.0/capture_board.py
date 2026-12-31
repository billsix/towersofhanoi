"""Save what the 3D board draws and what it picks, to compare two versions.

    python capture_board.py OUT.npz

Runs `hanoigame.hanoigl` from PYTHONPATH in a window (it needs an X
display) and writes six frames, each after fixed steps, and the ID that
`pick_at` returns on a grid of window points.  Two runs of the same code write
equal arrays.
"""

import sys

import glfw
import numpy as np
import OpenGL.GL as GL
from imgui_bundle import imgui
from imgui_bundle.python_backends.glfw_backend import GlfwRenderer
from numpy.typing import NDArray

from hanoigame.hanoigl import HanoiGL

GRID: int = 16  # window points per side of the picking grid


def photograph(
    app: HanoiGL,
    renderer: GlfwRenderer,
    window: object,
    frames: int = 3,
) -> NDArray[np.uint8]:
    """Draw `frames` frames of 1/60 s and return the last one's pixels."""
    _frame: int
    for _frame in range(frames):
        glfw.poll_events()
        renderer.process_inputs()
        # A dialog dims the board over time; a whole second finishes that.
        imgui.get_io().delta_time = 1.0
        app.frame(1 / 60)
        renderer.render(imgui.get_draw_data())
    width: int
    height: int
    width, height = glfw.get_framebuffer_size(window)
    GL.glReadBuffer(GL.GL_BACK)
    GL.glPixelStorei(GL.GL_PACK_ALIGNMENT, 1)
    data: bytes = bytes(
        GL.glReadPixels(0, 0, width, height, GL.GL_RGB, GL.GL_UNSIGNED_BYTE)
    )
    return np.frombuffer(data, np.uint8).reshape(height, width, 3)


def picks(app: HanoiGL) -> NDArray[np.int64]:
    """The ID under each point of a grid over the 1280 x 800 window."""
    return np.array(
        [
            app.pick_at(1280 * (i + 0.5) / GRID, 800 * (j + 0.5) / GRID)
            for j in range(GRID)
            for i in range(GRID)
        ]
    )


def main(out: str) -> None:
    """Open the board, step it through its states, and save `out`."""
    assert glfw.init(), "glfw.init failed"
    glfw.window_hint(glfw.CONTEXT_VERSION_MAJOR, 3)
    glfw.window_hint(glfw.CONTEXT_VERSION_MINOR, 3)
    glfw.window_hint(glfw.OPENGL_PROFILE, glfw.OPENGL_CORE_PROFILE)
    window: object = glfw.create_window(1280, 800, "capture", None, None)
    glfw.make_context_current(window)
    GL.glBindVertexArray(GL.glGenVertexArrays(1))
    imgui.create_context()
    imgui.get_io().set_ini_filename("")
    renderer: GlfwRenderer = GlfwRenderer(window)
    app: HanoiGL = HanoiGL(window, num_disks=5)
    saved: dict[str, NDArray] = {"start": photograph(app, renderer, window)}
    saved["start_picks"] = picks(app)
    saved["after_picking"] = photograph(app, renderer, window)
    app.make_move(1, 3)
    saved["moved"] = photograph(app, renderer, window, frames=100)
    saved["moved_picks"] = picks(app)
    app.camera.yaw = app.camera.target_yaw = 0.7
    app.camera.pitch = app.camera.target_pitch = 0.6
    app.show_pick_buffer = True
    saved["ids"] = photograph(app, renderer, window)
    app.show_pick_buffer = False
    saved["turned"] = photograph(app, renderer, window)
    saved["turned_picks"] = picks(app)
    app.new_game(3)
    saved["three"] = photograph(app, renderer, window)
    assert GL.glGetError() == GL.GL_NO_ERROR
    np.savez_compressed(out, **saved)
    name: str
    array: NDArray
    for name, array in saved.items():
        print(name, array.shape, len(np.unique(array)), "values")
    glfw.terminate()


if __name__ == "__main__":
    main(sys.argv[1])
