package dk.bawk.hvorbawkdu.core;

/** Cuts a microphone stream into utterances with an adaptive noise floor. Feed 10 ms blocks. */
public final class Segmenter {
    public static final int BLOCK = 160;
    private static final int PREROLL = 20, HANG = 45, MAX = 450;
    private final short[] buf = new short[BLOCK * (MAX + PREROLL)];
    private final short[] pre = new short[BLOCK * PREROLL];
    private int preCount, len, loud, quiet;
    private double floor = Double.NaN;
    private boolean active;

    public void reset() { preCount = len = loud = quiet = 0; active = false; }

    /** True in the middle of an utterance. */
    public boolean busy() { return active; }

    /** Returns a finished utterance, or null. */
    public short[] feed(short[] b) {
        double e = 0;
        for (short s : b) e += (double) s * s;
        double db = 10 * Math.log10(e / b.length + 1);
        if (Double.isNaN(floor)) floor = db;
        floor = db < floor ? floor * 0.9 + db * 0.1 : floor + 0.02;
        boolean speech = db > floor + 9 && db > 25;

        if (!active) {
            System.arraycopy(pre, BLOCK, pre, 0, pre.length - BLOCK);
            System.arraycopy(b, 0, pre, pre.length - BLOCK, BLOCK);
            preCount = Math.min(PREROLL, preCount + 1);
            loud = speech ? loud + 1 : 0;
            if (loud >= 4) {
                active = true;
                quiet = 0;
                len = preCount * BLOCK;
                System.arraycopy(pre, pre.length - len, buf, 0, len);
            }
            return null;
        }
        System.arraycopy(b, 0, buf, len, BLOCK);
        len += BLOCK;
        quiet = speech ? 0 : quiet + 1;
        if (quiet < HANG && len + BLOCK <= buf.length) return null;
        int end = len - Math.max(0, quiet - 10) * BLOCK;
        short[] out = java.util.Arrays.copyOf(buf, end);
        reset();
        return out;
    }
}
