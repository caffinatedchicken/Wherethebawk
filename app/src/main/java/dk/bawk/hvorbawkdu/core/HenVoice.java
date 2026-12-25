package dk.bawk.hvorbawkdu.core;

import java.util.Random;

/** Sends ordinary read-aloud speech through the same buzzing throat as the BAWK (a channel vocoder). */
public final class HenVoice {
    private static final int BANDS = 18;
    private static final double PITCH = 235, WET = 0.75;

    private HenVoice() {}

    public static short[] henify(short[] in, int rate) {
        int n = in.length;
        double[] wet = new double[n], carrier = new double[n];
        Random rnd = new Random(7);
        double phase = 0, slow = 0, peak = 1;
        for (short s : in) peak = Math.max(peak, Math.abs(s));
        for (int i = 0; i < n; i++) {
            // The pitch jumps with the loudness, so every stressed syllable gets a little cluck.
            slow += (Math.abs(in[i]) / peak - slow) * (1 - Math.exp(-1.0 / (0.03 * rate)));
            double f = PITCH * (1 + 0.9 * slow + 0.03 * Math.sin(2 * Math.PI * 28 * i / rate));
            phase = (phase + f / rate) % 1;
            carrier[i] = (2 * phase - 1) + 0.25 * rnd.nextGaussian();
        }
        double top = Math.min(7500, rate * 0.45), release = 1 - Math.exp(-1.0 / (0.012 * rate));
        for (int b = 0; b < BANDS; b++) {
            double f = 180 * Math.pow(top / 180, (b + 0.5) / BANDS);
            double q = 1 / (Math.pow(top / 180, 1.0 / BANDS) - 1) * 1.1;
            double[] v = band(in, f, q, rate), c = band(carrier, f, q, rate);
            double env = 0, level = 1e-9;
            for (double x : c) level += x * x;
            level = Math.sqrt(level / Math.max(1, n));
            for (int i = 0; i < n; i++) {
                env += (Math.abs(v[i]) - env) * release;
                wet[i] += c[i] / level * env;
            }
        }
        // Keep a little of the original, for the sake of the consonants.
        double rw = rms(wet), rd = 1e-9;
        for (short s : in) rd += (double) s * s;
        rd = Math.sqrt(rd / Math.max(1, n));
        double max = 1e-9;
        for (int i = 0; i < n; i++) {
            wet[i] = WET * wet[i] / rw + (1 - WET) * in[i] / rd;
            max = Math.max(max, Math.abs(wet[i]));
        }
        short[] out = new short[n];
        for (int i = 0; i < n; i++) out[i] = (short) (Math.tanh(2.2 * wet[i] / max) / Math.tanh(2.2) * 31000);
        return out;
    }

    private static double rms(double[] x) {
        double s = 1e-9;
        for (double v : x) s += v * v;
        return Math.sqrt(s / Math.max(1, x.length));
    }

    private static double[] band(short[] x, double f, double q, int rate) {
        double[] d = new double[x.length];
        for (int i = 0; i < d.length; i++) d[i] = x[i];
        return band(d, f, q, rate);
    }

    private static double[] band(double[] x, double f, double q, int rate) {
        double w = 2 * Math.PI * f / rate, al = Math.sin(w) / (2 * q), a0 = 1 + al;
        double[] y = x;
        for (int pass = 0; pass < 2; pass++) {
            double[] o = new double[x.length];
            double x1 = 0, x2 = 0, y1 = 0, y2 = 0;
            for (int i = 0; i < o.length; i++) {
                double v = (al * y[i] - al * x2 + 2 * Math.cos(w) * y1 - (1 - al) * y2) / a0;
                x2 = x1; x1 = y[i]; y2 = y1; y1 = v;
                o[i] = v;
            }
            y = o;
        }
        return y;
    }

    /** Samples and rate from a 16-bit PCM WAV file; null if it is anything else. */
    public static Wav parse(byte[] b) {
        java.nio.ByteBuffer w = java.nio.ByteBuffer.wrap(b).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        if (b.length < 44 || w.getInt(0) != 0x46464952 || w.getInt(8) != 0x45564157) return null;
        int channels = 0, rate = 0, bits = 0;
        for (int p = 12; p + 8 <= b.length; ) {
            int id = w.getInt(p), size = w.getInt(p + 4), at = p + 8;
            if (id == 0x20746d66 && at + 16 <= b.length) {
                channels = w.getShort(at + 2);
                rate = w.getInt(at + 4);
                bits = w.getShort(at + 14);
            } else if (id == 0x61746164) {
                if (channels < 1 || rate < 4000 || bits != 16) return null;
                // Some engines never fill in the length, so trust the file instead.
                int len = size <= 0 || size > b.length - at ? b.length - at : size;
                short[] pcm = new short[len / 2 / channels];
                for (int i = 0; i < pcm.length; i++) pcm[i] = w.getShort(at + i * 2 * channels);
                return new Wav(pcm, rate);
            }
            if (size < 0) return null;
            p = at + size + (size & 1);
            if (p < at) return null;
        }
        return null;
    }

    public static final class Wav {
        public final short[] pcm;
        public final int rate;
        Wav(short[] pcm, int rate) { this.pcm = pcm; this.rate = rate; }
    }
}
