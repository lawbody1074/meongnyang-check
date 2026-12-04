package com.lawbody.meongnyang;

/**
 * 영상에서 뽑은 움직임 신호로 호흡수 계산 (안드로이드 의존 없는 순수 계산).
 * 1) 일정 간격(15Hz)으로 다시 맞추기  2) 느린 흐름(드리프트) 빼기  3) 살짝 부드럽게
 * 4) 자기상관으로 주기 찾기  5) 봉우리 세기  6) 둘이 맞으면 신뢰도 높음
 */
public final class Breath {
    private Breath() {}

    public static final double FS = 15.0;

    public static final class Result {
        public int bpm = -1;
        public double confidence;   // 0~1
        public double[] wave;       // 처리된 파형 (FS 간격)
        public int[] peaks;         // wave 안의 봉우리 위치
        public int signalIndex = -1;
        public String note = "";
    }

    /** t: 초, sig[k][i]: k번째 신호의 i번째 값 */
    public static Result analyze(double[] t, double[][] sig) {
        Result best = null;
        for (int k = 0; k < sig.length; k++) {
            Result r = analyzeOne(t, sig[k]);
            if (r != null) {
                r.signalIndex = k;
                if (best == null || r.confidence > best.confidence) best = r;
            }
        }
        if (best == null) {
            best = new Result();
            best.note = "움직임을 거의 찾지 못했어요";
        }
        return best;
    }

    static Result analyzeOne(double[] t, double[] s) {
        int n0 = t.length;
        if (n0 < 10) return null;
        double dur = t[n0 - 1] - t[0];
        if (dur < 6) return null;

        // 1) 균일 간격으로 재샘플
        int n = (int) Math.floor(dur * FS) + 1;
        double[] x = new double[n];
        int j = 0;
        for (int i = 0; i < n; i++) {
            double tt = t[0] + i / FS;
            while (j < n0 - 2 && t[j + 1] < tt) j++;
            double a = t[j], b = t[j + 1];
            double w = b > a ? (tt - a) / (b - a) : 0;
            w = Math.max(0, Math.min(1, w));
            x[i] = s[j] * (1 - w) + s[j + 1] * w;
        }

        // 2) 드리프트 제거 (4초 이동평균 빼기)  3) 0.3초 이동평균
        x = minus(x, movingAvg(x, (int) Math.round(4 * FS)));
        x = movingAvg(x, Math.max(1, (int) Math.round(0.3 * FS)));

        // 정규화
        double m = 0;
        for (double v : x) m += v;
        m /= n;
        double sd = 0;
        for (int i = 0; i < n; i++) { x[i] -= m; sd += x[i] * x[i]; }
        sd = Math.sqrt(sd / n);
        if (sd < 1e-9) return null;
        for (int i = 0; i < n; i++) x[i] /= sd;

        // 4) 자기상관: 주기 0.6초(100회/분) ~ min(6초, 길이/2)
        int lo = (int) Math.round(0.6 * FS);
        int hi = (int) Math.min(Math.round(6 * FS), n / 2);
        if (hi <= lo + 2) return null;
        double[] r = new double[hi + 2];
        for (int l = lo - 1; l <= hi + 1; l++) {
            double num = 0, a2 = 0, b2 = 0;
            for (int i = 0; i + l < n; i++) { num += x[i] * x[i + l]; a2 += x[i] * x[i]; b2 += x[i + l] * x[i + l]; }
            r[l] = num / Math.sqrt(a2 * b2 + 1e-12);
        }
        double gmax = -1;
        for (int l = lo; l <= hi; l++) gmax = Math.max(gmax, r[l]);
        int lag = -1;
        for (int l = lo; l <= hi; l++) {
            boolean localMax = r[l] >= r[l - 1] && r[l] >= r[l + 1];
            if (localMax && r[l] >= 0.85 * gmax) { lag = l; break; } // 배수 주기 대신 첫 주기
        }
        if (lag < 0) return null;
        // 포물선 보간으로 소수점 주기
        double den = r[lag - 1] - 2 * r[lag] + r[lag + 1];
        double lagF = lag + (Math.abs(den) > 1e-9 ? 0.5 * (r[lag - 1] - r[lag + 1]) / den : 0);
        double period = lagF / FS;
        double bpmAc = 60.0 / period;

        // 5) 봉우리 찾기
        int minGap = (int) Math.max(2, Math.round(0.55 * lagF));
        int[] tmp = new int[n];
        int np = 0;
        for (int i = 1; i < n - 1; i++) {
            if (x[i] > 0.2 && x[i] >= x[i - 1] && x[i] > x[i + 1]) {
                if (np > 0 && i - tmp[np - 1] < minGap) {
                    if (x[i] > x[tmp[np - 1]]) tmp[np - 1] = i;
                } else tmp[np++] = i;
            }
        }
        int[] peaks = new int[np];
        System.arraycopy(tmp, 0, peaks, 0, np);

        Result res = new Result();
        res.wave = x;
        res.peaks = peaks;
        double conf = Math.max(0, r[lag]);
        if (np >= 3) {
            double bpmPk = (np - 1) * 60.0 / ((peaks[np - 1] - peaks[0]) / FS);
            if (Math.abs(bpmPk - bpmAc) / bpmAc < 0.2) {
                res.bpm = (int) Math.round(bpmPk);
            } else {
                res.bpm = (int) Math.round(bpmAc);
                conf *= 0.7;
                res.note = "봉우리 수와 주기가 조금 달라요";
            }
        } else {
            res.bpm = (int) Math.round(bpmAc);
            conf *= 0.6;
            res.note = "숨이 몇 번 안 잡혔어요";
        }
        res.confidence = conf;
        return res;
    }

