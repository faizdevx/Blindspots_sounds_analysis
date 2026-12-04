package com.faiz.bendear;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.io.FileInputStream;

public class MainActivity extends Activity {
    private static final int BG = Color.parseColor("#0E1726"), CARD = Color.parseColor("#16233A"),
            TXT = Color.parseColor("#E8EEF7"), DIM = Color.parseColor("#8FA3BF"),
            AMBER = Color.parseColor("#FFB020"), RED = Color.parseColor("#FF4D5E"),
            GREEN = Color.parseColor("#34D399"), BLUE = Color.parseColor("#5AA9FF");
    private static final float SHOW_AT = 0.20f;   // group score needed to name a road sound

    private SoundModel model;
    private AudioEngine engine;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private RadarView radar;
    private TextView soundName, soundDetail, status, rowType, rowDir, rowDist, rowBend, hint;
    private View levelBar;
    private LinearLayout levelTrack, card;
    private Button startBtn, flipBtn;
    private long lastBuzz;
    private float dp;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        dp = getResources().getDisplayMetrics().density;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(buildUi());
        try {
            model = new SoundModel(this);
            engine = new AudioEngine(this, model);
        } catch (Throwable e) {
            status.setText("Could not load the sound model: " + e.getMessage());
            startBtn.setEnabled(false);
            return;
        }
        // testwav = a file name inside the app's own folder (Android/data/com.faiz.bendear/files)
        File own = getExternalFilesDir(null);
        String testWav = getIntent().getStringExtra("testwav");
        if (testWav != null && own != null) selfTest(new File(own, testWav).getPath());
    }

    // ---------------- UI ----------------

    private View buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(px(18), px(18), px(18), px(24));
        root.setBackgroundColor(BG);

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        android.widget.ImageView icon = new android.widget.ImageView(this);
        icon.setImageResource(R.mipmap.ic_launcher);
        head.addView(icon, new LinearLayout.LayoutParams(px(44), px(44)));
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setPadding(px(12), 0, 0, 0);
        titles.addView(text("BendEar", 24, TXT, true));
        titles.addView(text("Hear around the corner", 13, DIM, false));
        head.addView(titles);
        root.addView(head);

        radar = new RadarView(this);
        radar.note = "Tap Start listening";
        radar.directionAvailable = true;
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2);
        rp.topMargin = px(14);
        root.addView(radar, rp);

        card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(px(16), px(14), px(16), px(14));
        card.setBackground(round(CARD, 16));
        soundName = text("—", 30, TXT, true);
        soundDetail = text("Not listening", 13, DIM, false);
        card.addView(soundName);
        card.addView(soundDetail);
        levelTrack = new LinearLayout(this);
        levelTrack.setBackground(round(Color.parseColor("#22314C"), 4));
        levelBar = new View(this);
        levelBar.setBackground(round(AMBER, 4));
        levelTrack.addView(levelBar, new LinearLayout.LayoutParams(0, px(8)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, px(8));
        lp.topMargin = px(10);
        card.addView(levelTrack, lp);
        root.addView(card, margin(12));

        startBtn = new Button(this);
        startBtn.setText("Start listening");
        startBtn.setAllCaps(false);
        startBtn.setTextSize(17);
        startBtn.setTextColor(Color.parseColor("#0E1726"));
        startBtn.setTypeface(Typeface.DEFAULT_BOLD);
        startBtn.setBackground(round(AMBER, 14));
        startBtn.setOnClickListener(v -> toggle());
        root.addView(startBtn, new LinearLayout.LayoutParams(-1, px(54)) {{ topMargin = px(14); }});

        status = text("", 12, DIM, false);
        status.setPadding(px(2), px(8), px(2), 0);
        root.addView(status);

        root.addView(text("WHAT WORKS ON THIS PHONE", 12, DIM, true), margin(16));
        rowType = row(root, "Sound type (horn, siren, bike, car)");
        rowDir = row(root, "Left / right direction");
        rowDist = row(root, "Distance in metres");
        rowBend = row(root, "Hidden vehicle at a blind bend");
        setRow(rowType, "LIVE", GREEN);
        setRow(rowDir, "CHECKING", BLUE);
        setRow(rowDist, "COMING SOON", AMBER);
        setRow(rowBend, "COMING SOON", AMBER);

        hint = text("", 12, DIM, false);
        hint.setPadding(px(2), px(10), px(2), 0);
        root.addView(hint);

        flipBtn = new Button(this);
        flipBtn.setText("Arrow on the wrong side? Flip left/right");
        flipBtn.setAllCaps(false);
        flipBtn.setTextColor(TXT);
        flipBtn.setBackground(round(CARD, 12));
        flipBtn.setVisibility(View.GONE);
        flipBtn.setOnClickListener(v -> { if (engine != null) engine.flip = !engine.flip; });
        root.addView(flipBtn, margin(8));

        TextView foot = text("Distance needs the radar add-on, and blind-bend warnings need the 4-mic "
                + "BendEar board. This is an aid, not a safety device: always use your mirrors.", 11, DIM, false);
        foot.setPadding(px(2), px(16), px(2), 0);
        root.addView(foot);

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(BG);
        sv.addView(root);
        return sv;
    }

    private TextView row(LinearLayout parent, String label) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(px(14), px(11), px(14), px(11));
        r.setBackground(round(CARD, 12));
        TextView l = text(label, 14, TXT, false);
        r.addView(l, new LinearLayout.LayoutParams(0, -2, 1));
        TextView chip = text("", 11, Color.BLACK, true);
        chip.setPadding(px(9), px(3), px(9), px(3));
        r.addView(chip);
        parent.addView(r, margin(6));
        return chip;
    }

    private void setRow(TextView chip, String s, int color) {
        chip.setText(s);
        chip.setBackground(round(color, 10));
    }

    // ---------------- behaviour ----------------

    private void toggle() {
        if (engine == null) return;
        if (engine.state.running) {
            engine.stop();
            startBtn.setText("Start listening");
            soundDetail.setText("Not listening");
            ui.removeCallbacks(tick);
            return;
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 1);
            return;
        }
        engine.start();
        startBtn.setText("Stop");
        ui.post(tick);
    }

    @Override public void onRequestPermissionsResult(int code, String[] p, int[] res) {
        if (res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED) toggle();
        else status.setText("BendEar needs the microphone to listen. Allow it in Settings > Apps > BendEar.");
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            render();
            ui.postDelayed(this, 100);
        }
    };

    private void render() {
        AudioEngine.State s = engine.state;
        if (s.error != null) status.setText(s.error);
        else status.setText(s.running ? "Listening with the " + s.source : "");
        levelBar.setLayoutParams(new LinearLayout.LayoutParams((int) (levelTrack.getWidth() * s.level), px(8)));

        // sound type
        SoundModel.Result r = s.sound;
        int color = AMBER;
        if (r == null) {
            soundName.setText("…");
            soundDetail.setText("Warming up");
        } else if (r.best >= 0 && r.bestScore >= SHOW_AT) {
            String g = SoundModel.GROUPS[r.best];
            boolean urgent = r.best <= 1;
            color = urgent ? RED : AMBER;
            soundName.setText(g);
            soundName.setTextColor(color);
            soundDetail.setText(Math.round(r.bestScore * 100) + "% sure  ·  heard: " + r.topLabel);
            card.setBackground(round(urgent ? Color.parseColor("#3A1620") : CARD, 16));
            if (urgent) buzz();
        } else {
            soundName.setText("No vehicle sound");
            soundName.setTextColor(GREEN);
            soundDetail.setText("Loudest: " + r.topLabel + " (" + Math.round(r.topScore * 100) + "%)");
            card.setBackground(round(CARD, 16));
        }

        // direction
        switch (s.stereo) {
            case CHECKING:
                setRow(rowDir, "CHECKING", BLUE);
                radar.directionAvailable = true;
                radar.valid = false;
                radar.note = s.running ? "Checking your mics… clap or speak" : "Tap Start listening";
                hint.setText("Checking if this phone gives two separate microphones.");
                flipBtn.setVisibility(View.GONE);
                break;
            case ONE_MIC:
                setRow(rowDir, "COMING SOON", AMBER);
                radar.directionAvailable = false;
                radar.note = "This phone gives the app one mic stream";
                hint.setText("Your phone mixes its microphones into one stream, so it cannot tell "
                        + "left from right. Direction will come with the BendEar mic board.");
                flipBtn.setVisibility(View.GONE);
                break;
            case TWO_MICS:
                setRow(rowDir, "LIVE (ROUGH)", GREEN);
                radar.directionAvailable = true;
                radar.valid = s.dirValid;
                radar.angle = s.dirAngle;
                radar.confidence = s.dirConfidence;
                radar.note = "Waiting for a clear sound";
                hint.setText("Two mics found. Hold the phone sideways (long edge pointing left-right). "
                        + "It cannot tell front from back. Clap on your left to check the arrow.");
                flipBtn.setVisibility(View.VISIBLE);
                break;
        }
        radar.color = color;
        radar.pulse = s.level;
        radar.invalidate();
    }

    private void buzz() {
        long now = System.currentTimeMillis();
        if (now - lastBuzz < 3000) return;
        lastBuzz = now;
        Vibrator v = (Vibrator) getSystemService(VIBRATOR_SERVICE);
        if (v != null) v.vibrate(VibrationEffect.createWaveform(new long[]{0, 180, 120, 180}, -1));
    }

    /** adb hook for testing the model on a 16 kHz mono 16-bit WAV file. */
    private void selfTest(String path) {
        new Thread(() -> {
            try {
                byte[] b = SoundModel.readAll(new FileInputStream(new File(path)));
                int off = 44, n = (b.length - off) / 2;
                float[] all = new float[n];
                for (int i = 0; i < n; i++)
                    all[i] = (short) ((b[off + 2 * i] & 0xff) | (b[off + 2 * i + 1] << 8)) / 32768f;
                StringBuilder sb = new StringBuilder();
                for (int start = 0; start + SoundModel.INPUT <= n; start += 8000) {
                    float[] w = new float[SoundModel.INPUT];
                    System.arraycopy(all, start, w, 0, w.length);
                    SoundModel.Result r = model.classify(w);
                    String line = String.format(java.util.Locale.US, "t=%.1fs group=%s %.2f top=%s %.2f",
                            start / 16000f, r.best >= 0 ? SoundModel.GROUPS[r.best] : "-", r.bestScore,
                            r.topLabel, r.topScore);
                    Log.i("BendEarTest", line);
                    sb.append(line).append('\n');
                }
                ui.post(() -> status.setText(sb.toString()));
            } catch (Exception e) {
                Log.e("BendEarTest", "failed", e);
            }
        }).start();
    }

    @Override protected void onPause() {
        super.onPause();
        if (engine != null && engine.state.running) toggle();
    }

    @Override protected void onDestroy() {
        if (engine != null) engine.release();
        super.onDestroy();
    }

    // ---------------- helpers ----------------

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private GradientDrawable round(int color, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(px(radiusDp));
        return g;
    }

    private LinearLayout.LayoutParams margin(int topDp) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = px(topDp);
        return p;
    }

    private int px(float v) { return Math.round(v * dp); }
}
