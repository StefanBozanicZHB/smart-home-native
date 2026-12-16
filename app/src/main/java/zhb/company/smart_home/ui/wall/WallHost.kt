package zhb.company.smart_home.ui.wall

import android.app.Activity
import android.content.pm.ActivityInfo
import android.os.Build
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.LongState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import java.time.LocalTime
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import org.koin.compose.koinInject
import zhb.company.smart_home.data.mqtt.SmartHomeRepository
import zhb.company.smart_home.data.wall.RadioPlayer
import zhb.company.smart_home.data.wall.VoiceControl
import zhb.company.smart_home.data.wall.TabletReporter
import zhb.company.smart_home.ui.navigation.Destination
import zhb.company.smart_home.ui.navigation.SmartHomeNavGraph

/** Back to the wall after this long without a touch on the normal screens. */
private const val BACK_TO_WALL_MS = 2 * 60_000L

/** A touch brightens the night screen for this long. */
private const val NIGHT_WAKE_MS = 30_000L

/** Night (dimmed screen) from [NIGHT_START] to [NIGHT_END] o'clock. */
private const val NIGHT_START = 23
private const val NIGHT_END = 6

/** Window brightness at night (0..1); the clock stays readable. */
private const val NIGHT_BRIGHTNESS = 0.05f

/**
 * The app in wall mode: the wall screen, or the normal screens for a while after the settings icon
 * is tapped. Keeps the window landscape, full screen and always on. [lastTouchMs] is updated by the
 * activity on every touch.
 */
@Composable
fun WallHost(activity: Activity, darkTheme: Boolean, lastTouchMs: LongState) {
    val repository: SmartHomeRepository = koinInject()
    val reporter: TabletReporter = koinInject()
    val radio: RadioPlayer = koinInject()
    val voice: VoiceControl = koinInject()
    val news: zhb.company.smart_home.data.wall.NewsReader = koinInject()
    var showApp by rememberSaveable { mutableStateOf(false) }
    var night by remember { mutableStateOf(false) }

    // Decided outside composition: a touch (every one) or the clock (every 5 s) re-checks whether the
    // normal screens go back to the wall and whether the screen is in its night look. The host itself
    // recomposes only when one of the two actually changes.
    LaunchedEffect(Unit) {
        snapshotFlow { lastTouchMs.longValue }.collectLatest { touch ->
            while (true) {
                val now = System.currentTimeMillis()
                if (showApp && now - touch > BACK_TO_WALL_MS) showApp = false
                val hour = LocalTime.now().hour
                night = !showApp && (hour >= NIGHT_START || hour < NIGHT_END) && now - touch > NIGHT_WAKE_MS
                delay(5_000)
            }
        }
    }
    // The system takes full screen away now and then (the tablet starts behind the lock screen, SystemUI
    // restarts) and its bars would then stay over the clock and the settings icon: hide them again.
    LaunchedEffect(Unit) {
        val window = activity.window
        while (true) {
            delay(5_000)
            val insets = ViewCompat.getRootWindowInsets(window.decorView) ?: continue
            // Asked one by one: isVisible of several types is true only when all of them are shown.
            val shown = insets.isVisible(WindowInsetsCompat.Type.statusBars()) || insets.isVisible(WindowInsetsCompat.Type.navigationBars())
            if (shown) WindowCompat.getInsetsController(window, window.decorView).hide(WindowInsetsCompat.Type.systemBars())
        }
    }
    SideEffect(night) { reporter.night.value = night }

    DisposableEffect(Unit) {
        val window = activity.window
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // Over the lock screen: after SystemUI restarts (it hangs and is restarted now and then on this
        // tablet) the lock screen comes back on top, and behind it the screen would time out.
        showOverLockScreen(activity, true)
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            showOverLockScreen(activity, false)
            voice.release()
            news.release()
            radio.release() // the radio belongs to the wall: off with it
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            controller.show(WindowInsetsCompat.Type.systemBars())
            window.attributes = window.attributes.apply { screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE }
        }
    }
    SideEffect(night) {
        activity.window.attributes = activity.window.attributes.apply {
            screenBrightness = if (night) NIGHT_BRIGHTNESS else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        }
    }

    if (showApp) {
        SmartHomeNavGraph(startDestination = if (repository.hasSession) Destination.Home.route else Destination.Auth.route)
    } else {
        WallScreen(darkTheme = darkTheme, night = night, onOpenApp = { showApp = true })
    }
}

@Suppress("DEPRECATION") // the window flags are the way on Android 7-8.0
private fun showOverLockScreen(activity: Activity, on: Boolean) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
        activity.setShowWhenLocked(on)
        activity.setTurnScreenOn(on)
    } else {
        val flags = WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
            WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD
        if (on) activity.window.addFlags(flags) else activity.window.clearFlags(flags)
    }
}
