package zhb.company.smart_home.domain.wall

import java.text.Normalizer
import zhb.company.smart_home.domain.climate.AcMode
import zhb.company.smart_home.domain.climate.AcUnit
import zhb.company.smart_home.domain.gate.GateCommand

/** What a spoken sentence asks the wall radio to do. */
sealed interface VoiceCommand {
    /** Play the station with this id ([zhb.company.smart_home.data.wall.RadioStations]). */
    data class PlayStation(val stationId: String) : VoiceCommand

    /** Play again (the last station). */
    data object Resume : VoiceCommand

    data object Pause : VoiceCommand

    data object NextStation : VoiceCommand

    /** Louder or quieter by [steps] volume steps. */
    data class ChangeVolume(val steps: Int) : VoiceCommand

    /** Set the volume to [level] (device steps, usually 0-15). */
    data class SetVolume(val level: Int) : VoiceCommand

    /** Read the RTS headlines aloud (or stop reading them). */
    data object News : VoiceCommand

    /** Turn the LED strip by the tablet on or off ([zhb.company.smart_home.data.wall.LedStrip]). */
    data class Light(val on: Boolean) : VoiceCommand

    /** The LED strip in one color. */
    data class LightColor(val color: StripColor) : VoiceCommand

    /** The LED strip with its colors changing by themselves (fade). */
    data object LightEffect : VoiceCommand

    /** Air conditioners upstairs ([units]: one room or all); null fields stay as they are. */
    data class Ac(val units: List<AcUnit>, val power: Boolean? = null, val mode: AcMode? = null, val target: Int? = null) : VoiceCommand

    /** Yard gates by their bridge ids ([VoiceCommands.GATES]: one gate or both). */
    data class Gate(val gateIds: List<String>, val command: GateCommand) : VoiceCommand
}

/** Colors the LED strip can be asked for by voice; [id] is used over MQTT. */
enum class StripColor(val id: String, val red: Int, val green: Int, val blue: Int, internal val words: List<String>) {
    RED("red", 255, 0, 0, listOf("crveno", "crvena", "crvenu", "crveni", "crvene")),
    GREEN("green", 0, 255, 0, listOf("zeleno", "zelena", "zelenu", "zeleni", "zelene")),
    BLUE("blue", 0, 0, 255, listOf("plavo", "plava", "plavu", "plavi", "plave")),
    YELLOW("yellow", 255, 180, 0, listOf("zuto", "zuta", "zutu", "zuti", "zute")),
    ORANGE("orange", 255, 70, 0, listOf("narandzasto", "narandzasta", "narandzastu", "narandzasti", "narancasto")),
    PINK("pink", 255, 30, 110, listOf("roze", "pink", "ruzicasto", "ruzicasta", "ruzicastu")),
    PURPLE("purple", 150, 0, 255, listOf("ljubicasto", "ljubicasta", "ljubicastu", "ljubicasti", "lila")),
    CYAN("cyan", 0, 220, 220, listOf("tirkizno", "tirkizna", "tirkiznu", "svetloplavo", "cijan")),
    // "toplo belo" before plain white: both match "belo".
    WARM_WHITE("warm", 255, 130, 40, listOf("toplo belo", "toplo bela", "toplo belu", "toplo bijelo", "toplu", "toplo")),
    WHITE("white", 255, 255, 255, listOf("belo", "bela", "belu", "beli", "bijelo", "bijela", "hladno belo"));

    companion object {
        fun byId(id: String): StripColor? = entries.firstOrNull { it.id == id }
    }
}

/**
 * Understands a few Serbian radio commands in what the speech recognizer heard. The recognizer
 * may write with or without diacritics and in Cyrillic, and may mishear station names ("naksi",
 * "plej"), so the text is normalized (Latin, no diacritics, lower case) and matched by keywords.
 * Several alternatives from the recognizer are tried in order; the first one understood wins.
 */
