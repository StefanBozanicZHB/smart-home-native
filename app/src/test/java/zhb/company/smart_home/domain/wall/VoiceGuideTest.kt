package zhb.company.smart_home.domain.wall

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceGuideTest {

    @Test
    fun `every example on the help screen does what the screen says`() {
        val wrong = VoiceGuide.sections.flatMap { it.second }.mapNotNull { example ->
            val parsed = VoiceCommands.parse(example.phrase)
            if (parsed == example.command) null else "\"${example.phrase}\": expected ${example.command}, got $parsed"
        }
        assertEquals(emptyList<String>(), wrong)
    }

    @Test
    fun `every section has examples`() {
        assertEquals(VoiceGuideSection.entries.toSet(), VoiceGuide.sections.map { it.first }.toSet())
        assertTrue(VoiceGuide.sections.all { it.second.isNotEmpty() })
    }
}
