package com.simplified.app;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.RemoteException;
import android.speech.RecognitionService;
import android.speech.SpeechRecognizer;
import java.util.ArrayList;
import java.util.Collections;

/** Speaks two pieces with a pause between them, then stays quiet, like a person thinking. Java, because it runs in its own process without Kotlin. */
public class FakeSpeechService extends RecognitionService {
    private static final String[] PIECES = {
        "um tomorrow I need to call the bank about my card and buy milk",
        "call mom at 7 and remind me to pay the electricity bill on 28th that's urgent"
    };
    private static int round = 0;
    private final Handler main = new Handler(Looper.getMainLooper());

    private static Bundle words(String s) {
        Bundle b = new Bundle();
        b.putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, new ArrayList<>(Collections.singletonList(s)));
        return b;
    }

    @Override
    protected void onStartListening(Intent intent, Callback cb) {
        final int n = round++;
        try {
            cb.readyForSpeech(new Bundle());
            if (n >= PIECES.length) return; // quiet until stopped
            final String all = PIECES[n];
            cb.beginningOfSpeech();
            cb.rmsChanged(6f);
            main.postDelayed(() -> { try { cb.partialResults(words(all.substring(0, all.length() / 2))); } catch (RemoteException ignored) { } }, 400);
            main.postDelayed(() -> { try { cb.results(words(all)); } catch (RemoteException ignored) { } }, 1600);
        } catch (RemoteException ignored) { }
    }

    @Override
    protected void onStopListening(Callback cb) {
        try { cb.error(SpeechRecognizer.ERROR_NO_MATCH); } catch (RemoteException ignored) { }
    }

    @Override
    protected void onCancel(Callback cb) { }
}
