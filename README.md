<p align="center"><img src="docs/icon.png" width="110" alt="BendEar icon"></p>

# BendEar: hear a vehicle around a blind bend

BendEar is a listening pole for blind bends. Microphones hear a car or bike coming
from the other side before anyone can see it, and a sign warns drivers.

This repo holds **step 1**: a computer test of whether **4 cheap microphones** can
do the job that a 56-microphone research array does. It also has a **phone app**
that recognises road sounds through the phone's own microphone.

## Step 1 result

**Target: above 80% correct, against TU Delft's 92%. Result: 86.9% with 4 microphones 14 cm apart. Passed.**

| Microphones | Parked car | Strict check ¹ | Moving car | New place ² |
|---|---|---|---|---|
| All 56 (TU Delft's setup, our rerun) | 91.3% | 91.0% | 78.1% | 66–78% |
| **4 mics, 14 cm apart, 300–4000 Hz** | **86.9%** | **87.0%** | 65.6% | 63–79% |
| 4 mics, 78 cm apart (corners of the frame) | 87.4% | 86.5% | 64.0% | 71–73% |
| 4 mics, 14 cm apart, TU Delft's 50–1500 Hz | 68.4% | 67.9% | 56.3% | 59–60% |

Each recording is sorted into one of 4 answers: vehicle coming from the **left**,
from the **right**, already **in front**, or **none**. Picking at random would
score 25%. The "parked car" column is the one that matters for BendEar, because
a pole never moves.

¹ TU Delft's folds can put one clip of a vehicle in training and another clip of
the *same* vehicle in testing. The strict check keeps each recording in one fold.
It changes the result by less than 1 point.
² Trained at one type of junction, tested at the other.

### What this means

- **Small works, but only at higher pitches.** With TU Delft's frequency band
  (50–1500 Hz), 4 mics 14 cm apart score only 68%. Low sounds have wavelengths
  much longer than 14 cm, so both mics hear almost the same thing. Using
  300–4000 Hz instead brings the same 4 mics to 86.9%. This is one change, tried
  once, for that physical reason. It was not tuned by trying many bands.
- **Spreading the mics wider also works** (87.4% at 78 cm) without changing the band.
- **False alarms are the weak spot.** For "none", the 14 cm set was right 81.5% of
  the time. In about 1 of 6 quiet moments, it wrongly reported a vehicle.
  Per answer: front 91.9%, left 83.0%, right 90.5%, none 81.5%.
- **A new place is much harder** (63–79%). A real pole will need a few minutes of
  recordings from its own bend.
- These recordings are from Delft, the Netherlands: quiet streets, brick walls and
  a car-mounted array. Indian hill roads will sound different. Step 3 (a real bend)
  is still needed.

Full numbers, including confusion matrices: [`results/step1_results.json`](results/step1_results.json).

### Which 4 microphones

From the 56-mic array file (`ourmicarray_56.xml`, "Point" numbers):

| Set | Points | Left-right positions |
|---|---|---|
| 14 cm apart | 51, 50, 13, 55 | +7.2, −7.2, −3.6, −3.6 cm |
| 78 cm apart | 1, 43, 22, 31 | −39.2, −39.2, +39.2, +39.2 cm |

## Run it yourself

```powershell
python -m venv .venv
.venv\Scripts\python -m pip install -r requirements.txt
git clone https://github.com/tudelft-iv/occluded_vehicle_acoustic_detection tud

# 1. Check our code reproduces TU Delft (uses their published features, no download)
.venv\Scripts\python scripts\reproduce_baseline.py --tud tud

# 2. Download ovad_dataset_samples.zip (8.4 GB) from https://data.4tu.nl/datasets/07c5956a-fd5f-411f-9b4e-ffe7eb7dec5f
#    and unzip it, then:
.venv\Scripts\python scripts\extract_features.py --samples path\to\samples --tud tud
.venv\Scripts\python scripts\extract_features.py --samples path\to\samples --tud tud --sets compact4 --freq 300 4000 --tag _hf
.venv\Scripts\python scripts\run_experiments.py --tud tud
```

Our 56-mic features match TU Delft's published ones (correlation 0.998), and
their 92% reproduces as 91.3%.

| File | What it does |
|---|---|
| `bendear/mics.py` | Mic positions and the 4-mic sets |
| `bendear/features.py` | Direction features: SRP-PHAT (TU Delft's) and GCC-PHAT |
| `bendear/evaluate.py` | TU Delft's test method, plus the strict version |
| `scripts/` | Reproduce, extract, score |

## The phone app

<img src="docs/app_screenshot.png" width="260" align="right" alt="BendEar app screenshot">

**Download: [`release/BendEar.apk`](release/BendEar.apk)** (8 MB, Android 8 or newer).
To install, open the file on your phone and allow installs from that source.

| Feature | Status |
|---|---|
| Sound type: horn, siren, motorbike, truck/bus, car, bicycle, traffic | **Live.** Google's YAMNet model runs on the phone, twice a second |
| Left / right arrow | **Live if your phone gives two separate mic streams.** The app checks this itself. If not, it shows *coming soon* |
| Distance in metres | Coming soon (needs the radar add-on) |
| Hidden vehicle at a blind bend | Coming soon (needs the 4-mic board) |

Horns and sirens also make the phone vibrate. Everything runs on the phone:
no internet, and no audio is saved.

**Tested in the Android emulator:** a car-horn clip was recognised as HORN (74%)
and an engine clip as CAR (59–67%). A siren clip was mixed: SIREN scored up to 80%,
but YAMNet's top guess was often "Opera". Live recording runs at 48 kHz in stereo.
The left/right maths passes 7 checks on the PC (run on every build). The emulator
microphone hears nothing real, so **the arrow has not been tried on a real phone yet.**

Build: `powershell -ExecutionPolicy Bypass -File android\build.ps1`
(Android SDK 34 and JDK 17; downloads the model and TensorFlow Lite with checksum checks).

**BendEar is an aid, not a safety device.** No warning never means the road is clear.

## Credits and licences

- Data: OVAD dataset from Schulz, Mattar, Hehn and Kooij, "Hearing What You Cannot
  See: Acoustic Vehicle Detection Around Corners", IEEE RA-L 6(2), 2021,
  doi:10.1109/LRA.2021.3062254. Licensed CC BY-NC-SA (non-commercial). This repo
  contains no audio from it.
- Method: SRP-PHAT features and test method follow
  [tudelft-iv/occluded_vehicle_acoustic_detection](https://github.com/tudelft-iv/occluded_vehicle_acoustic_detection).
- App: [YAMNet](https://github.com/tensorflow/models/tree/master/research/audioset/yamnet)
  and TensorFlow Lite, both Apache 2.0.