object VoiceCommands {
    /** Spoken names per station id; matched as whole words after [normalize]. */
    private val STATIONS = mapOf(
        "naxi" to listOf("naxi", "naksi", "naxsi", "naki", "naxy", "naxie", "naksy"),
        "play" to listOf("play", "plej", "plei", "plaj", "pley"),
        "radios" to listOf("radio s", "radio es", "radio esa", "radios", "radioes", "radio as"),
        "tdi" to listOf("tdi", "t d i", "te de i", "tedei", "tedeji", "ti di aj", "tdi radio"),
        "hitfm" to listOf("hit fm", "hit", "hitfm", "hit ef em", "hit efem", "hit radio"),
        "swissclassic" to listOf(
            "swiss classic", "swiss", "svis", "svis klasik", "svis klasic", "klasika", "klasiku", "klasicnu", "klasicna muzika",
            "klasicnu muziku", "klasik", "radio swiss",
        ),
    )

    private val PAUSE = listOf("pauza", "pauziraj", "stop", "stani", "zaustavi", "ugasi", "iskljuci", "prekini", "tisina")
    private val NEXT = listOf("sledeca", "sledecu", "sledeci", "druga stanica", "drugu stanicu", "promeni stanicu", "promeni radio", "dalje")
    private val LOUDER = listOf("glasnije", "pojacaj", "jace", "pojacati")
    private val QUIETER = listOf("tise", "smanji", "utisaj", "slabije", "stisaj")
    /** Words for the LED strip; needed so that "ugasi svetlo" does not pause the radio. */
    private val LIGHT = listOf(
        "svetlo", "svetla", "svetlu", "svjetlo", "trake", "traku", "traka", "led", "lead", "let traku",
        "lampice", "lampe", "lampu", "rasveta", "rasvetu",
    )
    private val LIGHT_OFF = listOf("ugasi", "gasi", "pogasi", "iskljuci", "iskljucis", "ugasiti")
    /** "promeni boju u plavo": a color word counts without a light word. */
    private val COLOR_WORD = listOf("boja", "boju", "boji")
    /** The strip's own changing colors (what it did out of the box). */
    private val EFFECT = listOf(
        "sareno", "sarena", "sarenu", "sarene", "sarenilo", "duga", "dugu", "dugine", "prelivanje", "prelivaj",
        "preliva", "disko", "sve boje", "razne boje", "menjaj boje", "menjanje boja", "boje se menjaju", "se menjaju", "menjaju boje", "boje menjaju", "animacija", "animaciju",
    )
    private val LIGHT_ON = listOf("upali", "pali", "ukljuci", "ukljucis", "upaliti", "osvetli")
    private val AC = listOf("klima", "klimu", "klime", "klimi", "klimom", "klimatizaciju", "klimatizacija")
    private val AC_ROOMS = mapOf(
        AcUnit.BEDROOM to listOf("spavaca", "spavacoj", "spavacu", "spavace", "spavaonica", "spavaonici", "spavacoj sobi"),
        AcUnit.LARGE_ROOM to listOf("veca", "vecoj", "vecu", "vece", "velika", "velikoj", "veliku", "vecoj sobi"),
        AcUnit.SMALL_ROOM to listOf("manja", "manjoj", "manju", "mala", "maloj", "malu", "manjoj sobi"),
    )
    private val AC_ALL = listOf("sve", "svim", "obe", "svuda")
    private val AC_MODES = mapOf(
        AcMode.HEAT to listOf("grejanje", "grejanju", "grejanja", "greje", "grej", "grejati", "da greje"),
        AcMode.COOL to listOf("hladjenje", "hladjenju", "hladjenja", "hladi", "hladjenja", "da hladi", "hladenje"),
        AcMode.AUTO to listOf("auto", "automatski", "automatik"),
    )
    private val GATE = listOf("kapija", "kapiju", "kapije", "kapiji", "kapijom", "kapijica", "kapijicu")
    /**
     * Spoken names per gate id of the TMT bridge (`kapija/<id>`). "plac" alone is enough
     * ("otvori plac"); "dvorište" needs a gate word, since the yard also has lights.
     */
    val GATES: Map<String, List<String>> = mapOf(
        "plac" to listOf("plac", "placu", "placa", "placem"),
        "dvoriste" to listOf("dvoriste", "dvoristu", "dvorista", "dvoristem", "dvorisna", "dvorisnu", "dvorisne"),
    )
    private val GATE_ALL = listOf("obe", "sve", "obadve", "oba")
    private val GATE_OPEN = listOf("otvori", "otvoriti", "otvaraj", "otvorite", "otvoris", "otvorimo", "otvara")
    private val GATE_CLOSE = listOf("zatvori", "zatvoriti", "zatvaraj", "zatvorite", "zatvoris", "zatvorimo", "zakljucaj")
    private val GATE_STOP = listOf("zaustavi", "stani", "stop", "zaustaviti", "stoj")
    private val GATE_PEDESTRIAN = listOf("pesacki", "pesacka", "pesacku", "pesake", "pesaka", "pesak", "prolaz", "za pesake", "za coveka")
    private val TENS = mapOf("dvadeset" to 20, "trideset" to 30)
    private val TEENS = mapOf("sesnaest" to 16, "sedamnaest" to 17, "osamnaest" to 18, "devetnaest" to 19)
    private val NEWS = listOf("vesti", "vest", "novosti", "dnevnik")
    private val PLAY = listOf("pusti", "pustaj", "ukljuci", "upali", "nastavi", "sviraj", "play")
    private val LEVEL = listOf("jacina", "jacinu", "glasnoca", "glasnocu", "zvuk", "na")

