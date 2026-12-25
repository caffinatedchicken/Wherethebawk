package dk.bawk.hvorbawkdu.core;

import java.util.ArrayList;
import java.util.List;

/** Compares an utterance with the taught takes. Works in any language, since it matches sound, not words. */
public final class PhraseMatcher {
    /**
     * How alike the call must be, compared with scrambled versions of itself (0 = identical, 1 = no better than
     * scrambled). Measured this way, noise, distance and shouting hurt both sides alike and mostly cancel out.
     */
    static final double LIMIT = 0.78;
    /** Two of these within ten seconds also count: someone repeating themselves is probably calling. */
    static final double NEAR = 0.92;
    private static final long REPEAT_MS = 10_000;
    private static final int[][] ORDERS = {{2, 0, 3, 1}, {3, 2, 1, 0}, {1, 3, 0, 2}};
    private final List<List<float[][]>> takes;
    private final List<List<float[][]>> scrambled = new ArrayList<>();
    private long lastNear = Long.MIN_VALUE / 2;

    /** Each take is a list of variants (see Rooms), the clean one first. */
    public PhraseMatcher(List<List<float[][]>> takes) {
        this.takes = takes;
        for (List<float[][]> t : takes) {
            List<float[][]> s = new ArrayList<>();
            for (float[][] v : t) for (int[] order : ORDERS) s.add(scramble(v, order));
            scrambled.add(s);
        }
    }

    /** False if two takes that should sound alike do not. */
    public static boolean alike(List<float[][]> a, List<float[][]> b) {
        return Math.min(distance(a.get(0), b.get(0)), distance(b.get(0), a.get(0))) < 6.5;
    }

    private static float[][] scramble(float[][] t, int[] order) {
        float[][] out = new float[t.length][];
        int k = 0;
        for (int q : order) for (int i = q * t.length / 4; i < (q + 1) * t.length / 4; i++) out[k++] = t[i];
        return out;
    }

    /** 1.0 or more is a hit. sensitivity: 1.0 is normal, higher is more eager. */
    public double score(float[][] heard, double sensitivity) {
        double d = nearest(takes, heard);
        if (d > 11) return 0;
        return LIMIT * sensitivity * nearest(scrambled, heard) / Math.max(0.01, d);
    }

    /** Decides whether to answer, given a score and when it was heard. */
    public boolean accept(double score, long now) {
        if (score >= 1) return true;
        if (score < NEAR) return false;
        boolean again = now - lastNear < REPEAT_MS;
        lastNear = again ? Long.MIN_VALUE / 2 : now;
        return again;
    }

    /** Average of the two best takes, so one odd take cannot set her off alone. */
    private static double nearest(List<List<float[][]>> all, float[][] heard) {
        if (all.isEmpty()) return 1e9;
        double[] d = new double[all.size()];
        for (int i = 0; i < d.length; i++) {
            d[i] = 1e9;
            for (float[][] v : all.get(i)) d[i] = Math.min(d[i], distance(v, heard));
        }
        java.util.Arrays.sort(d);
        return d.length > 1 ? (d[0] + d[1]) / 2 : d[0];
    }

    /** Subsequence DTW: the take must be found whole, but talk before and after is allowed. */
    public static double distance(float[][] take, float[][] heard) {
        int n = take.length, m = heard.length;
        if (n == 0 || m < n * 0.6) return 1e9;
        double[] prev = new double[m], cur = new double[m];
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < m; j++) {
                double c = 0;
                for (int d = 0; d < Mfcc.DIM; d++) {
                    double x = take[i][d] - heard[j][d];
                    c += x * x;
                }
                c = Math.sqrt(c);
                if (i == 0) { cur[j] = c; continue; }
                double b = prev[j] + c * 0.5;
                if (j > 0) b = Math.min(b, Math.min(prev[j - 1], cur[j - 1] + c * 0.5));
                cur[j] = b + c;
            }
            double[] t = prev; prev = cur; cur = t;
        }
        double best = 1e9;
        for (double v : prev) best = Math.min(best, v);
        return best / n;
    }
}
