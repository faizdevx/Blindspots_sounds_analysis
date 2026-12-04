"""Microphone geometry of the OVAD 56-mic array and the 4-mic subsets we test."""
import re
from pathlib import Path

import numpy as np

# "Point N" numbers from ourmicarray_56.xml (1-based, as written in the file).
# Channel index in the WAV files = point number - 1.
MIC_SETS = {
    # ~14 cm across, close to the 17 cm cross we plan to build on an ESP32.
    "compact4": [51, 50, 13, 55],
    # Four mics spread over the whole 0.8 m frame, to see what spacing buys.
    "wide4": None,  # filled in by pick_wide()
}


def load_positions(xml_path):
    """Return a (56, 2) array of (x, y) in metres, x = left/right, y = up/down."""
    text = Path(xml_path).read_text()
    pts = re.findall(r'Name="Point (\d+)"\s+x="([-\d.e]+)"\s+y="([-\d.e]+)"', text)
    pts = sorted((int(n), float(x), float(y)) for n, x, y in pts)
    if len(pts) != 56 or [p[0] for p in pts] != list(range(1, 57)):
        raise ValueError(f"expected Points 1..56 in {xml_path}")
    return np.array([[x, y] for _, x, y in pts])


def pick_wide(pos):
    """Four mics near the corners of the frame (left-up, left-down, right-up, right-down)."""
    corners = [(-1, 1), (-1, -1), (1, 1), (1, -1)]
    chosen = []
    for sx, sy in corners:
        score = sx * pos[:, 0] + 0.5 * sy * pos[:, 1]
        chosen.append(int(np.argmax(score)) + 1)
    return chosen


def mic_set(name, pos):
    if name == "all56":
        return list(range(1, 57))
    if name == "wide4":
        return pick_wide(pos)
    return MIC_SETS[name]


def to_pra_array(pos, points):
    """3 x M array in the layout TU Delft used: row0 = 0 (forward), row1 = x, row2 = y.

    pyroomacoustics then scans azimuth in the row0/row1 plane, i.e. from far
    left (-90 deg) through straight ahead (0) to far right (+90 deg).
    """
    idx = [p - 1 for p in points]
    arr = np.zeros((3, len(idx)))
    arr[1] = pos[idx, 0]
    arr[2] = pos[idx, 1]
    return arr
