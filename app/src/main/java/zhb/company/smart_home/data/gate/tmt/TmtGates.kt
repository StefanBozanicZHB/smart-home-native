package zhb.company.smart_home.data.gate.tmt

import java.util.Base64
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * A gate this phone can reach through the TMT cloud without the RPi: its own AWS IoT certificate.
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

/**
 * The gates built into the app: `tmt-gates.json`, made on the RPi with
 * `das_tmt_setup.py --app-json --from-bridge` (the bridge's certificates; without the flag, new
 * ones for the phone) and read by Gradle into `BuildConfig.TMT_GATES` as Base64. Nothing to type in the app; a build
 * without the file has no gates here, and they then only go through the house.
 *
 * The certificates only allow commands to these gates (not the TMT account), but anyone with the
 * APK has them: keep the APK on the family's phones.
 */
class TmtGates(base64Json: String) {

    val all: List<TmtGate> = runCatching {
        if (base64Json.isBlank()) {
            emptyList()
        } else {
            json.decodeFromString<List<TmtGate>>(String(Base64.getDecoder().decode(base64Json), Charsets.UTF_8))
        }
    }.getOrDefault(emptyList())

    fun get(id: String): TmtGate? = all.firstOrNull { it.id == id }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        /** For tests: the same JSON the file holds. */
        fun ofJson(text: String) = TmtGates(Base64.getEncoder().encodeToString(text.toByteArray(Charsets.UTF_8)))
    }
}
