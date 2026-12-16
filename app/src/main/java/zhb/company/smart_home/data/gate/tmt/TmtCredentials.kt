package zhb.company.smart_home.data.gate.tmt

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.KeyFactory
import java.security.KeyStore
import java.security.PrivateKey
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Base64
import javax.net.ssl.KeyManagerFactory

/**
 * The client side of the TLS connection to AWS IoT: the gate's certificate and private key as TMT
 * issued them (PEM). AWS gives the key as PKCS#1 (`BEGIN RSA PRIVATE KEY`), which Java only reads
 * as PKCS#8, so it is wrapped first.
 */
object TmtCredentials {

    fun keyManagerFactory(certificatePem: String, privateKeyPem: String): KeyManagerFactory {
        val chain = certificates(certificatePem)
        require(chain.isNotEmpty()) { "no certificate" }
        val password = CharArray(0)
        val store = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
            load(null, null)
            setKeyEntry("tmt", privateKey(privateKeyPem), password, chain.toTypedArray())
        }
        return KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(store, password) }
    }

    fun certificates(pem: String): List<X509Certificate> =
        CertificateFactory.getInstance("X.509")
            .generateCertificates(ByteArrayInputStream(pem.toByteArray(Charsets.US_ASCII)))
            .filterIsInstance<X509Certificate>()

    fun privateKey(pem: String): PrivateKey {
        val der = Base64.getMimeDecoder().decode(
            pem.lines().filterNot { it.startsWith("-----") }.joinToString("").trim(),
        )
        val pkcs8 = if (pem.contains("BEGIN RSA PRIVATE KEY")) pkcs1ToPkcs8(der) else der
        val spec = PKCS8EncodedKeySpec(pkcs8)
        return runCatching { KeyFactory.getInstance("RSA").generatePrivate(spec) }
            .getOrElse { KeyFactory.getInstance("EC").generatePrivate(spec) }
    }

    /** PrivateKeyInfo { version 0, AlgorithmIdentifier rsaEncryption NULL, OCTET STRING pkcs1 }. */
    internal fun pkcs1ToPkcs8(pkcs1: ByteArray): ByteArray {
        val version = byteArrayOf(0x02, 0x01, 0x00)
        val rsaAlgorithm = byteArrayOf(
            0x30, 0x0D, 0x06, 0x09, 0x2A, 0x86.toByte(), 0x48, 0x86.toByte(), 0xF7.toByte(), 0x0D, 0x01, 0x01, 0x01, 0x05, 0x00,
        )
        val key = der(0x04, pkcs1)
        return der(0x30, version + rsaAlgorithm + key)
    }

    private fun der(tag: Int, content: ByteArray): ByteArray = ByteArrayOutputStream().apply {
        write(tag)
        val n = content.size
        when {
            n < 0x80 -> write(n)
            n <= 0xFF -> { write(0x81); write(n) }
            n <= 0xFFFF -> { write(0x82); write(n shr 8); write(n and 0xFF) }
            else -> { write(0x83); write(n shr 16); write((n shr 8) and 0xFF); write(n and 0xFF) }
        }
        write(content)
    }.toByteArray()
}
