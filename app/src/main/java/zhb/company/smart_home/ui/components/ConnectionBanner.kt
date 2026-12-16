package zhb.company.smart_home.ui.components

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import zhb.company.smart_home.R
import zhb.company.smart_home.data.mqtt.MqttConnectionState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.StateFlow

/**
 * Says on every screen that the broker connection is down, so the last known values are not taken
 * for current ones. Nothing is shown while connected, nor for a drop shorter than [GRACE_MS]: the
 * app disconnects in the background and is back a moment after it is opened.
 * The state is collected here, so that reconnect attempts recompose only the banner.
 */
@Composable
fun ConnectionBanner(state: StateFlow<MqttConnectionState>, modifier: Modifier = Modifier) {
    val connection by state.collectAsStateWithLifecycle()
    val down = connection !is MqttConnectionState.Connected
    var lasting by remember { mutableStateOf(false) }
    LaunchedEffect(down) {
        if (down) delay(GRACE_MS)
        lasting = down
    }
    Appearing(connection.takeIf { down && lasting }) { shown ->
        val attempt = (shown as? MqttConnectionState.Reconnecting)?.attempt ?: 0
        // Only a session that was connected before reconnects by itself.
        val reconnecting = shown is MqttConnectionState.Reconnecting || shown is MqttConnectionState.Disconnected || shown is MqttConnectionState.Paused
        AlertBanner(
            Icons.Outlined.CloudOff,
            stringResource(if (reconnecting) R.string.connection_reconnecting else R.string.connection_none),
            if (reconnecting) Tone.WARNING else Tone.DANGER,
            modifier = modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
            detail = if (attempt > 1) stringResource(R.string.connection_attempt, attempt) else stringResource(R.string.connection_old_data),
        )
    }
}

private const val GRACE_MS = 1_500L
