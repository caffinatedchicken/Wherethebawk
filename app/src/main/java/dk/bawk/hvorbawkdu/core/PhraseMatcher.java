package dk.bawk.hvorbawkdu.core;

import java.util.List;

/** Compares an utterance with the taught takes. Works in any language, since it matches sound, not words. */
public final class PhraseMatcher {
    /** Limits found by testing on synthetic Danish speech; real voices may move them, hence the slider. */
    private static final double MIN_LIMIT = 4.6, MAX_LIMIT = 5.2;
    private final List<List<float[][]>> takes;
    private final double limit;

    /** Each take is a list of variants (see Rooms), the clean one first. */
    public PhraseMatcher(List<List<float[][]>> takes) {
        this.takes = takes;
        this.limit = Math.max(MIN_LIMIT, Math.min(MAX_LIMIT, spread(takes) * 1.2));
    }

    /** Average distance between the clean takes: how much this person varies. */
    public static double spread(List<List<float[][]>> t) {
        double sum = 0;
        int n = 0;
        for (int i = 0; i < t.size(); i++)
            for (int j = 0; j < t.size(); j++)
                if (i != j) { sum += Math.min(20, distance(t.get(i).get(0), t.get(j).get(0))); n++; }
        return n == 0 ? 0 : sum / n;
    }

    /** 1.0 or more is a hit. sensitivity: 1.0 is normal, higher is more eager. */
    public double score(float[][] heard, double sensitivity) {
        if (takes.isEmpty()) return 0;
        double[] d = new double[takes.size()];
        for (int i = 0; i < d.length; i++) {
            d[i] = 1e9;
            for (float[][] v : takes.get(i)) d[i] = Math.min(d[i], distance(v, heard));
        }
        java.util.Arrays.sort(d);
        // Two takes must agree, so one odd take cannot set her off alone.
        double best = d.length > 1 ? (d[0] + d[1]) / 2 : d[0];
        return limit * sensitivity / Math.max(0.01, best);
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
