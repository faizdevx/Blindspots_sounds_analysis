package com.faiz.bendear;

import android.annotation.SuppressLint;
import android.content.Context;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.MediaRecorder;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Records the phone mic, and:
 *  1. checks whether the phone gives two different mic streams (stereo),
 *  2. if so, estimates left/right with GCC-PHAT (time difference between the mics),
 *  3. resamples to 16 kHz mono and runs YAMNet twice a second.
 */
final class AudioEngine {
    enum Stereo { CHECKING, TWO_MICS, ONE_MIC }

    /** Snapshot shown by the UI. */
    static final class State {
        volatile boolean running;
        volatile float level;               // 0..1, loudness
        volatile Stereo stereo = Stereo.CHECKING;
        volatile String source = "";
        volatile boolean dirValid;          // direction has a fresh, confident estimate
        volatile float dirAngle;            // -90 (left) .. +90 (right)
        volatile float dirConfidence;
        volatile SoundModel.Result sound;
        volatile String error;
    }

    private static final int RATE = 48000;
    private static final int FRAME = 2048;               // per channel, ~43 ms
    private static final int MAX_LAG = 40;               // samples; covers mics up to ~28 cm apart
    private static final float ASSUMED_LAG = 20f;        // ~14 cm, a typical top-to-bottom mic gap
    private static final float F_LO = 300, F_HI = 4000;

    final State state = new State();
    private final Context ctx;
    private final SoundModel model;
    private final AtomicBoolean busy = new AtomicBoolean();
    private final ExecutorService modelThread = Executors.newSingleThreadExecutor();
    private Thread thread;
    private volatile boolean stop;
    volatile boolean flip;

    // 16 kHz ring for YAMNet
    private final float[] ring = new float[SoundModel.INPUT];
    private int ringPos, sinceRun;

    private Direction dir;
    private int quietFrames;
    private float noiseFloor = 0.002f;

    // 48k -> 16k low-pass
    private final float[] fir = makeLowpass(31, 7000f / RATE);
    private final float[] hist = new float[31];
    private int histPos, decim;

    AudioEngine(Context ctx, SoundModel model) {
        this.ctx = ctx;
        this.model = model;
    }

    void start() {
        if (thread != null) return;
        stop = false;
        thread = new Thread(this::run, "BendEarAudio");
        thread.start();
    }

    void stop() {
        stop = true;
        if (thread != null) try { thread.join(1500); } catch (InterruptedException ignored) { }
        thread = null;
        state.running = false;
    }

    void release() {
        stop();
        modelThread.shutdownNow();
    }

