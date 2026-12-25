package dk.bawk.hvorbawkdu.core;

/** An entirely synthetic hen: buk, buk, buk, b-GAAAWK. */
public final class ChickenSynth {
    public static final int RATE = 44100;

    private ChickenSynth() {}

    public static short[] bawk() {
        double[] out = new double[(int) (RATE * 2.0)];
        cluck(out, 0.00, 0.09, 420, 330, 0.55);
        cluck(out, 0.24, 0.09, 430, 330, 0.60);
        cluck(out, 0.46, 0.09, 450, 340, 0.65);
        cluck(out, 0.68, 0.07, 480, 420, 0.70);
        squawk(out, 0.78, 0.75);
        return finish(out);
    }

    /** A suspicious "buk... buuuk?" with a rising end. */
    public static short[] suspicious() {
        double[] out = new double[(int) (RATE * 0.95)];
        cluck(out, 0.00, 0.10, 400, 320, 0.6);
        voice(out, 0.35, 0.50, 0.9, 330, 360, 720, 800, 1700, 0.12);
        return finish(out);
    }

    private static short[] finish(double[] out) {
        double max = 1e-9;
        for (double v : out) max = Math.max(max, Math.abs(v));
        short[] pcm = new short[out.length];
        for (int i = 0; i < pcm.length; i++) pcm[i] = (short) (Math.tanh(1.8 * out[i] / max) / Math.tanh(1.8) * 32000);
        return pcm;
    }

    private static void cluck(double[] out, double at, double dur, double f0, double f1, double gain) {
        voice(out, at, dur, gain, f0, f1, f1, 750, 1500, 0.1);
    }

    private static void squawk(double[] out, double at, double dur) {
        voice(out, at, dur, 1.0, 480, 980, 620, 1250, 2700, 0.25);
    }

    private static void voice(double[] out, double at, double dur, double gain,
                              double fStart, double fPeak, double fEnd, double f1, double f2, double rasp) {
        java.util.Random rnd = new java.util.Random(7);
        int start = (int) (at * RATE), n = (int) (dur * RATE);
        double phase = 0;
        double[] a = new double[2], b = new double[2];
        for (int i = 0; i < n && start + i < out.length; i++) {
            double t = (double) i / n;
            double f = t < 0.3 ? fStart + (fPeak - fStart) * Math.sin(t / 0.3 * Math.PI / 2)
                               : fPeak + (fEnd - fPeak) * (t - 0.3) / 0.7;
            f *= 1 + 0.03 * Math.sin(2 * Math.PI * 28 * i / RATE) + 0.02 * rnd.nextGaussian() * rasp;
            phase = (phase + f / RATE) % 1;
            double src = (2 * phase - 1) + rasp * rnd.nextGaussian() * 0.5;
            double y = resonate(a, src, f1, 180) + 0.7 * resonate(b, src, f2, 260) + 0.15 * src;
            double env = Math.min(1, t / 0.06) * Math.min(1, (1 - t) / 0.25);
            out[start + i] += y * env * gain;
        }
    }

    private static double resonate(double[] s, double x, double f, double bw) {
        double r = Math.exp(-Math.PI * bw / RATE);
        double y = (1 - r) * x * 4 + 2 * r * Math.cos(2 * Math.PI * f / RATE) * s[0] - r * r * s[1];
        s[1] = s[0];
        s[0] = y;
        return y;
    }
}
