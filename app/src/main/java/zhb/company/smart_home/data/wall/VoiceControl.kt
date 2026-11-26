package zhb.company.smart_home.data.wall

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import zhb.company.smart_home.domain.wall.VoiceCommand
import zhb.company.smart_home.domain.wall.VoiceCommands

/** What the voice control is doing, for the wall to show. */
sealed interface VoiceState {
    data object Idle : VoiceState

    /** Listening; [heard] is what has been recognized so far. */
    data class Listening(val heard: String = "") : VoiceState

    /** Done: [heard] was understood as [command], or not understood (null). */
    data class Done(val heard: String, val command: VoiceCommand?) : VoiceState

    data class Failed(val reason: Reason) : VoiceState

    enum class Reason { NO_SPEECH, NETWORK, UNAVAILABLE, NO_PERMISSION, BUSY }
}

/**
 * Voice commands for the wall radio, one sentence per [listen]: Android's speech recognizer
 * (on this tablet Google's, language sr-RS; on-device when it has the language pack, else online) turns
 * it into text, [VoiceCommands] into a command, and the command goes to [radio]. The radio is
 * turned down while listening. All calls on the main thread.
 */
class VoiceControl(private val context: Context, private val radio: RadioPlayer) {
    private val _state = MutableStateFlow<VoiceState>(VoiceState.Idle)
    val state: StateFlow<VoiceState> = _state.asStateFlow()

    private val handler = Handler(Looper.getMainLooper())
    private val toIdle = Runnable { _state.value = VoiceState.Idle }
    private var recognizer: SpeechRecognizer? = null

    /** The current attempt asked for on-device recognition (tried first, see [listen]). */
    private var offlineAttempt = false

    /** Nothing was heard yet in the current attempt (an early failure can be retried online). */
    private var heardSomething = false

    val isAvailable: Boolean get() = SpeechRecognizer.isRecognitionAvailable(context)

    fun listen() {
        handler.removeCallbacks(toIdle)
        if (!isAvailable) return finish(VoiceState.Failed(VoiceState.Reason.UNAVAILABLE))
        val r = recognizer ?: SpeechRecognizer.createSpeechRecognizer(context).also {
            it.setRecognitionListener(listener)
            recognizer = it
        }
        radio.duck(true)
        _state.value = VoiceState.Listening()
        start(r, offline = true)
    }

    /**
     * On-device first (nothing leaves the tablet); without an offline language pack the
     * recognizer fails at once, and the same request goes online.
     */
    private fun start(r: SpeechRecognizer, offline: Boolean) {
        offlineAttempt = offline
        heardSomething = false
        r.startListening(
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, LANGUAGE)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, LANGUAGE)
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
                .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, offline)
                .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName),
        )
    }

    fun cancel() {
        recognizer?.cancel()
        finish(VoiceState.Idle)
    }

    /** The microphone permission was refused. */
    fun permissionDenied() = finish(VoiceState.Failed(VoiceState.Reason.NO_PERMISSION))

    fun release() {
        recognizer?.destroy()
        recognizer = null
        radio.duck(false)
    }

    private fun finish(state: VoiceState) {
        radio.duck(false)
        _state.value = state
        handler.removeCallbacks(toIdle)
        if (state != VoiceState.Idle) handler.postDelayed(toIdle, SHOW_RESULT_MS)
    }

    private fun execute(command: VoiceCommand) {
        when (command) {
            is VoiceCommand.PlayStation -> RadioStations.byId(command.stationId)?.let(radio::play)
            VoiceCommand.Resume -> radio.resume()
            VoiceCommand.Pause -> radio.pause()
            VoiceCommand.NextStation -> radio.next()
            is VoiceCommand.ChangeVolume -> radio.changeVolume(command.steps)
            is VoiceCommand.SetVolume -> radio.setVolume(command.level)
        }
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) = Unit
        override fun onBeginningOfSpeech() {
            heardSomething = true
        }
        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit

        override fun onPartialResults(partialResults: Bundle?) {
            val heard = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
            if (heard.isNotBlank() && _state.value is VoiceState.Listening) _state.value = VoiceState.Listening(heard)
        }

        override fun onResults(results: Bundle?) {
            val all = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
            val command = VoiceCommands.parse(all)
            runCatching { android.util.Log.i("VoiceControl", "heard=$all command=$command") }
            // Back to full volume first, so a volume command is not undone by the ducking.
            radio.duck(false)
            command?.let(::execute)
            finish(VoiceState.Done(all.firstOrNull().orEmpty(), command))
        }

        override fun onError(error: Int) {
            runCatching { android.util.Log.w("VoiceControl", "recognizer error $error (offline=$offlineAttempt)") }
            val r = recognizer
            if (offlineAttempt && !heardSomething && r != null && error != SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                start(r, offline = false)
                return
            }
            finish(
                VoiceState.Failed(
                    when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> VoiceState.Reason.NO_SPEECH
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER -> VoiceState.Reason.NETWORK
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> VoiceState.Reason.NO_PERMISSION
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> VoiceState.Reason.BUSY
                        else -> VoiceState.Reason.UNAVAILABLE
                    },
                ),
            )
        }
    }

    private companion object {
        const val LANGUAGE = "sr-RS"
        const val SHOW_RESULT_MS = 4_000L
    }
}
