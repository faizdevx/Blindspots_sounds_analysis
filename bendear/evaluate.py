"""Evaluation that copies TU Delft's protocol (classificationExpts.py + utilities.py).

- 4 classes: left, right, front, none
- StandardScaler + linear SVM (C=1)
- 5 folds, made per class from a shuffled table (seed 0), contiguous slices
- training data doubled by mirroring left <-> right (flip each direction block)

`grouped=True` adds a stricter check: both clips of one recording stay in the
same fold (TU Delft's folds can put a vehicle's "left" clip in training and
its "front" clip in testing).
"""
import numpy as np
import pandas as pd
from sklearn.metrics import confusion_matrix
from sklearn.model_selection import StratifiedGroupKFold
from sklearn.pipeline import Pipeline
from sklearn.preprocessing import StandardScaler
from sklearn.svm import SVC
from sklearn.utils import shuffle

CLASSES = ["front", "left", "none", "right"]
LOCATIONS = {
    "SA": ["SA1", "SA2"], "SB": ["SB1", "SB2", "SB3"],
    "DA": ["DA1", "DA2"], "DB": ["DB1", "DB2", "DB3"],
}
LOCATIONS["SAB"] = LOCATIONS["SA"] + LOCATIONS["SB"]
LOCATIONS["DAB"] = LOCATIONS["DA"] + LOCATIONS["DB"]


def _flip(X, block):
    """Mirror left/right: reverse every block of `block` direction values."""
    n = X.shape[1] // block
    return X.reshape(len(X), n, block)[:, :, ::-1].reshape(len(X), -1)


def _augment(X, y, block):
    lr = np.isin(y, ["left", "right"])
    Xf = _flip(X[lr], block)
    yf = np.where(y[lr] == "left", "right", "left")
    return np.vstack([X, Xf]), np.concatenate([y, yf])


def _fit_predict(Xtr, ytr, Xte, block, aug, C):
    if aug:
        Xtr, ytr = _augment(Xtr, ytr, block)
    model = Pipeline([("scale", StandardScaler()),
                      ("svm", SVC(kernel="linear", C=C, random_state=0))])
    model.fit(Xtr, ytr)
    return model.predict(Xte)


def _tud_folds(df, n_folds, seed):
    """Reproduce utilities.cross_validation / partitionPanda fold assignment."""
    df = shuffle(df, random_state=seed)
    folds = []
    for k in range(n_folds):
        tr_idx, te_idx = [], []
        for cls in df["Class"].unique():
            part = df[df["Class"] == cls]
            size = len(part)
            start, end = (size // n_folds) * k, (size // n_folds) * (k + 1)
            te_idx += list(part.index[start:end])
            tr_idx += list(part.index[:start]) + list(part.index[end:])
        folds.append((tr_idx, te_idx))
    return folds


def cross_validate(df, feat_cols, block, locs, n_folds=5, seed=0, aug=True,
                   C=1.0, grouped=False):
    data = df[df["Environment"].isin(LOCATIONS.get(locs, [locs]))].copy()
    if grouped:
        sgkf = StratifiedGroupKFold(n_splits=n_folds, shuffle=True, random_state=seed)
        idx = data.index.to_numpy()
        folds = [(idx[a], idx[b]) for a, b in
                 sgkf.split(data, data["Class"], groups=data["Recording ID"])]
    else:
        folds = _tud_folds(data, n_folds, seed)

    accs, cm = [], np.zeros((4, 4), int)
    for tr, te in folds:
        Xtr = data.loc[tr, feat_cols].to_numpy(float)
        ytr = data.loc[tr, "Class"].to_numpy()
        Xte = data.loc[te, feat_cols].to_numpy(float)
        yte = data.loc[te, "Class"].to_numpy()
        pred = _fit_predict(Xtr, ytr, Xte, block, aug, C)
        accs.append(float(np.mean(pred == yte)))
        cm += confusion_matrix(yte, pred, labels=CLASSES)
    return {"accuracy": float(np.mean(accs)), "std": float(np.std(accs)),
            "n": int(len(data)), "confusion": cm.tolist()}


def generalise(df, feat_cols, block, train_locs, test_locs, aug=True, C=1.0):
    """Train on one environment type, test on the other (TU Delft Table IV)."""
    tr = df[df["Environment"].isin(LOCATIONS[train_locs])]
    te = df[df["Environment"].isin(LOCATIONS[test_locs])]
    pred = _fit_predict(tr[feat_cols].to_numpy(float), tr["Class"].to_numpy(),
                        te[feat_cols].to_numpy(float), block, aug, C)
    yte = te["Class"].to_numpy()
    return {"accuracy": float(np.mean(pred == yte)), "n": int(len(te)),
            "confusion": confusion_matrix(yte, pred, labels=CLASSES).tolist()}
