package com.crispvanelabs.silldocket.data.blogger

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class BloggerSyncConfig(
    val oauthClientId: String,
    val isConnected: Boolean,
    val selectedBlogId: String?,
    val selectedBlogName: String?
)

private val Context.bloggerSyncDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "silldocket_blogger_sync"
)

/**
 * Stores optional Blogger API v3 OAuth 2.0 PKCE tokens encrypted with an
 * Android Keystore AES-256-GCM key. Zero hardcoded credentials or secrets.
 */
class BloggerSyncStore(private val context: Context) {

    private val clientIdKey = stringPreferencesKey("oauth_client_id")
    private val accessTokenEncKey = stringPreferencesKey("access_token_enc")
    private val refreshTokenEncKey = stringPreferencesKey("refresh_token_enc")
    private val expiresAtKey = longPreferencesKey("expires_at_ms")
    private val pendingVerifierEncKey = stringPreferencesKey("pending_pkce_verifier_enc")
    private val pendingStateKey = stringPreferencesKey("pending_oauth_state")
    private val selectedBlogIdKey = stringPreferencesKey("selected_blog_id")
    private val selectedBlogNameKey = stringPreferencesKey("selected_blog_name")

    val config: Flow<BloggerSyncConfig> = context.bloggerSyncDataStore.data.map { prefs ->
        BloggerSyncConfig(
            oauthClientId = prefs[clientIdKey].orEmpty(),
            isConnected = !prefs[accessTokenEncKey].isNullOrBlank(),
            selectedBlogId = prefs[selectedBlogIdKey]?.ifBlank { null },
            selectedBlogName = prefs[selectedBlogNameKey]?.ifBlank { null }
        )
    }

    suspend fun saveOAuthClientId(clientId: String) {
        context.bloggerSyncDataStore.edit { prefs ->
            prefs[clientIdKey] = clientId.trim()
        }
    }

    suspend fun savePendingPkce(verifier: String, state: String) {
        context.bloggerSyncDataStore.edit { prefs ->
            prefs[pendingVerifierEncKey] = encrypt(verifier)
            prefs[pendingStateKey] = state
        }
    }

    suspend fun consumePendingPkce(): Triple<String, String, String>? {
        val prefs = context.bloggerSyncDataStore.data.first()
        val clientId = prefs[clientIdKey]?.trim().orEmpty()
        val verifierEnc = prefs[pendingVerifierEncKey] ?: return null
        val state = prefs[pendingStateKey] ?: return null
        context.bloggerSyncDataStore.edit {
            it.remove(pendingVerifierEncKey)
            it.remove(pendingStateKey)
        }
        val verifier = decrypt(verifierEnc) ?: return null
        return Triple(clientId, verifier, state)
    }

    suspend fun saveTokens(accessToken: String, refreshToken: String?, expiresInSeconds: Long) {
        val expiresAt = System.currentTimeMillis() + (expiresInSeconds * 1000L) - 60_000L
        context.bloggerSyncDataStore.edit { prefs ->
            prefs[accessTokenEncKey] = encrypt(accessToken)
            if (!refreshToken.isNullOrBlank()) {
                prefs[refreshTokenEncKey] = encrypt(refreshToken)
            }
            prefs[expiresAtKey] = expiresAt
        }
    }

    suspend fun getAccessToken(): String? {
        val prefs = context.bloggerSyncDataStore.data.first()
        val enc = prefs[accessTokenEncKey] ?: return null
        return decrypt(enc)
    }

    suspend fun getRefreshToken(): String? {
        val prefs = context.bloggerSyncDataStore.data.first()
        val enc = prefs[refreshTokenEncKey] ?: return null
        return decrypt(enc)
    }

    suspend fun isTokenExpired(): Boolean {
        val prefs = context.bloggerSyncDataStore.data.first()
        val expiresAt = prefs[expiresAtKey] ?: 0L
        return System.currentTimeMillis() >= expiresAt
    }

    suspend fun selectBlog(blogId: String, blogName: String) {
        context.bloggerSyncDataStore.edit { prefs ->
            prefs[selectedBlogIdKey] = blogId
            prefs[selectedBlogNameKey] = blogName
        }
    }

    suspend fun disconnectAndWipeTokens() {
        context.bloggerSyncDataStore.edit { prefs ->
            prefs.remove(accessTokenEncKey)
            prefs.remove(refreshTokenEncKey)
            prefs.remove(expiresAtKey)
            prefs.remove(pendingVerifierEncKey)
            prefs.remove(pendingStateKey)
            prefs.remove(selectedBlogIdKey)
            prefs.remove(selectedBlogNameKey)
        }
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private fun encrypt(plainText: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val cipherBytes = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(iv.size + cipherBytes.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(cipherBytes, 0, combined, iv.size, cipherBytes.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    private fun decrypt(encoded: String): String? {
        return runCatching {
            val combined = Base64.decode(encoded, Base64.NO_WRAP)
            if (combined.size <= GCM_IV_LENGTH) return null
            val iv = combined.copyOfRange(0, GCM_IV_LENGTH)
            val cipherBytes = combined.copyOfRange(GCM_IV_LENGTH, combined.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
        }.getOrNull()
    }

    companion object {
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val KEY_ALIAS = "silldocket_blogger_token_key"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_IV_LENGTH = 12
    }
}
