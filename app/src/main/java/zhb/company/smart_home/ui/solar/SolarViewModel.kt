package zhb.company.smart_home.ui.solar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import zhb.company.smart_home.data.solar.SolarRepository
import zhb.company.smart_home.data.solar.SolarSample
import zhb.company.smart_home.domain.solar.SolarInfo
import zhb.company.smart_home.domain.solar.SolarState

data class SolarUiState(
    /** null until the bridge's first reading arrives. */
    val state: SolarState? = null,
    val info: SolarInfo? = null,
    /** null until the bridge's retained status arrives. */
    val bridgeOnline: Boolean? = null,
    val samples: List<SolarSample> = emptyList(),
)

/** The solar plant tab: everything `das-solar` publishes, read only. */
class SolarViewModel(repository: SolarRepository) : ViewModel() {
    val state: StateFlow<SolarUiState> =
        combine(repository.state, repository.info, repository.bridgeOnline, repository.samples) { s, info, bridge, samples ->
            SolarUiState(s, info, bridge, samples)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SolarUiState())
}
