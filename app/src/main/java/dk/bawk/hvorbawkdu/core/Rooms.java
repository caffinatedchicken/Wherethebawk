package dk.bawk.hvorbawkdu.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Imagines how a clean take would sound from across the room, so the hen is not thrown by noise or echo. */
public final class Rooms {
    private Rooms() {}

    /** The take itself, then versions with noise and echo, and with the voice raised, as sound patterns. */
    public static List<float[][]> variants(short[] take) {
        short[] raised = raise(take, 1.10);
        List<float[][]> out = new ArrayList<>();
        out.add(Mfcc.compute(take));
        out.add(Mfcc.compute(render(take, 0.8, 22)));
        out.add(Mfcc.compute(render(take, 0.8, 12)));
        out.add(Mfcc.compute(raised));
        out.add(Mfcc.compute(render(raised, 0.8, 16)));
        return out;
    }

    /** Shifts the whole voice up, roughly what happens when someone shouts at a hen. */
    static short[] raise(short[] x, double by) {
        short[] out = new short[(int) ((x.length - 1) / by)];
        for (int i = 0; i < out.length; i++) {
            double at = i * by;
            int k = (int) at;
            out[i] = (short) (x[k] + (at - k) * (x[k + 1] - x[k]));
        }
        return out;
    }

    static short[] render(short[] x, double wet, double snrDb) {
        Random rnd = new Random(42);
        double[] y = new double[x.length];
        // Sparse random echoes with an exponential tail: cheap, and close enough to a living room.
        int echoes = 120;
        int[] at = new int[echoes];
        double[] g = new double[echoes];
        double norm = 0;
        for (int i = 0; i < echoes; i++) {
            at[i] = 20 + rnd.nextInt(4000);
            g[i] = rnd.nextGaussian() * Math.exp(-at[i] / 900.0);
            norm += g[i] * g[i];
        }
        norm = Math.sqrt(norm);
        double power = 0;
        for (int i = 0; i < x.length; i++) {
            y[i] = x[i];
            if (wet > 0) for (int e = 0; e < echoes; e++) if (i >= at[e]) y[i] += wet * g[e] / norm * x[i - at[e]];
            power += y[i] * y[i];
        }
        double noise = Math.sqrt(power / x.length) * Math.pow(10, -snrDb / 20);
        short[] out = new short[x.length];
        for (int i = 0; i < out.length; i++)
            out[i] = (short) Math.max(-32767, Math.min(32767, y[i] + noise * rnd.nextGaussian()));
        return out;
    }
}
