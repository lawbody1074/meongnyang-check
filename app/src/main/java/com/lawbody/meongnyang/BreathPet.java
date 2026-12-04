package com.lawbody.meongnyang;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/** 잠자는 강아지(또는 고양이). 탭할 때마다 배가 한 번 부풀고 "+1"이 위로 떠오름 */
public class BreathPet extends View {
    private final boolean cat;
    private final float d;
    private float breath;            // 0~1 배 부푼 정도
    private int count;
    private final Paint fur = new Paint(Paint.ANTI_ALIAS_FLAG), dark = new Paint(Paint.ANTI_ALIAS_FLAG),
            line = new Paint(Paint.ANTI_ALIAS_FLAG), plus = new Paint(Paint.ANTI_ALIAS_FLAG), zz = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final List<float[]> floats = new ArrayList<>(); // {진행 0~1, x흔들림}
    private ValueAnimator anim;

    public BreathPet(Context c, boolean cat) {
        super(c);
        this.cat = cat;
        d = getResources().getDisplayMetrics().density;
        fur.setColor(0xFFF3D9B1);
        dark.setColor(0xFFC99A62);
        line.setColor(0xFF6B4A2B);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(1.8f * d);
        line.setStrokeCap(Paint.Cap.ROUND);
        plus.setColor(0xFF7FD1A8);
        plus.setTextSize(18 * d);
        plus.setFakeBoldText(true);
        plus.setTextAlign(Paint.Align.CENTER);
        zz.setColor(0x88C3D2EA);
        zz.setTextSize(12 * d);
        zz.setFakeBoldText(true);
    }

    /** 숨 한 번 */
    public void breathe() {
        count++;
        floats.add(new float[]{0, (count % 3 - 1) * 8 * d});
        if (anim != null) anim.cancel();
        anim = ValueAnimator.ofFloat(0, 1);
        anim.setDuration(900);
        anim.setInterpolator(new DecelerateInterpolator());
        anim.addUpdateListener(a -> {
            float p = (float) a.getAnimatedValue();
            breath = (float) Math.sin(Math.PI * Math.min(1, p * 1.2f)); // 부풀었다 가라앉기
            invalidate();
        });
        anim.start();
        postInvalidateOnAnimation();
    }

    @Override
    protected void onMeasure(int w, int h) {
        setMeasuredDimension(MeasureSpec.getSize(w), Math.round(96 * d));
    }

    @Override
    protected void onDraw(Canvas c) {
        float W = getWidth(), H = getHeight();
        float cx = W / 2, by = H * 0.78f;            // 바닥선
        float bw = 52 * d, bh = 20 * d * (1 + 0.22f * breath); // 몸통 (배가 부풀면 높아짐)

        // 쿠션
        Paint cush = new Paint(Paint.ANTI_ALIAS_FLAG);
        cush.setColor(0xFF1E3A63);
        c.drawRoundRect(new RectF(cx - 70 * d, by - 4 * d, cx + 70 * d, by + 10 * d), 8 * d, 8 * d, cush);

        // 꼬리
        Path tail = new Path();
        tail.moveTo(cx + bw * 0.85f, by - 6 * d);
        tail.quadTo(cx + bw * 1.25f, by - 4 * d, cx + bw * 1.1f, by - 18 * d);
        Paint tp = new Paint(line);
        tp.setColor(0xFFC99A62);
        tp.setStrokeWidth(6 * d);
        c.drawPath(tail, tp);

        // 몸통
        c.drawOval(new RectF(cx - bw, by - bh * 2, cx + bw, by), fur);
        // 머리
        float hx = cx - bw * 0.85f, hy = by - 18 * d, hr = 17 * d;
        c.drawCircle(hx, hy, hr, fur);
        // 귀
        if (cat) {
            Path e = new Path();
            e.moveTo(hx - 13 * d, hy - 8 * d); e.lineTo(hx - 9 * d, hy - 24 * d); e.lineTo(hx - 1 * d, hy - 14 * d); e.close();
            e.moveTo(hx + 1 * d, hy - 15 * d); e.lineTo(hx + 10 * d, hy - 25 * d); e.lineTo(hx + 13 * d, hy - 8 * d); e.close();
            c.drawPath(e, dark);
        } else {
            c.drawOval(new RectF(hx - 4 * d, hy - 16 * d, hx + 12 * d, hy + 6 * d), dark);
        }
        // 감은 눈 + 코
        c.drawArc(new RectF(hx - 11 * d, hy - 4 * d, hx - 3 * d, hy + 3 * d), 20, 140, false, line);
        Paint nose = new Paint(Paint.ANTI_ALIAS_FLAG);
        nose.setColor(0xFF6B4A2B);
        c.drawCircle(hx - 15 * d, hy + 5 * d, 2.4f * d, nose);
        // 무늬(등)
        c.drawOval(new RectF(cx - bw * 0.1f, by - bh * 2 + 2 * d, cx + bw * 0.55f, by - bh * 1.2f), dark);

        // Zzz
        float zt = (System.currentTimeMillis() % 3000) / 3000f;
        zz.setAlpha((int) (200 * (1 - zt)));
        c.drawText("z", hx + 6 * d, hy - 22 * d - zt * 10 * d, zz);

        // +1 떠오르기
        boolean alive = false;
        for (Iterator<float[]> it = floats.iterator(); it.hasNext(); ) {
            float[] f = it.next();
            f[0] += 0.035f;
            if (f[0] >= 1) { it.remove(); continue; }
            alive = true;
            plus.setAlpha((int) (255 * (1 - f[0])));
            c.drawText("+1", cx + 18 * d + f[1], by - bh * 2 - 6 * d - f[0] * 34 * d, plus);
        }
        if (alive || (anim != null && anim.isRunning())) postInvalidateOnAnimation();
        else postInvalidateDelayed(120); // Zzz 천천히
    }
}
