"""Compute direction features from the OVAD 1-second samples for several mic sets.

    python scripts/extract_features.py --samples path/to/samples --tud path/to/tud_repo

Writes features/<set>_<kind>.csv (one row per clip) plus the sample labels.
"""
import argparse
import sys
from concurrent.futures import ProcessPoolExecutor
from pathlib import Path

import numpy as np
import pandas as pd
import soundfile as sf

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from bendear import features, mics  # noqa: E402

SETS = ["compact4", "wide4", "all56"]


def _set_band(band):
    features.FREQ_RANGE = tuple(band)


def _one(job):
    path, plan = job
    clip, fs = sf.read(path, dtype="float64", always_2d=True)
    out = {}
    for name, points, arr, xs in plan:
        sub = clip[:, [p - 1 for p in points]]
        out[(name, "srp")] = features.srp_feature(sub, fs, arr)
        if len(points) <= 8:
            out[(name, "gcc")] = features.gcc_feature(sub, fs, xs)
    return out


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--samples", required=True, help="folder with SampleLog.csv")
    ap.add_argument("--tud", required=True, help="clone of TU Delft's repo (for mic positions)")
    ap.add_argument("--out", default="features")
    ap.add_argument("--workers", type=int, default=6)
    ap.add_argument("--limit", type=int, default=None, help="only first N clips (for testing)")
    ap.add_argument("--sets", nargs="+", default=SETS, help="mic sets to compute")
    ap.add_argument("--freq", nargs=2, type=float, default=None,
                    help="frequency band in Hz (default 50 1500, TU Delft's)")
    ap.add_argument("--tag", default="", help="suffix for the output files, e.g. _hf")
    args = ap.parse_args()

    if args.freq:
        features.FREQ_RANGE = tuple(args.freq)
    pos = mics.load_positions(Path(args.tud) / "config" / "ourmicarray_56.xml")
    plan = []
    for name in args.sets:
        points = mics.mic_set(name, pos)
        plan.append((name, points, mics.to_pra_array(pos, points), pos[[p - 1 for p in points], 0]))
        if name != "all56":
            print(name, "points", points, "x (cm)", np.round(pos[[p - 1 for p in points], 0] * 100, 1))

    samples = Path(args.samples)
    log = pd.read_csv(samples / "SampleLog.csv")
    if args.limit:
        log = log.head(args.limit)
    jobs = [(str(samples / r.Class / f"{r.ID}.wav"), plan) for r in log.itertuples()]

    with ProcessPoolExecutor(args.workers, initializer=_set_band, initargs=(features.FREQ_RANGE,)) as ex:
        results = list(ex.map(_one, jobs, chunksize=4))

    out = Path(args.out)
    out.mkdir(parents=True, exist_ok=True)
    meta = log[["Class", "ID", "Environment", "T0", "Recording ID"]].reset_index(drop=True)
    for key in results[0]:
        X = np.stack([r[key] for r in results])
        df = pd.DataFrame(X, columns=[f"feat{i}" for i in range(X.shape[1])])
        pd.concat([df, meta], axis=1).to_csv(out / f"{key[0]}_{key[1]}{args.tag}.csv", index=False)
        print("wrote", out / f"{key[0]}_{key[1]}{args.tag}.csv", X.shape)


if __name__ == "__main__":
    main()
