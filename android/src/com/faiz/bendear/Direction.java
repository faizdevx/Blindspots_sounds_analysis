package com.faiz.bendear;

import java.util.Arrays;

/**
 * Pure-Java sound maths (no Android classes), so it can be tested on a PC:
 *  - stereo check: are the two channels really two different mics?
 *  - GCC-PHAT: how much later does the sound reach one mic than the other?
 */
final class Direction {
    static final int CHECKING = 0, TWO_MICS = 1, ONE_MIC = 2;

    final int frame, rate, maxLag;
    final float assumedLag;
    private final Fft fft;
    private final float[] win, lRe, lIm, rRe, rIm, accRe, accIm, corr;
    private final int kLo, kHi;
    private int accFrames;

    // stereo check
    int stereo = CHECKING;
    private double diffEnergy, sumEnergy;
    private int activeFrames, totalFrames;

    // last estimate
    boolean valid;
    float angle, confidence, lastLag;

    Direction(int frame, int rate, int maxLag, float assumedLag, float fLo, float fHi) {
        this.frame = frame; this.rate = rate; this.maxLag = maxLag; this.assumedLag = assumedLag;
        fft = new Fft(frame);
        win = new float[frame];
        for (int i = 0; i < frame; i++) win[i] = (float) (0.5 - 0.5 * Math.cos(2 * Math.PI * i / frame));
        lRe = new float[frame]; lIm = new float[frame]; rRe = new float[frame]; rIm = new float[frame];
        kLo = (int) Math.ceil(fLo * frame / rate);
        kHi = (int) Math.floor(fHi * frame / rate);
        accRe = new float[kHi + 1];
        accIm = new float[kHi + 1];
        corr = new float[2 * maxLag + 1];
    }

    /** Some phones copy one mic into both channels. Identical channels = one mic. */
    void checkStereo(float[] l, float[] r, float rms) {
        if (stereo != CHECKING) return;
        totalFrames++;
        if (rms < 0.003f) {
            if (totalFrames > 1200) stereo = ONE_MIC;      // ~50 s with no sound: give up
            return;
        }
        double d = 0, s = 0;
        for (int i = 0; i < frame; i++) {
            float x = l[i] - r[i];
            d += x * x;
            s += l[i] * l[i] + r[i] * r[i];
        }
        diffEnergy += d;
        sumEnergy += s;
        if (++activeFrames >= 35) {                          // ~1.5 s of real sound
            stereo = diffEnergy / (sumEnergy + 1e-12) < 1e-4 ? ONE_MIC : TWO_MICS;
        }
    }

    /**
     * Add one loud frame. After `framesPerEstimate` frames, updates angle/confidence.
     * Positive lag = the sound reached the LEFT channel first (source on the left side
     * of the mic pair); flip turns that around for phones wired the other way.
     */
    void addFrame(float[] l, float[] r, int framesPerEstimate, boolean flip) {
        for (int i = 0; i < frame; i++) {
            lRe[i] = l[i] * win[i]; lIm[i] = 0;
            rRe[i] = r[i] * win[i]; rIm[i] = 0;
        }
        fft.transform(lRe, lIm);
        fft.transform(rRe, rIm);
        for (int k = kLo; k <= kHi; k++) {                   // R * conj(L), PHAT-weighted
            float cr = rRe[k] * lRe[k] + rIm[k] * lIm[k];
            float ci = rIm[k] * lRe[k] - rRe[k] * lIm[k];
            float mag = (float) Math.sqrt(cr * cr + ci * ci) + 1e-12f;
            accRe[k] += cr / mag;
            accIm[k] += ci / mag;
        }
        if (++accFrames < framesPerEstimate) return;

        float best = -1e9f, sum = 0;
        int bestLag = 0;
        for (int lag = -maxLag; lag <= maxLag; lag++) {
            float c = 0;
            for (int k = kLo; k <= kHi; k++) {
                double ph = 2 * Math.PI * k * lag / frame;
                c += accRe[k] * Math.cos(ph) - accIm[k] * Math.sin(ph);
            }
            corr[lag + maxLag] = c;
            sum += Math.abs(c);
            if (c > best) { best = c; bestLag = lag; }
        }
        float lag = bestLag;
        int bi = bestLag + maxLag;
        if (bi > 0 && bi < corr.length - 1) {               // parabolic peak refinement
            float a = corr[bi - 1], b = corr[bi], c = corr[bi + 1];
            float den = a - 2 * b + c;
            if (den != 0) lag += 0.5f * (a - c) / den;
        }
        lastLag = lag;
        float conf = best / (sum / corr.length + 1e-9f);
        // lag > 0: right channel is later -> sound came from the left -> negative angle
        float x = Math.max(-1f, Math.min(1f, -lag / assumedLag));
        float a = (float) Math.toDegrees(Math.asin(x)) * (flip ? -1 : 1);
        if (conf > 2.5f) {
            angle = valid ? 0.6f * angle + 0.4f * a : a;
            confidence = Math.min(1f, (conf - 2.5f) / 6f);
            valid = true;
        }
        Arrays.fill(accRe, 0);
        Arrays.fill(accIm, 0);
        accFrames = 0;
    }

    boolean pending() { return accFrames > 0; }
}
