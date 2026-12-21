package com.spendwise.app

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import retrofit2.HttpException
import java.io.IOException

internal class AuthSessionExpiredException(message: String) : IllegalStateException(message)

internal object AuthSessionManager {
    private const val REFRESH_WINDOW_SECONDS = 60L
    private val refreshMutex = Mutex()
    private val mutableSession = MutableStateFlow<AuthSession?>(null)
    val session: StateFlow<AuthSession?> = mutableSession.asStateFlow()

    fun publish(session: AuthSession?) {
        mutableSession.value = session
    }

    suspend fun validSession(context: Context): AuthSession = refreshMutex.withLock {
        val current = try {
            mutableSession.value ?: withContext(Dispatchers.IO) { AuthSessionStore.load(context) }
                ?: run {
                    publish(null)
                    throw AuthSessionExpiredException("Session has expired. Sign in again.")
                }
        } catch (error: CancellationException) {
            throw error
        } catch (error: AuthSessionExpiredException) {
            throw error
        } catch (error: Exception) {
            try {
                invalidate(context)
            } finally {
                publish(null)
            }
            throw IllegalStateException("Saved sign-in session could not be decrypted. Sign in again.", error)
        }

        val now = System.currentTimeMillis() / 1000
        if (current.expiresAtEpochSeconds > now + REFRESH_WINDOW_SECONDS) {
            publish(current)
            return@withLock current
        }

        if (current.refreshToken.isBlank()) {
            if (current.expiresAtEpochSeconds > now) {
                publish(current)
                return@withLock current
            }
            invalidate(context)
            throw AuthSessionExpiredException("Session expired and no refresh token is available. Sign in again.")
        }

        try {
            val response = SupabaseAuthApi.refresh(current.refreshToken)
            val accessToken = response.access_token
                ?.takeIf(String::isNotBlank)
                ?: error("Supabase refresh did not return an access token")
            val refreshed = createAuthSession(
                accessToken = accessToken,
                refreshToken = response.refresh_token?.takeIf(String::isNotBlank) ?: current.refreshToken,
                expiresInSeconds = response.expires_in,
                expiresAtEpochSeconds = response.expires_at,
                userId = response.user?.id ?: current.userId,
                email = response.user?.email ?: current.email,
                displayName = response.user?.user_metadata?.get("display_name") ?: current.displayName
            )
            withContext(Dispatchers.IO) { AuthSessionStore.save(context, refreshed) }
            publish(refreshed)
            refreshed
        } catch (error: CancellationException) {
            throw error
        } catch (error: HttpException) {
            if (error.code() in INVALID_REFRESH_CODES && current.expiresAtEpochSeconds <= now) {
                invalidate(context)
                throw AuthSessionExpiredException("Session expired. Sign in again.")
            }
            if (current.expiresAtEpochSeconds > now) {
                publish(current)
                current
            } else {
                throw error
            }
        } catch (error: IOException) {
            if (current.expiresAtEpochSeconds > now) {
                publish(current)
                current
            } else {
                throw error
            }
        }
    }

    private suspend fun invalidate(context: Context) {
        try {
            withContext(Dispatchers.IO) { AuthSessionStore.clear(context) }
        } finally {
            publish(null)
        }
    }

    private val INVALID_REFRESH_CODES = setOf(400, 401, 403)
}
