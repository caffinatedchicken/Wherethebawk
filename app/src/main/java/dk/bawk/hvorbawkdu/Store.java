package dk.bawk.hvorbawkdu;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.*;
import java.util.ArrayList;
import java.util.List;

/** Keeps the sound patterns (never the recordings) and the settings. */
final class Store {
    static final String SENSITIVITY = "sensitivity", LAST = "last";
    private static final int VERSION = 1;

    private Store() {}

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("hen", Context.MODE_PRIVATE); }

    static double sensitivity(Context c) { return 0.75 + prefs(c).getInt(SENSITIVITY, 50) / 200.0; }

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
