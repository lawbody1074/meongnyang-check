package com.lawbody.meongnyang;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** 최근 기록 꺾은선 그래프 · 30(정상선) / 40(주의선) 표시 */
public class ChartView extends View {
    private List<Records.Rec> data = new ArrayList<>();
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint guide = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint zone = new Paint();
    private final float d;

    public ChartView(Context c) {
        super(c);
        d = getResources().getDisplayMetrics().density;
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(2.5f * d);
        line.setColor(UI.NAVY);
        guide.setStyle(Paint.Style.STROKE);
        guide.setStrokeWidth(1.2f * d);
        guide.setPathEffect(new DashPathEffect(new float[]{6 * d, 5 * d}, 0));
        text.setTextSize(11 * d);
        text.setColor(UI.MUTE);
        zone.setColor(0x1A2E9E6B);
    }

    public void setData(List<Records.Rec> all) {
        data = new ArrayList<>();
        for (Records.Rec r : all) if ("자는 중".equals(r.state)) data.add(r);
        if (data.size() > 20) data = data.subList(data.size() - 20, data.size());
        invalidate();
    }

    @Override
    protected void onMeasure(int w, int h) {
        setMeasuredDimension(MeasureSpec.getSize(w), Math.round(170 * d));
    }

    @Override
    protected void onDraw(Canvas c) {
        float L = 28 * d, R = getWidth() - 10 * d, T = 10 * d, B = getHeight() - 22 * d;
        int max = 60;
        for (Records.Rec r : data) max = Math.max(max, r.bpm + 5);
        final int fmax = max;
        java.util.function.IntFunction<Float> y = v -> B - (B - T) * v / (float) fmax;

        // 정상 구간(≤30) 연한 초록
        c.drawRect(L, y.apply(30), R, B, zone);
        // 30, 40 선
        guide.setColor(UI.OK);
        c.drawLine(L, y.apply(30), R, y.apply(30), guide);
        guide.setColor(UI.BAD);
        c.drawLine(L, y.apply(40), R, y.apply(40), guide);
        c.drawText("30", 4 * d, y.apply(30) + 4 * d, text);
        c.drawText("40", 4 * d, y.apply(40) + 4 * d, text);

        if (data.isEmpty()) {
            text.setTextAlign(Paint.Align.CENTER);
            c.drawText("측정하면 여기에 그래프가 그려져요", (L + R) / 2, (T + B) / 2, text);
            text.setTextAlign(Paint.Align.LEFT);
            return;
        }
        int n = data.size();
        float step = n == 1 ? 0 : (R - L - 12 * d) / (n - 1);
        Path p = new Path();
        for (int i = 0; i < n; i++) {
            float x = L + 6 * d + step * i, yy = y.apply(data.get(i).bpm);
            if (i == 0) p.moveTo(x, yy); else p.lineTo(x, yy);
        }
        c.drawPath(p, line);
        SimpleDateFormat f = new SimpleDateFormat("M/d", Locale.KOREA);
        for (int i = 0; i < n; i++) {
            Records.Rec r = data.get(i);
            float x = L + 6 * d + step * i, yy = y.apply(r.bpm);
            dot.setColor(UI.statusColor(r.bpm));
            c.drawCircle(x, yy, 4.5f * d, dot);
            if (i == 0 || i == n - 1 || n <= 7) {
                text.setTextAlign(Paint.Align.CENTER);
                c.drawText(f.format(r.time), x, getHeight() - 6 * d, text);
                text.setTextAlign(Paint.Align.LEFT);
            }
        }
    }
}
