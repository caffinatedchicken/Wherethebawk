package dk.bawk.hvorbawkdu;

import static org.junit.Assert.*;
import android.content.Context;
import dk.bawk.hvorbawkdu.core.Rooms;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "da")
public class AppTest {
    private final Context c = RuntimeEnvironment.getApplication();

    @Test public void opensInDanish() {
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        assertEquals("Hvor BAWK du?", a.getString(R.string.app_name));
    }

    @Test public void takesSurviveSaving() throws Exception {
        assertTrue(Store.load(c).isEmpty());
        List<List<float[][]>> t = List.of(Rooms.variants(new short[16000]));
        Store.save(c, t);
        assertArrayEquals(t.get(0).get(1)[5], Store.load(c).get(0).get(1)[5], 0);
    }

    @Test public void hintAndStatistics() throws Exception {
        Store.saveHint(c, new short[] {1000, -2000});
        assertEquals(2, Store.loadHint(c).length);
        assertEquals(1, Store.spots(c));
        assertEquals(0, Store.rescues(c));
        assertEquals(1, Store.called(c));
        assertEquals(2, Store.called(c));
        assertEquals(1, Store.rescues(c));
        Store.clearHint(c);
        assertNull(Store.loadHint(c));
    }

    @Test public void everyMoodHasALine() {
        for (int i = 0; i < 8; i++) assertFalse(Mood.line(c, i).isEmpty());
    }

    @Test public void serviceStartsAndStops() {
        var s = Robolectric.buildService(ListenService.class, ListenService.intent(c, "start")).create().startCommand(0, 1);
        assertTrue(ListenService.running);
        s.destroy();
        assertFalse(ListenService.running);
    }

    @Test(timeout = 60000) public void bawksUntilHushed() throws Exception {
        Thread t = new Thread(() -> Responder.bawk(c, 1));
        t.start();
        Thread.sleep(500);
        Responder.hush();
        t.join(5000);
        assertFalse(t.isAlive());
    }
}
