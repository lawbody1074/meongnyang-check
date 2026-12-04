package com.lawbody.meongnyang;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/** 숨 파형 + 숨 한 번마다 점 */
public class SignalView extends View {
    private final double[] w;
    private final int[] peaks;
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG), dot = new Paint(Paint.ANTI_ALIAS_FLAG),
            axis = new Paint(Paint.ANTI_ALIAS_FLAG), text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float d;

    public SignalView(Context c, double[] wave, int[] peaks) {
        super(c);
        this.w = wave;
        this.peaks = peaks == null ? new int[0] : peaks;
        d = getResources().getDisplayMetrics().density;
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(2 * d);
        line.setColor(UI.NAVY);
        dot.setColor(UI.OK);
        axis.setColor(UI.LINE);
        text.setColor(UI.MUTE);
        text.setTextSize(11 * d);
    }

    @Override
    protected void onMeasure(int a, int b) {
        setMeasuredDimension(MeasureSpec.getSize(a), Math.round(140 * d));
    }

    @Override
    protected void onDraw(Canvas c) {
        if (w == null || w.length < 2) return;
        float L = 6 * d, R = getWidth() - 6 * d, T = 10 * d, B = getHeight() - 18 * d;
        double mx = 1e-9;
        for (double v : w) mx = Math.max(mx, Math.abs(v));
        float mid = (T + B) / 2, amp = (B - T) / 2 * 0.9f;
        c.drawLine(L, mid, R, mid, axis);
        Path p = new Path();
        for (int i = 0; i < w.length; i++) {
            float x = L + (R - L) * i / (w.length - 1), y = (float) (mid - w[i] / mx * amp);
            if (i == 0) p.moveTo(x, y); else p.lineTo(x, y);
        }
        c.drawPath(p, line);
        for (int k : peaks) {
            float x = L + (R - L) * k / (w.length - 1), y = (float) (mid - w[k] / mx * amp);
            c.drawCircle(x, y, 5 * d, dot);
        }
        double secs = (w.length - 1) / Breath.FS;
        c.drawText("0초", L, getHeight() - 4 * d, text);
        text.setTextAlign(Paint.Align.RIGHT);
        c.drawText(Math.round(secs) + "초", R, getHeight() - 4 * d, text);
        text.setTextAlign(Paint.Align.LEFT);
    }
}
