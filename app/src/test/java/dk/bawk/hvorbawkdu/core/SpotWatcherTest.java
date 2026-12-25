package dk.bawk.hvorbawkdu.core;

import static org.junit.Assert.*;
import java.util.Random;
import org.junit.Test;

public class SpotWatcherTest {
    private final SpotWatcher w = new SpotWatcher();
    private final Random r = new Random(3);
    private long now = 1000;
    private int suspects, found;

    private void run(double seconds, double shake, double x, double y, double z) {
        for (int i = 0; i < seconds * 5; i++) {
            now += 200;
            SpotWatcher.Event e = w.accel(now, x + r.nextGaussian() * shake, y + r.nextGaussian() * shake, z + r.nextGaussian() * shake);
            if (e == SpotWatcher.Event.SUSPECT) suspects++;
            if (e == SpotWatcher.Event.RETRIEVED) found++;
        }
    }

    private void inHand() { w.light(now, 200); run(5, 1, 0, 5, 8); }

    @Test public void drawerThenFound() {
        inHand();
        w.light(now, 0);
        run(1, 1, 0, 1, 9.7);
        run(60, 0.01, 0, 0, 9.81);
        assertEquals(1, suspects);
        assertEquals(0, found);
        inHand();
        assertEquals(1, found);
    }

    @Test public void tableIsFine() { inHand(); run(60, 0.01, 0, 0, 9.81); assertEquals(0, suspects); }

    @Test public void faceDownIsFine() { inHand(); w.light(now, 0); run(60, 0.01, 0, 0, -9.81); assertEquals(0, suspects); }

    @Test public void pocketWithPersonIsFine() { inHand(); w.light(now, 0); run(300, 0.15, 2, 9, 2); assertEquals(0, suspects); }

    @Test public void lampSwitchedOffIsFine() {
        inHand();
        run(60, 0.01, 0, 0, 9.81);
        w.light(now, 0);
        run(60, 0.01, 0, 0, 9.81);
        assertEquals(0, suspects);
    }

    @Test public void jacketOnHook() { inHand(); w.light(now, 0); run(60, 0.01, 1, 9.7, 0.5); assertEquals(1, suspects); }
}
