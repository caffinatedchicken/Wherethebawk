package dk.bawk.hvorbawkdu;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.os.SystemClock;
import dk.bawk.hvorbawkdu.core.ChickenSynth;
import dk.bawk.hvorbawkdu.core.Morse;
import java.util.concurrent.atomic.AtomicBoolean;

/** Clucks as an alarm and blinks BAWK in Morse until she is hushed, picked up or tired. */
final class Responder {
    private static final int MAX_MS = 30_000, GRACE_MS = 3_000;
    private static final AtomicBoolean BUSY = new AtomicBoolean();
    private static volatile boolean hushed;

    private Responder() {}

    static void hush() { hushed = true; }

    /** Blocks until done. Call from a background thread. */
    static void bawk(Context c) {
        if (!BUSY.compareAndSet(false, true)) return;
        hushed = false;
        AudioManager am = c.getSystemService(AudioManager.class);
        SensorManager sm = c.getSystemService(SensorManager.class);
        long start = SystemClock.elapsedRealtime();
        SensorEventListener pickup = pickupListener(start);
        Sensor acc = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        if (acc != null) sm.registerListener(pickup, acc, SensorManager.SENSOR_DELAY_UI);
        Thread light = new Thread(() -> blink(c), "morse");
        light.start();
        int oldVolume = am.getStreamVolume(AudioManager.STREAM_ALARM);
        int loud = Math.max(oldVolume, (int) Math.ceil(am.getStreamMaxVolume(AudioManager.STREAM_ALARM) * 0.85));
        AudioTrack track = null;
        try {
            setVolume(am, loud);
            short[] pcm = ChickenSynth.bawk();
            track = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                    .setAudioFormat(new AudioFormat.Builder().setSampleRate(ChickenSynth.RATE)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(pcm.length * 2).build();
            track.write(pcm, 0, pcm.length);
            track.setLoopPoints(0, pcm.length, -1);
            track.play();
            while (!hushed && SystemClock.elapsedRealtime() - start < MAX_MS) SystemClock.sleep(50);
        } catch (RuntimeException e) {
            // No sound available: let the light do the talking.
            while (!hushed && SystemClock.elapsedRealtime() - start < MAX_MS) SystemClock.sleep(50);
        } finally {
            hushed = true;
            if (track != null) track.release();
            setVolume(am, oldVolume);
            sm.unregisterListener(pickup);
            try { light.join(1000); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            BUSY.set(false);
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

    private static void blink(Context c) {
        CameraManager cm = c.getSystemService(CameraManager.class);
        String id = null;
        try {
            for (String s : cm.getCameraIdList())
                if (Boolean.TRUE.equals(cm.getCameraCharacteristics(s).get(CameraCharacteristics.FLASH_INFO_AVAILABLE))) {
                    id = s;
                    break;
                }
            if (id == null) return;
            int[] t = Morse.timings("BAWK");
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
