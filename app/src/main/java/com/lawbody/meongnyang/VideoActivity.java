package com.lawbody.meongnyang;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.ImageFormat;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.Image;
import android.media.ImageReader;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Size;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;

/** [테스트 기능] 카메라로 가슴 움직임을 보고 호흡수 자동 계산. 영상은 저장·전송하지 않음. */
public class VideoActivity extends Activity {

    public static final String EX_BPM = "bpm", EX_SEC = "sec", EX_CONF = "conf", EX_PEAKS = "peaks";
    public static final int RESULT_TAP = 2; // "탭으로 다시 재기"

    private final Handler main = new Handler(Looper.getMainLooper());
    private HandlerThread bgT;
    private Handler bg;

    private TextureView tv;
    private RoiView roi;
    private TextView timer, status;
    private Button startBtn, durBtn;
    private LinearLayout torchBtn;
    private TorchIcon torchIcon;
    private TextView torchLabel;

    private CameraDevice cam;
    private CameraCaptureSession sess;
    private ImageReader reader;
    private Surface previewSurface;
    private int sensorOri = 90;
    private Size size = new Size(640, 480);
    private boolean torch;

    // 측정
    private volatile boolean recording;
    private long t0;
    private int dur;
    private volatile Rect roiImg;
    private final ArrayList<double[]> samples = new ArrayList<>(); // {t, rowShift, colShift, brightness}

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setStatusBarColor(0xFF0F1B2D);
        dur = Records.videoDuration(this);
        buildUi();
        if (!Records.videoNoticeSeen(this)) showLimits(true);
    }

    // ============================ 화면 ============================
    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF0F1B2D);
        int p = UI.dp(this, 14);
        root.setPadding(p, p, p, p);

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(smallBtn("닫기", v -> finish()));
        TextView title = UI.text(this, "  영상으로 재기 · 테스트", 16, 0xFFFFFFFF, true);
        top.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        top.addView(smallBtn("?", v -> showLimits(false)));
        root.addView(top);

        // 카메라 미리보기 (세로 3:4) + 영역 선택
        FrameLayout camBox = new FrameLayout(this);
        tv = new TextureView(this);
        tv.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override public void onSurfaceTextureAvailable(SurfaceTexture st, int w, int h) { openCamera(); }
            @Override public void onSurfaceTextureSizeChanged(SurfaceTexture st, int w, int h) {}
            @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture st) { return true; }
            @Override public void onSurfaceTextureUpdated(SurfaceTexture st) {}
        });
        camBox.addView(tv, new FrameLayout.LayoutParams(-1, -1));
        roi = new RoiView(this);
        camBox.addView(roi, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, 0, 1);
        clp.topMargin = UI.dp(this, 8);
        root.addView(camBox, clp);
        camBox.post(() -> { // 3:4 비율 맞추기
            int w = camBox.getWidth(), h = camBox.getHeight();
            int vw = Math.min(w, h * 3 / 4), vh = vw * 4 / 3;
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(vw, vh, Gravity.CENTER);
            tv.setLayoutParams(lp);
            roi.setLayoutParams(new FrameLayout.LayoutParams(vw, vh, Gravity.CENTER));
        });

        status = UI.text(this, "가슴~배에 네모를 그려주세요", 14.5f, 0xFFC3D2EA, false);
        status.setGravity(Gravity.CENTER);
        status.setPadding(0, UI.dp(this, 8), 0, 0);
        root.addView(status);
        timer = UI.text(this, "", 30, 0xFFFFFFFF, true);
        timer.setGravity(Gravity.CENTER);
        root.addView(timer);

        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER);
        durBtn = smallBtn(dur + "초", v -> {
            if (recording) return;
            dur = dur == 10 ? 30 : dur == 30 ? 60 : 10;
            Records.setVideoDuration(this, dur);
            durBtn.setText(dur + "초");
        });
        row.addView(durBtn);
        torchBtn = new LinearLayout(this);
        torchBtn.setGravity(Gravity.CENTER);
        torchBtn.setPadding(UI.dp(this, 14), 0, UI.dp(this, 16), 0);
        torchIcon = new TorchIcon(this);
        torchBtn.addView(torchIcon, new LinearLayout.LayoutParams(UI.dp(this, 30), UI.dp(this, 30)));
        torchLabel = UI.text(this, " 끔", 14, 0xFFFFFFFF, true);
        torchBtn.addView(torchLabel);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-2, UI.dp(this, 40));
        tlp.setMargins(UI.dp(this, 4), 0, UI.dp(this, 4), 0);
        torchBtn.setLayoutParams(tlp);
        paintTorch();
        torchBtn.setOnClickListener(v -> {
            torch = !torch;
            paintTorch();
            if (torch) status.setText("빛에 아이가 깰 수 있어요");
            repeat(recording);
        });
        row.addView(torchBtn);
        root.addView(row);

        startBtn = UI.bigButton(this, "녹화하며 재기", UI.NAVY, 0xFFFFFFFF);
        startBtn.setOnClickListener(v -> startRecording());
        LinearLayout.LayoutParams slp = (LinearLayout.LayoutParams) startBtn.getLayoutParams();
        slp.topMargin = UI.dp(this, 8);
        root.addView(startBtn);

        root.setOnApplyWindowInsetsListener((v, in) -> {
            v.setPadding(p, p + in.getSystemWindowInsetTop(), p, p + in.getSystemWindowInsetBottom());
            return in;
        });
        setContentView(root);
    }

    private void paintTorch() {
        torchIcon.setOn(torch);
        torchLabel.setText(torch ? " 켜짐" : " 꺼짐");
        torchLabel.setTextColor(torch ? 0xFF3A2A00 : 0xFFC3D2EA);
        torchBtn.setBackground(UI.round(torch ? 0xFFFFD54A : 0xFF1E3A63, 10, this));
    }

    /** 손전등 아이콘: 켜지면 노란 몸통 + 빛줄기, 꺼지면 회색 몸통 + 사선 */
    static class TorchIcon extends View {
        private boolean on;
        private final Paint body = new Paint(Paint.ANTI_ALIAS_FLAG), ray = new Paint(Paint.ANTI_ALIAS_FLAG);
        TorchIcon(Context c) {
            super(c);
            float d = getResources().getDisplayMetrics().density;
            ray.setStyle(Paint.Style.STROKE);
            ray.setStrokeCap(Paint.Cap.ROUND);
            ray.setStrokeWidth(2.2f * d);
        }
        void setOn(boolean v) { on = v; invalidate(); }
        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            c.save();
            c.rotate(-35, w / 2, h / 2);
            body.setColor(on ? 0xFF3A2A00 : 0xFFC3D2EA);
            // 머리(사다리꼴) + 손잡이
            android.graphics.Path head = new android.graphics.Path();
            head.moveTo(w * .30f, h * .16f); head.lineTo(w * .70f, h * .16f);
            head.lineTo(w * .60f, h * .40f); head.lineTo(w * .40f, h * .40f); head.close();
            c.drawPath(head, body);
            c.drawRoundRect(new RectF(w * .41f, h * .40f, w * .59f, h * .86f), w * .05f, w * .05f, body);
            body.setColor(on ? 0xFFFFD54A : 0xFF1E3A63);
            c.drawCircle(w * .5f, h * .56f, w * .045f, body); // 스위치
            if (on) { // 빛줄기
                ray.setColor(0xFF3A2A00);
                c.drawLine(w * .50f, h * .10f, w * .50f, h * .00f, ray);
                c.drawLine(w * .30f, h * .12f, w * .20f, h * .02f, ray);
                c.drawLine(w * .70f, h * .12f, w * .80f, h * .02f, ray);
            }
            c.restore();
            if (!on) { // 꺼짐 사선
                ray.setColor(0xFFC3D2EA);
                c.drawLine(w * .18f, h * .18f, w * .82f, h * .82f, ray);
            }
        }
    }

    private Button smallBtn(String s, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextColor(0xFFFFFFFF);
        b.setTextSize(14);
        b.setBackground(UI.round(0xFF1E3A63, 10, this));
        b.setStateListAnimator(null);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, UI.dp(this, 40));
        lp.setMargins(UI.dp(this, 4), 0, UI.dp(this, 4), 0);
        b.setLayoutParams(lp);
        b.setPadding(UI.dp(this, 14), 0, UI.dp(this, 14), 0);
        b.setOnClickListener(l);
        return b;
    }

    private void showLimits(boolean first) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = UI.dp(this, 22);
        box.setPadding(p, UI.dp(this, 4), p, 0);
        box.addView(UI.text(this, "📌 폰을 고정하고\n💡 너무 어둡지 않게\n🐾 가슴~배가 보이게", 16, UI.INK, false));
        TextView gap = new TextView(this);
        box.addView(gap, new LinearLayout.LayoutParams(1, UI.dp(this, 8)));
        box.addView(UI.more(this, "아직 테스트 기능이에요",
                "• 손떨림이 숨보다 커서 들고 찍으면 틀려요.\n"
                        + "• 1m 안쪽에서, 옆으로 누운 아이의 가슴~배 옆면을 찍어요.\n"
                        + "• 손전등은 아이가 깰 수 있어요.\n"
                        + "• 털이 길거나 이불을 덮으면 덜 정확해요.\n"
                        + "• 움찔·코골이는 숨으로 잘못 셀 수 있어요.\n"
                        + "• 10초는 빠르지만 30초보다 덜 정확해요.\n"
                        + "• 결과 파형의 점이 봉우리마다 찍혔는지 확인하고, 이상하면 탭으로 재주세요.\n"
                        + "• 영상은 저장·전송하지 않아요.", UI.MUTE));
        new AlertDialog.Builder(this)
                .setTitle("영상으로 재기")
                .setView(box)
                .setPositiveButton("알겠어요", (d, w) -> Records.setVideoNoticeSeen(this))
                .setCancelable(!first)
                .show();
    }

    // ============================ 카메라 ============================
    @Override
    protected void onResume() {
        super.onResume();
        bgT = new HandlerThread("cam");
        bgT.start();
        bg = new Handler(bgT.getLooper());
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, 7);
            return;
        }
        openCamera();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        if (res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED) {
            openCamera();
        } else {
            new AlertDialog.Builder(this).setMessage("영상으로 재려면 카메라 권한이 필요해요. 탭 측정은 권한 없이 쓸 수 있어요.")
                    .setPositiveButton("확인", (d, w) -> finish()).setCancelable(false).show();
        }
    }

    @Override
    protected void onPause() {
        if (recording) { recording = false; main.removeCallbacks(tick); status.setText("화면을 벗어나서 측정이 멈췄어요"); resetStart(); }
        closeCamera();
        if (bgT != null) { bgT.quitSafely(); bgT = null; }
        super.onPause();
    }

    private void openCamera() {
        if (cam != null || bg == null || !tv.isAvailable()
                || checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return;
        try {
            CameraManager cm = getSystemService(CameraManager.class);
            String id = null;
            for (String c : cm.getCameraIdList()) {
                Integer f = cm.getCameraCharacteristics(c).get(CameraCharacteristics.LENS_FACING);
                if (f != null && f == CameraCharacteristics.LENS_FACING_BACK) { id = c; break; }
            }
            if (id == null) { status.setText("후면 카메라를 찾지 못했어요"); return; }
            CameraCharacteristics ch = cm.getCameraCharacteristics(id);
            Integer so = ch.get(CameraCharacteristics.SENSOR_ORIENTATION);
            sensorOri = so == null ? 90 : so;
            StreamConfigurationMap map = ch.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            if (map != null) {
                Size[] sizes = map.getOutputSizes(ImageFormat.YUV_420_888);
                Size best = null;
                for (Size s : sizes) { // 4:3 중 640x480에 가장 가까운 것
                    if (s.getWidth() * 3 != s.getHeight() * 4) continue;
                    if (best == null || Math.abs(s.getWidth() - 640) < Math.abs(best.getWidth() - 640)) best = s;
                }
                if (best != null) size = best;
            }
            reader = ImageReader.newInstance(size.getWidth(), size.getHeight(), ImageFormat.YUV_420_888, 3);
            reader.setOnImageAvailableListener(this::onFrame, bg);
            cm.openCamera(id, new CameraDevice.StateCallback() {
                @Override public void onOpened(CameraDevice c) { cam = c; startSession(); }
                @Override public void onDisconnected(CameraDevice c) { c.close(); cam = null; }
                @Override public void onError(CameraDevice c, int e) { c.close(); cam = null; main.post(() -> status.setText("카메라를 열 수 없어요 (" + e + ")")); }
            }, bg);
        } catch (SecurityException | CameraAccessException e) {
            status.setText("카메라를 열 수 없어요");
        }
    }

    @SuppressWarnings("deprecation")
    private void startSession() {
        try {
            SurfaceTexture st = tv.getSurfaceTexture();
            if (st == null) return;
            st.setDefaultBufferSize(size.getWidth(), size.getHeight());
            previewSurface = new Surface(st);
            cam.createCaptureSession(Arrays.asList(previewSurface, reader.getSurface()), new CameraCaptureSession.StateCallback() {
                @Override public void onConfigured(CameraCaptureSession s) { sess = s; repeat(false); }
                @Override public void onConfigureFailed(CameraCaptureSession s) { main.post(() -> status.setText("카메라 설정에 실패했어요")); }
            }, bg);
        } catch (Exception e) {
            main.post(() -> status.setText("카메라를 시작할 수 없어요"));
        }
    }

    /** 미리보기 반복 요청. lock=true면 밝기·색 자동조절을 고정 (측정 중 밝기 변화 방지) */
    private void repeat(boolean lock) {
        if (sess == null || cam == null) return;
        try {
            CaptureRequest.Builder rb = cam.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
            rb.addTarget(previewSurface);
            rb.addTarget(reader.getSurface());
            rb.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO);
            rb.set(CaptureRequest.FLASH_MODE, torch ? CaptureRequest.FLASH_MODE_TORCH : CaptureRequest.FLASH_MODE_OFF);
            rb.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, new android.util.Range<>(15, 30));
            rb.set(CaptureRequest.CONTROL_AE_LOCK, lock);
            rb.set(CaptureRequest.CONTROL_AWB_LOCK, lock);
            sess.setRepeatingRequest(rb.build(), null, bg);
        } catch (Exception ignored) {}
    }

    private void closeCamera() {
        try { if (sess != null) sess.close(); } catch (Exception ignored) {}
        try { if (cam != null) cam.close(); } catch (Exception ignored) {}
        try { if (reader != null) reader.close(); } catch (Exception ignored) {}
        sess = null; cam = null; reader = null;
    }

    // ============================ 측정 ============================
    private void startRecording() {
        if (recording) return;
        if (cam == null) { status.setText("카메라 준비 중이에요"); return; }
        RectF r = roi.norm();
        roiImg = toImage(r);
        synchronized (samples) { samples.clear(); }
        refRows = null; refCols = null;
        repeat(true);
        recording = true;
        t0 = SystemClock.elapsedRealtime();
        startBtn.setEnabled(false);
        startBtn.setText("재는 중…");
        durBtn.setEnabled(false);
        roi.setLocked(true);
        status.setText("폰을 움직이지 마세요");
        main.post(tick);
    }

    private void resetStart() {
        startBtn.setEnabled(true);
        startBtn.setText("녹화하며 재기");
        durBtn.setEnabled(true);
        roi.setLocked(false);
        timer.setText("");
        repeat(false);
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!recording) return;
            long left = dur * 1000L - (SystemClock.elapsedRealtime() - t0);
            if (left <= 0) { finishRecording(); return; }
            int n; synchronized (samples) { n = samples.size(); }
            timer.setText(((left + 999) / 1000) + "초");
            main.postDelayed(this, 200);
        }
    };

    /** 화면 비율 좌표(세로) → 카메라 영상 좌표 */
    private Rect toImage(RectF r) {
        int W = size.getWidth(), H = size.getHeight();
        float ax, ay, bx, by;
        if (sensorOri == 270) { ax = (1 - r.bottom) * W; bx = (1 - r.top) * W; ay = r.left * H; by = r.right * H; }
        else if (sensorOri == 0) { ax = r.left * W; bx = r.right * W; ay = r.top * H; by = r.bottom * H; }
        else { ax = r.top * W; bx = r.bottom * W; ay = (1 - r.right) * H; by = (1 - r.left) * H; } // 90 (대부분)
        Rect o = new Rect(Math.round(ax), Math.round(ay), Math.round(bx), Math.round(by));
        o.intersect(0, 0, W, H);
        return o;
    }

    private static final int G = 3; // 3x3칸
    private float[][] refRows, refCols;

    /**
     * 카메라 프레임마다: 선택 영역 전체 + 3x3칸 각각의 가로·세로 밝기 분포가 얼마나 밀렸는지, 밝기 평균.
     * 숨은 가슴 일부만 움직이므로, 칸으로 나누면 숨이 잘 보이는 칸을 골라 쓸 수 있음.
     */
    private void onFrame(ImageReader r) {
        Image img = r.acquireLatestImage();
        if (img == null) return;
        try {
            if (!recording || roiImg == null) return;
            Image.Plane y = img.getPlanes()[0];
            ByteBuffer buf = y.getBuffer();
            int rs = y.getRowStride(), ps = y.getPixelStride();
            Rect R = roiImg;
            int rows = R.height(), cols = R.width();
            if (rows < 48 || cols < 48) return;
            // 픽셀 한 번만 읽기
            float[][] px = new float[rows][cols];
            for (int j = 0; j < rows; j++) {
                int base = (R.top + j) * rs;
                for (int i = 0; i < cols; i++) px[j][i] = buf.get(base + (R.left + i) * ps) & 0xFF;
            }
            int nb = G * G + 1;
            float[][] rowP = new float[nb][], colP = new float[nb][];
            double[] bright = new double[nb];
            for (int b = 0; b < nb; b++) {
                int y0, y1, x0, x1;
                if (b == G * G) { y0 = 0; y1 = rows; x0 = 0; x1 = cols; } // 전체
                else { int by = b / G, bx = b % G; y0 = rows * by / G; y1 = rows * (by + 1) / G; x0 = cols * bx / G; x1 = cols * (bx + 1) / G; }
                float[] rp = new float[y1 - y0], cp = new float[x1 - x0];
                double sum = 0;
                for (int j = y0; j < y1; j++) for (int i = x0; i < x1; i++) { float v = px[j][i]; rp[j - y0] += v; cp[i - x0] += v; sum += v; }
                for (int j = 0; j < rp.length; j++) rp[j] /= cp.length;
                for (int i = 0; i < cp.length; i++) cp[i] /= rp.length;
                rowP[b] = rp; colP[b] = cp; bright[b] = sum / (rp.length * cp.length);
            }
            if (refRows == null) { refRows = rowP; refCols = colP; }
            double t = (SystemClock.elapsedRealtime() - t0) / 1000.0;
            double[] sample = new double[1 + nb * 3];
            sample[0] = t;
            for (int b = 0; b < nb; b++) {
                int ms = Math.max(3, Math.min(10, Math.min(rowP[b].length, colP[b].length) / 6));
                sample[1 + b * 3] = Breath.shift(refRows[b], rowP[b], ms);
                sample[2 + b * 3] = Breath.shift(refCols[b], colP[b], ms);
                sample[3 + b * 3] = bright[b];
            }
            synchronized (samples) { samples.add(sample); }
        } catch (Exception ignored) {
        } finally {
            img.close();
        }
    }

    private void finishRecording() {
        recording = false;
        main.removeCallbacks(tick);
        timer.setText("계산 중…");
        final double[][] data;
        synchronized (samples) { data = samples.toArray(new double[0][]); }
        new Thread(() -> {
            int n = data.length;
            int k = n == 0 ? 0 : data[0].length - 1;
            double[] t = new double[n];
            double[][] s = new double[k][n];
            for (int i = 0; i < n; i++) { t[i] = data[i][0]; for (int q = 0; q < k; q++) s[q][i] = data[i][q + 1]; }
            Breath.Result res = Breath.analyze(t, s);
            main.post(() -> showResult(res, n));
        }).start();
    }

    // ============================ 결과 ============================
    private void showResult(Breath.Result res, int frames) {
        resetStart();
        closeCamera();
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(UI.BG);
        int p = UI.dp(this, 16);
        root.setPadding(p, p, p, p);
        getWindow().setStatusBarColor(UI.NAVY);

        boolean ok = res.bpm > 0 && res.confidence >= 0.35;
        LinearLayout card = UI.card(this);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.addView(UI.text(this, "📷 영상 · 테스트", 13, UI.MUTE, true));
        if (ok) {
            TextView num = UI.text(this, String.valueOf(res.bpm), 64, UI.statusColor(res.bpm), true);
            num.setGravity(Gravity.CENTER);
            card.addView(num);
            card.addView(UI.text(this, "회 / 분 · 정확도 " + Breath.confidenceText(res.confidence), 15, UI.MUTE, false));
        } else {
            card.addView(UI.text(this, "숨을 찾지 못했어요", 22, UI.BAD, true));
            card.addView(UI.more(this, "다시 재거나 탭으로 재주세요", "폰을 고정하고, 가슴~배가 네모 안에 들어오게 다시 그려보세요. 불이 너무 어두우면 잘 안 잡혀요.", UI.INK));
        }
        root.addView(card);

        if (res.wave != null) {
            LinearLayout wc = UI.card(this);
            wc.addView(new SignalView(this, res.wave, res.peaks));
            wc.addView(UI.more(this, "점 하나 = 숨 한 번", "파형이 고르게 오르내리고 봉우리마다 점이 찍혔으면 믿을 만해요. 점이 빠지거나 엉뚱한 곳에 찍혔으면 다시 재주세요." + (res.note.isEmpty() ? "" : "\n(" + res.note + ")"), UI.MUTE));
            root.addView(wc);
        }

        if (ok) {
            Button save = UI.bigButton(this, "이 결과 쓰기", UI.NAVY, 0xFFFFFFFF);
            save.setOnClickListener(v -> {
                Intent i = new Intent().putExtra(EX_BPM, res.bpm).putExtra(EX_SEC, dur)
                        .putExtra(EX_CONF, res.confidence).putExtra(EX_PEAKS, res.peaks == null ? 0 : res.peaks.length);
                setResult(RESULT_OK, i);
                finish();
            });
            root.addView(save);
        }
        Button again = UI.lightButton(this, "다시 재기");
        again.setOnClickListener(v -> recreate());
        root.addView(again);
        Button tap = UI.lightButton(this, "탭으로 재기");
        tap.setOnClickListener(v -> { setResult(RESULT_TAP); finish(); });
        root.addView(tap);

        root.setOnApplyWindowInsetsListener((v, in) -> {
            v.setPadding(p, p + in.getSystemWindowInsetTop(), p, p + in.getSystemWindowInsetBottom());
            return in;
        });
        setContentView(root);
    }

    // ============================ 영역 선택 뷰 ============================
    static class RoiView extends View {
        private final RectF r = new RectF(0.2f, 0.3f, 0.8f, 0.7f); // 비율 좌표
        private final Paint dim = new Paint(), line = new Paint(Paint.ANTI_ALIAS_FLAG), txt = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float sx, sy;
        private boolean locked;

        RoiView(Context c) {
            super(c);
            dim.setColor(0x88000000);
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeWidth(3 * getResources().getDisplayMetrics().density);
            line.setColor(0xFF7FD1A8);
            txt.setColor(0xFFFFFFFF);
            txt.setTextSize(13 * getResources().getDisplayMetrics().density);
        }

        RectF norm() { return new RectF(r); }
        void setLocked(boolean v) { locked = v; line.setColor(v ? 0xFFE0702F : 0xFF7FD1A8); invalidate(); }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (locked) return true;
            float x = clamp(e.getX() / getWidth()), y = clamp(e.getY() / getHeight());
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { sx = x; sy = y; }
            else if (e.getActionMasked() == MotionEvent.ACTION_MOVE || e.getActionMasked() == MotionEvent.ACTION_UP) {
                if (Math.abs(x - sx) > 0.12f && Math.abs(y - sy) > 0.08f) {
                    r.set(Math.min(sx, x), Math.min(sy, y), Math.max(sx, x), Math.max(sy, y));
                    invalidate();
                }
            }
            return true;
        }

        private static float clamp(float v) { return Math.max(0, Math.min(1, v)); }

        @Override
        protected void onDraw(Canvas c) {
            float W = getWidth(), H = getHeight();
            float l = r.left * W, t = r.top * H, rr = r.right * W, b = r.bottom * H;
            c.drawRect(0, 0, W, t, dim);
            c.drawRect(0, b, W, H, dim);
            c.drawRect(0, t, l, b, dim);
            c.drawRect(rr, t, W, b, dim);
            c.drawRect(l, t, rr, b, line);
            c.drawText(locked ? "측정 중" : "가슴~배 영역", l + 8, t - 10 > 20 ? t - 10 : t + 40, txt);
        }
    }
}
