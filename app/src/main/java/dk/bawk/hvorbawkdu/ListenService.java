package dk.bawk.hvorbawkdu;

import android.app.*;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.hardware.*;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import android.os.SystemClock;
import dk.bawk.hvorbawkdu.core.*;
import java.io.IOException;
import java.util.function.BooleanSupplier;

/** Listens with the screen off, and answers. */
public final class ListenService extends Service {
    static final String STOP = "stop", HUSH = "hush", ASK = "ask";
    static volatile boolean running;
    private volatile boolean alive, suspect;
    private Thread worker;
    private SensorEventListener sensors;
    private PowerManager.WakeLock wake;

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int id) {
        String action = intent == null ? STOP : intent.getAction();
        if (HUSH.equals(action)) {
            Responder.hush();
            if (!alive) stopSelf();
            return START_NOT_STICKY;
        }
        if (STOP.equals(action)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (ASK.equals(action)) {
            if (alive) suspect = true; else stopSelf();
            return START_NOT_STICKY;
        }
        if (alive) return START_NOT_STICKY;
        try {
            if (Build.VERSION.SDK_INT >= 30)
                startForeground(1, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
            else startForeground(1, notification());
        } catch (RuntimeException e) { // Android refuses microphone services started from the background.
            stopSelf();
            return START_NOT_STICKY;
        }
        alive = running = true;
        wake = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "hvorbawkdu:listen");
        wake.acquire();
        Voice.warmUp(this);
        watch();
        worker = new Thread(this::listen, "hen-ear");
        worker.start();
        return START_NOT_STICKY;
    }

    private void listen() {
        PhraseMatcher matcher = new PhraseMatcher(Store.load(this));
        short[] block = new short[Segmenter.BLOCK];
        while (alive) {
            boolean called = false;
            try (Mic mic = new Mic()) {
                Segmenter seg = new Segmenter();
                while (alive && !called && !suspect) {
                    mic.read(block);
                    short[] heard = seg.feed(block);
                    if (heard == null) continue;
                    double score = matcher.score(Mfcc.compute(heard), Store.sensitivity(this));
                    Store.prefs(this).edit().putInt(Store.LAST, (int) Math.min(999, score * 100)).apply();
                    called = matcher.accept(score, SystemClock.elapsedRealtime());
                }
            } catch (IOException e) { // Another app has the microphone, e.g. a phone call. Try again shortly.
                for (int i = 0; i < 30 && alive; i++) SystemClock.sleep(100);
            }
            // The microphone is closed here, so she does not answer herself.
            if (called && alive) Responder.bawk(this, Store.called(this));
            else if (suspect && alive) interrogate();
            suspect = false;
        }
    }

    /** Asks where she is being put, and keeps whatever is said within seven seconds. */
    private void interrogate() {
        BooleanSupplier stop = () -> !alive;
        Responder.ask(this, stop);
        short[] answer = null, block = new short[Segmenter.BLOCK];
        try (Mic mic = new Mic()) {
            Segmenter seg = new Segmenter();
            for (int i = 0; i < 700 && alive && answer == null; i++) {
                mic.read(block);
                answer = seg.feed(block);
                // Let someone who started late finish the sentence.
                if (i == 699 && seg.busy()) i -= 1;
            }
            if (answer != null) Store.saveHint(this, answer);
        } catch (IOException e) {
            return;
        }
        if (answer != null) Responder.noted(this, stop);
    }

    private void watch() {
        SensorManager sm = getSystemService(SensorManager.class);
        Sensor light = sm.getDefaultSensor(Sensor.TYPE_LIGHT), acc = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        if (light == null || acc == null) return;
        SpotWatcher watcher = new SpotWatcher();
        sensors = new SensorEventListener() {
            @Override public void onSensorChanged(SensorEvent e) {
                long now = SystemClock.elapsedRealtime();
                if (e.sensor.getType() == Sensor.TYPE_LIGHT) { watcher.light(now, e.values[0]); return; }
                switch (watcher.accel(now, e.values[0], e.values[1], e.values[2])) {
                    case SUSPECT: if (Store.spotsOn(ListenService.this)) suspect = true; break;
                    case RETRIEVED: Store.clearHint(ListenService.this); break;
                    default:
                }
            }
            @Override public void onAccuracyChanged(Sensor s, int a) { }
        };
        sm.registerListener(sensors, light, SensorManager.SENSOR_DELAY_NORMAL);
        sm.registerListener(sensors, acc, SensorManager.SENSOR_DELAY_NORMAL);
    }

    private Notification notification() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("listen", getString(R.string.notif_channel),
                NotificationManager.IMPORTANCE_LOW));
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, "listen").setSmallIcon(R.drawable.ic_stat_hen)
                .setContentTitle(getString(R.string.app_name)).setContentText(getString(R.string.notif_text))
                .setContentIntent(open).setOngoing(true)
                .addAction(action(HUSH, R.string.hush, 1)).addAction(action(STOP, R.string.stop, 2)).build();
    }

    private Notification.Action action(String what, int label, int code) {
        PendingIntent p = PendingIntent.getService(this, code, intent(this, what), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Action.Builder(null, getString(label), p).build();
    }

    static Intent intent(Context c, String action) { return new Intent(c, ListenService.class).setAction(action); }

    @Override public void onDestroy() {
        alive = running = false;
        if (sensors != null) getSystemService(SensorManager.class).unregisterListener(sensors);
        Responder.hush();
        if (wake != null && wake.isHeld()) wake.release();
        super.onDestroy();
    }
}
