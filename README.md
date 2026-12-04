<p align="center"><img src="docs/icon.png" width="96" alt="BendEar icon"></p>

# BendEar

Hear a vehicle coming around a blind bend before you can see it.

## Step 1: can 4 mics do it?

Tested on TU Delft's recordings, using 4 of their 56 microphones. Target: above 80%.

| Microphones | Parked car | Moving car |
|---|---|---|
| All 56 (TU Delft, rerun) | 91.3% | 78.1% |
| **4 mics, 14 cm apart, 300–4000 Hz** | **86.9%** | 65.6% |
| 4 mics, 78 cm apart | 87.4% | 64.0% |

At a new place, accuracy drops to 63–79%. Full numbers are in [`results/`](results/).

```powershell
pip install -r requirements.txt
git clone https://github.com/tudelft-iv/occluded_vehicle_acoustic_detection tud
python scripts\reproduce_baseline.py --tud tud
python scripts\extract_features.py --samples <samples> --tud tud
python scripts\extract_features.py --samples <samples> --tud tud --sets compact4 --freq 300 4000 --tag _hf
python scripts\run_experiments.py --tud tud
```

The samples come from the [OVAD dataset](https://data.4tu.nl/datasets/07c5956a-fd5f-411f-9b4e-ffe7eb7dec5f).

## Phone app

**[Download BendEar.apk](release/BendEar.apk)** (Android 8 or newer)

- Sound type (horn, siren, bike, car): live
- Left / right arrow: live if the phone records stereo, otherwise "coming soon"
- Distance, and a hidden vehicle at a bend: coming soon

Build it with `powershell -ExecutionPolicy Bypass -File android\build.ps1`.

BendEar is an aid, not a safety device.

## Credits

- Data: Schulz et al., "Hearing What You Cannot See", IEEE RA-L 2021 (CC BY-NC-SA). No audio is included here.
- Model: YAMNet with TensorFlow Lite (Apache 2.0).
