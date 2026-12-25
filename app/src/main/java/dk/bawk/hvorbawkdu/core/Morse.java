package dk.bawk.hvorbawkdu.core;

import java.util.ArrayList;
import java.util.List;

public final class Morse {
    public static final int UNIT_MS = 200;
    private static final String[] AZ = {".-", "-...", "-.-.", "-..", ".", "..-.", "--.", "....", "..", ".---",
        "-.-", ".-..", "--", "-.", "---", ".--.", "--.-", ".-.", "...", "-", "..-", "...-", ".--", "-..-", "-.--", "--.."};

    private Morse() {}

    /** Durations in ms: on, off, on, off ... Letters A-Z and spaces only. */
    public static int[] timings(String text) {
        List<Integer> t = new ArrayList<>();
        for (char c : text.toUpperCase(java.util.Locale.ROOT).toCharArray()) {
            if (c == ' ' && !t.isEmpty()) t.set(t.size() - 1, 7 * UNIT_MS);
            if (c < 'A' || c > 'Z') continue;
            for (char s : AZ[c - 'A'].toCharArray()) {
                t.add((s == '-' ? 3 : 1) * UNIT_MS);
                t.add(UNIT_MS);
            }
            t.set(t.size() - 1, 3 * UNIT_MS);
        }
        int[] out = new int[t.size()];
        for (int i = 0; i < out.length; i++) out[i] = t.get(i);
        return out;
    }
}
