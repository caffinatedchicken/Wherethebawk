package dk.bawk.hvorbawkdu;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.SystemClock;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import dk.bawk.hvorbawkdu.core.HenVoice;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

/** Everything she says, on the alarm channel. All calls block; use a background thread. */
final class Voice {
    private static final AudioAttributes ALARM = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build();
    private static TextToSpeech tts;
    private static volatile int state; // 0 starting, 1 ready, -1 no usable voice

    private Voice() {}

    static synchronized void warmUp(Context c) {
        if (tts != null) return;
        String lang = c.getString(R.string.lang);
        state = 0;
        tts = new TextToSpeech(c.getApplicationContext(), ok -> new Thread(() -> choose(ok, lang)).start());
    }

    /** Only voices that work without a network: nothing she says should leave the phone. */
    private static synchronized void choose(int ok, String lang) {
        int result = -1;
        try {
            Set<android.speech.tts.Voice> all = ok == TextToSpeech.SUCCESS ? tts.getVoices() : null;
            android.speech.tts.Voice best = null;
            if (all != null) for (android.speech.tts.Voice v : all) {
                if (!new Locale(lang).getLanguage().equals(v.getLocale().getLanguage()) || v.isNetworkConnectionRequired()
                        || v.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)) continue;
                if (best == null || v.getQuality() > best.getQuality()) best = v;
            }
            if (best != null && tts.setVoice(best) == TextToSpeech.SUCCESS) result = 1;
            if (result == 1) {
                tts.setAudioAttributes(ALARM);
                tts.setPitch(1.25f);
                tts.setSpeechRate(0.9f);
            }
        } catch (RuntimeException e) {
            result = -1;
        }
        state = result;
    }

    /** Silent if the phone has no offline voice for the language; the clucking still works. */
    static void speak(Context c, String text, BooleanSupplier stop) {
        warmUp(c);
        for (int i = 0; i < 60 && state == 0 && !stop.getAsBoolean(); i++) SystemClock.sleep(50);
        if (state != 1 || stop.getAsBoolean()) return;
        HenVoice.Wav w = render(c, text, stop);
        if (w != null) play(HenVoice.henify(w.pcm, w.rate), w.rate, stop);
    }

    /** Lets the phone read the text into a file, so it can be given a proper hen's throat. */
    private static HenVoice.Wav render(Context c, String text, BooleanSupplier stop) {
        File f = new File(c.getCacheDir(), "line-" + Thread.currentThread().getId() + ".wav");
        String id = "hen-" + SystemClock.elapsedRealtimeNanos();
        CountDownLatch done = new CountDownLatch(1);
        AtomicBoolean ok = new AtomicBoolean();
        tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override public void onStart(String u) { }
            @Override public void onDone(String u) { if (id.equals(u)) { ok.set(true); done.countDown(); } }
            @Override public void onError(String u) { if (id.equals(u)) done.countDown(); }
        });
        try {
            if (tts.synthesizeToFile(text, null, f, id) != TextToSpeech.SUCCESS) return null;
            for (int i = 0; i < 100 && !stop.getAsBoolean(); i++) if (done.await(100, TimeUnit.MILLISECONDS)) break;
            return ok.get() ? HenVoice.parse(Files.readAllBytes(f.toPath())) : null;
        } catch (IOException | RuntimeException e) {
            return null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } finally {
            f.delete();
        }
    }

    static void play(short[] pcm, int rate, BooleanSupplier stop) {
        if (pcm.length == 0 || stop.getAsBoolean()) return;
        AudioTrack t = null;
        try {
            t = new AudioTrack.Builder().setAudioAttributes(ALARM)
                    .setAudioFormat(new AudioFormat.Builder().setSampleRate(rate)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(pcm.length * 2).build();
            t.write(pcm, 0, pcm.length);
            t.play();
        } catch (RuntimeException e) {
            // No sound available: keep the timing, let the light do the talking.
        }
        long end = SystemClock.elapsedRealtime() + pcm.length * 1000L / rate + 60;
        while (!stop.getAsBoolean() && SystemClock.elapsedRealtime() < end) SystemClock.sleep(20);
        if (t != null) t.release();
    }
}
