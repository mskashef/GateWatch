package com.mskashef.gatewatch.inspect

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.asn1.x509.BasicConstraints
import org.bouncycastle.asn1.x509.ExtendedKeyUsage
import org.bouncycastle.asn1.x509.Extension
import org.bouncycastle.asn1.x509.GeneralName
import org.bouncycastle.asn1.x509.GeneralNames
import org.bouncycastle.asn1.x509.KeyPurposeId
import org.bouncycastle.asn1.x509.KeyUsage
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509ExtensionUtils
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.jce.provider.BouncyCastleProvider
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.io.ByteArrayInputStream
import java.io.File
import java.math.BigInteger
import java.net.InetAddress
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Base64
import java.util.Collections
import java.util.Date
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext

data class CaInfo(
    val exists: Boolean,
    val subject: String,
    val sha256Fingerprint: String,
    val expiresAtMs: Long
)

/**
 * Generates and manages GateWatch's on-device Root CA certificate and short-lived
 * leaf certificates for opt-in, temporary single-app HTTPS inspection.
 *
 * Security notes:
 * - Private key stays strictly in app-private storage (no backup, never leaves the device).
 * - Uses BouncyCastleProvider instance directly without mutating global JCA providers.
 * - Does NOT bypass Android trust stores or certificate pinning.
 */
class LocalCaManager(context: Context) {
    private val appContext = context.applicationContext
    private val caDir = File(appContext.filesDir, "ca").apply { mkdirs() }
    private val caCertFile = File(caDir, "gatewatch-ca.der")
    private val caKeyFile = File(caDir, "gatewatch-ca.key")

    private val bcProvider = BouncyCastleProvider()
    private val random = SecureRandom()

    @Volatile
    private var caCert: X509Certificate? = null

    @Volatile
    private var caPrivateKey: PrivateKey? = null

    // Shared leaf key pair (fast on mobile CPUs; regenerated on CA reset)
    @Volatile
    private var leafKeyPair: KeyPair? = null

