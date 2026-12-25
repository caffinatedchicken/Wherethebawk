package dk.bawk.hvorbawkdu.core;

import static org.junit.Assert.*;
import java.util.List;
import org.junit.Test;

public class CoreTest {
    @Test public void morseBawk() {
        int[] t = Morse.timings("BAWK"); // -... .- .-- -.-
        assertEquals(24, t.length);
        assertEquals(600, t[0]);
        assertEquals(200, t[2]);
        assertEquals(600, t[7]);
    }

    @Test public void henIsLoud() {
        int max = 0;
        for (short s : ChickenSynth.bawk()) max = Math.max(max, Math.abs(s));
        assertTrue(max > 30000);
    }

    /** Vowel-like buzzes with moving formants stand in for sentences. */
    private static short[] phrase(double a, double b, double c) {
        double[] f = {a, b, c, a, c};
        short[] out = new short[16000];
        for (int i = 0; i < out.length; i++) {
            double fm = f[i / 3200], v = 0, t = i / 16000.0;
            for (int h = 1; h < 40; h++) v += Math.sin(2 * Math.PI * 130 * h * t) * Math.exp(-Math.pow((130 * h - fm) / 200, 2));
            out[i] = (short) (3000 * v);
        }
        return out;
    }

    @Test public void knowsItsCallFromAnother() {
        short[] call = phrase(500, 1800, 900), other = phrase(2500, 600, 3200);
        PhraseMatcher m = new PhraseMatcher(List.of(Rooms.variants(call), Rooms.variants(call)));
        assertTrue(m.score(Mfcc.compute(Rooms.render(call, 0.5, 20)), 1) >= 1);
        assertTrue(m.score(Mfcc.compute(other), 1) < 1);
    }

    @Test public void henVoiceKeepsLengthAndIsLoud() {
        short[] in = phrase(500, 1800, 900), out = HenVoice.henify(in, 16000);
        assertEquals(in.length, out.length);
        int max = 0;
        for (short s : out) max = Math.max(max, Math.abs(s));
        assertTrue(max > 25000);
        assertEquals(10, HenVoice.henify(new short[10], 22050).length);
    }

    @Test public void readsWavAndRefusesJunk() {
        java.nio.ByteBuffer b = java.nio.ByteBuffer.allocate(48).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes()).putInt(40).put("WAVEfmt ".getBytes()).putInt(16).putShort((short) 1).putShort((short) 1)
                .putInt(22050).putInt(44100).putShort((short) 2).putShort((short) 16).put("data".getBytes()).putInt(4)
                .putShort((short) 5).putShort((short) -6);
        HenVoice.Wav w = HenVoice.parse(b.array());
        assertEquals(22050, w.rate);
        assertArrayEquals(new short[] {5, -6}, w.pcm);
        assertNull(HenVoice.parse(new byte[60]));
    }

    @Test public void twoNearMissesCount() {
        PhraseMatcher m = new PhraseMatcher(List.of());
        assertFalse(m.accept(0.95, 1000));
        assertTrue(m.accept(0.95, 6000));
        assertFalse(m.accept(0.95, 7000));
        assertFalse(m.accept(0.95, 60000));
        assertFalse(m.accept(0.5, 61000));
        assertTrue(m.accept(1.0, 90000));
    }

    @Test public void segmenterFindsOneUtterance() {
        Segmenter s = new Segmenter();
        short[] call = phrase(500, 1800, 900), block = new short[160];
        int found = 0;
        for (int b = 0; b < 300; b++) {
            for (int i = 0; i < 160; i++) {
                int p = (b - 100) * 160 + i;
                block[i] = p >= 0 && p < call.length ? call[p] : (short) (i % 7);
            }
            if (s.feed(block) != null) found++;
        }
        assertEquals(1, found);
    }
}
