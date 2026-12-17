package zhb.company.smart_home.di

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.koin.android.ext.koin.androidContext
import org.koin.core.qualifier.named
import org.koin.dsl.module
import zhb.company.smart_home.data.heating.Node10Repository
import zhb.company.smart_home.data.heating.Node5Repository
import zhb.company.smart_home.data.local.AppPreferences
import zhb.company.smart_home.data.mqtt.ConnectionLifecycle
import zhb.company.smart_home.data.mqtt.HiveMqConnector
import zhb.company.smart_home.data.mqtt.MqttConnector
import zhb.company.smart_home.data.mqtt.SmartHomeRepository
import zhb.company.smart_home.data.notifications.NotificationInbox
import zhb.company.smart_home.widget.GateWidgetSync
import zhb.company.smart_home.widget.WidgetLiveSync
import zhb.company.smart_home.widget.WidgetStore
import zhb.company.smart_home.data.notifications.NotificationLog
import zhb.company.smart_home.data.notifications.PushNotifications
import zhb.company.smart_home.data.remote.FirebaseRtdbApi
import zhb.company.smart_home.data.door.DoorOpener
import zhb.company.smart_home.data.door.Node3Repository
import zhb.company.smart_home.data.mqtt.BrokerCache
import zhb.company.smart_home.data.mqtt.EncryptedBrokerCache
import zhb.company.smart_home.data.climate.AcRepository
import zhb.company.smart_home.data.gate.AndroidHomeNetwork
import zhb.company.smart_home.data.repository.AuthRepository
import zhb.company.smart_home.data.gate.GateControl
import zhb.company.smart_home.data.gate.GateRepository
import zhb.company.smart_home.data.gate.tmt.HiveMqTmtDirect
import zhb.company.smart_home.data.gate.tmt.TmtDirect
import zhb.company.smart_home.data.gate.tmt.RtdbTmtGateSource
import zhb.company.smart_home.data.gate.tmt.TmtGates
import zhb.company.smart_home.data.mqtt.OneShotCommand
import zhb.company.smart_home.data.mqtt.SavedBrokers
import zhb.company.smart_home.data.solar.SolarRepository
import zhb.company.smart_home.data.rpi.RpiStatusRepository
import zhb.company.smart_home.data.garden.Node1Repository
import zhb.company.smart_home.data.garden.Node2Repository
import zhb.company.smart_home.data.garden.Node6Repository
import zhb.company.smart_home.domain.GoodNightUseCase
import zhb.company.smart_home.data.wall.LedStrip
import zhb.company.smart_home.data.wall.RadioCommandServer
import zhb.company.smart_home.data.wall.RadioPlayer
import zhb.company.smart_home.data.wall.RadioRemote
import zhb.company.smart_home.data.wall.NewsReader
import zhb.company.smart_home.data.wall.VoiceControl
import zhb.company.smart_home.data.wall.WallAlerts
import zhb.company.smart_home.data.wall.WeatherAlerts
import zhb.company.smart_home.data.wall.WallActions
import zhb.company.smart_home.data.wall.TabletReporter
import zhb.company.smart_home.data.wall.WallMode
import zhb.company.smart_home.data.wall.WeatherRepository
import java.io.File

/** Process-wide scope for background work that outlives screens (reconnects, health checks). */
const val APP_SCOPE = "appScope"

