package zhb.company.smart_home.ui.system

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import zhb.company.smart_home.data.mqtt.MqttConnectionState
import zhb.company.smart_home.data.mqtt.SmartHomeRepository
import zhb.company.smart_home.data.remote.RtdbError
import zhb.company.smart_home.data.rpi.RpiStatusRepository
import zhb.company.smart_home.domain.rpi.RpiAssessment
import zhb.company.smart_home.domain.rpi.RpiSnapshot

/** What the RPi card and screen show: the chosen document, its problems and the time they were judged at. */
data class RpiUiState(
    val snapshot: RpiSnapshot? = null,
    val assessment: RpiAssessment? = null,
    val nowMs: Long = 0,
    val cloudError: RtdbError? = null,
)

/** RPi health for the system screen's card and the RPi screen. */
class RpiStatusViewModel(
    private val repository: RpiStatusRepository,
    mqtt: SmartHomeRepository,
    private val clock: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    // Ages ("pre 2 min") and staleness move on between documents.
    private val ticks = flow {
        while (true) {
            emit(clock())
            delay(TICK_MS)
        }
    }

    val state: StateFlow<RpiUiState> = combine(repository.live, repository.cloud, repository.cloudError, mqtt.connectionState, ticks) { live, cloud, error, conn, now ->
        val snapshot = RpiSnapshot.choose(live, cloud, conn is MqttConnectionState.Connected, now)
        RpiUiState(snapshot, snapshot?.assess(now), now, error)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), RpiUiState(nowMs = clock()))

    /** Reads the Firebase copy if the live document is not enough (the repository caches it). */
    fun refresh() {
        viewModelScope.launch { repository.refreshCloud() }
    }

    companion object {
        const val TICK_MS = 5_000L
    }
}

/** Keeps the Firebase copy current while the screen is visible. */
@Composable
fun RpiAutoRefresh(viewModel: RpiStatusViewModel) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(viewModel) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                viewModel.refresh()
                delay(RpiStatusRepository.CLOUD_CACHE_MS)
            }
        }
    }
}
