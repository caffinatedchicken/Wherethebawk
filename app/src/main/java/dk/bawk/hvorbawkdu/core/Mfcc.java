package dk.bawk.hvorbawkdu.core;

/** Turns 16 kHz speech into a compact sound pattern (MFCC, mean-normalised). */
public final class Mfcc {
    public static final int RATE = 16000, WIN = 400, HOP = 160, DIM = 12;
    private static final int FFT = 512, MELS = 26;
    private static final double[] HAMMING = new double[WIN];
    private static final double[][] MEL = new double[MELS][FFT / 2 + 1];

    static {
        for (int i = 0; i < WIN; i++) HAMMING[i] = 0.54 - 0.46 * Math.cos(2 * Math.PI * i / (WIN - 1));
        double lo = mel(120), hi = mel(6500);
        double[] c = new double[MELS + 2];
        for (int i = 0; i < c.length; i++) {
            double m = lo + (hi - lo) * i / (MELS + 1);
            c[i] = 700 * (Math.pow(10, m / 2595) - 1) * FFT / RATE;
        }
        for (int m = 0; m < MELS; m++)
            for (int k = 0; k <= FFT / 2; k++)
                MEL[m][k] = Math.max(0, Math.min((k - c[m]) / (c[m + 1] - c[m]), (c[m + 2] - k) / (c[m + 2] - c[m + 1])));
    }

    private Mfcc() {}

    private static double mel(double hz) { return 2595 * Math.log10(1 + hz / 700); }

    public static float[][] compute(short[] pcm) {
        int n = pcm.length < WIN ? 0 : 1 + (pcm.length - WIN) / HOP;
        float[][] out = new float[n][DIM];
        double[] re = new double[FFT], im = new double[FFT], log = new double[MELS];
        for (int f = 0; f < n; f++) {
            java.util.Arrays.fill(re, 0);
            java.util.Arrays.fill(im, 0);
            int o = f * HOP;
            for (int i = 0; i < WIN; i++) {
                double prev = o + i > 0 ? pcm[o + i - 1] : 0;
                re[i] = (pcm[o + i] - 0.97 * prev) * HAMMING[i];
            }
            fft(re, im);
            for (int m = 0; m < MELS; m++) {
                double e = 0;
                for (int k = 0; k <= FFT / 2; k++)
                    if (MEL[m][k] > 0) e += MEL[m][k] * (re[k] * re[k] + im[k] * im[k]);
                log[m] = Math.log(e + 1e3);
            }
            for (int d = 0; d < DIM; d++) {
                double s = 0;
                for (int m = 0; m < MELS; m++) s += log[m] * Math.cos(Math.PI * (d + 1) * (m + 0.5) / MELS);
                out[f][d] = (float) (s * (1 + 11 * Math.sin(Math.PI * (d + 1) / 22)) / MELS);
            }
        }
        for (int d = 0; d < DIM; d++) {
            double mean = 0;
            for (float[] r : out) mean += r[d];
            mean /= Math.max(1, n);
            for (float[] r : out) r[d] -= (float) mean;
        }
        return out;
    }

    private static void fft(double[] re, double[] im) {
        int n = re.length;
        for (int i = 1, j = 0; i < n; i++) {
            int bit = n >> 1;
            for (; (j & bit) != 0; bit >>= 1) j ^= bit;
            j ^= bit;
            if (i < j) { double t = re[i]; re[i] = re[j]; re[j] = t; }
        }
        for (int len = 2; len <= n; len <<= 1) {
            double a = -2 * Math.PI / len;
            for (int k = 0; k < len / 2; k++) {
                double wr = Math.cos(a * k), wi = Math.sin(a * k);
                for (int i = k; i < n; i += len) {
                    int j = i + len / 2;
                    double xr = re[j] * wr - im[j] * wi, xi = re[j] * wi + im[j] * wr;
                    re[j] = re[i] - xr; im[j] = im[i] - xi;
                    re[i] += xr; im[i] += xi;
                }
            }
        }
    }
}