    @SuppressLint("MissingPermission")
    private AudioRecord open(int channels) {
        int[] sources = {MediaRecorder.AudioSource.UNPROCESSED, MediaRecorder.AudioSource.CAMCORDER,
                MediaRecorder.AudioSource.MIC};
        String[] names = {"raw mic", "camcorder mic", "standard mic"};
        AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        boolean unprocessed = "true".equals(am.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED));
        for (int i = 0; i < sources.length; i++) {
            if (i == 0 && !unprocessed) continue;
            int min = AudioRecord.getMinBufferSize(RATE, channels, AudioFormat.ENCODING_PCM_16BIT);
            if (min <= 0) continue;
            try {
                AudioRecord rec = new AudioRecord(sources[i], RATE, channels, AudioFormat.ENCODING_PCM_16BIT,
                        Math.max(min, FRAME * 8 * 2));
                if (rec.getState() == AudioRecord.STATE_INITIALIZED) {
                    state.source = names[i];
                    return rec;
                }
                rec.release();
            } catch (Exception ignored) { }
        }
        return null;
    }

    private void run() {
        AudioRecord rec = open(AudioFormat.CHANNEL_IN_STEREO);
        boolean stereo = rec != null && rec.getChannelCount() == 2;
        if (rec == null) rec = open(AudioFormat.CHANNEL_IN_MONO);
        if (rec == null) {
            state.error = "Could not open the microphone.";
            return;
        }
        int ch = stereo ? 2 : 1;
        state.stereo = stereo ? Stereo.CHECKING : Stereo.ONE_MIC;
        state.dirValid = false;
        dir = new Direction(FRAME, RATE, MAX_LAG, ASSUMED_LAG, F_LO, F_HI);
        short[] buf = new short[FRAME * ch];
        float[] left = new float[FRAME], right = new float[FRAME];
        state.running = true;
        state.error = null;
        rec.startRecording();
        try {
            while (!stop) {
                int got = 0;
                while (got < buf.length && !stop) {
                    int n = rec.read(buf, got, buf.length - got);
                    if (n <= 0) { state.error = "Microphone stopped (code " + n + ")."; return; }
                    got += n;
                }
                double sq = 0;
                for (int i = 0; i < FRAME; i++) {
                    left[i] = buf[i * ch] / 32768f;
                    right[i] = ch == 2 ? buf[i * ch + 1] / 32768f : left[i];
                    float m = (left[i] + right[i]) * 0.5f;
                    sq += m * m;
                    pushMono48(m);
                }
                float rms = (float) Math.sqrt(sq / FRAME);
                // rms 1e-4 (very quiet) -> 0, rms 1 (full scale) -> 1
                state.level = Math.max(0f, Math.min(1f, (float) (Math.log10(rms + 1e-6) + 4) / 4f));
                noiseFloor = rms < noiseFloor ? 0.9f * noiseFloor + 0.1f * rms : noiseFloor * 1.002f + 1e-7f;
                if (ch == 2) {
                    dir.checkStereo(left, right, rms);
                    state.stereo = dir.stereo == Direction.TWO_MICS ? Stereo.TWO_MICS
                            : dir.stereo == Direction.ONE_MIC ? Stereo.ONE_MIC : Stereo.CHECKING;
                    if (state.stereo == Stereo.TWO_MICS) {
                        if (rms >= noiseFloor * 3 && rms >= 0.004f) {
                            quietFrames = 0;
                            dir.addFrame(left, right, 9, flip);
                        } else if (++quietFrames > 20 && !dir.pending()) {
                            dir.valid = false;                  // ~1 s of quiet: hide the arrow
                        }
                        state.dirValid = dir.valid;
                        state.dirAngle = dir.angle;
                        state.dirConfidence = dir.confidence;
                    }
                }
            }
        } finally {
            rec.stop();
            rec.release();
            state.running = false;
        }
    }

    /** Low-pass + keep every 3rd sample: 48 kHz -> 16 kHz, then feed YAMNet every 0.5 s. */
    private void pushMono48(float x) {
        hist[histPos] = x;
        histPos = (histPos + 1) % hist.length;
        if (++decim < 3) return;
        decim = 0;
        float y = 0;
        for (int i = 0; i < fir.length; i++) y += fir[i] * hist[(histPos + i) % hist.length];
        ring[ringPos] = y;
        ringPos = (ringPos + 1) % ring.length;
        if (++sinceRun >= 8000) {
            sinceRun = 0;
            runModel();
        }
    }

    private void runModel() {
        if (!busy.compareAndSet(false, true)) return;     // skip if the last run is still going
        final float[] wave = new float[ring.length];
        for (int i = 0; i < ring.length; i++) wave[i] = ring[(ringPos + i) % ring.length];
        modelThread.execute(() -> {
            try { state.sound = model.classify(wave); }
            catch (Exception e) { state.error = "Sound model failed: " + e.getMessage(); }
            finally { busy.set(false); }
        });
    }

    private static float[] makeLowpass(int taps, float cutoff) {
        float[] h = new float[taps];
        float sum = 0;
        int m = taps - 1;
        for (int i = 0; i < taps; i++) {
            double t = i - m / 2.0;
            double sinc = t == 0 ? 2 * cutoff : Math.sin(2 * Math.PI * cutoff * t) / (Math.PI * t);
            double w = 0.54 - 0.46 * Math.cos(2 * Math.PI * i / m);
            h[i] = (float) (sinc * w);
            sum += h[i];
        }
        for (int i = 0; i < taps; i++) h[i] /= sum;
        return h;
    }
}
