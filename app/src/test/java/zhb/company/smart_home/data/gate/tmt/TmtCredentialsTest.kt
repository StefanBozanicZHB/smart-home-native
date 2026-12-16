package zhb.company.smart_home.data.gate.tmt

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class TmtCredentialsTest {

    private fun resource(name: String) = javaClass.classLoader!!.getResource("tmt/$name")!!.readText()

    @Test
    fun `an AWS key in PKCS#1 reads the same as in PKCS#8`() {
        val fromPkcs1 = TmtCredentials.privateKey(resource("test_key_pkcs1.pem"))
        val fromPkcs8 = TmtCredentials.privateKey(resource("test_key_pkcs8.pem"))
        assertEquals("RSA", fromPkcs1.algorithm)
        assertArrayEquals(fromPkcs8.encoded, fromPkcs1.encoded)
    }

    @Test
    fun `certificate and key make a key manager for TLS`() {
        val kmf = TmtCredentials.keyManagerFactory(resource("test_cert.pem"), resource("test_key_pkcs1.pem"))
        assertEquals(1, kmf.keyManagers.size)
        assertEquals("CN=das-test-only", TmtCredentials.certificates(resource("test_cert.pem")).single().subjectX500Principal.name)
    }
}
