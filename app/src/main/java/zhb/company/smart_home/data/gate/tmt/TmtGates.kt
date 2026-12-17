package zhb.company.smart_home.data.gate.tmt

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import zhb.company.smart_home.data.local.SecretCipher
import zhb.company.smart_home.data.remote.RtdbReader

/**
 * A gate this phone can reach through the TMT cloud without the RPi: its AWS IoT certificate.
 * [id] is the bridge's id (`plac`), so voice commands and the bridge's topics name the same gate.
 */
@Serializable
data class TmtGate(
    val id: String,
    val name: String,
    val uuid: String,
    val endpoint: String,
    val certificatePem: String,
    val privateKey: String,
) {
    override fun toString() = "TmtGate($id, $name)" // never the key
}

/** Where [TmtGates] keeps its sealed copy (the app preferences, left out of backups). */
interface TmtGateStore {
    suspend fun sealedTmtGates(): String?
    suspend fun saveSealedTmtGates(sealed: String)
    suspend fun clearTmtGates()
}

/** Where the gates come from after sign-in. Null: could not be read now (keep what is saved). */
fun interface TmtGateSource {
    suspend fun fetch(): List<TmtGate>?
}

/**
 * Firebase `gates/v1/tmt`, written on the RPi by `das_gates_publish.py` (DAS repo,
 * `05_eksperimenti/notifier`) and readable only when signed in
 * (`"gates": {".read": "auth != null", ".write": false}`).
 */
class RtdbTmtGateSource(private val reader: RtdbReader) : TmtGateSource {
    override suspend fun fetch(): List<TmtGate>? = try {
        parse(reader.get(PATH))
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null // offline, or the database rule is not there yet
    }

    companion object {
        const val PATH = "gates/v1/tmt"

        /** `{"updated":ms,"gates":{"plac":{"name":...,"uuid":...,...}}}`; nothing published = no gates. */
        fun parse(value: JsonElement): List<TmtGate> {
            if (value is JsonNull) return emptyList()
            val gates = (value as? JsonObject)?.get("gates") as? JsonObject ?: return emptyList()
            return gates.mapNotNull { (id, g) ->
                val o = g as? JsonObject ?: return@mapNotNull null
                fun text(key: String) = (o[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
                TmtGate(
                    id = id,
                    name = text("name") ?: id,
                    uuid = text("uuid") ?: return@mapNotNull null,
                    endpoint = text("endpoint") ?: return@mapNotNull null,
                    certificatePem = text("certificatePem") ?: return@mapNotNull null,
                    privateKey = text("privateKey") ?: return@mapNotNull null,
                )
            }.sortedBy { it.id }
        }
    }
}

/**
 * The gates this phone may open through the TMT cloud. Not in the APK: read from Firebase after
 * sign-in ([refresh]), kept encrypted with the session's Keystore key so the widget and voice
 * work away from home, and forgotten on sign-out ([clear]).
 */
class TmtGates(
    private val store: TmtGateStore,
    private val cipher: SecretCipher,
    private val source: TmtGateSource,
    scope: CoroutineScope,
) {
    private val _gates = MutableStateFlow<List<TmtGate>>(emptyList())
    private val mutex = Mutex()
    private var loaded = false

    /** The saved gates; empty until loaded, when signed out or when none are published. */
    val gates: StateFlow<List<TmtGate>> = _gates.asStateFlow()

    val all: List<TmtGate> get() = _gates.value

    init {
        scope.launch { load() }
    }

    fun get(id: String): TmtGate? = all.firstOrNull { it.id == id }

    /** The saved copy, read once per app run. */
    suspend fun load(): List<TmtGate> = mutex.withLock {
        if (!loaded) {
            _gates.value = read()
            loaded = true
        }
        _gates.value
    }

    /** Reads the gates from Firebase (signed in) and saves them; keeps the saved copy if that fails. */
    suspend fun refresh(): Boolean {
        val fresh = source.fetch() ?: return false
        save(fresh)
        return true
    }

    /** Sign-out: the certificates leave the phone. */
    suspend fun clear() = mutex.withLock {
        store.clearTmtGates()
        _gates.value = emptyList()
        loaded = true
    }

    internal suspend fun save(gates: List<TmtGate>) = mutex.withLock {
        if (gates.isEmpty()) store.clearTmtGates() else store.saveSealedTmtGates(cipher.encrypt(json.encodeToString(gates)))
        _gates.value = gates
        loaded = true
    }

    private suspend fun read(): List<TmtGate> {
        val plain = store.sealedTmtGates()?.let(cipher::decrypt) ?: return emptyList()
        return runCatching { json.decodeFromString<List<TmtGate>>(plain) }.getOrDefault(emptyList())
    }

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
    }
}
