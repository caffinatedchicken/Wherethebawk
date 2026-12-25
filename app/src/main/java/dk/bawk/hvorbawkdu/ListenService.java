package dk.bawk.hvorbawkdu;

import android.app.*;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import android.os.SystemClock;
import dk.bawk.hvorbawkdu.core.*;
import java.io.IOException;

/** Listens with the screen off, and answers. */
public final class ListenService extends Service {
    static final String STOP = "stop", HUSH = "hush";
    static volatile boolean running;
    private volatile boolean alive;
    private Thread worker;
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
                while (alive && !called) {
                    mic.read(block);
                    short[] heard = seg.feed(block);
                    if (heard == null) continue;
                    double score = matcher.score(Mfcc.compute(heard), Store.sensitivity(this));
                    Store.prefs(this).edit().putInt(Store.LAST, (int) Math.min(999, score * 100)).apply();
                    called = score >= 1;
                }
            } catch (IOException e) { // Another app has the microphone, e.g. a phone call. Try again shortly.
                for (int i = 0; i < 30 && alive; i++) SystemClock.sleep(100);
            }
            // The microphone is closed here, so she does not answer herself.
            if (called && alive) Responder.bawk(this);
        }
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
        Responder.hush();
        if (wake != null && wake.isHeld()) wake.release();
        super.onDestroy();
    }
}
