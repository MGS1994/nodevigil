package io.github.mgs1994.nodevigil.data.repository

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.Base64

class TofuTlsMismatchException(
    val hostPort: String,
    val expectedFingerprint: String,
    val actualFingerprint: String
) : CertificateException(
    "TLS certificate changed for $hostPort!\nExpected: $expectedFingerprint\nActual: $actualFingerprint"
)

class HttpTlsKeyStore(context: Context) {

    private val prefs: SharedPreferences = createPrefs(context.applicationContext)

    private fun createPrefs(appContext: Context): SharedPreferences {
        return runCatching {
            val masterKey = MasterKey.Builder(appContext)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                appContext,
                PREFS_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        }.getOrElse {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        }
    }

    fun fingerprintOf(cert: X509Certificate): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(cert.encoded)
        return "SHA256:" + Base64.getEncoder().withoutPadding().encodeToString(digest)
    }

    fun verifyOrTrust(hostPort: String, cert: X509Certificate) {
        val fingerprint = fingerprintOf(cert)
        val saved = prefs.getString(hostPort, null)
        if (saved == null) {
            prefs.edit().putString(hostPort, fingerprint).apply()
        } else if (saved != fingerprint) {
            throw TofuTlsMismatchException(hostPort, saved, fingerprint)
        }
    }

    fun isTrusted(hostPort: String): Boolean = prefs.getString(hostPort, null) != null

    fun trustCert(hostPort: String, fingerprint: String) {
        prefs.edit().putString(hostPort, fingerprint).apply()
    }

    fun clearCert(hostPort: String) {
        prefs.edit().remove(hostPort).apply()
    }

    private companion object {
        const val PREFS_NAME = "http_tofu_certs"
    }
}
