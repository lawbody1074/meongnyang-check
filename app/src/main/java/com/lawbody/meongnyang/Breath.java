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

    /**
     * t: 초, sig[k][i]: k번째 신호의 i번째 값.
     * 신호 하나하나 + 여러 신호를 합친 "주성분"(같이 움직이는 성분)까지 계산해서 가장 믿을 만한 것을 고름.
     */
    public static Result analyze(double[] t, double[][] sig) {
        // 처음 0.8초는 초점·밝기가 자리 잡는 시간이라 버림
        int skip = 0;
        while (skip < t.length && t[skip] - t[0] < 0.8) skip++;
        if (t.length - skip >= 10) {
            t = java.util.Arrays.copyOfRange(t, skip, t.length);
            double[][] s2 = new double[sig.length][];
            for (int k = 0; k < sig.length; k++) s2[k] = java.util.Arrays.copyOfRange(sig[k], skip, sig[k].length);
            sig = s2;
        }
        Result best = null;
        for (int k = 0; k < sig.length; k++) {
            Result r = analyzeOne(t, sig[k]);
            if (r != null) {
                r.signalIndex = k;
                if (best == null || r.confidence > best.confidence) best = r;
            }
        }
        double[][] pc = principal(t, sig);
        if (pc != null) {
            Result r = analyzeOne(pc[0], pc[1]);
            if (r != null) {
                r.signalIndex = -2; // 합친 신호
                if (best == null || r.confidence > best.confidence - 0.02) best = r; // 비슷하면 합친 쪽이 더 안정적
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
        clip(x);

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

    /** 여러 신호에서 함께 움직이는 성분(첫 번째 주성분) 뽑기. 반환: {균일 시간, 신호} */
    static double[][] principal(double[] t, double[][] sig) {
        int n0 = t.length;
        if (n0 < 10 || sig.length < 2) return null;
        double dur = t[n0 - 1] - t[0];
        if (dur < 6) return null;
        int n = (int) Math.floor(dur * FS) + 1;
        double[] tu = new double[n];
        for (int i = 0; i < n; i++) tu[i] = t[0] + i / FS;
        java.util.List<double[]> rows = new java.util.ArrayList<>();
        for (double[] s : sig) {
            double[] x = new double[n];
            int j = 0;
            for (int i = 0; i < n; i++) {
                while (j < n0 - 2 && t[j + 1] < tu[i]) j++;
                double a = t[j], b = t[j + 1];
                double w = b > a ? Math.max(0, Math.min(1, (tu[i] - a) / (b - a))) : 0;
                x[i] = s[j] * (1 - w) + s[j + 1] * w;
            }
            x = minus(x, movingAvg(x, (int) Math.round(4 * FS)));
            double sd = 0;
            for (double v : x) sd += v * v;
            sd = Math.sqrt(sd / n);
            if (sd < 1e-9) continue;
            for (int i = 0; i < n; i++) x[i] /= sd;
            clip(x);
            rows.add(x);
        }
        // 숨 주기가 잘 보이는 신호만 골라서 합치기 (잡음 신호가 섞이면 흐려짐)
        if (rows.size() > 4) {
            int lo = (int) Math.round(0.6 * FS), hi = (int) Math.min(Math.round(6 * FS), n / 2);
            double[] sc = new double[rows.size()];
            for (int q = 0; q < rows.size(); q++) {
                double[] x = movingAvg(rows.get(q), Math.max(1, (int) Math.round(0.3 * FS)));
                double best = -1;
                for (int l = lo; l <= hi; l++) {
                    double num = 0, a2 = 0, b2 = 0;
                    for (int i = 0; i + l < n; i++) { num += x[i] * x[i + l]; a2 += x[i] * x[i]; b2 += x[i + l] * x[i + l]; }
                    best = Math.max(best, num / Math.sqrt(a2 * b2 + 1e-12));
                }
                sc[q] = best;
            }
            double[] sorted = sc.clone();
            java.util.Arrays.sort(sorted);
            double cut = sorted[(int) (sorted.length * 0.7)];
            java.util.List<double[]> keep = new java.util.ArrayList<>();
            for (int q = 0; q < rows.size(); q++) if (sc[q] >= cut) keep.add(rows.get(q));
            if (keep.size() >= 2) rows = keep;
        }
        int k = rows.size();
        if (k < 2) return null;
        double[][] C = new double[k][k];
        for (int a = 0; a < k; a++)
            for (int b = a; b < k; b++) {
                double s = 0;
                double[] xa = rows.get(a), xb = rows.get(b);
                for (int i = 0; i < n; i++) s += xa[i] * xb[i];
                C[a][b] = C[b][a] = s / n;
            }
        double[] v = new double[k];
        java.util.Arrays.fill(v, 1 / Math.sqrt(k));
        for (int it = 0; it < 60; it++) {
            double[] nv = new double[k];
            for (int a = 0; a < k; a++) for (int b = 0; b < k; b++) nv[a] += C[a][b] * v[b];
            double norm = 0;
            for (double x : nv) norm += x * x;
            norm = Math.sqrt(norm);
            if (norm < 1e-12) return null;
            for (int a = 0; a < k; a++) v[a] = nv[a] / norm;
        }
        double[] pc = new double[n];
        for (int a = 0; a < k; a++) {
            double[] x = rows.get(a);
            for (int i = 0; i < n; i++) pc[i] += v[a] * x[i];
        }
        return new double[][]{tu, pc};
    }

    public static String confidenceText(double c) {
        return c >= 0.6 ? "높음" : c >= 0.4 ? "보통" : "낮음";
    }

    /** 움찔·뒤척임처럼 갑자기 튄 값을 ±2배 표준편차로 잘라냄 (두 번 반복) */
    static void clip(double[] x) {
        for (int rep = 0; rep < 2; rep++) {
            double m = 0, sd = 0;
            for (double v : x) m += v;
            m /= x.length;
            for (double v : x) sd += (v - m) * (v - m);
            sd = Math.sqrt(sd / x.length);
            if (sd < 1e-12) return;
            double lim = 2.0 * sd;
            for (int i = 0; i < x.length; i++) x[i] = Math.max(m - lim, Math.min(m + lim, x[i])) - m;
        }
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
