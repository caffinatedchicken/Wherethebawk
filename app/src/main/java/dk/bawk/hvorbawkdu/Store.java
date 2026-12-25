package dk.bawk.hvorbawkdu;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.*;
import java.util.ArrayList;
import java.util.List;

/** Keeps the sound patterns (never the recordings) and the settings. */
final class Store {
    static final String SENSITIVITY = "sensitivity", LAST = "last", SPOTS_ON = "spots_on", STATS = "stats";
    private static final int VERSION = 1;

    private Store() {}

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("hen", Context.MODE_PRIVATE); }

    static double sensitivity(Context c) { return 0.75 + prefs(c).getInt(SENSITIVITY, 50) / 200.0; }

    static boolean spotsOn(Context c) { return prefs(c).getBoolean(SPOTS_ON, true); }

    // --- The one voice clip that is kept: where you said you put the phone. Deleted when it is found.

    private static File hint(Context c) { return new File(c.getFilesDir(), "hint.pcm"); }

    static synchronized void saveHint(Context c, short[] pcm) throws IOException {
        try (DataOutputStream o = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(hint(c))))) {
            int peak = 1;
            for (short s : pcm) peak = Math.max(peak, Math.abs(s));
            double gain = Math.min(12, 30000.0 / peak); // Said into a drawer, so it needs a lift.
            for (short s : pcm) o.writeShort((int) (s * gain));
        }
        bump(c, "spots");
        prefs(c).edit().putBoolean("rescued", false).apply();
    }

    /** Null if there is none. */
    static synchronized short[] loadHint(Context c) {
        File f = hint(c);
        if (!f.exists()) return null;
        short[] pcm = new short[(int) (f.length() / 2)];
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(f)))) {
            for (int i = 0; i < pcm.length; i++) pcm[i] = in.readShort();
        } catch (IOException e) {
            return null;
        }
        return pcm;
    }

    static synchronized void clearHint(Context c) { hint(c).delete(); }

    // --- Statistics, per calendar year.

    private static String year(String key) { return key + java.time.LocalDate.now().getYear(); }

    private static void bump(Context c, String key) {
        int n = prefs(c).getInt(year(key), 0) + 1;
        prefs(c).edit().putInt(year(key), n).putInt(STATS, prefs(c).getInt(STATS, 0) + 1).apply();
    }

    static int spots(Context c) { return prefs(c).getInt(year("spots"), 0); }

    /** Places where she had to be called for. The rest were, against all odds, smart. */
    static int rescues(Context c) { return Math.min(spots(c), prefs(c).getInt(year("rescues"), 0)); }

    /** Registers a call and returns how many there have been today. */
    static int called(Context c) {
        if (hint(c).exists() && !prefs(c).getBoolean("rescued", false)) {
            bump(c, "rescues");
            prefs(c).edit().putBoolean("rescued", true).apply();
        }
        long today = java.time.LocalDate.now().toEpochDay();
        int n = prefs(c).getLong("day", 0) == today ? prefs(c).getInt("today", 0) + 1 : 1;
        prefs(c).edit().putLong("day", today).putInt("today", n).apply();
        return n;
    }

    private static File file(Context c) { return new File(c.getFilesDir(), "takes.bin"); }

    static void save(Context c, List<List<float[][]>> takes) throws IOException {
        File tmp = new File(c.getFilesDir(), "takes.tmp");
        try (DataOutputStream o = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(tmp)))) {
            o.writeInt(VERSION);
            o.writeInt(takes.size());
            for (List<float[][]> t : takes) {
                o.writeInt(t.size());
                for (float[][] v : t) {
                    o.writeInt(v.length);
                    o.writeInt(v[0].length);
                    for (float[] r : v) for (float x : r) o.writeFloat(x);
                }
            }
        }
        if (!tmp.renameTo(file(c))) throw new IOException("rename failed");
    }

    /** Empty if she has not been taught. */
    static List<List<float[][]>> load(Context c) {
        List<List<float[][]>> takes = new ArrayList<>();
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(file(c))))) {
            if (in.readInt() != VERSION) return takes;
            int n = in.readInt();
            for (int i = 0; i < n; i++) {
                List<float[][]> t = new ArrayList<>();
                int k = in.readInt();
                for (int j = 0; j < k; j++) {
                    float[][] v = new float[in.readInt()][in.readInt()];
                    for (float[] r : v) for (int d = 0; d < r.length; d++) r[d] = in.readFloat();
                    t.add(v);
                }
                takes.add(t);
            }
            return takes;
        } catch (IOException e) {
            return new ArrayList<>();
        }
    }
}
