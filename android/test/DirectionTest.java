package com.faiz.bendear;

import java.util.Random;

/** PC test for the stereo check and the left/right maths (no phone needed). */
public class DirectionTest {
    static int failures;

    static void check(boolean ok, String what) {
        System.out.println((ok ? "PASS  " : "FAIL  ") + what);
        if (!ok) failures++;
    }

    /** White noise; right channel = left delayed by `delay` samples (negative = right first). */
    static float[][] noise(int n, int delay, long seed) { return noise(n, delay, seed, 0f); }

    /** micNoise = each mic's own hiss, so the channels differ even with no delay. */
    static float[][] noise(int n, int delay, long seed, float micNoise) {
        Random r = new Random(seed);
        float[] src = new float[n + 200];
        for (int i = 0; i < src.length; i++) src[i] = (float) r.nextGaussian() * 0.1f;
        float[] l = new float[n], rr = new float[n];
        for (int i = 0; i < n; i++) { l[i] = src[i + 100] + (float) r.nextGaussian() * micNoise;
            rr[i] = src[i + 100 - delay] + (float) r.nextGaussian() * micNoise; }
        return new float[][]{l, rr};
    }

    static Direction run(int delay, boolean flip) { return run(delay, flip, 0f); }

    static Direction run(int delay, boolean flip, float micNoise) {
        int frame = 2048;
        Direction d = new Direction(frame, 48000, 40, 20f, 300, 4000);
        float[][] sig = noise(frame * 60, delay, 7, micNoise);
        for (int f = 0; f < 60; f++) {
            float[] l = new float[frame], r = new float[frame];
            System.arraycopy(sig[0], f * frame, l, 0, frame);
            System.arraycopy(sig[1], f * frame, r, 0, frame);
            d.checkStereo(l, r, 0.1f);
            if (d.stereo == Direction.TWO_MICS) d.addFrame(l, r, 9, flip);
        }
        return d;
    }

    public static void main(String[] a) {
        Direction same = run(0, false);
        check(same.stereo == Direction.ONE_MIC, "identical channels -> one mic (direction coming soon)");

        Direction left = run(12, false);   // right mic hears it 12 samples later: source on the left
        check(left.stereo == Direction.TWO_MICS, "different channels -> two mics");
        check(Math.abs(left.lastLag - 12) < 0.5f, "finds a 12-sample delay (got " + left.lastLag + ")");
        check(left.valid && left.angle < -20, "sound on the left -> arrow left (angle " + left.angle + ")");

        Direction right = run(-12, false);
        check(right.valid && right.angle > 20, "sound on the right -> arrow right (angle " + right.angle + ")");

        Direction flipped = run(12, true);
        check(flipped.angle > 20, "flip button turns left into right (angle " + flipped.angle + ")");

        Direction ahead = run(0, false, 0.02f);
        check(ahead.stereo == Direction.TWO_MICS && ahead.valid && Math.abs(ahead.angle) < 10,
                "two mics, sound from straight ahead -> arrow ahead (angle " + ahead.angle + ")");

        System.out.println(failures == 0 ? "ALL PASSED" : failures + " FAILED");
        System.exit(failures == 0 ? 0 : 1);
    }
}
