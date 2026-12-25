package dk.bawk.hvorbawkdu;

import android.Manifest;
import android.app.Activity;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.*;
import dk.bawk.hvorbawkdu.core.*;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public final class MainActivity extends Activity implements SharedPreferences.OnSharedPreferenceChangeListener {
    private static final int TAKES = 4, MIN_FRAMES = 85;
    private TextView status, last, stats;
    private Button teach, toggle, ask;
    private volatile boolean teaching;
    private boolean taught, listening;
    private Runnable afterPermission;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        int pad = (int) (24 * getResources().getDisplayMetrics().density);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, pad, pad, pad);
        ImageView hen = new ImageView(this);
        hen.setImageResource(R.drawable.ic_hen);
        box.addView(hen, new LinearLayout.LayoutParams(-1, pad * 5));
        TextView title = text(box, getString(R.string.app_name), 28);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setGravity(Gravity.CENTER);
        status = text(box, "", 18);
        status.setGravity(Gravity.CENTER);
        text(box, getString(R.string.intro, TAKES), 16);
        teach = button(box, R.string.teach, v -> withMic(this::teach));
        toggle = button(box, R.string.start, v -> withMic(this::toggle));
        button(box, R.string.test, v -> new Thread(() -> Responder.bawk(getApplicationContext(), 0)).start());
        button(box, R.string.hush, v -> Responder.hush());
        text(box, getString(R.string.sensitivity), 16);
        SeekBar bar = new SeekBar(this);
        bar.setMax(100);
        bar.setProgress(Store.prefs(this).getInt(Store.SENSITIVITY, 50));
        bar.setContentDescription(getString(R.string.sensitivity));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean user) {
                if (user) Store.prefs(MainActivity.this).edit().putInt(Store.SENSITIVITY, p).apply();
            }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) { }
        });
        box.addView(bar);
        last = text(box, "", 14);
        Switch spots = new Switch(this);
        spots.setText(R.string.spots_switch);
        spots.setTextSize(16);
        spots.setPadding(0, 24, 0, 24);
        spots.setChecked(Store.spotsOn(this));
        spots.setOnCheckedChangeListener((v, on) -> Store.prefs(this).edit().putBoolean(Store.SPOTS_ON, on).apply());
        box.addView(spots);
        ask = button(box, R.string.test_ask, v -> startService(ListenService.intent(this, ListenService.ASK)));
        stats = text(box, "", 16);
        text(box, getString(R.string.privacy), 14);
        Updater.addTo(this, box);
        ScrollView scroll = new ScrollView(this);
        scroll.setFitsSystemWindows(true);
        scroll.addView(box);
        setContentView(scroll);
        taught = !Store.load(this).isEmpty();
    }

    private TextView text(LinearLayout box, String s, int sp) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setPadding(0, 16, 0, 16);
        box.addView(t);
        return t;
    }

    private Button button(LinearLayout box, int label, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        box.addView(b);
        return b;
    }

    @Override protected void onResume() {
        super.onResume();
        Store.prefs(this).registerOnSharedPreferenceChangeListener(this);
        listening = ListenService.running;
        refresh();
    }

    @Override protected void onPause() {
        Store.prefs(this).unregisterOnSharedPreferenceChangeListener(this);
        super.onPause();
    }

    @Override protected void onStop() {
        teaching = false;
        super.onStop();
    }

    @Override public void onSharedPreferenceChanged(SharedPreferences p, String key) {
        if (Store.LAST.equals(key) || Store.STATS.equals(key)) runOnUiThread(this::showLast);
    }

    private void showLast() {
        int s = Store.prefs(this).getInt(Store.LAST, -1);
        last.setText(s < 0 ? "" : getString(R.string.last_score, s));
        int spots = Store.spots(this);
        stats.setText(getString(R.string.stats, spots, spots - Store.rescues(this)));
    }

    private void refresh() {
        status.setText(!taught ? R.string.status_untaught : listening ? R.string.status_listening : R.string.status_ready);
        toggle.setText(listening ? R.string.stop : R.string.start);
        toggle.setEnabled(taught && !teaching);
        teach.setEnabled(!teaching);
        ask.setEnabled(listening);
        showLast();
    }

    private void withMic(Runnable then) {
        List<String> ask = new ArrayList<>();
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
            ask.add(Manifest.permission.RECORD_AUDIO);
        if (ask.isEmpty()) { then.run(); return; }
        if (Build.VERSION.SDK_INT >= 33) ask.add(Manifest.permission.POST_NOTIFICATIONS);
        afterPermission = then;
        requestPermissions(ask.toArray(new String[0]), 1);
    }

    @Override public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        Runnable then = afterPermission;
        afterPermission = null;
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
            status.setText(R.string.mic_needed);
        else if (then != null) then.run();
    }

    private void toggle() {
        if (listening) stopService(ListenService.intent(this, ListenService.STOP));
        else startForegroundService(ListenService.intent(this, "start"));
        listening = !listening;
        refresh();
    }

    private void teach() {
        if (teaching) return;
        stopService(ListenService.intent(this, ListenService.STOP));
        listening = false;
        teaching = true;
        refresh();
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        new Thread(this::record, "teach").start();
    }

    private void record() {
        List<List<float[][]>> takes = new ArrayList<>();
        int result = 0;
        say(R.string.teach_now, 1); // Two calm, then two shouted: a shout is almost another voice.
        try (Mic mic = new Mic()) {
            Segmenter seg = new Segmenter();
            short[] block = new short[Segmenter.BLOCK];
            for (int i = 0; i < 40; i++) mic.read(block); // Skip the click of the button.
            while (teaching && takes.size() < TAKES) {
                mic.read(block);
                short[] take = seg.feed(block);
                if (take == null) continue;
                if (take.length < MIN_FRAMES * Mfcc.HOP) { say(R.string.teach_short, takes.size() + 1); continue; }
                takes.add(Rooms.variants(take));
                if (takes.size() < TAKES) say(takes.size() < 2 ? R.string.teach_now : R.string.teach_shout, takes.size() + 1);
            }
            if (takes.size() == TAKES) {
                Store.save(this, takes);
                result = PhraseMatcher.alike(takes.get(0), takes.get(1)) && PhraseMatcher.alike(takes.get(2), takes.get(3))
                        ? R.string.teach_done : R.string.teach_uneven;
            }
        } catch (IOException e) {
            result = R.string.mic_failed;
        }
        int message = result;
        runOnUiThread(() -> {
            teaching = false;
            taught = !Store.load(this).isEmpty();
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            refresh();
            if (message != 0) status.setText(message);
        });
    }

    private void say(int text, int take) { runOnUiThread(() -> status.setText(getString(text, take, TAKES))); }
}
