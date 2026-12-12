package zhb.company.smart_home.data.wall

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import zhb.company.smart_home.R
import zhb.company.smart_home.domain.wall.RtsHeadlines

/** What the news reader is doing, for the radio panel. */
sealed interface NewsState {
    data object Idle : NewsState
    data object Loading : NewsState

    /** Reading headline [index] (0-based) of [count]: [headline]. */
    data class Reading(val index: Int, val count: Int, val headline: String) : NewsState

    data class Failed(val reason: Reason) : NewsState

    enum class Reason { NO_VOICE, NO_NEWS, NETWORK }
}

/**
 * Reads the top RTS headlines aloud on the wall tablet: fetches them ([RtsHeadlines]), pauses the
 * radio, speaks them with Google's text-to-speech in Serbian (the tablet's default engine, Pico, has
 * no Serbian), then resumes the radio if it was playing. [toggle] starts it, or stops it while
 * reading. Calls on the main thread.
 */
class NewsReader(
    private val context: Context,
    private val httpClient: HttpClient,
    private val radio: RadioPlayer,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow<NewsState>(NewsState.Idle)
    val state: StateFlow<NewsState> = _state.asStateFlow()

    private val main = Handler(Looper.getMainLooper())
    private val toIdle = Runnable { _state.value = NewsState.Idle }
    private var tts: TextToSpeech? = null
    private var ttsReady: Boolean? = null
    private var headlines: List<String> = emptyList()
    private var resumeRadio = false
    private var run = 0

    val isActive: Boolean get() = _state.value is NewsState.Loading || _state.value is NewsState.Reading

    fun toggle() = if (isActive) stop() else start()

    fun start() {
        main.removeCallbacks(toIdle)
        val id = ++run
        _state.value = NewsState.Loading
        scope.launch {
            val list = fetch()
            withContext(Dispatchers.Main) {
                if (id != run) return@withContext // stopped meanwhile
                when {
                    list == null -> fail(NewsState.Reason.NETWORK)
                    list.isEmpty() -> fail(NewsState.Reason.NO_NEWS)
                    else -> {
                        headlines = list
                        withVoice { ok -> if (id == run) if (ok) speakAll() else fail(NewsState.Reason.NO_VOICE) }
                    }
                }
            }
        }
    }

    fun stop() {
        run++
        tts?.stop()
        finish(NewsState.Idle)
    }

    fun release() {
        stop()
        tts?.shutdown()
        tts = null
        ttsReady = null
    }

    private suspend fun fetch(): List<String>? = runCatching {
        val response = httpClient.get(RtsHeadlines.URL) { header("User-Agent", "Mozilla/5.0 (Linux; Android 7.0)") }
        if (!response.status.isSuccess()) error("HTTP ${response.status.value}")
        RtsHeadlines.parse(response.bodyAsText())
    }.onFailure { runCatching { android.util.Log.w("NewsReader", "RTS: ${it.javaClass.simpleName}: ${it.message}") } }.getOrNull()

    /** Starts Google's engine once and checks that it has Serbian; [then] gets the answer. */
    private fun withVoice(then: (Boolean) -> Unit) {
        ttsReady?.let { return then(it) }
        var engine: TextToSpeech? = null
        engine = TextToSpeech(context, { status ->
            val t = engine
            val ok = status == TextToSpeech.SUCCESS && t != null && t.setLanguage(SERBIAN) >= TextToSpeech.LANG_AVAILABLE
            runCatching { android.util.Log.i("NewsReader", "TTS status=$status serbian=${t?.isLanguageAvailable(SERBIAN)}") }
            if (ok) t!!.setOnUtteranceProgressListener(progress)
            ttsReady = ok
            main.post { then(ok) }
        }, GOOGLE_TTS)
        tts = engine
    }

    private fun speakAll() {
        val t = tts ?: return fail(NewsState.Reason.NO_VOICE)
        resumeRadio = radio.state.value.playing
        if (resumeRadio) radio.pause()
        t.setSpeechRate(0.95f)
        t.speak(context.getString(R.string.news_intro), TextToSpeech.QUEUE_FLUSH, Bundle(), "intro")
        headlines.forEachIndexed { i, h ->
            t.playSilentUtterance(PAUSE_MS, TextToSpeech.QUEUE_ADD, "pause-$i")
            t.speak(h, TextToSpeech.QUEUE_ADD, Bundle(), "h-$i")
        }
        _state.value = NewsState.Reading(0, headlines.size, headlines.first())
    }

    private val progress = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String) {
            val i = utteranceId.removePrefix("h-").toIntOrNull() ?: return
            if (!utteranceId.startsWith("h-")) return
            main.post { if (isActive) _state.value = NewsState.Reading(i, headlines.size, headlines.getOrElse(i) { "" }) }
        }

        override fun onDone(utteranceId: String) {
            if (utteranceId == "h-${headlines.lastIndex}") main.post { finish(NewsState.Idle) }
        }

        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String) {
            main.post { fail(NewsState.Reason.NO_VOICE) }
        }
    }

    private fun fail(reason: NewsState.Reason) {
        finish(NewsState.Failed(reason))
        main.postDelayed(toIdle, SHOW_ERROR_MS)
    }

    private fun finish(state: NewsState) {
        if (resumeRadio) {
            resumeRadio = false
            radio.resume()
        }
        _state.value = state
    }

    private companion object {
        val SERBIAN: Locale = Locale("sr", "RS")
        const val GOOGLE_TTS = "com.google.android.tts"
        const val PAUSE_MS = 700L
        const val SHOW_ERROR_MS = 6_000L
    }
}
