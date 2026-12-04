"""Reproduce TU Delft's 56-mic numbers from their published features.

Needs only config/extracted_features.csv from
https://github.com/tudelft-iv/occluded_vehicle_acoustic_detection

    python scripts/reproduce_baseline.py --tud path/to/occluded_vehicle_acoustic_detection
"""
import argparse
import json
import sys
from pathlib import Path

import pandas as pd

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from bendear.evaluate import cross_validate, generalise  # noqa: E402


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--tud", required=True, help="clone of TU Delft's repo")
    ap.add_argument("--out", default="results/baseline_56mic_published_features.json")
    args = ap.parse_args()

    df = pd.read_csv(Path(args.tud) / "config" / "extracted_features.csv")
    feats = [c for c in df.columns if c.startswith("feat")]
    res = {"cross_validation": {}, "grouped_cross_validation": {}, "generalisation": {}}
    for locs in ["SAB", "SA", "SB", "DAB", "DA", "DB"]:
        res["cross_validation"][locs] = cross_validate(df, feats, 30, locs)
        res["grouped_cross_validation"][locs] = cross_validate(df, feats, 30, locs, grouped=True)
    for tr, te in [("SB", "SA"), ("SA", "SB"), ("DB", "DA"), ("DA", "DB")]:
        res["generalisation"][f"{tr}->{te}"] = generalise(df, feats, 30, tr, te)

    Path(args.out).parent.mkdir(parents=True, exist_ok=True)
    Path(args.out).write_text(json.dumps(res, indent=1))
    for k, v in res.items():
        print(k, {name: round(r["accuracy"], 3) for name, r in v.items()})


if __name__ == "__main__":
    main()
