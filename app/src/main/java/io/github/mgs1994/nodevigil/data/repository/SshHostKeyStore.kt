package io.github.mgs1994.nodevigil.data.repository

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.security.MessageDigest
import java.util.Base64

class SshHostKeyMismatchException(
    val hostPort: String,
    val expectedFingerprint: String,
    val actualFingerprint: String
) : SecurityException(
    "SSH host key changed for $hostPort!\nExpected: $expectedFingerprint\nActual: $actualFingerprint\nIf you reinstalled the server, clear/trust the new key in Server Settings."
)

class SshHostKeyStore(context: Context) {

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

    fun verifyOrTrust(hostPort: String, keyBytes: ByteArray) {
        val digest = MessageDigest.getInstance("SHA-256").digest(keyBytes)
        val fingerprint = "SHA256:" + Base64.getEncoder().withoutPadding().encodeToString(digest)
        val saved = prefs.getString(hostPort, null)
        if (saved == null) {
            prefs.edit().putString(hostPort, fingerprint).apply()
        } else if (saved != fingerprint) {
            throw SshHostKeyMismatchException(hostPort, saved, fingerprint)
        }
    }

    fun trustHostKey(hostPort: String, fingerprint: String) {
        prefs.edit().putString(hostPort, fingerprint).apply()
    }

    fun clearHostKey(hostPort: String) {
        prefs.edit().remove(hostPort).apply()
    }

    private companion object {
        const val PREFS_NAME = "ssh_tofu_host_keys"
    }
}
