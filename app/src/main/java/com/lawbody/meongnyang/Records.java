package com.lawbody.meongnyang;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** 측정 기록 저장 (폰 안에만 저장, 서버 전송 없음). */
public final class Records {
    private Records() {}

    public static final class Rec {
        public long time;    // 측정 시각(ms)
        public int bpm;      // 분당 호흡수
        public int taps;     // 탭 횟수
        public int seconds;  // 측정 시간
        public String state; // "자는 중" | "쉬는 중"
        public String mode = "탭"; // "탭" | "영상"
    }

    static SharedPreferences p(Context c) {
        return c.getSharedPreferences("jamsum", Context.MODE_PRIVATE);
    }

    public static List<Rec> all(Context c) {
        List<Rec> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(p(c).getString("recs", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Rec r = new Rec();
                r.time = o.getLong("t");
                r.bpm = o.getInt("b");
                r.taps = o.optInt("n");
                r.seconds = o.optInt("s", 30);
                r.state = o.optString("st", "자는 중");
                r.mode = o.optString("m", "탭");
                out.add(r);
            }
        } catch (Exception ignored) {}
        return out; // 오래된 것 → 최신 순
    }

    static void save(Context c, List<Rec> list) {
        JSONArray a = new JSONArray();
        try {
            for (Rec r : list) {
                JSONObject o = new JSONObject();
                o.put("t", r.time); o.put("b", r.bpm); o.put("n", r.taps);
                o.put("s", r.seconds); o.put("st", r.state); o.put("m", r.mode);
                a.put(o);
            }
        } catch (Exception ignored) {}
        p(c).edit().putString("recs", a.toString()).apply();
    }

    public static void add(Context c, Rec r) {
        List<Rec> l = all(c);
        l.add(r);
        save(c, l);
    }

    public static void remove(Context c, long time) {
        List<Rec> l = all(c);
        l.removeIf(r -> r.time == time);
        save(c, l);
    }

    /** 최근 days일 평균 (기록 없으면 -1) */
    public static int average(Context c, int days) {
        long from = System.currentTimeMillis() - days * 86400000L;
        int sum = 0, n = 0;
        for (Rec r : all(c)) if (r.time >= from && "자는 중".equals(r.state)) { sum += r.bpm; n++; }
        return n == 0 ? -1 : Math.round(sum / (float) n);
    }

    // ---- 설정 ----
    public static String petName(Context c) { return p(c).getString("pet", "우리 아이"); }
    public static void setPetName(Context c, String s) { p(c).edit().putString("pet", s).apply(); }
    public static boolean isCat(Context c) { return p(c).getBoolean("cat", false); }
    public static void setCat(Context c, boolean v) { p(c).edit().putBoolean("cat", v).apply(); }
    public static int duration(Context c) { return p(c).getInt("dur", 30); }
    public static void setDuration(Context c, int v) { p(c).edit().putInt("dur", v).apply(); }
    public static int videoDuration(Context c) { return p(c).getInt("vdur", 30); }
    public static void setVideoDuration(Context c, int v) { p(c).edit().putInt("vdur", v).apply(); }
    public static boolean videoNoticeSeen(Context c) { return p(c).getBoolean("vnote", false); }
    public static void setVideoNoticeSeen(Context c) { p(c).edit().putBoolean("vnote", true).apply(); }
    /** 병원 카카오톡 채널 ID (예: _xAbCd) · 없으면 "" */
    public static String hospitalChannel(Context c) { return p(c).getString("hch", ""); }
    public static String hospitalName(Context c) { return p(c).getString("hname", ""); }
    public static void setHospital(Context c, String name, String channelInput) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("_[A-Za-z0-9]+").matcher(channelInput == null ? "" : channelInput);
        p(c).edit().putString("hname", name == null ? "" : name.trim()).putString("hch", m.find() ? m.group() : "").apply();
    }
    public static boolean guideSeen(Context c) { return p(c).getBoolean("guide", false); }
    public static void setGuideSeen(Context c) { p(c).edit().putBoolean("guide", true).apply(); }
}
