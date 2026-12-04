package com.lawbody.meongnyang;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** 색·글자·카드 같은 화면 부품 */
public final class UI {
    private UI() {}

    public static final int NAVY = 0xFF2B4C7E, BG = 0xFFEEF2F7, CARD = 0xFFFFFFFF, LINE = 0xFFD5DEEA,
            INK = 0xFF172234, MUTE = 0xFF5A6982, OK = 0xFF2E9E6B, WARN = 0xFFD9822B, BAD = 0xFFC9362B,
            OKBG = 0xFFE6F4EE, WARNBG = 0xFFFDF0E2, BADBG = 0xFFFBE3E1;

    /** 기준: 30 이하 정상 · 31~40 다시 재보기 · 40 초과 병원 연락 */
    public static int level(int bpm) { return bpm <= 30 ? 0 : bpm <= 40 ? 1 : 2; }
    public static int statusColor(int bpm) { return new int[]{OK, WARN, BAD}[level(bpm)]; }
    public static int statusBg(int bpm) { return new int[]{OKBG, WARNBG, BADBG}[level(bpm)]; }
    public static String statusShort(int bpm) { return new String[]{"정상", "조금 높음", "높음"}[level(bpm)]; }
    public static String statusLong(int bpm) {
        return new String[]{
                "좋아요! 정상 범위예요.",
                "조금 높아요. 푹 잠들었을 때 1시간 뒤에 다시 재보세요.",
                "높아요. 다시 재도 40회가 넘으면 병원에 연락하세요."}[level(bpm)];
    }

    public static int dp(Context c, float v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }

    public static GradientDrawable round(int color, float radiusDp, Context c) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(c, radiusDp));
        return g;
    }

    public static LinearLayout card(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable g = round(CARD, 16, c);
        g.setStroke(dp(c, 1), LINE);
        l.setBackground(g);
        int p = dp(c, 16);
        l.setPadding(p, p, p, p);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(c, 12);
        l.setLayoutParams(lp);
        return l;
    }

    public static TextView text(Context c, String s, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setLineSpacing(0, 1.25f);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return t;
    }

    public static Button bigButton(Context c, String s, int bg, int fg) {
        Button b = new Button(c);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextSize(18);
        b.setTextColor(fg);
        b.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        b.setBackground(round(bg, 14, c));
        b.setStateListAnimator(null);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(c, 58));
        lp.bottomMargin = dp(c, 10);
        b.setLayoutParams(lp);
        b.setGravity(Gravity.CENTER);
        return b;
    }

    /** 짧은 글 + "자세히 ▾" 누르면 긴 설명이 펼쳐짐 */
    public static LinearLayout more(Context c, String shortText, String detail, int color) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView s = text(c, shortText, 15, color, false);
        row.addView(s, new LinearLayout.LayoutParams(0, -2, 1));
        TextView btn = text(c, "자세히 ▾", 13, NAVY, true);
        btn.setPadding(dp(c, 10), dp(c, 6), 0, dp(c, 6));
        row.addView(btn);
        box.addView(row);
        TextView d = text(c, detail, 14, MUTE, false);
        d.setVisibility(android.view.View.GONE);
        d.setPadding(0, dp(c, 4), 0, 0);
        box.addView(d);
        android.view.View.OnClickListener t = v -> {
            boolean open = d.getVisibility() == android.view.View.VISIBLE;
            d.setVisibility(open ? android.view.View.GONE : android.view.View.VISIBLE);
            btn.setText(open ? "자세히 ▾" : "접기 ▴");
        };
        row.setOnClickListener(t);
        return box;
    }

    public static Button lightButton(Context c, String s) {
        Button b = bigButton(c, s, CARD, NAVY);
        GradientDrawable g = round(CARD, 14, c);
        g.setStroke(dp(c, 1.5f), NAVY);
        b.setBackground(g);
        b.setTextSize(16);
        return b;
    }
}
