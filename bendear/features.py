"""Direction features from a 1-second multichannel clip.

srp_feature  - the same SRP-PHAT direction map TU Delft used, on any subset of mics.
gcc_feature  - GCC-PHAT time-delay curves for every mic pair (a cheap ESP32-style feature).
"""
import itertools

import numpy as np
import pyroomacoustics as pra
from scipy import signal

SOUND_SPEED = 343.0

# TU Delft's settings (utilities.AudioData defaults).
RES = 30               # directions from -90 to +90 deg
FREQ_RANGE = (50, 1500)
NFFT = 512
L = 2                  # the 1 s clip is split into 2 halves


def _stft(clip, fs, nfft=NFFT):
    return np.stack([signal.stft(clip[:, c], fs, nperseg=nfft)[2] for c in range(clip.shape[1])])


def srp_feature(clip, fs, pra_array):
    """clip: (samples, mics) float array. Returns RES * L values."""
    doa = pra.doa.algorithms["SRP"](
        pra_array, fs, NFFT,
        azimuth=np.linspace(-90.0, 90.0, RES) * np.pi / 180, max_four=4)
    X = _stft(clip, fs)
    dt = X.shape[-1] // L
    out = []
    for i in range(L):
        doa.locate_sources(X[:, :, i * dt:(i + 1) * dt], freq_range=list(FREQ_RANGE))
        out.append(np.array(doa.grid.values, dtype=float))
    return np.concatenate(out)


def gcc_feature(clip, fs, xs, n_lags=15):
    """GCC-PHAT for every mic pair, sampled at n_lags delays covering the
    physically possible range for that pair (from its x-spacing), per half second.

    xs: x position (m) of each mic in the clip, same order as the columns.
    Lags run from "sound from far left" to "sound from far right", so the
    feature flips cleanly for left/right augmentation.
    """
    X = _stft(clip, fs)
    freqs = np.fft.rfftfreq(NFFT, 1 / fs)
    band = (freqs >= FREQ_RANGE[0]) & (freqs <= FREQ_RANGE[1])
    f = freqs[band]
    X = X[:, band, :]
    dt = X.shape[-1] // L
    out = []
    for seg in range(L):
        Xs = X[:, :, seg * dt:(seg + 1) * dt]
        for a, b in itertools.combinations(range(clip.shape[1]), 2):
            cross = (Xs[a] * np.conj(Xs[b])).sum(axis=1)
            cross = cross / (np.abs(cross) + 1e-12)
            # delay of b relative to a for a source at angle theta (far field)
            spacing = xs[b] - xs[a]
            if abs(spacing) < 1e-6:
                spacing = 1e-6
            theta = np.linspace(-np.pi / 2, np.pi / 2, n_lags)
            tau = spacing * np.sin(theta) / SOUND_SPEED
            steer = np.exp(-2j * np.pi * np.outer(tau, f))
            out.append(np.real(steer @ np.conj(cross)) / len(f))
    return np.concatenate(out)
