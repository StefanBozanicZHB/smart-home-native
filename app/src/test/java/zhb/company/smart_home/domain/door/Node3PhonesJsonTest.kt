package zhb.company.smart_home.domain.door

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class Node3PhonesJsonTest {

    @Test
    fun `paired phones in pairing order, ids upper-case, never keys`() {
        val p = Node3Json.parsePhones("""{"rev":3,"phones":[{"id":"a1b2c3d4e5f60718","name":"Pixel 7a"},{"id":"0011223344556677","name":""},{"name":"bez id-ja"}],"max":10}""")!!
        assertEquals(listOf(PairedPhone("A1B2C3D4E5F60718", "Pixel 7a"), PairedPhone("0011223344556677", "")), p.phones)
        assertEquals(10, p.max)
    }

    @Test
    fun `an empty list is a list, garbage is nothing`() {
        assertEquals(emptyList<PairedPhone>(), Node3Json.parsePhones("""{"rev":0,"phones":[],"max":10}""")!!.phones)
        assertNull(Node3Json.parsePhones("""{"rev":0}"""))
        assertNull(Node3Json.parsePhones("x"))
    }
}
