package dk.bawk.hvorbawkdu;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.os.SystemClock;
import dk.bawk.hvorbawkdu.core.ChickenSynth;
import dk.bawk.hvorbawkdu.core.Mfcc;
import dk.bawk.hvorbawkdu.core.Morse;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

/** Clucks as an alarm and blinks in Morse until she is hushed, picked up or tired. */
final class Responder {
    private static final int MAX_MS = 30_000, GRACE_MS = 3_000;
    private static final AtomicBoolean BUSY = new AtomicBoolean();
    private static volatile boolean hushed;

    private Responder() {}

    static void hush() { hushed = true; }

    /** Blocks until done. Call from a background thread. callsToday 0 means a test. */
    static void bawk(Context c, int callsToday) {
        if (!BUSY.compareAndSet(false, true)) return;
        hushed = false;
        SensorManager sm = c.getSystemService(SensorManager.class);
        long start = SystemClock.elapsedRealtime();
        BooleanSupplier stop = () -> hushed || SystemClock.elapsedRealtime() - start > MAX_MS;
        SensorEventListener pickup = pickupListener(start);
        Sensor acc = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        if (acc != null) sm.registerListener(pickup, acc, SensorManager.SENSOR_DELAY_UI);
        Thread light = new Thread(() -> blink(c, c.getString(callsToday >= 3 ? R.string.morse_tired : R.string.morse)), "morse");
        light.start();
        try {
            loud(c, 0.85, () -> {
                short[] call = ChickenSynth.bawk(), hint = Store.loadHint(c);
                String line = Mood.line(c, callsToday);
                while (!stop.getAsBoolean()) {
                    Voice.play(call, ChickenSynth.RATE, stop);
                    Voice.speak(c, line, stop);
                    if (hint != null) {
                        Voice.speak(c, c.getString(R.string.you_said), stop);
                        Voice.play(hint, Mfcc.RATE, stop);
                    }
                    Voice.play(call, ChickenSynth.RATE, stop);
                }
            });
        } finally {
            hushed = true;
            sm.unregisterListener(pickup);
            try { light.join(1000); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            BUSY.set(false);
        }
    }

    /** "Is this one of your smart places?" */
    static void ask(Context c, BooleanSupplier stop) {
        loud(c, 0.5, () -> {
            Voice.play(ChickenSynth.suspicious(), ChickenSynth.RATE, stop);
            Voice.speak(c, Mood.pick(c, R.array.ask), stop);
        });
    }

    static void noted(Context c, BooleanSupplier stop) {
        loud(c, 0.5, () -> Voice.speak(c, Mood.pick(c, R.array.noted), stop));
    }

    /** Runs with the alarm volume raised to at least this share, then puts it back. */
    private static void loud(Context c, double share, Runnable r) {
        AudioManager am = c.getSystemService(AudioManager.class);
        int old = am.getStreamVolume(AudioManager.STREAM_ALARM);
        try {
            setVolume(am, Math.max(old, (int) Math.ceil(am.getStreamMaxVolume(AudioManager.STREAM_ALARM) * share)));
            r.run();
        } finally {
            setVolume(am, old);
        }
    }

    private static void setVolume(AudioManager am, int v) {
        try { am.setStreamVolume(AudioManager.STREAM_ALARM, v, 0); } catch (SecurityException ignored) { }
    }

    /** Hushes when the phone is turned more than about 35 degrees. */
    private static SensorEventListener pickupListener(long start) {
        return new SensorEventListener() {
            private float[] base;
            @Override public void onSensorChanged(SensorEvent e) {
                if (SystemClock.elapsedRealtime() - start < GRACE_MS) return;
                float[] v = e.values.clone();
                if (base == null) { base = v; return; }
                double dot = v[0] * base[0] + v[1] * base[1] + v[2] * base[2];
                double len = Math.sqrt((v[0] * v[0] + v[1] * v[1] + v[2] * v[2])
                        * (base[0] * base[0] + base[1] * base[1] + base[2] * base[2]));
                if (len > 1 && dot / len < 0.82) hushed = true;
            }
            @Override public void onAccuracyChanged(Sensor s, int a) { }
        };
    }

    private static void blink(Context c, String message) {
        CameraManager cm = c.getSystemService(CameraManager.class);
        String id = null;
        try {
            for (String s : cm.getCameraIdList())
                if (Boolean.TRUE.equals(cm.getCameraCharacteristics(s).get(CameraCharacteristics.FLASH_INFO_AVAILABLE))) {
                    id = s;
                    break;
                }
            if (id == null) return;
            int[] t = Morse.timings(message);
            while (!hushed)
                for (int i = 0; i < t.length && !hushed; i++) {
                    cm.setTorchMode(id, i % 2 == 0);
                    long end = SystemClock.elapsedRealtime() + t[i];
                    while (!hushed && SystemClock.elapsedRealtime() < end) SystemClock.sleep(10);
                }
        } catch (CameraAccessException | RuntimeException ignored) {
            // The camera is in use: sound only.
        } finally {
            if (id != null) try { cm.setTorchMode(id, false); } catch (CameraAccessException | RuntimeException ignored) { }
        }
    }
}
