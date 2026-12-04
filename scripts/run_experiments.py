"""Score every feature file with TU Delft's protocol and write a results table.

    python scripts/run_experiments.py --features features --tud path/to/tud_repo
"""
import argparse
import json
import sys
from pathlib import Path

import numpy as np
import pandas as pd

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from bendear.evaluate import cross_validate, generalise  # noqa: E402

BLOCK = {"srp": 30, "gcc": 15}
TARGET = 0.80


def check_against_published(features_dir, tud):
    """Our all-56 SRP features should match the ones TU Delft published."""
    ours = pd.read_csv(Path(features_dir) / "all56_srp.csv").set_index("ID")
    theirs = pd.read_csv(Path(tud) / "config" / "extracted_features.csv").set_index("ID")
    common = ours.index.intersection(theirs.index)
    cols = [c for c in theirs.columns if c.startswith("feat")]
    a = ours.loc[common, cols].to_numpy(float).ravel()
    b = theirs.loc[common, cols].to_numpy(float).ravel()
    return {"clips_compared": int(len(common)),
            "max_abs_diff": float(np.max(np.abs(a - b))),
            "correlation": float(np.corrcoef(a, b)[0, 1])}


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--features", default="features")
    ap.add_argument("--tud", required=True)
    ap.add_argument("--out", default="results")
    args = ap.parse_args()

    out = Path(args.out)
    out.mkdir(parents=True, exist_ok=True)
    results = {"feature_check": check_against_published(args.features, args.tud), "runs": {}}
    print("feature check:", results["feature_check"])

    rows = []
    for f in sorted(Path(args.features).glob("*_*.csv")):
        name = f.stem
        kind = name.split("_")[1]                 # srp / gcc (an optional tag may follow)
        df = pd.read_csv(f)
        feats = [c for c in df.columns if c.startswith("feat")]
        r = {"n_features": len(feats), "cv": {}, "grouped_cv": {}, "generalisation": {}}
        for locs in ["SAB", "SA", "SB", "DAB"]:
            r["cv"][locs] = cross_validate(df, feats, BLOCK[kind], locs)
            r["grouped_cv"][locs] = cross_validate(df, feats, BLOCK[kind], locs, grouped=True)
        for tr, te in [("SB", "SA"), ("SA", "SB")]:
            r["generalisation"][f"{tr}->{te}"] = generalise(df, feats, BLOCK[kind], tr, te)
        results["runs"][name] = r
        rows.append({
            "features": name,
            "parked (SAB)": r["cv"]["SAB"]["accuracy"],
            "parked, strict folds": r["grouped_cv"]["SAB"]["accuracy"],
            "moving (DAB)": r["cv"]["DAB"]["accuracy"],
            "new place SB->SA": r["generalisation"]["SB->SA"]["accuracy"],
            "new place SA->SB": r["generalisation"]["SA->SB"]["accuracy"],
        })
        print(rows[-1])

    (out / "step1_results.json").write_text(json.dumps(results, indent=1))
    table = pd.DataFrame(rows)
    pct = table.copy()
    for c in pct.columns[1:]:
        pct[c] = (pct[c] * 100).round(1)
    (out / "step1_results.md").write_text(pct.to_markdown(index=False) + "\n")
    print(pct.to_string(index=False))


if __name__ == "__main__":
    main()
