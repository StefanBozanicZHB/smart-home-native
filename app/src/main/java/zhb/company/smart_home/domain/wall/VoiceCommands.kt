package zhb.company.smart_home.domain.wall

import java.text.Normalizer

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

        // Station names first: "pusti naxi", "naxi", "prebaci na play".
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
