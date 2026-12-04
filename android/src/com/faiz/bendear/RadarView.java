package com.faiz.bendear;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/** Top-down half circle: the phone sits at the bottom, sound direction is an arrow. */
final class RadarView extends View {
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arrow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float dp;

    boolean directionAvailable;
    boolean valid;
    float angle;          // -90 left .. +90 right
    float confidence;
    int color = Color.parseColor("#FFB020");
    float pulse;          // 0..1 loudness, drawn as a glow
    String note = "";

    RadarView(Context c) {
        super(c);
        dp = c.getResources().getDisplayMetrics().density;
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(1.5f * dp);
        ring.setColor(Color.parseColor("#2A3B55"));
        text.setColor(Color.parseColor("#8FA3BF"));
        text.setTextSize(12 * dp);
        text.setTextAlign(Paint.Align.CENTER);
        arrow.setStrokeCap(Paint.Cap.ROUND);
    }

    @Override protected void onMeasure(int w, int h) {
        int width = MeasureSpec.getSize(w);
        setMeasuredDimension(width, (int) (width * 0.62f));
    }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        float cx = w / 2, cy = h - 22 * dp, r = Math.min(w / 2 - 16 * dp, cy - 8 * dp);

        // loudness glow
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(Color.argb((int) (40 + 70 * pulse), 255, 176, 32));
        c.drawCircle(cx, cy, 10 * dp + 26 * dp * pulse, fill);

        for (int i = 1; i <= 3; i++) {
            float rr = r * i / 3f;
            c.drawArc(new RectF(cx - rr, cy - rr, cx + rr, cy + rr), 180, 180, false, ring);
        }
        for (int a = -90; a <= 90; a += 45) {
            double t = Math.toRadians(a);
            c.drawLine(cx, cy, cx + (float) Math.sin(t) * r, cy - (float) Math.cos(t) * r, ring);
        }
        c.drawText("LEFT", cx - r + 18 * dp, cy + 16 * dp, text);
        c.drawText("RIGHT", cx + r - 20 * dp, cy + 16 * dp, text);
        c.drawText("AHEAD", cx, cy - r - 2 * dp + 12 * dp, text);

        // the phone
        fill.setColor(Color.WHITE);
        c.drawRoundRect(new RectF(cx - 7 * dp, cy - 11 * dp, cx + 7 * dp, cy + 11 * dp), 3 * dp, 3 * dp, fill);

        if (!directionAvailable) {
            text.setColor(Color.parseColor("#C8D3E3"));
            text.setTextSize(15 * dp);
            c.drawText("Direction: coming soon", cx, cy - r * 0.55f, text);
            text.setTextSize(12 * dp);
            text.setColor(Color.parseColor("#8FA3BF"));
            c.drawText(note, cx, cy - r * 0.55f + 20 * dp, text);
            return;
        }
        if (!valid) {
            c.drawText(note, cx, cy - r * 0.55f, text);
            return;
        }
        double t = Math.toRadians(angle);
        float ex = cx + (float) Math.sin(t) * r * 0.92f, ey = cy - (float) Math.cos(t) * r * 0.92f;
        arrow.setColor(color);
        arrow.setAlpha((int) (120 + 135 * confidence));
        arrow.setStrokeWidth(6 * dp);
        c.drawLine(cx, cy, ex, ey, arrow);
        // arrow head
        Path p = new Path();
        float hs = 14 * dp;
        double back = t + Math.PI;
        p.moveTo(ex, ey);
        p.lineTo(ex + (float) Math.sin(back - 0.45) * hs, ey - (float) Math.cos(back - 0.45) * hs);
        p.lineTo(ex + (float) Math.sin(back + 0.45) * hs, ey - (float) Math.cos(back + 0.45) * hs);
        p.close();
        fill.setColor(color);
        c.drawPath(p, fill);
    }
}
