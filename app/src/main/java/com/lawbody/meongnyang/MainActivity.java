package com.lawbody.meongnyang;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Typeface;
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
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {

    private enum Screen { HOME, GUIDE, MEASURE, RESULT }
    private Screen screen = Screen.HOME;
    private final Handler h = new Handler(Looper.getMainLooper());

    // 측정 상태
    private final List<Long> taps = new ArrayList<>();
    private long startAt;
    private int duration;
    private boolean running;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(UI.NAVY);
        if (Records.guideSeen(this)) showHome(); else showGuide(true);
    }

    @Override
    public void onBackPressed() {
        if (screen == Screen.HOME) super.onBackPressed();
        else { stopMeasure(); showHome(); }
    }

    // ============================ 공통 틀 ============================
    /** 위쪽 남색 머리 + 스크롤 본문 */
    private LinearLayout frame(String title, String sub, View.OnClickListener onTitle) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(UI.BG);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.VERTICAL);
        head.setBackgroundColor(UI.NAVY);
        int p = UI.dp(this, 20);
        head.setPadding(p, UI.dp(this, 14), p, UI.dp(this, 16));
        TextView t = UI.text(this, title, 24, 0xFFFFFFFF, true);
        head.addView(t);
        if (sub != null) head.addView(UI.text(this, sub, 14, 0xFFC3D2EA, false));
        if (onTitle != null) head.setOnClickListener(onTitle);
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

    /** 안드로이드 15+ 화면 끝까지 그리기 대응: 상태바·내비바만큼 여백 */
    private void applyInsets(View root, View head) {
        final int bl = root.getPaddingLeft(), bt = root.getPaddingTop(), br = root.getPaddingRight(), bb = root.getPaddingBottom();
        root.setOnApplyWindowInsetsListener((v, in) -> {
            int top = in.getSystemWindowInsetTop(), bottom = in.getSystemWindowInsetBottom();
            if (head != null) {
                head.setPadding(head.getPaddingLeft(), UI.dp(this, 14) + top, head.getPaddingRight(), head.getPaddingBottom());
                v.setPadding(bl, bt, br, bb + bottom);
            } else {
                v.setPadding(bl, bt + top, br, bb + bottom);
            }
            return in;
        });
        root.requestApplyInsets();
    }

    // ============================ 홈 ============================
    private void showHome() {
        screen = Screen.HOME;
        String pet = Records.petName(this);
        LinearLayout body = frame("멍냥체크", pet + " · " + (Records.isCat(this) ? "고양이" : "강아지") + "  ✎", v -> editPet());

        List<Records.Rec> all = Records.all(this);

        // 최근 결과
        LinearLayout last = UI.card(this);
        last.addView(UI.text(this, "최근 수면 호흡수", 13, UI.MUTE, true));
        if (all.isEmpty()) {
            last.addView(UI.text(this, "아직 기록이 없어요", 20, UI.INK, true));
            last.addView(UI.text(this, pet + "가 푹 잠들었을 때 재보세요.", 14, UI.MUTE, false));
        } else {
            Records.Rec r = all.get(all.size() - 1);
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.BOTTOM);
            TextView big = UI.text(this, String.valueOf(r.bpm), 44, UI.statusColor(r.bpm), true);
            row.addView(big);
            TextView unit = UI.text(this, " 회/분", 16, UI.MUTE, false);
            unit.setPadding(0, 0, 0, UI.dp(this, 8));
            row.addView(unit);
            TextView chip = chip(UI.statusShort(r.bpm), UI.statusColor(r.bpm), UI.statusBg(r.bpm));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-2, -2);
            clp.leftMargin = UI.dp(this, 10);
            clp.bottomMargin = UI.dp(this, 10);
            row.addView(chip, clp);
            last.addView(row);
            last.addView(UI.text(this, when(r.time) + " · " + r.state, 13.5f, UI.MUTE, false));
            int avg = Records.average(this, 7);
            if (avg > 0) last.addView(UI.text(this, "최근 7일 평균 " + avg + "회/분", 14, UI.INK, false));
        }
        body.addView(last);

        Button start = UI.bigButton(this, "측정 시작", UI.NAVY, 0xFFFFFFFF);
        start.setOnClickListener(v -> showMeasure());
        body.addView(start);
        Button video = UI.lightButton(this, "📷 영상으로 재기 (테스트)");
        video.setOnClickListener(v -> startActivityForResult(new Intent(this, VideoActivity.class), 5));
        body.addView(video);
        Button guide = UI.lightButton(this, "측정 방법 보기");
        guide.setOnClickListener(v -> showGuide(false));
        body.addView(guide);

        // 그래프
        LinearLayout chart = UI.card(this);
        chart.addView(UI.text(this, "최근 기록 (잘 때만)", 13, UI.MUTE, true));
        ChartView cv = new ChartView(this);
        cv.setData(all);
        chart.addView(cv);
        body.addView(chart);

        // 기록 목록
        if (!all.isEmpty()) {
            LinearLayout list = UI.card(this);
            list.addView(UI.text(this, "기록  ·  길게 누르면 삭제", 13, UI.MUTE, true));
            List<Records.Rec> rev = new ArrayList<>(all);
            Collections.reverse(rev);
            int shown = 0;
            for (Records.Rec r : rev) {
                if (shown++ >= 30) break;
                LinearLayout row = new LinearLayout(this);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(0, UI.dp(this, 10), 0, UI.dp(this, 10));
                TextView dot = new TextView(this);
                dot.setBackground(UI.round(UI.statusColor(r.bpm), 6, this));
                row.addView(dot, new LinearLayout.LayoutParams(UI.dp(this, 10), UI.dp(this, 10)));
                TextView w = UI.text(this, "  " + when(r.time) + (r.state.equals("자는 중") ? "" : " · " + r.state) + ("영상".equals(r.mode) ? " · 📷" : ""), 15, UI.INK, false);
                row.addView(w, new LinearLayout.LayoutParams(0, -2, 1));
                row.addView(UI.text(this, r.bpm + "회", 16, UI.statusColor(r.bpm), true));
                final long t = r.time;
                row.setOnLongClickListener(v -> {
                    new AlertDialog.Builder(this).setMessage("이 기록을 지울까요?")
                            .setPositiveButton("삭제", (d, x) -> { Records.remove(this, t); showHome(); })
                            .setNegativeButton("취소", null).show();
                    return true;
                });
                list.addView(row);
            }
            body.addView(list);
        }

        body.addView(UI.text(this, "※ 멍냥체크는 집에서 기록을 돕는 앱이에요. 진단이나 치료를 대신하지 않으니, 걱정되는 점은 담당 수의사와 상의하세요.", 12, UI.MUTE, false));
    }

    private void editPet() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = UI.dp(this, 20);
        box.setPadding(p, UI.dp(this, 8), p, 0);
        EditText name = new EditText(this);
        name.setInputType(InputType.TYPE_CLASS_TEXT);
        name.setText(Records.petName(this));
        name.setHint("이름");
        box.addView(name);
        RadioGroup g = new RadioGroup(this);
        g.setOrientation(LinearLayout.HORIZONTAL);
        RadioButton dog = new RadioButton(this); dog.setText("강아지"); dog.setId(View.generateViewId());
        RadioButton cat = new RadioButton(this); cat.setText("고양이"); cat.setId(View.generateViewId());
        g.addView(dog); g.addView(cat);
        g.check(Records.isCat(this) ? cat.getId() : dog.getId());
        box.addView(g);
        new AlertDialog.Builder(this).setTitle("우리 아이 정보").setView(box)
                .setPositiveButton("저장", (d, w) -> {
                    String s = name.getText().toString().trim();
                    if (!s.isEmpty()) Records.setPetName(this, s);
                    Records.setCat(this, g.getCheckedRadioButtonId() == cat.getId());
                    showHome();
                })
                .setNegativeButton("취소", null).show();
    }

    // ============================ 가이드 ============================
    private void showGuide(boolean first) {
        screen = Screen.GUIDE;
        LinearLayout body = frame("수면 호흡수 재는 법", "1분이면 끝나요", null);
        String pet = Records.isCat(this) ? "고양이" : "강아지";

        step(body, "1", "언제 재나요?",
                "푹 잠들었을 때 재요.\n깨어 있을 때, 헥헥거릴 때, 꿈꾸며 움찔거릴 때는 재지 않아요.\n하루 한 번, 비슷한 시간대에 재면 비교하기 좋아요.", "😴");
        step(body, "2", "어디를 보나요?",
                pet + "가 옆으로 누워 잘 때 가슴과 배가 오르내리는 걸 봐요.\n불을 너무 밝게 켜거나 만지지 않아요.", "👀");
        step(body, "3", "어떻게 세나요?",
                "가슴이 한 번 올라갔다 내려오면 1번이에요.\n숨 쉴 때마다 화면을 톡 누르면, 시간과 계산은 앱이 해요.", "👆");
        step(body, "4", "결과는 이렇게 봐요", null, "📊");
        LinearLayout legend = UI.card(this);
        legend(legend, UI.OK, "30회 이하", "정상 범위예요");
        legend(legend, UI.WARN, "31 ~ 40회", "1시간 뒤 다시 재보세요");
        legend(legend, UI.BAD, "40회 넘음", "다시 재도 높으면 병원에 연락하세요");
        body.addView(legend);

        LinearLayout em = UI.card(this);
        em.setBackground(UI.round(UI.BADBG, 16, this));
        em.addView(UI.text(this, "🚨 이럴 땐 바로 병원으로", 16, UI.BAD, true));
        em.addView(UI.text(this,
                "· 숨쉬기 힘들어하거나 입을 벌리고 숨 쉴 때\n· 앉아서 목을 빼고 숨 쉴 때\n· 잇몸이나 혀가 파랗거나 하얗게 보일 때\n· 기침이 갑자기 심해지거나 쓰러질 때",
                15, UI.INK, false));
        body.addView(em);

        Button ok = UI.bigButton(this, first ? "알겠어요, 시작하기" : "측정하러 가기", UI.NAVY, 0xFFFFFFFF);
        ok.setOnClickListener(v -> { Records.setGuideSeen(this); if (first) showHome(); else showMeasure(); });
        body.addView(ok);
        if (!first) {
            Button back = UI.lightButton(this, "처음으로");
            back.setOnClickListener(v -> showHome());
            body.addView(back);
        }
    }

    private void step(LinearLayout body, String n, String title, String desc, String emoji) {
        LinearLayout c = UI.card(this);
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView num = UI.text(this, n, 15, 0xFFFFFFFF, true);
        num.setGravity(Gravity.CENTER);
        num.setBackground(UI.round(UI.NAVY, 14, this));
        top.addView(num, new LinearLayout.LayoutParams(UI.dp(this, 28), UI.dp(this, 28)));
        TextView t = UI.text(this, "  " + title, 18, UI.INK, true);
        top.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        top.addView(UI.text(this, emoji, 24, UI.INK, false));
        c.addView(top);
        if (desc != null) {
            TextView d = UI.text(this, desc, 15.5f, UI.INK, false);
            d.setPadding(0, UI.dp(this, 8), 0, 0);
            c.addView(d);
        } else {
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) c.getLayoutParams();
            lp.bottomMargin = UI.dp(this, 6);
        }
        body.addView(c);
    }

    private void legend(LinearLayout card, int color, String range, String what) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, UI.dp(this, 6), 0, UI.dp(this, 6));
        TextView dot = new TextView(this);
        dot.setBackground(UI.round(color, 7, this));
        row.addView(dot, new LinearLayout.LayoutParams(UI.dp(this, 14), UI.dp(this, 14)));
        TextView r = UI.text(this, "  " + range, 16, color, true);
        row.addView(r, new LinearLayout.LayoutParams(UI.dp(this, 110), -2));
        row.addView(UI.text(this, what, 15, UI.INK, false));
        card.addView(row);
    }

    // ============================ 측정 ============================
    private TextView mTime, mCount, mHint, mPadText;
    private FrameLayout mPad;

    private void showMeasure() {
        screen = Screen.MEASURE;
        taps.clear();
        running = false;
        duration = Records.duration(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF0F1B2D); // 밤에 재니까 어두운 화면
        int p = UI.dp(this, 20);
        root.setPadding(p, p, p, p);

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        Button cancel = new Button(this);
        cancel.setText("취소");
        cancel.setTextColor(0xFFC3D2EA);
        cancel.setBackground(null);
        cancel.setOnClickListener(v -> { stopMeasure(); showHome(); });
        top.addView(cancel);
        TextView sp = new TextView(this);
        top.addView(sp, new LinearLayout.LayoutParams(0, 1, 1));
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
            mHint.setText(duration == 10 ? "10초는 빠르지만 덜 정확해요" : "첫 숨에 누르면 시작돼요");
        });
        top.addView(dur);
        root.addView(top);

        mTime = UI.text(this, String.valueOf(duration), 64, 0xFFFFFFFF, true);
        mTime.setGravity(Gravity.CENTER);
        root.addView(mTime);
        TextView sec = UI.text(this, "초 남음", 14, 0xFFA9B8CF, false);
        sec.setGravity(Gravity.CENTER);
        root.addView(sec);

        mCount = UI.text(this, "0번", 28, 0xFFC3D2EA, true);
        mCount.setGravity(Gravity.CENTER);
        mCount.setPadding(0, UI.dp(this, 10), 0, 0);
        root.addView(mCount);
        mHint = UI.text(this, "첫 숨에 누르면 시작돼요", 15, 0xFFA9B8CF, false);
        mHint.setGravity(Gravity.CENTER);
        mHint.setPadding(0, UI.dp(this, 4), 0, UI.dp(this, 16));
        root.addView(mHint);

        // 큰 탭 패드
        mPad = new FrameLayout(this);
        mPad.setBackground(UI.round(0xFF1E3A63, 28, this));
        mPadText = UI.text(this, "숨 쉴 때마다\n톡!", 26, 0xFFFFFFFF, true);
        mPadText.setGravity(Gravity.CENTER);
        mPad.addView(mPadText, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        mPad.setOnTouchListener((v, e) -> {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { onTap(); v.setAlpha(.75f); }
            else if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) v.setAlpha(1f);
            return true;
        });
        root.addView(mPad, new LinearLayout.LayoutParams(-1, 0, 1));

        TextView foot = UI.text(this, "가슴이 올라갔다 내려오면 1번", 14, 0xFFA9B8CF, false);
        foot.setGravity(Gravity.CENTER);
        foot.setPadding(0, UI.dp(this, 12), 0, 0);
        root.addView(foot);

        applyInsets(root, null);
        setContentView(root);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    private void onTap() {
        long now = SystemClock.elapsedRealtime();
        if (!running) {
            running = true;
            startAt = now;
            h.post(tick);
        }
        if (now - startAt > duration * 1000L) return;
        taps.add(now);
        buzz();
        mCount.setText(taps.size() + "번");
        int est = estimate();
        mHint.setText(est > 0 ? "지금 속도면 약 " + est + "회/분" : "좋아요, 계속 눌러주세요");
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

    /** 탭 간격으로 분당 호흡수 추정 (3번 이상 눌렀을 때) */
    private int estimate() {
        int n = taps.size();
        if (n < 3) return -1;
        double span = (taps.get(n - 1) - taps.get(0)) / 1000.0;
        if (span <= 0) return -1;
        return (int) Math.round((n - 1) * 60.0 / span);
    }

    /** 간격이 들쭉날쭉한지(변동계수) */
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
            new AlertDialog.Builder(this).setMessage("숨을 " + n + "번만 눌렀어요. 다시 재볼까요?")
                    .setPositiveButton("다시 재기", (d, w) -> showMeasure())
                    .setNegativeButton("처음으로", (d, w) -> showHome())
                    .setCancelable(false).show();
            return;
        }
        // 측정 시간 전체 기준(n × 60/시간)과 간격 기준 중, 간격 기준을 사용
        // (첫 탭에 시작하므로 간격 기준이 시작·끝 자투리 영향을 덜 받음)
        int bpm = estimate();
        showResult(bpm, n, irregular(), "탭", duration);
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
        LinearLayout body = frame("측정 결과", Records.petName(this) + " · " + when(System.currentTimeMillis())
                + ("영상".equals(mode) ? " · 영상(테스트)" : ""), null);

        LinearLayout big = UI.card(this);
        big.setBackground(UI.round(UI.statusBg(bpm), 16, this));
        big.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView num = UI.text(this, String.valueOf(bpm), 72, UI.statusColor(bpm), true);
        num.setGravity(Gravity.CENTER);
        big.addView(num);
        TextView unit = UI.text(this, "회 / 분", 16, UI.MUTE, false);
        unit.setGravity(Gravity.CENTER);
        big.addView(unit);
        TextView msg = UI.text(this, UI.statusLong(bpm), 17, UI.INK, true);
        msg.setGravity(Gravity.CENTER);
        msg.setPadding(0, UI.dp(this, 12), 0, 0);
        big.addView(msg);
        body.addView(big);

        if (irregular) {
            LinearLayout w = UI.card(this);
            w.addView(UI.text(this, "⚠ 누른 간격이 고르지 않았어요", 15, UI.WARN, true));
            w.addView(UI.text(this, "깨어 있거나 꿈꾸는 중이었을 수 있어요. 푹 잠들었을 때 한 번 더 재보면 더 정확해요.", 14, UI.INK, false));
            body.addView(w);
        }

        LinearLayout st = UI.card(this);
        st.addView(UI.text(this, "재는 동안 아이는", 13, UI.MUTE, true));
        RadioGroup g = new RadioGroup(this);
        g.setOrientation(LinearLayout.HORIZONTAL);
        RadioButton sleep = new RadioButton(this); sleep.setText("자는 중"); sleep.setId(View.generateViewId()); sleep.setTextSize(16);
        RadioButton rest = new RadioButton(this); rest.setText("쉬는 중 (깨어 있음)"); rest.setId(View.generateViewId()); rest.setTextSize(16);
        g.addView(sleep); g.addView(rest);
        g.check(sleep.getId());
        st.addView(g);
        body.addView(st);

        final Records.Rec rec = new Records.Rec();
        rec.time = System.currentTimeMillis();
        rec.bpm = bpm;
        rec.taps = n;
        rec.seconds = seconds;
        rec.mode = mode;
        final boolean[] saved = {false};
        Runnable save = () -> {
            rec.state = g.getCheckedRadioButtonId() == sleep.getId() ? "자는 중" : "쉬는 중";
            if (!saved[0]) { Records.add(this, rec); saved[0] = true; }
        };

        Button ok = UI.bigButton(this, "저장", UI.NAVY, 0xFFFFFFFF);
        ok.setOnClickListener(v -> { save.run(); showHome(); });
        body.addView(ok);

        Button share = UI.lightButton(this, "저장하고 보내기 (카톡 등)");
        share.setOnClickListener(v -> { save.run(); share(rec); });
        body.addView(share);

        Button again = UI.lightButton(this, "저장 안 하고 다시 재기");
        again.setOnClickListener(v -> {
            if ("영상".equals(mode)) startActivityForResult(new Intent(this, VideoActivity.class), 5);
            else showMeasure();
        });
        body.addView(again);
    }

    private void share(Records.Rec r) {
        int avg = Records.average(this, 7);
        StringBuilder s = new StringBuilder();
        s.append("[멍냥체크] ").append(Records.petName(this)).append(" 수면 호흡수\n")
                .append(r.bpm).append("회/분 (").append(UI.statusShort(r.bpm)).append(")\n")
                .append(when(r.time)).append(" · ").append(r.state).append(" · ").append(r.seconds).append("초 ").append("영상".equals(r.mode) ? "영상 측정(테스트)" : "측정").append("\n");
        if (avg > 0) s.append("최근 7일 평균(잘 때): ").append(avg).append("회/분\n");
        Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, s.toString().trim());
        startActivity(Intent.createChooser(i, "보낼 곳 선택"));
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
        } else if (code == VideoActivity.RESULT_TAP) {
            showMeasure();
        } else {
            showHome();
        }
    }

    // ============================ 도구 ============================
    private TextView chip(String s, int fg, int bg) {
        TextView t = UI.text(this, s, 13, fg, true);
        t.setBackground(UI.round(bg, 10, this));
        t.setPadding(UI.dp(this, 10), UI.dp(this, 3), UI.dp(this, 10), UI.dp(this, 3));
        return t;
    }

    private static String when(long t) {
        return new SimpleDateFormat("M월 d일 (E) a h:mm", Locale.KOREA).format(new Date(t));
    }
}
