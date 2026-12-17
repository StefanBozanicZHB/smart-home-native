package zhb.company.smart_home.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import zhb.company.smart_home.data.door.DoorPhoneKey
import zhb.company.smart_home.data.door.Node3Repository
import zhb.company.smart_home.data.gate.tmt.TmtGates
import zhb.company.smart_home.data.local.AppPreferences
import zhb.company.smart_home.data.node.CommandOutcome
import zhb.company.smart_home.data.mqtt.SmartHomeRepository
import zhb.company.smart_home.data.repository.AuthRepository
import zhb.company.smart_home.data.notifications.QuietHours
import zhb.company.smart_home.data.wall.WallMode

/**
 * App settings on the System tab: theme, notifications, quiet hours, sign-out, the phone as the front
 * door key. Applied right away.
 */
class SettingsViewModel(
    private val preferences: AppPreferences,
    private val auth: AuthRepository,
    private val mqtt: SmartHomeRepository,
    private val wallMode: WallMode,
    private val doorKey: DoorPhoneKey,
    private val node3: Node3Repository,
    private val tmtGates: TmtGates,
) : ViewModel() {

    val doorKeyPaired: StateFlow<Boolean> = doorKey.isPaired
    val doorKeyPairing: StateFlow<DoorPhoneKey.Pairing> = doorKey.pairing

    /** Why Node 3 did not open its pairing window (the button inside still works), null if it did. */
    private val _doorKeyNodeIssue = MutableStateFlow<String?>(null)
    val doorKeyNodeIssue: StateFlow<String?> = _doorKeyNodeIssue.asStateFlow()

    /** Pairing on both sides: a new key on the phone, and the pairing window on Node 3 over MQTT. */
    fun startPhonePairing(name: String) {
        doorKey.startPairing(name)
        _doorKeyNodeIssue.value = null
        viewModelScope.launch {
            val seconds = (DoorPhoneKey.PAIRING_WINDOW_MS / 1000).toInt()
            _doorKeyNodeIssue.value = when (val r = node3.allowPhonePairing(seconds)) {
                is CommandOutcome.Accepted -> null
                is CommandOutcome.Rejected -> r.error
                CommandOutcome.Timeout -> "nema odgovora"
                CommandOutcome.NotConnected -> "nema veze sa kućom"
            }
        }
        viewModelScope.launch {
            delay(DoorPhoneKey.PAIRING_WINDOW_MS)
            if (doorKey.pairing.value is DoorPhoneKey.Pairing.Waiting) doorKey.cancelPairing()
        }
    }

    fun cancelPhonePairing() = doorKey.cancelPairing()

    /** The name this phone was paired with, null if it never was. */
    fun doorKeyName(): String? = doorKey.pairedName()

    /** Forgets the key on this phone and asks Node 3 to remove it (best effort: without the key it is useless). */
    fun removePhoneKey() {
        val id = doorKey.phoneIdHex()
        doorKey.forget()
        if (id != null) viewModelScope.launch { node3.removePhone(id) }
    }

    /** Forgets the saved session and closes the broker connection, then calls [onDone]. */
    fun signOut(onDone: () -> Unit) {
        viewModelScope.launch {
            auth.signOut()
            tmtGates.clear() // the gate certificates leave the phone with the session
            mqtt.disconnect()
            onDone()
        }
    }

    val state: StateFlow<SettingsState> = combine(
        preferences.isDarkTheme,
        preferences.notificationsEnabled,
        preferences.wallMode,
    ) { darkTheme, notifications, wall ->
        SettingsState(darkTheme = darkTheme, notifications = notifications, wallMode = wall)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SettingsState())

    val quietHours: StateFlow<QuietHours?> = preferences.quietHours
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun onIntent(intent: SettingsIntent) {
        when (intent) {
            is SettingsIntent.ToggleDarkTheme -> viewModelScope.launch { preferences.setDarkTheme(intent.enabled) }
            is SettingsIntent.ToggleNotifications -> viewModelScope.launch { preferences.setNotificationsEnabled(intent.enabled) }
            is SettingsIntent.ToggleWallMode -> viewModelScope.launch { wallMode.setEnabled(intent.enabled) }
            is SettingsIntent.SetQuietHours -> viewModelScope.launch {
                runCatching { preferences.setQuietHours(intent.enabled, intent.start, intent.end) }
            }
        }
    }
}
