// PC tests for the start screen: the app's certificate, which phone is the worker, and finding open ports.
package bss.viewer

import java.net.InetAddress
import java.net.ServerSocket
import java.security.KeyFactory
import java.security.interfaces.RSAPrivateKey
import java.security.interfaces.RSAPublicKey
import java.security.spec.PKCS8EncodedKeySpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class StarterTest {
    @get:Rule val dir = TemporaryFolder()

    @Test fun makesAValidCertificate() {
        val (key, der) = Identity.create()
        val cert = Identity.parse(der) as java.security.cert.X509Certificate
        cert.verify(cert.publicKey)
        cert.checkValidity()
        val private = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(key)) as RSAPrivateKey
        assertEquals(private.modulus, (cert.publicKey as RSAPublicKey).modulus)
    }

    @Test fun keepsItsKey() = assertEquals(Identity.of(dir.root), Identity.of(dir.root))

    @Test fun findsTheWorkerPhone() {
        val link = "http://100.64.1.2:8720/#0123456789abcdef0123456789abcdef"
        assertEquals("100.64.1.2", Starter.workerAddress(link, setOf("100.64.1.3")))
        for ((l, own) in listOf(link to setOf("100.64.1.2"), null to emptySet(), link.replace("100.64.1.2", "127.0.0.1") to emptySet())) assertNull(Starter.workerAddress(l, own))
    }

    @Test fun findsOpenPorts() = ServerSocket(0, 5, InetAddress.getByName(Ports.HOME)).use { s ->
        assertTrue(s.localPort in Ports.open(s.localPort - 20..minOf(s.localPort + 20, 65535)))
    }
}
