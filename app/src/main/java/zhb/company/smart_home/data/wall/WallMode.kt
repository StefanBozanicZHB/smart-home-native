package zhb.company.smart_home.data.wall

import android.content.Context
import android.os.PowerManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import zhb.company.smart_home.data.local.AppPreferences
import zhb.company.smart_home.data.mqtt.MqttConnectionState
import zhb.company.smart_home.data.mqtt.SmartHomeRepository
import zhb.company.smart_home.data.remote.FirebaseAuthApi
import zhb.company.smart_home.data.repository.AuthRepository

/** Why the wall has no connection to the house, shown on the wall instead of the sign-in form. */
enum class WallProblem {
    /** No saved session on this device: sign in once from the normal screens. */
    NOT_SIGNED_IN,

    /** Firebase could not be reached (sign-in or broker config). */
    NO_NETWORK,

    /** Signed in, but no broker answered. */
    NO_BROKER,
}

/**
 * The wall display mode of this device ([AppPreferences.wallMode]). While it is on:
 * - a broker on the home network is tried first and the connection carries the tablet's Last Will;
 * - the session is resumed from the saved token without asking anything, and kept connected;
 * - [TabletReporter] publishes the tablet's state; [WeatherRepository] keeps the forecast fresh.
 * [isOn] is also read synchronously (crash handler, boot receiver path).
 */
class WallMode(
    private val context: Context,
    private val preferences: AppPreferences,
    private val mqtt: SmartHomeRepository,
    private val auth: AuthRepository,
    private val reporter: TabletReporter,
    private val weather: WeatherRepository,
    private val scope: CoroutineScope,
) {
    /** Null until the preference is read at start. */
    private val _enabled = MutableStateFlow<Boolean?>(null)
    val enabled: StateFlow<Boolean?> = _enabled.asStateFlow()

    @Volatile
    var isOn: Boolean = false
        private set

    private val _problem = MutableStateFlow<WallProblem?>(null)
    val problem: StateFlow<WallProblem?> = _problem.asStateFlow()

    private var job: Job? = null
    private var screenLock: PowerManager.WakeLock? = null
    private var hiddenSinceMs: Long? = null

    fun start() {
        scope.launch {
            preferences.wallMode.distinctUntilChanged().collect { on -> apply(on) }
        }
    }

    suspend fun setEnabled(on: Boolean) {
        if (!on && isOn) reporter.publishOffline()
        preferences.setWallMode(on)
    }

    private fun apply(on: Boolean) {
        val wasOn = isOn
        isOn = on
        _enabled.value = on
        mqtt.preferLanBroker = on
        mqtt.will = if (on) TabletReporter.WILL else null
        reporter.setActive(on)
        holdScreen(on)
        job?.cancel()
        job = null
        if (on) job = scope.launch { keepConnected() }
        // An open connection was made without (or with) the will: replace it.
        if (on != wasOn && mqtt.connectionState.value is MqttConnectionState.Connected) mqtt.reconnect()
        if (!on) _problem.value = null
    }

    /**
     * Keeps the screen on for the whole process while the wall mode is on, in addition to the window
     * flag: the flag only works while the wall is the visible window.
     */
    @Suppress("DEPRECATION") // SCREEN_BRIGHT_WAKE_LOCK: deprecated for apps, still the way to hold the screen from a process
    private fun holdScreen(on: Boolean) {
        val pm = context.getSystemService(PowerManager::class.java) ?: return
        if (on) {
            if (screenLock?.isHeld == true) return
            screenLock = pm.newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP, "smarthome:wall")
                .apply { setReferenceCounted(false); acquire() }
        } else {
            screenLock?.takeIf { it.isHeld }?.release()
            screenLock = null
        }
    }

    /**
     * Brings the wall back when something else has covered it for [BACK_TO_FRONT_MS] (a system
     * dialog, the launcher after SystemUI restarted, another app left open).
     */
    private suspend fun bringBackIfHidden() = withContext(Dispatchers.Main) {
        val visible = ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        val now = System.currentTimeMillis()
        if (visible) {
            hiddenSinceMs = null
            return@withContext
        }
        val since = hiddenSinceMs ?: now.also { hiddenSinceMs = it }
        if (now - since >= BACK_TO_FRONT_MS) {
            hiddenSinceMs = null
            runCatching { context.startActivity(zhb.company.smart_home.ui.wall.WallRestart.launchIntent(context)) }
        }
    }

    /** Signs in from the saved session and connects whenever there is no session in this process. */
    private suspend fun kotlinx.coroutines.CoroutineScope.keepConnected() {
        while (isActive) {
            launch { weather.refreshIfDue() }
            bringBackIfHidden()
            when {
                !mqtt.hasSession -> connect()
                mqtt.connectionState.value is MqttConnectionState.Connected -> _problem.value = null
                // The first connect found no broker and does not retry by itself; this starts the
                // reconnect loop (growing pauses) that runs until a broker answers.
                mqtt.connectionState.value is MqttConnectionState.Failed -> mqtt.resume()
            }
            delay(CHECK_MS)
        }
    }

    private suspend fun connect() {
        val token = auth.idTokenResult().getOrElse { error ->
            _problem.value = if (error.message == FirebaseAuthApi.NETWORK_ERROR) WallProblem.NO_NETWORK
            else if (auth.hasSavedSession()) WallProblem.NO_NETWORK else WallProblem.NOT_SIGNED_IN
            return
        }
        mqtt.connect(token)
        _problem.value = when (mqtt.connectionState.value) {
            is MqttConnectionState.Connected -> null
            is MqttConnectionState.Failed -> if (mqtt.hasSession) WallProblem.NO_BROKER else WallProblem.NO_NETWORK
            else -> WallProblem.NO_BROKER
        }
    }

    private companion object {
        const val CHECK_MS = 60_000L
        const val BACK_TO_FRONT_MS = 10 * 60_000L
    }
}
