package com.lawbody.meongnyang;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.text.InputType;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {

    private enum Screen { MAIN, BREATH, GUIDE, MEASURE, RESULT }
    private Screen screen = Screen.MAIN;
    private final Handler h = new Handler(Looper.getMainLooper());

    private final List<Long> taps = new ArrayList<>();
    private long startAt;
    private int duration;
    private boolean running;
    private boolean showAll;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(UI.NAVY);
        showMain();
    }

    @Override
    public void onBackPressed() {
        switch (screen) {
            case MAIN: super.onBackPressed(); break;
            case BREATH: showMain(); break;
            default: stopMeasure(); showBreath();
        }
    }

    // ============================ 공통 틀 ============================
    private LinearLayout frame(String title, String sub, View.OnClickListener onSub, boolean back) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(UI.BG);

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setBackgroundColor(UI.NAVY);
        int p = UI.dp(this, 18);
        head.setPadding(back ? UI.dp(this, 6) : p, UI.dp(this, 14), p, UI.dp(this, 14));
        if (back) {
            TextView bk = UI.text(this, "‹", 32, 0xFFFFFFFF, false);
            bk.setPadding(UI.dp(this, 10), 0, UI.dp(this, 12), 0);
            bk.setOnClickListener(v -> onBackPressed());
            head.addView(bk);
        }
        LinearLayout tbox = new LinearLayout(this);
        tbox.setOrientation(LinearLayout.VERTICAL);
        tbox.addView(UI.text(this, title, 22, 0xFFFFFFFF, true));
        if (sub != null) tbox.addView(UI.text(this, sub, 13.5f, 0xFFC3D2EA, false));
        if (onSub != null) tbox.setOnClickListener(onSub);
        head.addView(tbox, new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(head);

        ScrollView sv = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(UI.dp(this, 16), UI.dp(this, 16), UI.dp(this, 16), UI.dp(this, 24));
        sv.addView(body);
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        applyInsets(root, head);
        setContentView(root);
        return body;
    }

    private void applyInsets(View root, View head) {
        final int bl = root.getPaddingLeft(), bt = root.getPaddingTop(), br = root.getPaddingRight(), bb = root.getPaddingBottom();
        final int ht = head == null ? 0 : head.getPaddingTop();
        root.setOnApplyWindowInsetsListener((v, in) -> {
            int top = in.getSystemWindowInsetTop(), bottom = in.getSystemWindowInsetBottom();
            if (head != null) {
                head.setPadding(head.getPaddingLeft(), ht + top, head.getPaddingRight(), head.getPaddingBottom());
                v.setPadding(bl, bt, br, bb + bottom);
            } else v.setPadding(bl, bt + top, br, bb + bottom);
            return in;
        });
        root.requestApplyInsets();
    }

    // ============================ 첫 화면: 4칸 ============================
    private void showMain() {
        screen = Screen.MAIN;
        stopMeasure();
        LinearLayout body = frame("멍냥체크", Records.petName(this) + "  ✎", v -> editInfo(this::showMain), false);

        GridLayout g = new GridLayout(this);
        g.setColumnCount(2);
        String[][] tiles = {
                {"🫁", "수면 호흡수", "on"},
                {"🩸", "혈당 체크", ""},
                {"💊", "투약 알림", ""},
                {"📒", "건강 기록", ""}};
        int gap = UI.dp(this, 6);
        for (String[] t : tiles) {
            boolean on = "on".equals(t[2]);
            LinearLayout tile = new LinearLayout(this);
            tile.setOrientation(LinearLayout.VERTICAL);
            tile.setGravity(Gravity.CENTER);
            android.graphics.drawable.GradientDrawable bg = UI.round(on ? UI.CARD : 0xFFE6EBF2, 20, this);
            bg.setStroke(UI.dp(this, on ? 2 : 1), on ? UI.NAVY : UI.LINE);
            tile.setBackground(bg);
            TextView ic = UI.text(this, t[0], 40, UI.INK, false);
            ic.setGravity(Gravity.CENTER);
            if (!on) ic.setAlpha(.35f);
            tile.addView(ic);
            TextView lb = UI.text(this, t[1], 17, on ? UI.INK : UI.MUTE, true);
            lb.setGravity(Gravity.CENTER);
            tile.addView(lb);
            if (on) {
                Records.Rec last = lastRec();
                TextView sub = UI.text(this, last == null ? "재러 가기" : "최근 " + last.bpm + "회", 13.5f,
                        last == null ? UI.MUTE : UI.statusColor(last.bpm), true);
                sub.setGravity(Gravity.CENTER);
                tile.addView(sub);
                tile.setOnClickListener(v -> showBreath());
            } else {
                TextView sub = UI.text(this, "준비 중", 13, UI.MUTE, false);
                sub.setGravity(Gravity.CENTER);
                tile.addView(sub);
                tile.setOnClickListener(v -> Toast.makeText(this, "곧 추가될 기능이에요", Toast.LENGTH_SHORT).show());
            }
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams(
                    GridLayout.spec(GridLayout.UNDEFINED, 1f), GridLayout.spec(GridLayout.UNDEFINED, 1f));
            lp.width = 0;
            lp.height = UI.dp(this, 160);
            lp.setMargins(gap, gap, gap, gap);
            g.addView(tile, lp);
        }
        body.addView(g);
    }

    private Records.Rec lastRec() {
        List<Records.Rec> all = Records.all(this);
        return all.isEmpty() ? null : all.get(all.size() - 1);
    }

    // ============================ 수면 호흡수 홈 ============================
    private void showBreath() {
        screen = Screen.BREATH;
        if (!Records.guideSeen(this)) { showGuide(true); return; }
        String pet = Records.petName(this);
        LinearLayout body = frame("수면 호흡수", pet, null, true);
        List<Records.Rec> all = Records.all(this);

        // 최근 결과 (한 줄)
        LinearLayout last = UI.card(this);
        if (all.isEmpty()) {
            last.addView(UI.text(this, "아직 기록이 없어요", 18, UI.INK, true));
            last.addView(UI.text(this, "푹 잠들었을 때 재보세요", 14, UI.MUTE, false));
        } else {
            Records.Rec r = all.get(all.size() - 1);
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.BOTTOM);
            row.addView(UI.text(this, String.valueOf(r.bpm), 44, UI.statusColor(r.bpm), true));
            TextView unit = UI.text(this, " 회/분  ", 15, UI.MUTE, false);
            unit.setPadding(0, 0, 0, UI.dp(this, 9));
            row.addView(unit);
            TextView chip = chip(UI.statusShort(r.bpm), UI.statusColor(r.bpm), UI.statusBg(r.bpm));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-2, -2);
            clp.bottomMargin = UI.dp(this, 11);
            row.addView(chip, clp);
            last.addView(row);
            int avg = Records.average(this, 7);
            last.addView(UI.text(this, shortWhen(r.time) + (avg > 0 ? "  ·  7일 평균 " + avg + "회" : ""), 13.5f, UI.MUTE, false));
        }
        body.addView(last);

        Button start = UI.bigButton(this, "👆  탭으로 재기", UI.NAVY, 0xFFFFFFFF);
        start.setOnClickListener(v -> showMeasure());
        body.addView(start);
        Button video = UI.lightButton(this, "📷  영상으로 재기 · 테스트");
        video.setOnClickListener(v -> startActivityForResult(new Intent(this, VideoActivity.class), 5));
        body.addView(video);
        TextView how = UI.text(this, "재는 법 보기", 14, UI.NAVY, true);
        how.setGravity(Gravity.CENTER);
        how.setPadding(0, UI.dp(this, 4), 0, UI.dp(this, 14));
        how.setOnClickListener(v -> showGuide(false));
        body.addView(how);

        if (!all.isEmpty()) {
            LinearLayout chart = UI.card(this);
            ChartView cv = new ChartView(this);
            cv.setData(all);
            chart.addView(cv);
            body.addView(chart);

            LinearLayout list = UI.card(this);
            List<Records.Rec> rev = new ArrayList<>(all);
            Collections.reverse(rev);
            int limit = showAll ? 60 : 5;
            for (int i = 0; i < Math.min(limit, rev.size()); i++) {
                Records.Rec r = rev.get(i);
                LinearLayout row = new LinearLayout(this);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(0, UI.dp(this, 9), 0, UI.dp(this, 9));
                TextView dot = new TextView(this);
                dot.setBackground(UI.round(UI.statusColor(r.bpm), 6, this));
                row.addView(dot, new LinearLayout.LayoutParams(UI.dp(this, 10), UI.dp(this, 10)));
                String tag = ("영상".equals(r.mode) ? "  📷" : "") + ("자는 중".equals(r.state) ? "" : "  깨어 있음");
                row.addView(UI.text(this, "  " + shortWhen(r.time) + tag, 15, UI.INK, false), new LinearLayout.LayoutParams(0, -2, 1));
                row.addView(UI.text(this, r.bpm + "회", 16, UI.statusColor(r.bpm), true));
                final long t = r.time;
                row.setOnLongClickListener(v -> {
                    new AlertDialog.Builder(this).setMessage("이 기록을 지울까요?")
                            .setPositiveButton("삭제", (d, x) -> { Records.remove(this, t); showBreath(); })
                            .setNegativeButton("취소", null).show();
                    return true;
                });
                list.addView(row);
            }
            if (rev.size() > 5) {
                TextView more = UI.text(this, showAll ? "접기 ▴" : "전체 보기 (" + rev.size() + ") ▾", 14, UI.NAVY, true);
                more.setGravity(Gravity.CENTER);
                more.setPadding(0, UI.dp(this, 8), 0, 0);
                more.setOnClickListener(v -> { showAll = !showAll; showBreath(); });
                list.addView(more);
            }
            body.addView(list);
        }
        body.addView(UI.more(this, "기록용 앱이에요", "진단이나 치료를 대신하지 않아요. 걱정되는 점은 담당 수의사와 상의하세요.\n기록을 길게 누르면 지울 수 있어요.", UI.MUTE));
    }

    // ============================ 정보·병원 설정 ============================
    private void editInfo(Runnable after) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = UI.dp(this, 22);
        box.setPadding(p, UI.dp(this, 6), p, 0);
        box.addView(UI.text(this, "아이 이름", 13, UI.MUTE, true));
        EditText name = edit(Records.petName(this), "예: 초코");
        box.addView(name);
        RadioGroup g = new RadioGroup(this);
        g.setOrientation(LinearLayout.HORIZONTAL);
        RadioButton dog = new RadioButton(this); dog.setText("강아지"); dog.setId(View.generateViewId());
        RadioButton cat = new RadioButton(this); cat.setText("고양이"); cat.setId(View.generateViewId());
        g.addView(dog); g.addView(cat);
        g.check(Records.isCat(this) ? cat.getId() : dog.getId());
        box.addView(g);
        TextView hl = UI.text(this, "\n다니는 병원 (선택)", 13, UI.MUTE, true);
        box.addView(hl);
        EditText hn = edit(Records.hospitalName(this), "병원 이름");
        box.addView(hn);
        String ch = Records.hospitalChannel(this);
        EditText hc = edit(ch.isEmpty() ? "" : "pf.kakao.com/" + ch, "병원 카톡 채널 주소 (pf.kakao.com/...)");
        box.addView(hc);
        box.addView(UI.more(this, "채널 주소는 어디서?", "병원 카카오톡 채널에서 '공유 → 링크 복사'를 누르면 나와요. 넣어두면 '병원에 보내기'가 그 병원 대화방으로 바로 열려요. 비워두면 카톡에서 대화방을 직접 골라요.", UI.MUTE));
        new AlertDialog.Builder(this).setTitle("우리 아이 정보").setView(box)
                .setPositiveButton("저장", (d, w) -> {
                    String s = name.getText().toString().trim();
                    if (!s.isEmpty()) Records.setPetName(this, s);
                    Records.setCat(this, g.getCheckedRadioButtonId() == cat.getId());
                    Records.setHospital(this, hn.getText().toString(), hc.getText().toString());
                    after.run();
                })
                .setNegativeButton("취소", null).show();
    }

    private EditText edit(String v, String hint) {
        EditText e = new EditText(this);
        e.setInputType(InputType.TYPE_CLASS_TEXT);
        e.setText(v);
        e.setHint(hint);
        e.setTextSize(15);
        return e;
    }

    // ============================ 재는 법 ============================
    private void showGuide(boolean first) {
        screen = Screen.GUIDE;
        LinearLayout body = frame("재는 법", "1분이면 끝나요", null, true);
        String pet = Records.isCat(this) ? "고양이" : "강아지";

        step(body, "😴", "푹 잠들었을 때",
                "깨어 있을 때, 헥헥거릴 때, 꿈꾸며 움찔거릴 때는 재지 않아요. 하루 한 번 비슷한 시간에 재면 비교하기 좋아요.");
        step(body, "👀", "가슴이 오르내리는 걸 봐요",
                pet + "가 옆으로 누워 잘 때 가슴과 배를 봐요. 불을 너무 밝게 켜거나 만지지 않아요.");
        step(body, "👆", "숨 쉴 때마다 톡",
                "가슴이 한 번 올라갔다 내려오면 1번이에요. 시간 재기와 계산은 앱이 해요.");

        LinearLayout legend = UI.card(this);
        legend(legend, UI.OK, "30회 이하", "정상");
        legend(legend, UI.WARN, "31~40회", "다시 재보기");
        legend(legend, UI.BAD, "40회 넘음", "병원에 연락");
        body.addView(legend);

        LinearLayout em = UI.card(this);
        em.setBackground(UI.round(UI.BADBG, 16, this));
        em.addView(UI.more(this, "🚨  숨쉬기 힘들어하면 바로 병원",
                "· 입을 벌리고 힘들게 숨 쉴 때\n· 앉아서 목을 빼고 숨 쉴 때\n· 잇몸·혀가 파랗거나 하얗게 보일 때\n· 기침이 갑자기 심해지거나 쓰러질 때", UI.BAD));
        body.addView(em);

        Button ok = UI.bigButton(this, first ? "시작하기" : "재러 가기", UI.NAVY, 0xFFFFFFFF);
        ok.setOnClickListener(v -> { Records.setGuideSeen(this); if (first) showBreath(); else showMeasure(); });
        body.addView(ok);
    }

    private void step(LinearLayout body, String emoji, String title, String detail) {
        LinearLayout c = UI.card(this);
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(UI.text(this, emoji + "  ", 24, UI.INK, false));
        top.addView(UI.more(this, title, detail, UI.INK), new LinearLayout.LayoutParams(0, -2, 1));
        ((TextView) ((LinearLayout) ((LinearLayout) top.getChildAt(1)).getChildAt(0)).getChildAt(0)).setTextSize(17);
        c.addView(top);
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) c.getLayoutParams();
        lp.bottomMargin = UI.dp(this, 8);
        body.addView(c);
    }

    private void legend(LinearLayout card, int color, String range, String what) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, UI.dp(this, 5), 0, UI.dp(this, 5));
        TextView dot = new TextView(this);
        dot.setBackground(UI.round(color, 7, this));
        row.addView(dot, new LinearLayout.LayoutParams(UI.dp(this, 14), UI.dp(this, 14)));
        row.addView(UI.text(this, "  " + range, 16, color, true), new LinearLayout.LayoutParams(UI.dp(this, 120), -2));
        row.addView(UI.text(this, what, 16, UI.INK, false));
        card.addView(row);
    }

    // ============================ 탭 측정 ============================
    private TextView mTime, mCount, mHint;
    private BreathPet mPet;

    private void showMeasure() {
        screen = Screen.MEASURE;
        taps.clear();
        running = false;
        duration = Records.duration(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF0F1B2D);
        int p = UI.dp(this, 20);
        root.setPadding(p, p, p, p);

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        Button cancel = new Button(this);
        cancel.setText("취소");
        cancel.setTextColor(0xFFC3D2EA);
        cancel.setBackground(null);
        cancel.setOnClickListener(v -> { stopMeasure(); showBreath(); });
        top.addView(cancel);
        top.addView(new TextView(this), new LinearLayout.LayoutParams(0, 1, 1));
        Button dur = new Button(this);
        dur.setTextColor(0xFFFFFFFF);
        dur.setAllCaps(false);
        dur.setBackground(UI.round(0xFF1E3A63, 10, this));
        dur.setText(duration + "초 ▾");
        dur.setOnClickListener(v -> {
            if (running) return;
            duration = duration == 10 ? 30 : duration == 30 ? 60 : 10;
            Records.setDuration(this, duration);
            dur.setText(duration + "초 ▾");
            mTime.setText(String.valueOf(duration));
        });
        top.addView(dur);
        root.addView(top);

        mTime = UI.text(this, String.valueOf(duration), 64, 0xFFFFFFFF, true);
        mTime.setGravity(Gravity.CENTER);
        root.addView(mTime);
        mCount = UI.text(this, "0번", 26, 0xFFC3D2EA, true);
        mCount.setGravity(Gravity.CENTER);
        root.addView(mCount);
        mHint = UI.text(this, "첫 숨에 누르면 시작", 14, 0xFFA9B8CF, false);
        mHint.setGravity(Gravity.CENTER);
        mHint.setPadding(0, UI.dp(this, 2), 0, UI.dp(this, 4));
        root.addView(mHint);
        mPet = new BreathPet(this, Records.isCat(this));
        root.addView(mPet);
        TextView sp = new TextView(this);
        root.addView(sp, new LinearLayout.LayoutParams(1, UI.dp(this, 10)));

        FrameLayout pad = new FrameLayout(this);
        pad.setBackground(UI.round(0xFF1E3A63, 28, this));
        TextView pt = UI.text(this, "숨 쉴 때마다\n톡", 26, 0xFFFFFFFF, true);
        pt.setGravity(Gravity.CENTER);
        pad.addView(pt, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        pad.setOnTouchListener((v, e) -> {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { onTap(); v.setAlpha(.75f); }
            else if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) v.setAlpha(1f);
            return true;
        });
        root.addView(pad, new LinearLayout.LayoutParams(-1, 0, 1));

        applyInsets(root, null);
        setContentView(root);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    private void onTap() {
        long now = SystemClock.elapsedRealtime();
        if (!running) { running = true; startAt = now; h.post(tick); }
        if (now - startAt > duration * 1000L) return;
        taps.add(now);
        buzz();
        mPet.breathe();
        mCount.setText(taps.size() + "번");
        int est = estimate();
        mHint.setText(est > 0 ? "약 " + est + "회/분" : " ");
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!running) return;
            long left = duration * 1000L - (SystemClock.elapsedRealtime() - startAt);
            if (left <= 0) { finishMeasure(); return; }
            mTime.setText(String.valueOf((left + 999) / 1000));
            h.postDelayed(this, 100);
        }
    };

    private void stopMeasure() {
        running = false;
        h.removeCallbacks(tick);
        getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    private int estimate() {
        int n = taps.size();
        if (n < 3) return -1;
        double span = (taps.get(n - 1) - taps.get(0)) / 1000.0;
        return span <= 0 ? -1 : (int) Math.round((n - 1) * 60.0 / span);
    }

    private boolean irregular() {
        int n = taps.size();
        if (n < 5) return false;
        double[] iv = new double[n - 1];
        double m = 0;
        for (int i = 1; i < n; i++) { iv[i - 1] = taps.get(i) - taps.get(i - 1); m += iv[i - 1]; }
        m /= iv.length;
        double v = 0;
        for (double x : iv) v += (x - m) * (x - m);
        return Math.sqrt(v / iv.length) / m > 0.45;
    }

    private void finishMeasure() {
        stopMeasure();
        buzzLong();
        int n = taps.size();
        if (n < 3) {
            new AlertDialog.Builder(this).setMessage(n + "번만 눌렀어요. 다시 잴까요?")
                    .setPositiveButton("다시 재기", (d, w) -> showMeasure())
                    .setNegativeButton("나가기", (d, w) -> showBreath())
                    .setCancelable(false).show();
            return;
        }
        showResult(estimate(), n, irregular(), "탭", duration);
    }

    private void buzz() {
        Vibrator v = getSystemService(Vibrator.class);
        if (v != null && v.hasVibrator()) v.vibrate(VibrationEffect.createOneShot(15, 60));
    }

    private void buzzLong() {
        Vibrator v = getSystemService(Vibrator.class);
        if (v != null && v.hasVibrator()) v.vibrate(VibrationEffect.createWaveform(new long[]{0, 120, 80, 120}, -1));
    }

    // ============================ 결과 ============================
    private void showResult(int bpm, int n, boolean irregular, String mode, int seconds) {
        screen = Screen.RESULT;
        LinearLayout body = frame("결과", Records.petName(this) + " · " + shortWhen(System.currentTimeMillis())
                + ("영상".equals(mode) ? " · 📷" : ""), null, true);

        LinearLayout big = UI.card(this);
        big.setBackground(UI.round(UI.statusBg(bpm), 16, this));
        big.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView num = UI.text(this, String.valueOf(bpm), 72, UI.statusColor(bpm), true);
        num.setGravity(Gravity.CENTER);
        big.addView(num);
        TextView unit = UI.text(this, "회 / 분  ·  " + UI.statusShort(bpm), 16, UI.statusColor(bpm), true);
        unit.setGravity(Gravity.CENTER);
        big.addView(unit);
        if (UI.level(bpm) > 0) {
            TextView msg = UI.text(this, UI.level(bpm) == 1 ? "1시간 뒤 한 번 더 재보세요" : "다시 재도 높으면 병원에 연락하세요", 15, UI.INK, false);
            msg.setGravity(Gravity.CENTER);
            msg.setPadding(0, UI.dp(this, 8), 0, 0);
            big.addView(msg);
        }
        body.addView(big);

        if (irregular) {
            LinearLayout w = UI.card(this);
            w.addView(UI.more(this, "⚠  간격이 고르지 않았어요", "깨어 있거나 꿈꾸는 중이었을 수 있어요. 푹 잠들었을 때 한 번 더 재면 더 정확해요.", UI.WARN));
            body.addView(w);
        }

        RadioGroup g = new RadioGroup(this);
        g.setOrientation(LinearLayout.HORIZONTAL);
        g.setGravity(Gravity.CENTER);
        RadioButton sleep = new RadioButton(this); sleep.setText("자는 중"); sleep.setId(View.generateViewId()); sleep.setTextSize(15);
        RadioButton rest = new RadioButton(this); rest.setText("깨어 있음"); rest.setId(View.generateViewId()); rest.setTextSize(15);
        g.addView(sleep); g.addView(rest);
        g.check(sleep.getId());
        g.setPadding(0, 0, 0, UI.dp(this, 10));
        body.addView(g);

        final Records.Rec rec = new Records.Rec();
        rec.time = System.currentTimeMillis();
        rec.bpm = bpm; rec.taps = n; rec.seconds = seconds; rec.mode = mode;
        final boolean[] saved = {false};
        Runnable save = () -> {
            rec.state = g.getCheckedRadioButtonId() == sleep.getId() ? "자는 중" : "쉬는 중";
            if (!saved[0]) { Records.add(this, rec); saved[0] = true; }
        };

        Button ok = UI.bigButton(this, "저장", UI.NAVY, 0xFFFFFFFF);
        ok.setOnClickListener(v -> { save.run(); showBreath(); });
        body.addView(ok);
        String hn = Records.hospitalName(this);
        Button send = UI.bigButton(this, "💬  " + (hn.isEmpty() ? "병원" : hn) + "에 보내기", 0xFFFEE500, 0xFF191919);
        send.setOnClickListener(v -> { save.run(); sendToHospital(rec); });
        body.addView(send);
        TextView again = UI.text(this, "저장 안 하고 다시 재기", 14, UI.MUTE, true);
        again.setGravity(Gravity.CENTER);
        again.setPadding(0, UI.dp(this, 8), 0, 0);
        again.setOnClickListener(v -> {
            if ("영상".equals(mode)) startActivityForResult(new Intent(this, VideoActivity.class), 5);
            else showMeasure();
        });
        body.addView(again);
    }

    @Override
    @SuppressWarnings("deprecation")
    protected void onActivityResult(int req, int code, Intent data) {
        super.onActivityResult(req, code, data);
        if (req != 5) return;
        if (code == RESULT_OK && data != null) {
            int bpm = data.getIntExtra(VideoActivity.EX_BPM, -1);
            if (bpm > 0) showResult(bpm, data.getIntExtra(VideoActivity.EX_PEAKS, 0), false, "영상",
                    data.getIntExtra(VideoActivity.EX_SEC, 30));
        } else if (code == VideoActivity.RESULT_TAP) showMeasure();
        else showBreath();
    }

    // ============================ 병원에 보내기 ============================
    private String message(Records.Rec r) {
        int avg = Records.average(this, 7);
        StringBuilder s = new StringBuilder();
        s.append("[멍냥체크] ").append(Records.petName(this)).append(" 수면 호흡수\n")
                .append(r.bpm).append("회/분 (").append(UI.statusShort(r.bpm)).append(")\n")
                .append(longWhen(r.time)).append(" · ").append("자는 중".equals(r.state) ? "자는 중" : "깨어 있음")
                .append(" · ").append(r.seconds).append("초").append("영상".equals(r.mode) ? " 영상측정" : "").append("\n");
        if (avg > 0) s.append("최근 7일 평균: ").append(avg).append("회/분");
        return s.toString().trim();
    }

    /**
     * 1) 병원 카톡 채널을 넣어뒀으면: 문구 복사 → 그 병원 채널 대화방 바로 열기 (붙여넣기 후 전송)
     * 2) 아니면: 카카오톡으로 바로 넘겨서 대화방만 고르면 보내기 직전 화면
     * (카카오 정책상 다른 앱이 특정 대화방에 글을 미리 써 넣을 수는 없음)
     */
    private void sendToHospital(Records.Rec r) {
        String text = message(r);
        String ch = Records.hospitalChannel(this);
        if (!ch.isEmpty()) {
            ClipboardManager cm = getSystemService(ClipboardManager.class);
            cm.setPrimaryClip(ClipData.newPlainText("멍냥체크", text));
            Toast.makeText(this, "문구를 복사했어요. 입력창을 길게 눌러 붙여넣기만 하세요", Toast.LENGTH_LONG).show();
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("kakaoplus://plusfriend/chat/" + ch)));
            } catch (ActivityNotFoundException e) {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://pf.kakao.com/" + ch + "/chat")));
            }
            return;
        }
        Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text);
        try {
            startActivity(new Intent(i).setPackage("com.kakao.talk"));
            Toast.makeText(this, "병원 대화방을 고르면 돼요", Toast.LENGTH_SHORT).show();
        } catch (ActivityNotFoundException e) {
            startActivity(Intent.createChooser(i, "보낼 곳"));
        }
    }

    // ============================ 도구 ============================
    private TextView chip(String s, int fg, int bg) {
        TextView t = UI.text(this, s, 13, fg, true);
        t.setBackground(UI.round(bg, 10, this));
        t.setPadding(UI.dp(this, 10), UI.dp(this, 3), UI.dp(this, 10), UI.dp(this, 3));
        return t;
    }

    private static String shortWhen(long t) {
        return new SimpleDateFormat("M/d a h:mm", Locale.KOREA).format(new Date(t));
    }

    private static String longWhen(long t) {
        return new SimpleDateFormat("M월 d일 (E) a h:mm", Locale.KOREA).format(new Date(t));
    }
}
