package com.lawbody.meongnyang;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import com.android.installreferrer.api.InstallReferrerClient;
import com.android.installreferrer.api.InstallReferrerStateListener;
import com.android.installreferrer.api.ReferrerDetails;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;

/**
 * 껍데기 앱: 화면은 GitHub Pages(웹)에서 불러옴 → 화면을 고치면 앱을 다시 켜기만 해도 반영.
 * 인터넷이 안 되면 앱에 함께 넣어둔 화면(assets/web)을 띄움.
 * 진동·저장·카톡 보내기·화면 켜두기는 window.Android 로 웹에 제공.
 */
public class MainActivity extends Activity {
    private ValueCallback<Uri[]> fileCb;

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == 9 && fileCb != null) {
            Uri u = (res == RESULT_OK && data != null) ? data.getData() : null;
            fileCb.onReceiveValue(u != null ? new Uri[]{u} : null);
            fileCb = null;
        }
    }

    static final String REMOTE = "https://lawbody1074.github.io/meongnyang-web/";
    static final String LOCAL = "file:///android_asset/web/index.html";

    private WebView web;
    private PermissionRequest pendingCam;
    private boolean triedLocal;
    private volatile int insetTop = -1, insetBottom = 0;
    private int lastIme = 0;
    private volatile boolean pageReady = false;
    private android.view.View cover;

    static boolean isDay() { int h = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY); return h >= 6 && h < 18; }

    @Override
    protected void onStop() {
        super.onStop();
        // 다음에 켤 때 폰 기본 시작 화면 색을 지금 시간 기준으로 미리 정해 둠 (안드로이드 13 이상)
        if (android.os.Build.VERSION.SDK_INT >= 33)
            try { getSplashScreen().setSplashScreenTheme(isDay() ? R.style.AppTheme_Day : R.style.AppTheme); } catch (Exception ignored) {}
    }

    void dropCover() {
        runOnUiThread(() -> {
            if (cover == null) return;
            ((android.view.ViewGroup) cover.getParent()).removeView(cover);
            cover = null;
        });
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        launchFeat = getIntent() != null ? getIntent().getStringExtra("feat") : null;
        sharedText = sharedFrom(getIntent());
        examData = examFrom(getIntent());
        checkInstallReferrer();
        getWindow().setStatusBarColor(0xFFE9694A);
        web = new WebView(this);
        web.setBackgroundColor(Color.parseColor("#FFF5EE"));
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setCacheMode(WebSettings.LOAD_NO_CACHE); // 항상 최신 화면
        s.setAllowFileAccess(true);
        web.addJavascriptInterface(new Bridge(), "Android");
        web.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView v, String url) { pageReady = true; }

            @Override
            public void onReceivedError(WebView v, WebResourceRequest req, WebResourceError err) {
                if (req.isForMainFrame() && !triedLocal) { triedLocal = true; v.loadUrl(LOCAL); }
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onPermissionRequest(PermissionRequest req) {
                runOnUiThread(() -> {
                    if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                        req.grant(req.getResources());
                    } else {
                        pendingCam = req;
                        requestPermissions(new String[]{Manifest.permission.CAMERA}, 7);
                    }
                });
            }

            // 사진 고르기 (<input type=file>): 우리 아이 사진
            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams params) {
                if (fileCb != null) fileCb.onReceiveValue(null);
                fileCb = cb;
                Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType("image/*");
                try { startActivityForResult(Intent.createChooser(i, "사진 고르기"), 9); }
                catch (ActivityNotFoundException e) { fileCb = null; return false; }
                return true;
            }
        });
        // 화면 끝까지 그리기: 상태바·내비바 높이는 웹이 Android.insets()로 받아서 여백을 줌
        // 화면 끝까지 그리기 + 키보드 높이: 창 전체(decor)에서 받아 웹에 알려줌 → 웹이 입력창을 키보드 위로 올림
        getWindow().getDecorView().setOnApplyWindowInsetsListener((v, in) -> {
            float dp = getResources().getDisplayMetrics().density;
            int ime = 0;
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = in.getInsets(android.view.WindowInsets.Type.systemBars());
                ime = Math.max(0, in.getInsets(android.view.WindowInsets.Type.ime()).bottom - bars.bottom);
                insetTop = Math.round(bars.top / dp);
                insetBottom = Math.round(bars.bottom / dp);
            } else {
                insetTop = Math.round(in.getSystemWindowInsetTop() / dp);
                insetBottom = Math.round(in.getStableInsetBottom() / dp);
            }
            int imeDp = Math.round(ime / dp);
            if (imeDp != lastIme && web != null) {
                lastIme = imeDp;
                web.evaluateJavascript("window.__mncIme&&window.__mncIme(" + imeDp + "," + insetBottom + ")", null);
            }
            return v.onApplyWindowInsets(in);
        });
        final int startBg = isDay() ? 0xFFBFE3F2 : 0xFF2A1C18;   // 낮엔 하늘색, 밤엔 밤색
        web.setBackgroundColor(startBg);
        // 웹 위에 밤색 가림막을 덮어두고, 웹이 시작 화면을 다 그렸다고 알려주면(ready) 걷어냄 → 중간 번쩍임 없음
        android.widget.FrameLayout root = new android.widget.FrameLayout(this);
        root.addView(web);
        cover = new android.view.View(this);
        cover.setBackgroundColor(startBg);
        root.addView(cover);
        setContentView(root);
        cover.postDelayed(this::dropCover, 3000);   // 혹시 신호가 안 와도 3초 뒤엔 걷음
        // 폰 기본 시작 화면은 바로 사라지게 (사라지며 흐려지는 효과 없이)
        if (android.os.Build.VERSION.SDK_INT >= 31)
            getSplashScreen().setOnExitAnimationListener(v -> v.remove());
        registerBack();
        web.loadUrl(REMOTE + "?v=" + System.currentTimeMillis());
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        if (pendingCam == null) return;
        if (r.length > 0 && r[0] == PackageManager.PERMISSION_GRANTED) pendingCam.grant(pendingCam.getResources());
        else pendingCam.deny();
        pendingCam = null;
    }

    /**
     * 폰 뒤로가기: 화면(웹)에 한 단계 뒤로 가 달라고 물어봄.
     * 웹이 처리했으면(true) 그대로, 첫 화면이라 더 갈 곳이 없으면(false) 앱 종료.
     * 안드로이드 13+ (특히 16)는 onBackPressed 대신 OnBackInvokedCallback을 씀.
     */
    private void handleBack() {
        web.evaluateJavascript("(window.__mncBack ? window.__mncBack() : false)", r -> {
            if (!"true".equals(r)) finish();
        });
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() { handleBack(); }

    private void registerBack() {
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::handleBack);
        }
    }

    @Override
    protected void onDestroy() {
        web.destroy();
        super.onDestroy();
    }

    SharedPreferences prefs() { return getSharedPreferences("jamsum", MODE_PRIVATE); }

    /** 웹에서 window.Android.xxx() 로 부르는 기능들 */
    private volatile String launchFeat = null, sharedText = null, examData = null;

    /** 병원 QR → e.html → meongnyang://exam?r=… 로 열렸을 때 검사 결과 데이터 */
    static String examFrom(Intent it) {
        if (it == null || it.getData() == null) return null;
        Uri u = it.getData();
        if (!"meongnyang".equals(u.getScheme())) return null;
        String r = u.getQueryParameter("r");
        return r == null || r.isEmpty() ? null : r;
    }

    void deliverExam() {
        if (web != null && pageReady) web.post(() -> web.evaluateJavascript("window.__mncExam&&window.__mncExam()", null));
    }

    /** 플레이스토어에서 처음 설치했을 때: QR에 담겨 있던 결과를 이어받기 (처음 한 번만) */
    void checkInstallReferrer() {
        if (prefs().getBoolean("refDone", false)) return;
        try {
            InstallReferrerClient c = InstallReferrerClient.newBuilder(this).build();
            c.startConnection(new InstallReferrerStateListener() {
                @Override public void onInstallReferrerSetupFinished(int code) {
                    try {
                        if (code == InstallReferrerClient.InstallReferrerResponse.OK) {
                            ReferrerDetails d = c.getInstallReferrer();
                            String ref = d.getInstallReferrer();
                            if (ref != null) {
                                Uri q = Uri.parse("x://y?" + ref);
                                String r = q.getQueryParameter("r");
                                if (r != null && !r.isEmpty() && examData == null) { examData = r; deliverExam(); }
                            }
                        }
                        if (code != InstallReferrerClient.InstallReferrerResponse.SERVICE_UNAVAILABLE) prefs().edit().putBoolean("refDone", true).apply();
                    } catch (Exception ignored) {}
                    try { c.endConnection(); } catch (Exception ignored) {}
                }
                @Override public void onInstallReferrerServiceDisconnected() {}
            });
        } catch (Exception ignored) {}
    }

    static String sharedFrom(Intent it) {
        if (it == null || !Intent.ACTION_SEND.equals(it.getAction())) return null;
        String t = it.getStringExtra(Intent.EXTRA_TEXT);
        String sub = it.getStringExtra(Intent.EXTRA_SUBJECT);
        return t == null ? null : (sub != null ? sub + "\n" : "") + t;
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (web != null) web.evaluateJavascript("window.__mncResume&&window.__mncResume()", null);
    }

    @Override
    protected void onNewIntent(Intent it) {
        super.onNewIntent(it);
        String ex = examFrom(it);
        if (ex != null) { examData = ex; deliverExam(); }
        String sh = sharedFrom(it);
        if (sh != null && web != null) { sharedText = sh; web.evaluateJavascript("window.__mncShared&&window.__mncShared()", null); }
        String f = it.getStringExtra("feat");
        if (f != null && web != null) web.evaluateJavascript("window.__mncOpen&&window.__mncOpen('" + f.replaceAll("[^a-z]", "") + "')", null);
    }

    class Bridge {
        /** 웹이 시작 화면을 다 그렸음 → 가림막 걷기 */
        @JavascriptInterface
        public void ready() { dropCover(); }

        /** 다른 앱에서 공유받은 글 (한 번만) */
        @JavascriptInterface
        public String takeShared() { String t = sharedText; sharedText = null; return t == null ? "" : t; }

        /** 병원 QR로 받은 검사 결과 (한 번만) */
        @JavascriptInterface
        public String takeExam() { String t = examData; examData = null; return t == null ? "" : t; }

        /** 복사해 둔 글 (병원 카톡 링크 찾기용) */
        @JavascriptInterface
        public String readClip() {
            try {
                ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                ClipData c = cm.getPrimaryClip();
                if (c == null || c.getItemCount() == 0) return "";
                CharSequence t = c.getItemAt(0).coerceToText(MainActivity.this);
                return t == null ? "" : t.toString();
            } catch (Exception e) { return ""; }
        }

        /** 알림 눌러서 열었을 때 어느 기능인지 (한 번만) */
        @JavascriptInterface
        public String version() { try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception e) { return ""; } }

        @JavascriptInterface
        public String takeLaunch() { String f = launchFeat; launchFeat = null; return f == null ? "" : f; }

        /** 재는 시간 알림 목록 저장·예약 */
        @JavascriptInterface
        public void setAlarms(String json) {
            Alarms.save(MainActivity.this, json);
            if (android.os.Build.VERSION.SDK_INT >= 33 && !json.equals("[]")
                && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED)
                runOnUiThread(() -> requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 11));
        }

        @JavascriptInterface
        public String load() {
            String w = prefs().getString("web", null);
            return w != null ? w : migrate();
        }

        /** "위,아래" (CSS px) · 아직 모르면 "-1,0" */
        @JavascriptInterface
        public String insets() { return insetTop + "," + insetBottom; }

        @JavascriptInterface
        public void save(String json) { prefs().edit().putString("web", json).apply(); }

        @JavascriptInterface
        public void vibrate(int ms) {
            Vibrator v = getSystemService(Vibrator.class);
            if (v != null && v.hasVibrator()) v.vibrate(VibrationEffect.createOneShot(Math.max(5, ms), ms < 50 ? 60 : 200));
        }

        @JavascriptInterface
        public void keepScreenOn(boolean on) {
            runOnUiThread(() -> {
                if (on) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            });
        }

        /**
         * 병원 채널이 있으면: 문구 복사 → 그 채널 대화방 열기.
         * 없으면: 카카오톡으로 바로 넘겨서 대화방만 고르면 보내기 직전.
         * (카카오 정책상 특정 대화방에 글을 미리 써 넣을 수는 없음)
         */
        @JavascriptInterface
        public void sendKakao(String text, String channel) {
            runOnUiThread(() -> {
                if (channel != null && !channel.isEmpty()) {
                    getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("멍냥체크", text));
                    try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("kakaoplus://plusfriend/chat/" + channel))); }
                    catch (ActivityNotFoundException e) { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://pf.kakao.com/" + channel + "/chat"))); }
                    return;
                }
                Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text);
                try { startActivity(new Intent(i).setPackage("com.kakao.talk")); }
                catch (ActivityNotFoundException e) { startActivity(Intent.createChooser(i, "보낼 곳")); }
            });
        }
    }

    /** 예전(네이티브 화면) 버전에서 쌓인 기록을 웹 형식으로 옮김 */
    private String migrate() {
        try {
            JSONObject d = new JSONObject();
            d.put("pet", new JSONObject().put("name", Records.petName(this)).put("cat", Records.isCat(this)));
            d.put("hospital", new JSONObject().put("name", Records.hospitalName(this)).put("ch", Records.hospitalChannel(this)));
            JSONArray recs = new JSONArray();
            List<Records.Rec> old = Records.all(this);
            for (Records.Rec r : old) {
                recs.put(new JSONObject().put("t", r.time).put("bpm", r.bpm).put("n", r.taps).put("s", r.seconds)
                        .put("m", "영상".equals(r.mode) ? "video" : "tap").put("st", "자는 중".equals(r.state) ? "sleep" : "awake"));
            }
            d.put("recs", recs);
            d.put("prefs", new JSONObject().put("guide", Records.guideSeen(this)));
            return d.toString();
        } catch (Exception e) {
            return "{}";
        }
    }
}
