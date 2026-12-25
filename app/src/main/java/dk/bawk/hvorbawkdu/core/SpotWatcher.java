package dk.bawk.hvorbawkdu.core;

/** Notices when the phone goes from light to dark in someone's hand and is then left alone: a "smart" place. */
public final class SpotWatcher {
    public enum Event { NONE, SUSPECT, RETRIEVED }

    static final double DARK = 4, LIT = 15, STILL = 0.08, HANDLED = 0.35;
    static final long FLAT_MS = 5_000, TILTED_MS = 20_000, TOGETHER_MS = 10_000, NEVER = Long.MIN_VALUE / 4;
    private double lux = Double.NaN, gx, gy, gz, shake;
    private long lastAccel = NEVER, darkSince = NEVER, lastHandled = NEVER, lastJolt = NEVER;
    private boolean armed, hidden;

    public void light(long now, double value) {
        if (value >= LIT) armed = true;
        if (value < DARK && !(lux < DARK)) darkSince = now;
        lux = value;
    }

    public Event accel(long now, double x, double y, double z) {
        if (lastAccel == NEVER) { gx = x; gy = y; gz = z; lastJolt = now; }
        double a = Math.min(1, Math.max(0, now - lastAccel) / 800.0);
        lastAccel = now;
        double dx = x - gx, dy = y - gy, dz = z - gz;
        gx += a * dx; gy += a * dy; gz += a * dz;
        shake = Math.max(shake * 0.6, Math.sqrt(dx * dx + dy * dy + dz * dz));
        if (shake > STILL) lastJolt = now;
        if (shake > HANDLED) lastHandled = now;

        if (hidden && lux >= LIT && shake > HANDLED) {
            hidden = false;
            return Event.RETRIEVED;
        }
        // Face down on a table looks just like a drawer to the light sensor, so it never counts.
        if (!armed || !(lux < DARK) || gz < -7) return Event.NONE;
        // The light must have gone while it was being handled; someone switching off the lamp is not a crime.
        if (Math.abs(darkSince - lastHandled) > TOGETHER_MS) return Event.NONE;
        // A drawer is flat and dead still. A pocket is tilted and has a person in it, so wait longer.
        if (now - lastJolt < (gz > 8.8 ? FLAT_MS : TILTED_MS)) return Event.NONE;
        armed = false;
        hidden = true;
        return Event.SUSPECT;
    }
}
