// This app's own adb client: its key, and connecting to a phone's adbd. Uses libadb-android. Entry points: Adb, Adb.run.
package bss.viewer

import android.content.Context
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.Signature
import java.security.cert.Certificate
import java.security.cert.CertificateFactory
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Date
import org.bouncycastle.asn1.ASN1EncodableVector
import org.bouncycastle.asn1.DERBitString
import org.bouncycastle.asn1.DERNull
import org.bouncycastle.asn1.DERSequence
import org.bouncycastle.asn1.pkcs.PKCSObjectIdentifiers
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.asn1.x509.AlgorithmIdentifier
import org.bouncycastle.asn1.x509.SubjectPublicKeyInfo
import org.bouncycastle.asn1.x509.Time
import org.bouncycastle.asn1.x509.V3TBSCertificateGenerator

class Adb(context: Context) : AbsAdbConnectionManager() {
    private val key: PrivateKey
    private val cert: Certificate

    init {
        val (k, c) = Identity.of(context.filesDir)
        key = k
        cert = c
        setApi(android.os.Build.VERSION.SDK_INT.coerceAtLeast(30))
    }

    override fun getPrivateKey() = key
    override fun getCertificate() = cert
    override fun getDeviceName() = "Start BSS"

    /** Runs a shell command and hands over each line of its output as it comes. */
    fun run(command: String, line: (String) -> Unit) = openStream("shell:$command").use { s ->
        val reader = s.openInputStream().bufferedReader()
        while (true) {
            // The library ends some streams with "Stream closed" instead of an end of file. Callers judge by the last line.
            val l = try { reader.readLine() } catch (_: IOException) { null } ?: break
            l.trim().takeIf(String::isNotEmpty)?.let(line)
        }
    }
}

/** The key that the phones know this app by. It stays in the app's private storage, which is not backed up. */
object Identity {
    @Synchronized fun of(dir: File): Pair<PrivateKey, Certificate> {
        val keyFile = File(dir, "adb.key")
        val certFile = File(dir, "adb.crt")
        if (!keyFile.exists() || !certFile.exists()) {
            val (key, cert) = create()
            certFile.writeBytes(cert)
            File(dir, "adb.key.tmp").apply { writeBytes(key); check(renameTo(keyFile)) }
        }
        return KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(keyFile.readBytes())) to parse(certFile.readBytes())
    }

    fun parse(der: ByteArray): Certificate = CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(der))

    /** A new RSA key (PKCS 8) and a certificate it signed itself; adbd only looks at the key in it. */
    fun create(): Pair<ByteArray, ByteArray> {
        val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val algorithm = AlgorithmIdentifier(PKCSObjectIdentifiers.sha256WithRSAEncryption, DERNull.INSTANCE)
        val name = X500Name("CN=Start BSS")
        val now = System.currentTimeMillis()
        val tbs = V3TBSCertificateGenerator().apply {
            setSerialNumber(org.bouncycastle.asn1.ASN1Integer(BigInteger.ONE))
            setSignature(algorithm)
            setIssuer(name)
            setSubject(name)
            setStartDate(Time(Date(now - DAY)))
            setEndDate(Time(Date(now + 20 * 365 * DAY)))
            setSubjectPublicKeyInfo(SubjectPublicKeyInfo.getInstance(pair.public.encoded))
        }.generateTBSCertificate()
        val signed = Signature.getInstance("SHA256withRSA").run { initSign(pair.private); update(tbs.getEncoded("DER")); sign() }
        val parts = ASN1EncodableVector().apply { add(tbs); add(algorithm); add(DERBitString(signed)) }
        return pair.private.encoded to DERSequence(parts).getEncoded("DER")
    }

    private const val DAY = 86_400_000L
}
