package dk.bawk.hvorbawkdu;

import android.annotation.SuppressLint;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import dk.bawk.hvorbawkdu.core.Mfcc;
import dk.bawk.hvorbawkdu.core.Segmenter;
import java.io.IOException;

/** The microphone in 10 ms blocks. */
final class Mic implements AutoCloseable {
    private final AudioRecord rec;

    @SuppressLint("MissingPermission") // Callers check first; a missing permission surfaces as IOException.
    Mic() throws IOException {
        int min = AudioRecord.getMinBufferSize(Mfcc.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        AudioRecord r;
        try {
            r = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, Mfcc.RATE,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, Mfcc.RATE * 2));
        } catch (RuntimeException e) {
            throw new IOException(e);
        }
        rec = r;
        if (r.getState() != AudioRecord.STATE_INITIALIZED) {
            r.release();
            throw new IOException("microphone unavailable");
        }
        try {
            r.startRecording();
        } catch (IllegalStateException e) {
            r.release();
            throw new IOException(e);
        }
    }

    void read(short[] block) throws IOException {
        int n = 0;
        while (n < Segmenter.BLOCK) {
            int k = rec.read(block, n, Segmenter.BLOCK - n);
            if (k <= 0) throw new IOException("read " + k);
            n += k;
        }
    }

    @Override public void close() {
        try { rec.stop(); } catch (IllegalStateException ignored) { }
        rec.release();
    }
}
