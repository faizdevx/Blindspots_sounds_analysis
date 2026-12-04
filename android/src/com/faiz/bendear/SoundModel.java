package com.faiz.bendear;

import android.content.Context;

import org.tensorflow.lite.Interpreter;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Google's YAMNet sound classifier, with its 521 classes grouped into road sounds. */
final class SoundModel {
    static final int INPUT = 15600;          // 0.975 s at 16 kHz

    /** Road-sound groups shown in the app. Order = priority when scores tie. */
    static final String[] GROUPS = {"HORN", "SIREN", "MOTORBIKE", "TRUCK / BUS", "CAR", "BICYCLE", "TRAFFIC"};
    private static final String[][] MEMBERS = {
        {"Vehicle horn, car horn, honking", "Toot", "Air horn, truck horn", "Car alarm"},
        {"Siren", "Police car (siren)", "Ambulance (siren)", "Fire engine, fire truck (siren)",
         "Emergency vehicle", "Civil defense siren"},
        {"Motorcycle"},
        {"Truck", "Bus", "Air brake", "Reversing beeps", "Heavy engine (low frequency)"},
        {"Car", "Car passing by", "Vehicle", "Race car, auto racing", "Accelerating, revving, vroom",
         "Tire squeal", "Skidding", "Engine", "Medium engine (mid frequency)", "Idling"},
        {"Bicycle", "Bicycle bell"},
        {"Traffic noise, roadway noise"},
    };

    private final Interpreter tflite;
    final String[] labels;
    private final int[][] groupIdx;
    private final float[][] out = new float[1][521];

    static final class Result {
        final float[] groupScores = new float[GROUPS.length];
        int best = -1;              // index into GROUPS, -1 = nothing road-related
        float bestScore;
        String topLabel = "";       // YAMNet's own top class, for the curious
        float topScore;
    }

    SoundModel(Context ctx) throws Exception {
        byte[] model = readAll(ctx.getAssets().open("yamnet.tflite"));
        ByteBuffer buf = ByteBuffer.allocateDirect(model.length).order(ByteOrder.nativeOrder());
        buf.put(model).rewind();
        Interpreter.Options opt = new Interpreter.Options();
        opt.setNumThreads(2);
        // XNNPACK crashes on x86 emulators; real phones (ARM) keep the fast path.
        if (android.os.Build.SUPPORTED_ABIS[0].startsWith("x86")) opt.setUseXNNPACK(false);
        tflite = new Interpreter(buf, opt);
        labels = readLabels(model);
        groupIdx = new int[GROUPS.length][];
        for (int g = 0; g < GROUPS.length; g++) {
            List<Integer> idx = new ArrayList<>();
            for (String name : MEMBERS[g])
                for (int i = 0; i < labels.length; i++) if (labels[i].equals(name)) idx.add(i);
            groupIdx[g] = new int[idx.size()];
            for (int i = 0; i < idx.size(); i++) groupIdx[g][i] = idx.get(i);
        }
    }

    /** wave: INPUT samples of 16 kHz mono audio in [-1, 1]. */
    synchronized Result classify(float[] wave) {
        tflite.run(wave, out);
        float[] s = out[0];
        Result r = new Result();
        for (int i = 0; i < s.length; i++)
            if (s[i] > r.topScore) { r.topScore = s[i]; r.topLabel = labels[i]; }
        for (int g = 0; g < GROUPS.length; g++) {
            float m = 0;
            for (int i : groupIdx[g]) m = Math.max(m, s[i]);
            r.groupScores[g] = m;
            if (m > r.bestScore) { r.bestScore = m; r.best = g; }
        }
        return r;
    }

    /** The label list ships inside the .tflite file: a small zip appended after the model. */
    private static String[] readLabels(byte[] model) throws Exception {
        int start = -1;
        // search from the end: the zip holds one file, so its header is the last "PK\3\4"
        for (int i = model.length - 4; i >= 0; i--)
            if (model[i] == 'P' && model[i + 1] == 'K' && model[i + 2] == 3 && model[i + 3] == 4) { start = i; break; }
        if (start < 0) throw new IllegalStateException("no labels in model");
        try (ZipInputStream zip = new ZipInputStream(
                new java.io.ByteArrayInputStream(model, start, model.length - start))) {
            ZipEntry e;
            while ((e = zip.getNextEntry()) != null) {
                if (e.getName().endsWith(".txt")) {
                    BufferedReader br = new BufferedReader(new InputStreamReader(zip, "UTF-8"));
                    List<String> lines = new ArrayList<>();
                    String line;
                    while ((line = br.readLine()) != null) if (!line.isEmpty()) lines.add(line.trim());
                    return lines.toArray(new String[0]);
                }
            }
        }
        throw new IllegalStateException("no labels in model");
    }

    static byte[] readAll(InputStream in) throws Exception {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] b = new byte[1 << 16];
        int n;
        while ((n = in.read(b)) > 0) bo.write(b, 0, n);
        in.close();
        return bo.toByteArray();
    }
}
