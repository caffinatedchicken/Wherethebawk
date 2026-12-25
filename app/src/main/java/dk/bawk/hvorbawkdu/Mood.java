package dk.bawk.hvorbawkdu;

import android.content.Context;
import android.os.BatteryManager;
import java.util.concurrent.ThreadLocalRandom;

/** Why she says what she says. */
final class Mood {
    private Mood() {}

    static String pick(Context c, int array) {
        String[] a = c.getResources().getStringArray(array);
        return a[ThreadLocalRandom.current().nextInt(a.length)];
    }

    static String line(Context c, int callsToday) {
        int battery = c.getSystemService(BatteryManager.class).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
        if (battery > 0 && battery <= 5) return c.getString(R.string.dying);
        if (callsToday > 0 && ThreadLocalRandom.current().nextInt(20) == 0) return c.getString(R.string.nope);
        return pick(c, callsToday >= 5 ? R.array.mood5 : callsToday >= 3 ? R.array.mood3
                : callsToday == 2 ? R.array.mood2 : R.array.mood1);
    }
}
