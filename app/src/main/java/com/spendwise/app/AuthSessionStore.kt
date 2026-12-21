package com.spendwise.app

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private const val DEFAULT_TOKEN_LIFETIME_SECONDS = 3600L

internal data class AuthSession(
    val accessToken: String,
    val refreshToken: String,
    val expiresAtEpochSeconds: Long,
    val userId: String,
    val email: String,
    val displayName: String
)

internal fun createAuthSession(
    accessToken: String,
    refreshToken: String,
    expiresInSeconds: Long?,
    expiresAtEpochSeconds: Long?,
    userId: String?,
    email: String?,
    displayName: String?
): AuthSession {
    val claims = accessToken.jwtClaims()
    val resolvedUserId = userId?.takeIf(String::isNotBlank)
        ?: claims?.optString("sub")?.takeIf(String::isNotBlank)
        ?: error("Supabase session did not include a user ID")
    val resolvedEmail = claims?.optString("email")?.takeIf(String::isNotBlank)
        ?: email?.takeIf(String::isNotBlank).orEmpty()
    val metadataName = claims?.optJSONObject("user_metadata")
        ?.optString("display_name")
        ?.takeIf(String::isNotBlank)
    val resolvedName = metadataName
        ?: displayName?.takeIf(String::isNotBlank)
        ?: resolvedEmail.substringBefore("@").takeIf(String::isNotBlank).orEmpty()
    val tokenExpiry = claims?.optLong("exp")?.takeIf { it > 0 }
    val now = System.currentTimeMillis() / 1000
    val expiryCandidates = listOfNotNull(
        expiresAtEpochSeconds?.takeIf { it > 0 },
        expiresInSeconds?.takeIf { it > 0 }?.let { now + it },
        tokenExpiry
    )
    val expiresAt = expiryCandidates.minOrNull()
        ?: now + DEFAULT_TOKEN_LIFETIME_SECONDS

    return AuthSession(
        accessToken = accessToken,
        refreshToken = refreshToken,
        expiresAtEpochSeconds = expiresAt,
        userId = resolvedUserId,
        email = resolvedEmail,
        displayName = resolvedName
    )
}

internal fun String.jwtClaims(): JSONObject? {
    val payload = split(".").getOrNull(1) ?: return null
    return try {
        val decoded = Base64.decode(payload, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        JSONObject(String(decoded, StandardCharsets.UTF_8))
    } catch (_: IllegalArgumentException) {
        null
    } catch (_: org.json.JSONException) {
        null
    }
}

internal object AuthSessionStore {
    private const val SESSION_PREFERENCES = "secure_auth_session"
    private const val SESSION_KEY = "encrypted_payload"
    private const val LEGACY_PREFERENCES = "auth"
    private const val KEY_ALIAS = "com.spendwise.auth.session.v1"
    private const val ANDROID_KEY_STORE = "AndroidKeyStore"
    private const val GCM_IV_LENGTH_BYTES = 12
    private const val GCM_TAG_LENGTH_BITS = 128
    fun load(context: Context): AuthSession? {
        val encryptedPayload = securePreferences(context).getString(SESSION_KEY, null)
        if (!encryptedPayload.isNullOrBlank()) {
            val session = decrypt(encryptedPayload)
            if (
                context.getSharedPreferences(LEGACY_PREFERENCES, Context.MODE_PRIVATE)
                    .all.isNotEmpty()
            ) {
                clearLegacyPreferences(context)
            }
            return session
        }
        return migrateLegacySession(context)
    }

    fun save(context: Context, session: AuthSession) {
        require(session.accessToken.isNotBlank()) { "Access token is missing" }
        require(session.userId.isNotBlank()) { "Signed-in user is missing" }
        val payload = JSONObject()
            .put("access_token", session.accessToken)
            .put("refresh_token", session.refreshToken)
            .put("expires_at", session.expiresAtEpochSeconds)
            .put("user_id", session.userId)
            .put("email", session.email)
            .put("display_name", session.displayName)
            .toString()
        val encrypted = encrypt(payload)
        check(securePreferences(context).edit().putString(SESSION_KEY, encrypted).commit()) {
            "Could not save the encrypted sign-in session"
        }
    }

    fun clear(context: Context) {
        val payloadRemoved = securePreferences(context).edit().remove(SESSION_KEY).commit()
        val legacyRemoved = context.getSharedPreferences(LEGACY_PREFERENCES, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        deleteKey()
        check(payloadRemoved && legacyRemoved) { "Could not completely clear the sign-in session" }
    }

    private fun migrateLegacySession(context: Context): AuthSession? {
        val legacy = context.getSharedPreferences(LEGACY_PREFERENCES, Context.MODE_PRIVATE)
        val accessToken = legacy.getString("access_token", null)
        if (accessToken.isNullOrBlank()) {
            if (legacy.all.isNotEmpty()) clearLegacyPreferences(context)
            return null
        }
        val claims = accessToken.jwtClaims()
        val email = legacy.getString("email", null)
            ?: claims?.optString("email").orEmpty()
        val session = createAuthSession(
            accessToken = accessToken,
            refreshToken = legacy.getString("refresh_token", null).orEmpty(),
            expiresInSeconds = null,
            expiresAtEpochSeconds = null,
            userId = legacy.getString("user_id", null),
            email = email,
            displayName = legacy.getString("display_name", null)
        )
        save(context, session)
        clearLegacyPreferences(context)
        return session
    }

    private fun clearLegacyPreferences(context: Context) {
        check(
            context.getSharedPreferences(LEGACY_PREFERENCES, Context.MODE_PRIVATE)
                .edit()
                .clear()
                .commit()
        ) { "Could not remove the legacy unencrypted sign-in session" }
    }

    private fun encrypt(plaintext: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val encryptedBytes = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))
        val iv = cipher.iv
        val combined = ByteArray(iv.size + encryptedBytes.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(encryptedBytes, 0, combined, iv.size, encryptedBytes.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    private fun decrypt(payload: String): AuthSession {
        val combined = Base64.decode(payload, Base64.NO_WRAP)
        if (combined.size <= GCM_IV_LENGTH_BYTES) {
            throw GeneralSecurityException("Encrypted sign-in session is incomplete")
        }
        val iv = combined.copyOfRange(0, GCM_IV_LENGTH_BYTES)
        val encryptedBytes = combined.copyOfRange(GCM_IV_LENGTH_BYTES, combined.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
        val json = JSONObject(String(cipher.doFinal(encryptedBytes), StandardCharsets.UTF_8))
        return AuthSession(
            accessToken = json.getString("access_token"),
            refreshToken = json.optString("refresh_token"),
            expiresAtEpochSeconds = json.optLong("expires_at"),
            userId = json.getString("user_id"),
            email = json.optString("email"),
            displayName = json.optString("display_name")
        )
    }

    @Synchronized
    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEY_STORE)
        keyGenerator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return keyGenerator.generateKey()
    }

    private fun deleteKey() {
        val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
        if (keyStore.containsAlias(KEY_ALIAS)) keyStore.deleteEntry(KEY_ALIAS)
    }

    private fun securePreferences(context: Context) =
        context.getSharedPreferences(SESSION_PREFERENCES, Context.MODE_PRIVATE)
}