val mqttModule = module {
    single(named(APP_SCOPE)) { CoroutineScope(SupervisorJob() + Dispatchers.Default) }
    single<MqttConnector> { HiveMqConnector() }
    single {
        SmartHomeRepository(
            configSource = get<FirebaseRtdbApi>(),
            connector = get(),
            scope = get(named(APP_SCOPE)),
            brokerCache = get(),
        )
    }
    single<BrokerCache> { EncryptedBrokerCache(get<AppPreferences>(), get()) }
    single {
        DoorOpener(
            mqtt = get(), node3 = get(), auth = get(), brokers = get(),
            configSource = get<FirebaseRtdbApi>(), connector = get(),
        )
    }
    single {
        val koin = getKoin()
        ConnectionLifecycle(repository = get(), scope = get(named(APP_SCOPE)), keepConnected = { koin.get<WallMode>().isOn })
    }
    // Created at start so it is listening before the first connect delivers retained messages.
    single(createdAtStart = true) {
        Node5Repository(
            mqtt = get(),
            scope = get(named(APP_SCOPE)),
        )
    }
    // Created at start so it is listening before the first connect delivers retained messages.
    single(createdAtStart = true) { Node1Repository(mqtt = get(), scope = get(named(APP_SCOPE))) }
    single(createdAtStart = true) { Node2Repository(mqtt = get(), scope = get(named(APP_SCOPE))) }
    single(createdAtStart = true) { Node3Repository(mqtt = get(), scope = get(named(APP_SCOPE))) }
    single(createdAtStart = true) { Node6Repository(mqtt = get(), scope = get(named(APP_SCOPE))) }
    // Upstairs air conditioners (Gree bridge on the RPi).
    single(createdAtStart = true) { AcRepository(mqtt = get()) }
    // Yard gates (TMT bridge on the RPi, through the TMT Chow cloud).
    single(createdAtStart = true) { GateRepository(mqtt = get()) }
    // Away from home the gates go straight through the TMT cloud with this phone's certificates.
    // After sign-in, from Firebase; kept encrypted, removed on sign-out.
    single { TmtGates(get<AppPreferences>(), get(), RtdbTmtGateSource(get()), get(named(APP_SCOPE))) }
    single<TmtDirect> { HiveMqTmtDirect() }
    single { SavedBrokers(auth = get(), cache = get(), configSource = get<FirebaseRtdbApi>()) }
    // Shorter connect timeout than the app's: a house that is not there should not hold the gate up.
    single { OneShotCommand(HiveMqConnector(timeoutSeconds = 3)) }
    single {
        GateControl(
            mqtt = get(), bridge = get(), tmtGates = get(), direct = get(), brokers = get<SavedBrokers>()::endpoints, oneShot = get(),
            network = AndroidHomeNetwork(androidContext()), scope = get(named(APP_SCOPE)),
            signedIn = get<AuthRepository>()::hasSavedSession,
        )
    }
    single(createdAtStart = true) { Node10Repository(mqtt = get()) }
    single(createdAtStart = true) { SolarRepository(mqtt = get()) }
    // RPi health from das-notifier; listens from the start for the retained document.
    single(createdAtStart = true) { RpiStatusRepository(mqtt = get(), reader = get()) }
    single { GoodNightUseCase(get(), get(), get()) }
    // Wall display (tablet on the wall).
    single { WeatherRepository(httpClient = get(), cacheFile = File(androidContext().filesDir, "forecast.json")) }
    single { RadioPlayer(androidContext()) }
    // Pop-ups on the wall; listens from the start so no live event is missed.
    single(createdAtStart = true) { WallAlerts(mqtt = get(), scope = get(named(APP_SCOPE))) }
    // Rain and frost pop-ups from the forecast.
    single(createdAtStart = true) { WeatherAlerts(weather = get(), node1 = get(), alerts = get(), scope = get(named(APP_SCOPE))) }
    single { NewsReader(androidContext(), httpClient = get(), radio = get(), scope = get(named(APP_SCOPE))) }
    single { LedStrip(androidContext()) }
    single { WallActions(radio = get(), news = get(), led = get(), ac = get(), gates = get(), scope = get(named(APP_SCOPE))) }
    single { VoiceControl(androidContext(), radio = get(), actions = get()) }
    // Radio commands over MQTT: the tablet answers them (wall mode only), phones send them.
    single(createdAtStart = true) { RadioCommandServer(mqtt = get(), actions = get(), wallMode = get(), scope = get(named(APP_SCOPE))) }
    single {
        RadioRemote(mqtt = get(), gates = get(), auth = get(), brokers = get(), oneShot = get())
    }
    single { TabletReporter(context = androidContext(), mqtt = get(), scope = get(named(APP_SCOPE))) }
    single {
        WallMode(
            context = androidContext(),
            preferences = get(), mqtt = get(), auth = get(), reporter = get(), weather = get(),
            scope = get(named(APP_SCOPE)),
        )
    }
    single { PushNotifications(context = androidContext(), preferences = get(), scope = get(named(APP_SCOPE)), log = get()) }
    single { NotificationLog(context = androidContext(), httpClient = get(), auth = get()) }
    single { NotificationInbox(context = androidContext(), log = get()) }
    single { WidgetStore(androidContext()) }
    // Redraws the gate widgets when the signed-in user's gates arrive or are removed.
    single(createdAtStart = true) { GateWidgetSync(androidContext(), gates = get(), scope = get(named(APP_SCOPE))) }
    single { WidgetLiveSync(repository = get(), node5 = get(), store = get(), scope = get(named(APP_SCOPE))) }
}