    private val sslContextCache = Collections.synchronizedMap(
        object : LinkedHashMap<String, SSLContext>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, SSLContext>?): Boolean {
                return size > 128
            }
        }
    )

    @Synchronized
    fun ensureCa(): Pair<X509Certificate, PrivateKey> {
        val existingCert = caCert
        val existingKey = caPrivateKey
        if (existingCert != null && existingKey != null) {
            return existingCert to existingKey
        }

        if (caCertFile.exists() && caKeyFile.exists()) {
            val loaded = runCatching { loadCaFromDisk() }.getOrNull()
            if (loaded != null) {
                caCert = loaded.first
                caPrivateKey = loaded.second
                return loaded
            }
        }

        val generated = generateRootCa()
        saveCaToDisk(generated.first, generated.second)
        caCert = generated.first
        caPrivateKey = generated.second
        leafKeyPair = null
        sslContextCache.clear()
        return generated
    }

    @Synchronized
    fun regenerateCa(): CaInfo {
        sslContextCache.clear()
        leafKeyPair = null
        caCert = null
        caPrivateKey = null
        caCertFile.delete()
        caKeyFile.delete()
        ensureCa()
        return getCaInfo()
    }

    fun getCaInfo(): CaInfo {
        val cert = runCatching {
            caCert ?: if (caCertFile.exists()) loadCaFromDisk().first else null
        }.getOrNull() ?: return CaInfo(false, "", "", 0L)

        return CaInfo(
            exists = true,
            subject = cert.subjectX500Principal.name,
            sha256Fingerprint = sha256Hex(cert.encoded),
            expiresAtMs = cert.notAfter.time
        )
    }

    fun isCaInstalledInSystem(): Boolean {
        val cert = runCatching {
            caCert ?: if (caCertFile.exists()) loadCaFromDisk().first else null
        }.getOrNull() ?: return false
        val targetFp = sha256Hex(cert.encoded)
        return runCatching {
            val ks = KeyStore.getInstance("AndroidCAStore").apply { load(null) }
            val aliases = ks.aliases()
            while (aliases.hasMoreElements()) {
                val alias = aliases.nextElement()
                val sysCert = ks.getCertificate(alias) as? X509Certificate ?: continue
                if (sha256Hex(sysCert.encoded) == targetFp) {
                    return@runCatching true
                }
            }
            false
        }.getOrDefault(false)
    }

    suspend fun exportCaPem(uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val (cert, _) = ensureCa()
            val pem = toPem(cert.encoded)
            val stream = appContext.contentResolver.openOutputStream(uri)
                ?: error("Could not open destination for CA export")
            stream.use { it.write(pem.toByteArray(Charsets.US_ASCII)) }
            sha256Hex(cert.encoded)
        }
    }

    fun getServerSslContext(hostOrIp: String): SSLContext {
        val normalized = hostOrIp.trim().lowercase().ifEmpty { "localhost" }
        sslContextCache[normalized]?.let { return it }

        synchronized(this) {
            sslContextCache[normalized]?.let { return it }
            val (rootCert, rootKey) = ensureCa()
            val kp = leafKeyPair ?: generateRsa2048KeyPair().also { leafKeyPair = it }
            val leafCert = signLeafCertificate(normalized, kp, rootCert, rootKey)

            val ks = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
                load(null, null)
                setKeyEntry(
                    "leaf",
                    kp.private,
                    charArrayOf(),
                    arrayOf(leafCert, rootCert)
                )
            }
            val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply {
                init(ks, charArrayOf())
            }
            val ctx = SSLContext.getInstance("TLS").apply {
                init(kmf.keyManagers, null, random)
            }
            sslContextCache[normalized] = ctx
            return ctx
        }
    }

    private fun generateRsa2048KeyPair(): KeyPair {
        val kpg = KeyPairGenerator.getInstance("RSA", bcProvider)
        kpg.initialize(2048, random)
        return kpg.generateKeyPair()
    }

    private fun generateRootCa(): Pair<X509Certificate, PrivateKey> {
        val kp = generateRsa2048KeyPair()
        val now = System.currentTimeMillis()
        val notBefore = Date(now - 86_400_000L) // allow slight clock skew
        val notAfter = Date(now + 365L * 2L * 86_400_000L) // 2 years
        val serial = BigInteger(128, random).abs().max(BigInteger.ONE)

        val subject = X500Name("CN=GateWatch Local Inspection CA, O=GateWatch On-Device, C=XX")
        val builder = JcaX509v3CertificateBuilder(
            subject,
            serial,
            notBefore,
            notAfter,
            subject,
            kp.public
        )
        val extUtils = JcaX509ExtensionUtils()
        builder.addExtension(Extension.basicConstraints, true, BasicConstraints(true))
        builder.addExtension(
            Extension.keyUsage,
            true,
            KeyUsage(KeyUsage.keyCertSign or KeyUsage.cRLSign or KeyUsage.digitalSignature)
        )
        builder.addExtension(
            Extension.subjectKeyIdentifier,
            false,
            extUtils.createSubjectKeyIdentifier(kp.public)
        )

        val signer = JcaContentSignerBuilder("SHA256withRSA")
            .setProvider(bcProvider)
            .build(kp.private)
        val holder = builder.build(signer)
        val cert = JcaX509CertificateConverter()
            .setProvider(bcProvider)
            .getCertificate(holder)
        return cert to kp.private
    }

    private fun signLeafCertificate(
        hostOrIp: String,
        leafKp: KeyPair,
        rootCert: X509Certificate,
        rootKey: PrivateKey
    ): X509Certificate {
        val now = System.currentTimeMillis()
        val notBefore = Date(now - 86_400_000L)
        val notAfter = Date(now + 30L * 86_400_000L) // short-lived 30-day leaf
        val serial = BigInteger(128, random).abs().max(BigInteger.ONE)

        val issuer = X500Name(rootCert.subjectX500Principal.name)
        val safeCn = hostOrIp.take(64)
        val subject = X500Name("CN=$safeCn")

        val builder = JcaX509v3CertificateBuilder(
            issuer,
            serial,
            notBefore,
            notAfter,
            subject,
            leafKp.public
        )
        val extUtils = JcaX509ExtensionUtils()
        builder.addExtension(Extension.basicConstraints, true, BasicConstraints(false))
        builder.addExtension(
            Extension.keyUsage,
            true,
            KeyUsage(KeyUsage.digitalSignature or KeyUsage.keyEncipherment)
        )
        builder.addExtension(
            Extension.extendedKeyUsage,
            false,
            ExtendedKeyUsage(KeyPurposeId.id_kp_serverAuth)
        )
        builder.addExtension(
            Extension.authorityKeyIdentifier,
            false,
            extUtils.createAuthorityKeyIdentifier(rootCert.publicKey)
        )
        builder.addExtension(
            Extension.subjectKeyIdentifier,
            false,
            extUtils.createSubjectKeyIdentifier(leafKp.public)
        )

        val isIpLiteral = isIpAddress(hostOrIp)
        val generalName = if (isIpLiteral) {
            GeneralName(GeneralName.iPAddress, hostOrIp)
        } else {
            GeneralName(GeneralName.dNSName, hostOrIp)
        }
        builder.addExtension(
            Extension.subjectAlternativeName,
            false,
            GeneralNames(generalName)
        )

        val signer = JcaContentSignerBuilder("SHA256withRSA")
            .setProvider(bcProvider)
            .build(rootKey)
        val holder = builder.build(signer)
        return JcaX509CertificateConverter()
            .setProvider(bcProvider)
            .getCertificate(holder)
    }

    private fun isIpAddress(value: String): Boolean {
        if (value.contains(':')) return true
        val parts = value.split('.')
        if (parts.size != 4) return false
        return parts.all { p -> p.toIntOrNull()?.let { it in 0..255 } == true } &&
            runCatching { InetAddress.getByName(value) }.isSuccess
    }

    private fun saveCaToDisk(cert: X509Certificate, key: PrivateKey) {
        caCertFile.writeBytes(cert.encoded)
        caKeyFile.writeBytes(key.encoded)
    }

    private fun loadCaFromDisk(): Pair<X509Certificate, PrivateKey> {
        val cf = CertificateFactory.getInstance("X.509")
        val cert = cf.generateCertificate(ByteArrayInputStream(caCertFile.readBytes())) as X509Certificate
        val kf = KeyFactory.getInstance("RSA", bcProvider)
        val key = kf.generatePrivate(PKCS8EncodedKeySpec(caKeyFile.readBytes()))
        return cert to key
    }

    private fun toPem(der: ByteArray): String {
        val b64 = Base64.getMimeEncoder(64, "\n".toByteArray(Charsets.US_ASCII)).encodeToString(der)
        return "-----BEGIN CERTIFICATE-----\n$b64\n-----END CERTIFICATE-----\n"
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString(":") { "%02X".format(it) }
    }
}
