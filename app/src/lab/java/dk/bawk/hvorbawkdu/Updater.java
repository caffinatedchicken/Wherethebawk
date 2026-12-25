package dk.bawk.hvorbawkdu;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.os.Build;
import android.widget.Button;
import android.widget.LinearLayout;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * Fetches a newer test edition from GitHub, only when the button is pressed. Sends nothing about the phone or the hen.
 * Android itself refuses an APK that is not signed with the same key as the installed one.
 */
final class Updater {
    private static final String BASE = "https://raw.githubusercontent.com/caffinatedchicken/Wherethebawk/apk/";
    private static final String DONE = "dk.bawk.hvorbawkdu.INSTALL_STATUS";
    private static final int MAX_APK = 30_000_000;

    private Updater() {}

    static void addTo(Activity a, LinearLayout box) {
        Button b = new Button(a);
        b.setAllCaps(false);
        b.setText(a.getString(R.string.update_check, installed(a).versionName));
        b.setOnClickListener(v -> {
            b.setEnabled(false);
            b.setText(R.string.update_looking);
            new Thread(() -> check(a, b), "updater").start();
        });
        box.addView(b);
    }

    private static PackageInfo installed(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            throw new IllegalStateException(e);
        }
    }

    @SuppressWarnings("deprecation")
    private static long code(PackageInfo p) { return Build.VERSION.SDK_INT >= 28 ? p.getLongVersionCode() : p.versionCode; }

    private static void check(Activity a, Button b) {
        try {
            String[] newest = parse(new String(get(BASE + "version.txt", 200), StandardCharsets.UTF_8));
            if (Integer.parseInt(newest[0]) <= code(installed(a))) {
                show(a, b, a.getString(R.string.update_none, installed(a).versionName));
                return;
            }
            show(a, b, a.getString(R.string.update_fetching, newest[1]));
            install(a, b, get(BASE + "wherethebawk.apk", MAX_APK));
        } catch (IOException | RuntimeException e) {
            show(a, b, a.getString(R.string.update_failed));
        }
    }

    /** "4 0.4" becomes {"4", "0.4"}. */
    static String[] parse(String s) throws IOException {
        String[] p = s.trim().split("\\s+");
        if (p.length != 2 || !p[0].matches("\\d{1,9}")) throw new IOException("bad version file");
        return p;
    }

    private static byte[] get(String url, int max) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15_000);
        c.setReadTimeout(30_000);
        c.setUseCaches(false);
        try {
            if (c.getResponseCode() != 200) throw new IOException("HTTP " + c.getResponseCode());
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream in = c.getInputStream()) {
                byte[] buf = new byte[16384];
                for (int n; (n = in.read(buf)) > 0; ) {
                    out.write(buf, 0, n);
                    if (out.size() > max) throw new IOException("too big");
                }
            }
            return out.toByteArray();
        } finally {
            c.disconnect();
        }
    }

    @android.annotation.SuppressLint("UnspecifiedRegisterReceiverFlag") // The flag does not exist before Android 13.
    private static void install(Activity a, Button b, byte[] apk) throws IOException {
        PackageInstaller pi = a.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams p = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        p.setAppPackageName(a.getPackageName());
        int id = pi.createSession(p);
        try (PackageInstaller.Session s = pi.openSession(id)) {
            try (OutputStream o = s.openWrite("hen", 0, apk.length)) {
                o.write(apk);
                s.fsync(o);
            }
            Context app = a.getApplicationContext();
            BroadcastReceiver r = new BroadcastReceiver() {
                @Override public void onReceive(Context c, Intent i) {
                    int status = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
                    if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                        Intent ask = i.getParcelableExtra(Intent.EXTRA_INTENT);
                        if (ask != null) a.startActivity(ask);
                        return;
                    }
                    app.unregisterReceiver(this);
                    if (status != PackageInstaller.STATUS_SUCCESS) show(a, b, a.getString(R.string.update_failed));
                }
            };
            IntentFilter f = new IntentFilter(DONE);
            if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(r, f, Context.RECEIVER_NOT_EXPORTED);
            else app.registerReceiver(r, f);
            // Android has to fill in the status, so this one must be mutable. It can only reach this app.
            int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
            s.commit(PendingIntent.getBroadcast(app, id, new Intent(DONE).setPackage(app.getPackageName()), flags).getIntentSender());
        }
        show(a, b, a.getString(R.string.update_check, installed(a).versionName));
    }

    private static void show(Activity a, Button b, String s) {
        a.runOnUiThread(() -> { b.setText(s); b.setEnabled(true); });
    }
}
