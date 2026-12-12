package zhb.company.smart_home.domain.wall

import org.junit.Assert.assertEquals
import org.junit.Test

class RtsHeadlinesTest {
    private val page = """
        <a href="/vesti/hronika/6105180/razorne-eksplozije.html" title="Разорне експлозије у фабрици код Обреновца">x</a>
        <a href="/vesti/hronika/6105180/razorne-eksplozije.html" title="Разорне експлозије у фабрици код Обреновца">ponovo</a>
        <a href="/vesti/drustvo/6105277/civilna-zastita.html" title="Еколози упозоравају: &quot;Носите маске&quot;">y</a>
        <a href="/sport/fudbal/123/utakmica.html" title="Спортска вест која није у рубрици вести">z</a>
        <a href="/vesti/svet/6105300/kratko.html" title="Кратко">premalo</a>
        <a href="/vesti/svet/6105301/svet.html" title="Састанак у Бриселу завршен без договора &amp; без изјаве">w</a>
    """.trimIndent()

    @Test
    fun `news stories once each, in page order, unescaped`() {
        assertEquals(
            listOf(
                "Разорне експлозије у фабрици код Обреновца",
                "Еколози упозоравају: \"Носите маске\"",
                "Састанак у Бриселу завршен без договора & без изјаве",
            ),
            RtsHeadlines.parse(page),
        )
    }

    @Test
    fun `at most the requested number, nothing from an unknown page`() {
        assertEquals(1, RtsHeadlines.parse(page, max = 1).size)
        assertEquals(emptyList<String>(), RtsHeadlines.parse("<html><body>nema vesti</body></html>"))
    }
}
