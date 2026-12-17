package zhb.company.smart_home.di

import androidx.core.app.NotificationManagerCompat
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.koin.core.qualifier.named
import org.koin.dsl.module
import zhb.company.smart_home.data.gate.tmt.TmtGates
import zhb.company.smart_home.ui.ThemeStateHolder
import zhb.company.smart_home.ui.auth.AuthViewModel
import zhb.company.smart_home.ui.garden.GardenViewModel
import zhb.company.smart_home.ui.door.DoorViewModel
import zhb.company.smart_home.ui.gate.GatesViewModel
import zhb.company.smart_home.ui.garden.IrrigationPlanViewModel
import zhb.company.smart_home.ui.garden.LightSchedulesViewModel
import zhb.company.smart_home.ui.heating.HeatingViewModel
import zhb.company.smart_home.ui.heating.PipeCalibrationViewModel
import zhb.company.smart_home.ui.heating.PipeSensorsViewModel
import zhb.company.smart_home.ui.history.HistoryViewModel
import zhb.company.smart_home.ui.home.HomeViewModel
import zhb.company.smart_home.ui.house.HouseViewModel
import zhb.company.smart_home.ui.mqttconnect.MqttConnectViewModel
import zhb.company.smart_home.ui.notifications.NotificationsViewModel
import zhb.company.smart_home.ui.reports.ReportDetailViewModel
import zhb.company.smart_home.ui.reports.ReportsViewModel
import zhb.company.smart_home.ui.settings.ConnectionsViewModel
import zhb.company.smart_home.ui.settings.SettingsViewModel
import zhb.company.smart_home.ui.solar.SolarViewModel
import zhb.company.smart_home.ui.system.NodeDetailViewModel
import zhb.company.smart_home.ui.system.RpiStatusViewModel
import zhb.company.smart_home.ui.wall.WallViewModel
import zhb.company.smart_home.data.local.AppPreferences

val viewModelModule = module {
    viewModel {
        val koin = getKoin()
        // After a sign-in or a resumed session: the gate certificates for this user, in the background.
        AuthViewModel(get(), onSignedIn = { koin.get<CoroutineScope>(named(APP_SCOPE)).launch { koin.get<TmtGates>().refresh() } })
    }
    viewModel { MqttConnectViewModel(get(), get()) }
    viewModel { HomeViewModel(get(), get(), get(), get(), get(), get(), get(), get()) }
    viewModel { GardenViewModel(get(), get(), get(), get()) }
    viewModel { IrrigationPlanViewModel(get(), get()) }
    viewModel { LightSchedulesViewModel(get(), get(), get()) }
    viewModel { HeatingViewModel(get(), get(), get()) }
    viewModel { PipeSensorsViewModel(get(), get()) }
    viewModel { PipeCalibrationViewModel(get()) }
    viewModel { HouseViewModel(get(), get(), lastAc = get<AppPreferences>()) }
    viewModel { DoorViewModel(get(), get()) }
    viewModel { GatesViewModel(get()) }
    viewModel { SolarViewModel(get()) }
    viewModel { SettingsViewModel(get(), get(), get(), get(), get(), get(), get()) }
    viewModel { ConnectionsViewModel(get()) }
    viewModel { params -> NodeDetailViewModel(params.get(), get()) }
    viewModel { RpiStatusViewModel(get(), get()) }
    viewModel { ThemeStateHolder(get()) }
    viewModel { ReportsViewModel(get()) }
    viewModel { HistoryViewModel(get()) }
    viewModel { NotificationsViewModel(get(), NotificationManagerCompat.from(androidContext())) }
    viewModel { params -> ReportDetailViewModel(params.get(), get()) }
    viewModel {
        WallViewModel(
            mqtt = get(), node1 = get(), node2 = get(), node5 = get(), node6 = get(),
            weather = get(), reporter = get(), wallMode = get(), solar = get(), history = get(),
        )
    }
}
