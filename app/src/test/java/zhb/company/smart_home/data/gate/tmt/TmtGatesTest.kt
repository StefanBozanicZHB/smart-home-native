package zhb.company.smart_home.data.gate.tmt

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import zhb.company.smart_home.data.local.SecretCipher

@OptIn(ExperimentalCoroutinesApi::class)
class TmtGatesTest {

    private class MemoryStore : TmtGateStore {
        var sealed: String? = null
        override suspend fun sealedTmtGates() = sealed
        override suspend fun saveSealedTmtGates(sealed: String) { this.sealed = sealed }
        override suspend fun clearTmtGates() { sealed = null }
    }

    /** Marks what it "encrypts", so the test sees that nothing is saved in plain text. */
    private object TagCipher : SecretCipher {
        override fun encrypt(plain: String) = "sealed:$plain"
        override fun decrypt(sealed: String) = sealed.removePrefix("sealed:").takeIf { sealed.startsWith("sealed:") }
    }

    private val published = """
        {"updated":1,"gates":{
          "plac":{"name":"Plac","uuid":"u1","endpoint":"e.iot","certificatePem":"C1","privateKey":"K1"},
          "dvoriste":{"name":"Dvorište","uuid":"u2","endpoint":"e.iot","certificatePem":"C2","privateKey":"K2"},
          "broken":{"name":"Bez ključa","uuid":"u3","endpoint":"e.iot","certificatePem":"C3"}}}
    """

    @Test
    fun `Firebase answer becomes gates, incomplete ones are left out`() {
        val gates = RtdbTmtGateSource.parse(Json.parseToJsonElement(published))
        assertEquals(listOf("dvoriste", "plac"), gates.map { it.id })
        assertEquals("Dvorište", gates[0].name)
        assertEquals(emptyList<TmtGate>(), RtdbTmtGateSource.parse(JsonNull))
    }

    @Test
    fun `after sign-in they are saved encrypted, after sign-out they are gone`() = runTest {
        val store = MemoryStore()
        val gates = TmtGates(store, TagCipher, { RtdbTmtGateSource.parse(Json.parseToJsonElement(published)) }, backgroundScope)
        runCurrent()
        assertTrue(gates.refresh())
        assertEquals("u1", gates.get("plac")?.uuid)
        assertTrue(store.sealed!!.startsWith("sealed:"))

        // Next app run: from the saved copy, without Firebase.
        val again = TmtGates(store, TagCipher, { null }, backgroundScope)
        assertEquals(2, again.load().size)
        assertFalse(again.refresh()) // offline: keeps the saved copy
        assertEquals(2, again.all.size)

        again.clear()
        assertNull(store.sealed)
        assertNull(again.get("plac"))
    }
}