    private val NUMBERS = mapOf(
        "nula" to 0, "jedan" to 1, "jedna" to 1, "jedno" to 1, "dva" to 2, "dve" to 2, "tri" to 3, "cetiri" to 4,
        "pet" to 5, "sest" to 6, "sedam" to 7, "osam" to 8, "devet" to 9, "deset" to 10, "jedanaest" to 11,
        "dvanaest" to 12, "trinaest" to 13, "cetrnaest" to 14, "petnaest" to 15, "maksimum" to 15, "maks" to 15,
    )

    fun parse(alternatives: List<String>): VoiceCommand? = alternatives.firstNotNullOfOrNull(::parse)

    fun parse(text: String): VoiceCommand? {
        val t = " ${normalize(text)} "
        if (t.isBlank()) return null
        fun has(words: List<String>) = words.any { t.contains(" $it ") }

        // The gates first: "stani" or "zatvori" with a gate word must not touch the radio.
        if (has(GATE) || has(GATES.getValue("plac"))) parseGate(::has)?.let { return it }
        // The air conditioners next: "ugasi klimu" must not pause the radio.
        if (has(AC)) return parseAc(t, ::has)
        // The LED strip next: "ugasi svetlo" must not pause the radio. A light word without a verb is not a command.
        val color = StripColor.entries.firstOrNull { has(it.words) }
        if (has(LIGHT) || has(COLOR_WORD)) {
            if (has(LIGHT_OFF)) return VoiceCommand.Light(on = false)
            if (has(EFFECT)) return VoiceCommand.LightEffect
            if (color != null) return VoiceCommand.LightColor(color)
            if (has(LIGHT_ON)) return VoiceCommand.Light(on = true)
        }
        // "šareno", "duga", "prelivanje" alone: the changing colors.
        if (has(EFFECT)) return VoiceCommand.LightEffect
        // Station names next: "pusti naxi", "naxi", "prebaci na play".
        STATIONS.entries.firstOrNull { (_, names) -> has(names) }?.let { return VoiceCommand.PlayStation(it.key) }
        // "pročitaj vesti", "vesti", "šta ima novo": before "pusti" (pusti vesti) and "stop".
        if (has(NEWS) || t.contains(" sta ima novo ")) return VoiceCommand.News
        if (has(PAUSE)) return VoiceCommand.Pause
        if (has(NEXT)) return VoiceCommand.NextStation

        val number = t.trim().split(' ').firstNotNullOfOrNull { it.toIntOrNull() ?: NUMBERS[it] }
        val louder = has(LOUDER)
        val quieter = has(QUIETER)
        if (number != null && (louder || quieter || has(LEVEL))) {
            // "pojačaj na 8" / "jačina pet": a level; "pojačaj za dva" would need "za".
            return if (t.contains(" za ")) VoiceCommand.ChangeVolume(if (quieter) -number else number) else VoiceCommand.SetVolume(number)
        }
        if (louder) return VoiceCommand.ChangeVolume(if (t.contains(" mnogo ") || t.contains(" jos ")) 3 else 2)
        if (quieter) return VoiceCommand.ChangeVolume(if (t.contains(" mnogo ") || t.contains(" jos ")) -3 else -2)
        if (has(PLAY) || t.contains(" radio ")) return VoiceCommand.Resume
        return null
    }