    public static String confidenceText(double c) {
        return c >= 0.6 ? "높음" : c >= 0.4 ? "보통" : "낮음";
    }

    static double[] movingAvg(double[] x, int w) {
        int n = x.length, h = w / 2;
        double[] pre = new double[n + 1];
        for (int i = 0; i < n; i++) pre[i + 1] = pre[i] + x[i];
        double[] o = new double[n];
        for (int i = 0; i < n; i++) {
            int a = Math.max(0, i - h), b = Math.min(n, i + h + 1);
            o[i] = (pre[b] - pre[a]) / (b - a);
        }
        return o;
    }

    static double[] minus(double[] a, double[] b) {
        double[] o = new double[a.length];
        for (int i = 0; i < a.length; i++) o[i] = a[i] - b[i];
        return o;
    }

    /** 1차원 밝기 분포가 기준 대비 몇 픽셀 밀렸는지 (±maxS, 소수점) */
    public static double shift(float[] ref, float[] cur, int maxS) {
        int n = Math.min(ref.length, cur.length);
        if (n < 2 * maxS + 4) return 0;
        double mr = 0, mc = 0;
        for (int i = 0; i < n; i++) { mr += ref[i]; mc += cur[i]; }
        mr /= n; mc /= n;
        double[] e = new double[2 * maxS + 1];
        for (int s = -maxS; s <= maxS; s++) {
            double acc = 0; int c = 0;
            for (int i = maxS; i < n - maxS; i++) {
                double d = (cur[i + s] - mc) - (ref[i] - mr);
                acc += d * d; c++;
            }
            e[s + maxS] = acc / c;
        }
        int bi = 0;
        for (int i = 1; i < e.length; i++) if (e[i] < e[bi]) bi = i;
        double sub = 0;
        if (bi > 0 && bi < e.length - 1) {
            double den = e[bi - 1] - 2 * e[bi] + e[bi + 1];
            if (Math.abs(den) > 1e-12) sub = 0.5 * (e[bi - 1] - e[bi + 1]) / den;
        }
        return bi - maxS + sub;
    }
}
