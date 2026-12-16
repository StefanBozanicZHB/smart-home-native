package zhb.company.smart_home.data.wall

import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import zhb.company.smart_home.domain.wall.VoiceCommand

/** One internet radio station: its stream (HTTPS, checked to play on Android 7). */
data class RadioStation(val id: String, val name: String, val url: String)

object RadioStations {
    /**
     * Stream addresses from the radio-browser.info directory and the stations' own servers, each
     * checked to answer with audio over HTTPS with a chain Android 7 trusts: Naxi, TDI and Hit FM
     * (Sectigo, USERTrust root), Play and Radio S1 (Let's Encrypt, ISRG Root X1 from
     * network_security_config), Radio Swiss Classic (GoDaddy G2 root). All MP3 128 kbps except
     * Radio S1 (AAC+ 64 kbps). Swiss Classic: classical music only, no ads, little talk.
     */
    val ALL = listOf(
        RadioStation("naxi", "Naxi", "https://naxi128ssl.streaming.rs:9152/;"),
        RadioStation("play", "Play", "https://stream.playradio.rs:8443/play.mp3"),
        RadioStation("radios", "Radio S", "https://stream.radios.rs:9000/;"),
        RadioStation("tdi", "TDI", "https://streaming.tdiradio.com/tdiradio.mp3"),
        RadioStation("hitfm", "Hit FM", "https://streaming.hitfm.rs/hit.mp3"),
        // This path redirects HTTPS → HTTPS (to a streaming node); the usual /m/rsc_de/mp3_128
        // redirects to plain HTTP, which the player and the network security config refuse.
        RadioStation("swissclassic", "Klasika", "https://stream.srg-ssr.ch/srgssr/rsc_de/mp3/128"),
    )

    fun byId(id: String?): RadioStation? = ALL.firstOrNull { it.id == id }
}

data class RadioState(
    /** The chosen station (stays chosen while paused). */
    val station: RadioStation? = null,
    /** The user wants it to play (false = paused or never started). */
    val playing: Boolean = false,
    /** Connecting or waiting for data. */
    val buffering: Boolean = false,
    /** The last attempt failed; it is retried while [playing]. */
    val failed: Boolean = false,
    /** Song or show from the stream's ICY metadata, when the station sends it. */
    val title: String? = null,
    val volume: Int = 0,
    val maxVolume: Int = 15,
)

/**
 * Internet radio on the wall tablet. One ExoPlayer for the app, created on first use; all calls
 * on the main thread. A live stream is not paused but stopped (resuming later would replay old
 * buffered audio), and played again from now. Dropped streams are retried every [RETRY_MS].
 * The volume is the device's media volume, so it also controls a Bluetooth speaker.
 */
class RadioPlayer(private val context: Context) {
    private val _state = MutableStateFlow(RadioState())
    val state: StateFlow<RadioState> = _state.asStateFlow()

    private val audio = context.getSystemService(AudioManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val retry = Runnable { if (_state.value.playing) start() }
    private var player: ExoPlayer? = null

    init {
        refreshVolume()
    }

    fun play(station: RadioStation) {
        _state.update { it.copy(station = station, playing = true, title = null, failed = false) }
        start()
    }

    /** Plays the chosen station again, or the first one. */
    fun resume() = play(_state.value.station ?: RadioStations.ALL.first())

    fun pause() {
        handler.removeCallbacks(retry)
        player?.stop()
        _state.update { it.copy(playing = false, buffering = false, failed = false, title = null) }
    }

    /** Pause and free the player (wall mode turned off). */
    fun release() {
        pause()
        player?.release()
        player = null
    }

    /** Runs a voice or remote command; false for a station that is not in the list. */
    fun execute(command: VoiceCommand): Boolean {
        when (command) {
            is VoiceCommand.PlayStation -> play(RadioStations.byId(command.stationId) ?: return false)
            VoiceCommand.Resume -> resume()
            VoiceCommand.Pause -> pause()
            VoiceCommand.NextStation -> next()
            is VoiceCommand.ChangeVolume -> changeVolume(command.steps)
            is VoiceCommand.SetVolume -> setVolume(command.level)
            VoiceCommand.News, is VoiceCommand.Light, is VoiceCommand.LightColor, VoiceCommand.LightEffect, is VoiceCommand.Ac, is VoiceCommand.Gate -> return false // handled by WallActions
        }
        return true
    }

    /** The next station in the list (from the chosen one), playing. */
    fun next() {
        val all = RadioStations.ALL
        val i = all.indexOf(_state.value.station)
        play(all[(i + 1).mod(all.size)])
    }

    /** Quiet while the voice command is being listened to; back to normal afterwards. */
    fun duck(on: Boolean) {
        player?.volume = if (on) DUCK_VOLUME else 1f
    }

    fun setVolume(level: Int) {
        val a = audio ?: return
        a.setStreamVolume(AudioManager.STREAM_MUSIC, level.coerceIn(0, a.getStreamMaxVolume(AudioManager.STREAM_MUSIC)), 0)
        refreshVolume()
    }

    fun changeVolume(steps: Int) {
        val a = audio ?: return
        setVolume(a.getStreamVolume(AudioManager.STREAM_MUSIC) + steps)
    }

    fun volumeUp() = adjust(AudioManager.ADJUST_RAISE)

    fun volumeDown() = adjust(AudioManager.ADJUST_LOWER)

    /** The volume may have been changed with the tablet's buttons. */
    fun refreshVolume() {
        val a = audio ?: return
        _state.update { it.copy(volume = a.getStreamVolume(AudioManager.STREAM_MUSIC), maxVolume = a.getStreamMaxVolume(AudioManager.STREAM_MUSIC)) }
    }

    private fun adjust(direction: Int) {
        audio?.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, 0)
        refreshVolume()
    }

    private fun start() {
        handler.removeCallbacks(retry)
        val station = _state.value.station ?: return
        val p = player ?: create().also { player = it }
        p.setMediaItem(MediaItem.fromUri(station.url))
        p.prepare()
        p.playWhenReady = true
    }

    private fun create(): ExoPlayer = ExoPlayer.Builder(context).build().apply {
        // Takes audio focus like any music app (pauses for a call, gives way to another player).
        setAudioAttributes(
            AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
            /* handleAudioFocus = */ true,
        )
        addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                _state.update { it.copy(buffering = state == Player.STATE_BUFFERING, failed = if (state == Player.STATE_READY) false else it.failed) }
            }

            override fun onPlayerError(error: PlaybackException) {
                runCatching { android.util.Log.w("RadioPlayer", "${_state.value.station?.id}: ${error.errorCodeName}") }
                _state.update { it.copy(failed = true, buffering = false) }
                if (_state.value.playing) handler.postDelayed(retry, RETRY_MS)
            }

            override fun onMediaMetadataChanged(metadata: MediaMetadata) {
                val title = metadata.title?.toString()?.trim()?.takeIf { it.isNotEmpty() && it != "-" }
                _state.update { it.copy(title = title) }
            }
        })
    }

    private companion object {
        const val RETRY_MS = 5_000L
        const val DUCK_VOLUME = 0.15f
    }
}
