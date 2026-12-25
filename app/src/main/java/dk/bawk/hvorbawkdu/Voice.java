package dk.bawk.hvorbawkdu;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.SystemClock;
import android.speech.tts.TextToSpeech;
import java.util.Locale;
import java.util.Set;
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
            if (all != null) for (android.speech.tts.Voice v : all) {
                if (!new Locale(lang).getLanguage().equals(v.getLocale().getLanguage()) || v.isNetworkConnectionRequired()
                        || v.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)) continue;
                if (tts.setVoice(v) == TextToSpeech.SUCCESS) { result = 1; break; }
            }
            if (result == 1) {
                tts.setAudioAttributes(ALARM);
                tts.setPitch(1.5f);
                tts.setSpeechRate(0.95f);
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
        if (tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "hen") != TextToSpeech.SUCCESS) return;
        long start = SystemClock.elapsedRealtime();
        while (!stop.getAsBoolean()) {
            long t = SystemClock.elapsedRealtime() - start;
            if (t > 10_000 || t > 700 && !tts.isSpeaking()) break;
            SystemClock.sleep(50);
        }
        tts.stop();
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
