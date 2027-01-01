package org.freekey.dictation;

import android.Manifest;
import android.app.Service;
import android.content.ComponentCallbacks2;
import android.content.Intent;
import android.content.res.Configuration;
import android.content.pm.PackageManager;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.Process;
import android.os.RemoteException;
import android.util.Log;

import com.k2fsa.sherpa.onnx.OfflineCohereTranscribeModelConfig;
import com.k2fsa.sherpa.onnx.OfflineModelConfig;
import com.k2fsa.sherpa.onnx.OfflineRecognizer;
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig;
import com.k2fsa.sherpa.onnx.OfflineStream;

import java.util.Arrays;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Records while FreeKey asks and writes what is said as it is said: the phrase being spoken is read again about every second
 * (PART), and at each pause it is written for good (SEGMENT); STOP ends with the last phrase (TEXT). Bound by the visible
 * keyboard, which lends it the right to the microphone. Audio lives only in memory and is never logged or saved.
 * The messages are CONTRACT.md.
 */
public final class Listen extends Service {
    static final int START = 1, STOP = 2, CANCEL = 3, TEXT = 10, FAILED = 11, PART = 12, SEGMENT = 13;
    private static final int RATE = 16000, MAX_SECONDS = 30; // the model reads up to 30 s at once
    private static final int CHUNK = RATE / 10, PAUSE = 7, GIVE_UP = 200; // in chunks: a pause is 0.7 s; 20 s of silence stops
    private static final String TAG = "FreeKeyDictation";

    // One for the process, set on the main thread: a service unbound and bound again must not load or copy twice at once.
    private static final ExecutorService work = Executors.newSingleThreadExecutor(); // loading, then reading, in order
    private static volatile Future<OfflineRecognizer> model; // kept when the keyboard closes: loading it again takes seconds
    private static Listen live; // the bound service, if any
    private static boolean watching;
    private Recording recording;

    private final Messenger messenger = new Messenger(new Handler(Looper.getMainLooper(), m -> {
        // Anyone can bind an exported service: only an app signed by the same key is answered.
        if (getPackageManager().checkSignatures(Process.myUid(), m.sendingUid) != PackageManager.SIGNATURE_MATCH) return true;
        switch (m.what) {
            case START:
                if (recording != null) recording.cancel();
                if (model == null) model = work.submit(this::load); // while the user already speaks
                recording = new Recording(m.arg1, m.replyTo);
                break;
            case STOP:
                if (recording != null && recording.request == m.arg1) end(recording);
                break;
            case CANCEL:
                if (recording != null && recording.request == m.arg1) {
                    recording.cancel();
                    recording = null;
                }
                break;
        }
        return true;
    }));

    @Override public IBinder onBind(Intent i) { return messenger.getBinder(); }

    @Override public void onCreate() {
        super.onCreate();
        if (!watching) getApplicationContext().registerComponentCallbacks(LOW_MEMORY); // once: the process outlives the service
        watching = true;
        live = this;
    }

    /** The keyboard has closed: the microphone is freed. The model stays, until memory runs low or Android ends the process. */
    @Override public void onDestroy() {
        if (recording != null) recording.cancel();
        recording = null;
        live = null;
        super.onDestroy();
    }

    // Levels 20 and 40 only say that the process is in the background: the model is kept for them. From Android 14 the others
    // no longer arrive: there Android ends the whole process when it needs the memory, the model with it.
    private static final ComponentCallbacks2 LOW_MEMORY = new ComponentCallbacks2() {
        @Override public void onTrimMemory(int level) {
            if (level == TRIM_MEMORY_RUNNING_CRITICAL || level >= TRIM_MEMORY_MODERATE) free();
        }
        @Override public void onLowMemory() { free(); }
        @Override public void onConfigurationChanged(Configuration c) { }
    };

    /** Frees the model's memory, unless it is in use; the next dictation loads it again. */
    private static void free() {
        if (model == null || live != null && live.recording != null) return;
        Future<OfflineRecognizer> m = model;
        model = null;
        Log.i(TAG, "memory low: model freed");
        work.execute(() -> { // after any reading still queued
            try { m.get().release(); } catch (Exception ignored) { } // it never loaded
        });
    }

    // Read straight from the APK, where they are stored uncompressed (patches/cohere-from-assets.patch).
    private OfflineRecognizer load() {
        OfflineCohereTranscribeModelConfig cohere = new OfflineCohereTranscribeModelConfig();
        cohere.setEncoder("cohere/cohere-encoder.int8.onnx");
        cohere.setDecoder("cohere/cohere-decoder.int8.onnx");
        cohere.setLanguage("it");
        OfflineModelConfig config = new OfflineModelConfig();
        config.setCohereTranscribe(cohere);
        config.setTokens("cohere/tokens.txt");
        config.setNumThreads(Math.min(4, Runtime.getRuntime().availableProcessors()));
        OfflineRecognizerConfig all = new OfflineRecognizerConfig();
        all.setModelConfig(config);
        return new OfflineRecognizer(getAssets(), all);
    }

    /** Stops the microphone and answers with the last phrase, after any still being read. */
    private void end(Recording r) {
        r.stop();
        if (recording == r) recording = null;
        read(r, r.phrase(), TEXT);
    }

