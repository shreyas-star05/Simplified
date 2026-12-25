package com.simplified.app.speech

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Listens with the phone's own speech engine and hands back the words. Offline only: every request asks for the
 * offline engine, and Simplified has no internet permission. The sound itself is never kept.
 * The engine stops at long pauses, so this starts it again until Done; each finished piece goes on its own line,
 * which tells the tidying rules where the pauses were. Main thread only.
 */
class TaskMic(private val context: Context) {
    var words by mutableStateOf("")
        private set
    /** What is being said right now, still changing. */
    var partial by mutableStateOf("")
        private set
    var listening by mutableStateOf(false)
        private set
    /** 0 to 1, how loud it is. */
    var level by mutableFloatStateOf(0f)
        private set
    /** One plain line when something is in the way. */
    var problem by mutableStateOf<String?>(null)
        private set
    /** The phone can fetch its offline English pack itself. */
    var canGetPack by mutableStateOf(false)
        private set

    private var onDone: ((String) -> Unit)? = null
    private val main = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var onDevice = true
    private var wanted = false
    private var errorsInARow = 0
    private var quietRounds = 0
    /** Callbacks from an engine that has been replaced are ignored. */
    private var generation = 0

    fun start() {
        if (listening) return
        problem = null; canGetPack = false
        errorsInARow = 0; quietRounds = 0
        partial = ""
        onDone = null
        wanted = true
        onDevice = testEngine == null && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
        if (!onDevice && testEngine == null && !SpeechRecognizer.isRecognitionAvailable(context)) { stopWith(NO_ENGINE); return }
        connect()
    }

    /** Stops listening and calls [then] with everything said, once the engine has finished its last words. */
    fun finish(then: (String) -> Unit) {
        if (!listening) { val w = words; words = ""; then(w); return }
        onDone = then
        wanted = false
        runCatching { recognizer?.stopListening() }
        val g = generation
        main.postDelayed({ if (g == generation) wrapUp() }, 1800)
    }

    /** Leaves without keeping anything. */
    fun cancel() {
        onDone = null
        wanted = false
        words = ""; partial = ""
        release()
    }

    /** Asks the phone to download its offline English (the phone does it, not Simplified). */
    fun getPack() {
        runCatching {
            val r = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            r.triggerModelDownload(intent())
            main.postDelayed({ runCatching { r.destroy() } }, 4000)
        }.onFailure { Log.w(TAG, "pack: ${it.message}") }
        canGetPack = false
        problem = "Your phone is getting its offline English. Try again in a few minutes, or type for now."
    }

    private fun intent() = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
        putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        // Full stops and commas help to tell one task from the next.
        putExtra(RecognizerIntent.EXTRA_ENABLE_FORMATTING, RecognizerIntent.FORMATTING_OPTIMIZE_QUALITY)
        putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION, RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS)
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 10_000L)
    }

    private fun connect() {
        generation++
        runCatching { recognizer?.destroy() }
        val engine = testEngine
        val r = try {
            when {
                engine != null -> SpeechRecognizer.createSpeechRecognizer(context, engine)
                onDevice -> SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
                else -> SpeechRecognizer.createSpeechRecognizer(context)
            }
        } catch (e: Exception) {
            Log.w(TAG, "no engine: ${e.message}"); null
        }
        recognizer = r
        if (r == null) { stopWith(NO_ENGINE); return }
        r.setRecognitionListener(listener(generation))
        listen()
    }

    private fun listen() {
        if (!wanted) return
        try {
            recognizer?.startListening(intent())
            listening = true
        } catch (e: Exception) {
            Log.w(TAG, "start: ${e.message}")
            stopWith("The mic couldn't start. Try again, or type instead.")
        }
    }

    private fun keep(text: String?) {
        val t = text?.trim().orEmpty()
        partial = ""
        if (t.isEmpty()) return
        quietRounds = 0
        words = if (words.isEmpty()) t else words + "\n" + t
    }

    private fun ended() {
        if (partial.isNotBlank()) keep(partial)
        level = 0f
        if (!wanted) { wrapUp(); return }
        // Nothing said for a good while: stop by itself rather than keep the mic open.
        if (++quietRounds > 4) { val done = words.isNotEmpty(); stopWith(if (done) null else "I didn't hear anything. Tap the mic to try again."); return }
        val g = generation
        main.postDelayed({ if (g == generation) listen() }, 150)
    }

    private fun stopWith(why: String?) {
        problem = why
        wanted = false
        if (partial.isNotBlank()) keep(partial)
        release()
    }

    private fun wrapUp() {
        if (partial.isNotBlank()) keep(partial)
        release()
        val then = onDone ?: return
        onDone = null
        val w = words; words = ""
        then(w)
    }

    private fun release() {
        generation++
        main.removeCallbacksAndMessages(null)
        listening = false
        level = 0f
        recognizer?.let { r -> runCatching { r.cancel() }; runCatching { r.destroy() } }
        recognizer = null
    }

    private fun first(b: Bundle?): String? = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()

    private fun listener(gen: Int) = object : RecognitionListener {
        private fun live() = gen == generation
        override fun onReadyForSpeech(params: Bundle?) { if (live()) errorsInARow = 0 }
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) { if (live() && wanted) level = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f) }
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onEvent(eventType: Int, params: Bundle?) {}
        override fun onPartialResults(partialResults: Bundle?) { if (live()) first(partialResults)?.takeIf { it.isNotBlank() }?.let { partial = it } }
        override fun onResults(results: Bundle?) { if (live()) { keep(first(results)); ended() } }
        override fun onSegmentResults(segmentResults: Bundle) { if (live()) keep(first(segmentResults)) }
        override fun onEndOfSegmentedSession() { if (live()) ended() }
        override fun onError(error: Int) { if (live()) failed(error) }
    }

    private fun failed(error: Int) {
        if (partial.isNotBlank()) keep(partial)
        if (!wanted) { wrapUp(); return }
        when (error) {
            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> { ended(); return }
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> { stopWith(NEEDS_MIC); return }
            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> {
                // No Indian English in the on-device engine: try the phone's usual engine once, still offline.
                if (onDevice && SpeechRecognizer.isRecognitionAvailable(context)) { onDevice = false; connect(); return }
                stopWith("Your phone's offline English isn't downloaded yet.")
                canGetPack = SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
                return
            }
        }
        if (++errorsInARow >= 4) { stopWith("The phone's speech engine stopped. Your words so far are here."); return }
        val g = generation
        main.postDelayed({ if (g == generation) listen() }, if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) 600 else 250)
    }

    companion object {
        private const val TAG = "SimplifiedMic"
        const val NEEDS_MIC = "Simplified needs the microphone for this. You can allow it in the phone's Settings, or type instead."
        private const val NO_ENGINE = "This phone has no offline speech engine. Type here, or use the mic on your keyboard."
        /** The on-device tests plug in a stand-in engine here. */
        var testEngine: ComponentName? = null
    }
}
