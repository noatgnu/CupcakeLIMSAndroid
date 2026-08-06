package info.proteo.cupcakelims.core.storage

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Device-token storage, one encrypted file per known instance — mirrors the
 * Keychain's one-item-per-(service,account) scheme (doc 02 §2). Only the
 * device token string is ever persisted, never a JWT.
 */
@Singleton
class SecureTokenStore @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val masterKey by lazy {
        MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
    }

    private fun prefsFor(instanceId: String?): SharedPreferences =
        EncryptedSharedPreferences.create(
            context,
            "cupcake_creds_${instanceId ?: "standalone"}",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )

    fun deviceToken(instanceId: String?): String? =
        prefsFor(instanceId).getString(KEY_DEVICE_TOKEN, null)

    fun save(instanceId: String?, token: String) {
        prefsFor(instanceId).edit { putString(KEY_DEVICE_TOKEN, token) }
    }

    fun clear(instanceId: String?) {
        prefsFor(instanceId).edit { remove(KEY_DEVICE_TOKEN) }
    }

    private companion object {
        const val KEY_DEVICE_TOKEN = "device_token"
    }
}