    /**
     * "upali klimu u spavaćoj sobi na 22", "ugasi sve klime", "klima veća soba hlađenje":
     * a room (or "sve") is required, and at least one of on/off, a mode or a temperature 16-30.
     */
    private fun parseAc(t: String, has: (List<String>) -> Boolean): VoiceCommand? {
        val units = when {
            has(AC_ALL) -> AcUnit.entries.toList()
            else -> AcUnit.entries.filter { has(AC_ROOMS.getValue(it)) }
        }
        if (units.isEmpty()) return null
        val power = when {
            has(LIGHT_OFF) -> false
            has(LIGHT_ON) -> true
            else -> null
        }
        val mode = AC_MODES.entries.firstOrNull { (_, words) -> has(words) }?.key
        val target = acTemperature(t.trim().split(' '))
        if (power == null && mode == null && target == null) return null
        // Turning off with a temperature ("ugasi ... 22") makes no sense: only off.
        return if (power == false) VoiceCommand.Ac(units, power = false) else VoiceCommand.Ac(units, power, mode, target)
    }

    /**
     * "otvori kapiju plac", "zatvori kapiju u dvorištu", "pešački prolaz na placu", "zaustavi kapiju
     * plac", "otvori obe kapije": a gate (or "obe") and what to do are both required, so a misheard
     * sentence never moves a gate. Pedestrian opening wins over "otvori" ("otvori za pešake").
     */
    private fun parseGate(has: (List<String>) -> Boolean): VoiceCommand? {
        val ids = if (has(GATE_ALL) && has(GATE)) GATES.keys.toList() else GATES.filterValues { has(it) }.keys.toList()
        if (ids.isEmpty()) return null
        val command = when {
            has(GATE_STOP) -> GateCommand.STOP
            has(GATE_PEDESTRIAN) -> GateCommand.PEDESTRIAN
            has(GATE_CLOSE) -> GateCommand.CLOSE
            has(GATE_OPEN) -> GateCommand.OPEN
            else -> return null
        }
        // Pedestrian opening is one gate at a time.
        if (command == GateCommand.PEDESTRIAN && ids.size > 1) return null
        return VoiceCommand.Gate(ids, command)
    }

    /** "22", "dvadeset dva", "devetnaest" -> 16-30, else null. */
    private fun acTemperature(words: List<String>): Int? {
        words.forEachIndexed { i, w ->
            w.toIntOrNull()?.let { if (it in 16..30) return it }
            TEENS[w]?.let { return it }
            TENS[w]?.let { tens ->
                val ones = words.getOrNull(i + 1)?.let { NUMBERS[it] }?.takeIf { it in 1..9 } ?: 0
                return (tens + ones).takeIf { it in 16..30 }
            }
        }
        return null
    }

    /** Latin, no diacritics, lower case, letters and digits separated by single spaces. */
    fun normalize(text: String): String {
        val latin = buildString { text.lowercase().forEach { append(CYRILLIC[it] ?: it.toString()) } }
            .replace("đ", "dj")
        val plain = Normalizer.normalize(latin, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
        return plain.replace(Regex("[^a-z0-9]+"), " ").trim()
    }

    private val CYRILLIC: Map<Char, String> = mapOf(
        'а' to "a", 'б' to "b", 'в' to "v", 'г' to "g", 'д' to "d", 'ђ' to "dj", 'е' to "e", 'ж' to "z", 'з' to "z",
        'и' to "i", 'ј' to "j", 'к' to "k", 'л' to "l", 'љ' to "lj", 'м' to "m", 'н' to "n", 'њ' to "nj", 'о' to "o",
        'п' to "p", 'р' to "r", 'с' to "s", 'т' to "t", 'ћ' to "c", 'у' to "u", 'ф' to "f", 'х' to "h", 'ц' to "c",
        'ч' to "c", 'џ' to "dz", 'ш' to "s",
    )
}