    /** Reads audio in order with everything asked before, and answers with {@code what}. Empty audio answers "". */
    private void read(Recording r, float[] audio, int what) {
        Future<OfflineRecognizer> m = model;
        work.execute(() -> {
            if (r.cancelled && what != TEXT) {
                Arrays.fill(audio, 0);
                if (what == PART) r.reading.set(false);
                return;
            }
            int answer = what;
            String text = audio.length == 0 ? "" : null;
            try {
                if (text == null) {
                    OfflineRecognizer recognizer = m.get();
                    OfflineStream s = recognizer.createStream();
                    try {
                        s.acceptWaveform(audio, RATE);
                        recognizer.decode(s);
                        text = recognizer.getResult(s).getText();
                    } finally {
                        s.release();
                    }
                }
            } catch (ExecutionException e) {
                Log.w(TAG, "loading failed", e.getCause());
                new Handler(Looper.getMainLooper()).post(() -> {
                    if (model == m) model = null; // the next try loads again
                    if (recording == r) { r.stop(); recording = null; }
                });
                answer = FAILED;
            } catch (Exception | Error e) {
                Log.w(TAG, "reading failed: " + e.getClass().getSimpleName()); // never the text or the audio
            }
            Arrays.fill(audio, 0);
            if (what == PART) r.reading.set(false);
            if (text == null && answer == TEXT) answer = FAILED;
            if (text != null || answer != PART) reply(r, answer, text); // a SEGMENT without text: the keyboard keeps what it showed
        });
    }

    private static void reply(Recording r, int what, String text) {
        Message m = Message.obtain(null, what, r.request, 0);
        if (text != null) {
            Bundle b = new Bundle();
            b.putString("text", text);
            m.setData(b);
        }
        try { r.to.send(m); } catch (RemoteException ignored) { } // the keyboard has gone
    }

    /** One request's audio, read on its own thread until stopped, cut into phrases at the pauses. */
    private final class Recording {
        final int request;
        final Messenger to;
        final AtomicBoolean reading = new AtomicBoolean(); // a PART is waiting: the next one would only queue up behind it
        private final short[] pcm = new short[RATE * MAX_SECONDS]; // the phrase being said
        private int length, shown, quiet; // shown: length when the last PART was asked; quiet: chunks since the voice
        private boolean voiced; // the phrase has some voice, not only silence
        private float noise = 1;
        private volatile boolean on = true;
        volatile boolean cancelled; // nobody waits for its answers any more
        private final Thread thread;

        Recording(int request, Messenger to) {
            this.request = request;
            this.to = to;
            thread = new Thread(this::run, "FreeKeyDictation-mic");
            thread.start();
        }

        private void run() {
            AudioRecord ar = null;
            try {
                if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) throw new SecurityException();
                int min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
                ar = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT, Math.max(min, RATE));
                if (ar.getState() != AudioRecord.STATE_INITIALIZED) throw new IllegalStateException("no microphone");
            } catch (RuntimeException e) { // no permission, or the microphone is taken
                Log.w(TAG, "no microphone: " + e.getClass().getSimpleName());
                if (ar != null) ar.release();
                fail();
                return;
            }
            ar.startRecording();
            boolean broken = ar.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING; // taken by another app
            while (!broken && on && quiet < GIVE_UP) {
                int n = ar.read(pcm, length, Math.min(CHUNK, pcm.length - length));
                broken = n < 0; // the audio server restarted, or the microphone was taken away
                if (n <= 0) break;
                hear(n);
            }
            ar.stop();
            ar.release();
            if (broken) {
                Log.w(TAG, "the microphone stopped");
                fail();
            } else if (on) new Handler(Looper.getMainLooper()).post(() -> { if (recording == this) end(this); }); // long silence: as if stopped
        }

        /** Takes the n samples just read: a pause or a full buffer ends the phrase, else it is shown so far now and then. */
        private void hear(int n) {
            double sum = 0;
            for (int i = length; i < length + n; i++) sum += (double) pcm[i] * pcm[i];
            float level = (float) Math.sqrt(sum / n) / 32768;
            length += n;
            // The voice stands well above the room's own noise, which is learnt from the quiet moments and slowly from the rest.
            boolean voice = level > 0.008f && level > 3 * noise;
            noise = level < noise ? level : noise + (level - noise) * (voice ? 0.002f : 0.05f);
            if (voice) { voiced = true; quiet = 0; } else quiet++;
            if (voiced && (quiet >= PAUSE || length == pcm.length)) {
                read(this, phrase(), SEGMENT);
            } else if (!voiced && length > RATE) { // only silence so far: keep its last 0.3 s, where the voice may begin
                int keep = RATE * 3 / 10;
                System.arraycopy(pcm, length - keep, pcm, 0, keep);
                length = keep;
            } else if (voiced && length - shown >= RATE && reading.compareAndSet(false, true)) {
                shown = length;
                read(this, samples(), PART);
            }
        }

        /** The phrase so far, as the model reads it; the next phrase starts empty. Nothing if it was only silence. */
        float[] phrase() {
            float[] f = voiced ? samples() : new float[0];
            Arrays.fill(pcm, 0, length, (short) 0);
            length = shown = 0;
            voiced = false;
            return f;
        }

        private float[] samples() {
            float[] f = new float[length];
            for (int i = 0; i < length; i++) f[i] = pcm[i] / 32768f;
            return f;
        }

        /** The keyboard hears that it failed, and the service forgets it: else the model could never be freed. */
        private void fail() {
            on = false;
            reply(this, FAILED, null);
            new Handler(Looper.getMainLooper()).post(() -> { if (recording == this) recording = null; });
        }

        void stop() {
            on = false;
            // A read lasts 100 ms; a microphone that hangs must not hang the service with it.
            try { thread.join(500); } catch (InterruptedException ignored) { }
        }

        void cancel() {
            cancelled = true;
            stop();
        }
    }
}
