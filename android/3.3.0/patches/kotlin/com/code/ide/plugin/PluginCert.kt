package com.code.ide.plugin

import java.io.ByteArrayInputStream
import java.security.MessageDigest
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPublicKey
import java.util.Base64
import java.util.Date
import javax.security.auth.x500.X500Principal

/**
 * PLUG-SIGN: certyfikat repozytorium pluginów – `code_ide.crt` obok config.json. Sam jest jawny i niczego nie dowodzi; dowodem jest podpis
 * spisu (`files.json.sig`, RSA PKCS#1 v1.5 z SHA-256) sprawdzony jego kluczem, a spis podaje SHA-256 każdego pliku pluginów.
 */
class PluginCert private constructor(private val cert: X509Certificate) {
    /** SHA-256 certyfikatu (małe litery) – to zapamiętuje aplikacja po akceptacji. */
    val fingerprint: String = sha256(cert.encoded)
    val expires: Date get() = cert.notAfter

    fun display(): String = display(fingerprint)

    fun signed(data: ByteArray, signature: ByteArray): Boolean = try {
        val key = cert.publicKey as RSAPublicKey
        signature.size == (key.modulus.bitLength() + 7) / 8 &&
            Signature.getInstance("SHA256withRSA").run { initVerify(key); update(data); verify(signature) }
    } catch (e: java.security.GeneralSecurityException) { false }

    companion object {
        const val FILE = "code_ide.crt"
        const val MAX_SIZE = 8L * 1024
        const val MAX_SIGNATURE = 1024L
        /** Odcisk certyfikatu repozytorium Code IDE (plugins/code_ide.crt); zmiana klucza wymaga nowej wersji aplikacji. */
        const val OFFICIAL = "14bc85d63d979db252e02e6f7cf8655bd19ed531c5ed41a187dbdd5afeb23c46"
        private const val NAME = "CN=Code IDE plugins"
        private const val SHA256_RSA = "1.2.840.113549.1.1.11"
        private val PEM = Regex("-----BEGIN CERTIFICATE-----\r?\n((?:[A-Za-z0-9+/]{64}\r?\n)*[A-Za-z0-9+/]{1,64}={0,2}\r?\n)-----END CERTIFICATE-----(?:\r?\n)?")

        fun sha256(b: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(java.util.Locale.ROOT, it) }

        /** Jak `openssl x509 -fingerprint -sha256`, po 8 bajtów w linii. */
        fun display(fingerprint: String): String = fingerprint.uppercase().chunked(16).joinToString("\n") { it.chunked(2).joinToString(":") }

        /**
         * Tylko jeden certyfikat PEM bez żadnych dodatków: X.509 v3, podmiot i wystawca dokładnie [NAME], podpisany własnym kluczem,
         * RSA 3072–4096 z SHA-256, w okresie ważności. Zwraca [PluginCert] albo klucz napisu z powodem.
         */
        fun parse(data: ByteArray, now: Date = Date()): Any {
            val bad = "catalog_err_cert_bad"
            if (data.size > MAX_SIZE) return bad
            return try {
                val body = PEM.matchEntire(String(data, Charsets.ISO_8859_1))?.groupValues?.get(1) ?: return bad
                val der = Base64.getDecoder().decode(body.filter { it != '\r' && it != '\n' })
                val c = CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(der)) as X509Certificate
                val key = c.publicKey as? RSAPublicKey ?: return bad
                if (!c.encoded.contentEquals(der) || c.version != 3 || c.sigAlgOID != SHA256_RSA || c.hasUnsupportedCriticalExtension()) return bad
                if (listOf(c.subjectX500Principal, c.issuerX500Principal).any { it.getName(X500Principal.RFC2253) != NAME }) return bad
                if (key.modulus.bitLength() !in 3072..4096 || key.publicExponent.toInt() != 65537 || key.publicExponent.bitLength() > 31) return bad
                c.verify(key)
                if (now.before(c.notBefore) || now.after(c.notAfter)) "catalog_err_cert_date" else PluginCert(c)
            } catch (e: Exception) { bad }   // wyjątki parserów: IllegalArgument, Certificate, Signature, Runtime
        }
    }
}
