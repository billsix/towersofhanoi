"""Print the WCAG contrast of candidate label colours on hanoi's backgrounds.

The backgrounds are the white of a list, the pale selected row the coloured
wx lists draw, the board's dark gradient (top and bottom), and a dark
terminal. Run with any Python 3: python3 contrast.py
"""

# ruff: noqa: T201

CANDIDATES: dict[str, tuple[int, int, int]] = {
    "blue (old 1)": (70, 130, 200),
    "yellow (old 2)": (230, 195, 70),
    "red (old 3)": (220, 90, 80),
    "bluish green #009E73": (0, 158, 115),
    "green #00855F": (0, 133, 95),
    "orange #E69F00": (230, 159, 0),
    "dark orange #C26A00": (194, 106, 0),
    "vermillion #D55E00": (213, 94, 0),
    "reddish purple #CC79A7": (204, 121, 167),
    "purple #B0508C": (176, 80, 140),
    "magenta #C0398F": (192, 57, 143),
}
BACKGROUNDS: dict[str, tuple[int, int, int]] = {
    "white": (255, 255, 255),
    "selected #E4E4E4": (228, 228, 228),
    "GTK blue": (53, 132, 228),
    "board top": (45, 52, 68),
    "board bottom": (20, 26, 38),
}


def luminance(rgb: tuple[int, int, int]) -> float:
    """WCAG relative luminance of an sRGB colour."""

    def linear(channel: int) -> float:
        """One channel, linearized."""
        c: float = channel / 255
        return c / 12.92 if c <= 0.04045 else ((c + 0.055) / 1.055) ** 2.4

    r, g, b = (linear(channel) for channel in rgb)
    return 0.2126 * r + 0.7152 * g + 0.0722 * b


def contrast(a: tuple[int, int, int], b: tuple[int, int, int]) -> float:
    """WCAG contrast ratio of two colours."""
    la: float = luminance(a)
    lb: float = luminance(b)
    return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)


print(f"{'':24}" + "".join(f"{name:>18}" for name in BACKGROUNDS))
for name, rgb in CANDIDATES.items():
    print(
        f"{name:24}"
        + "".join(f"{contrast(rgb, bg):18.2f}" for bg in BACKGROUNDS.values())
    )
