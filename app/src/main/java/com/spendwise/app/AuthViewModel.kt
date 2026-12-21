package com.spendwise.app

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import retrofit2.HttpException
import java.io.IOException
import javax.net.ssl.SSLHandshakeException

private data class SessionLoad(val session: AuthSession?, val errorMessage: String? = null)

class AuthViewModel(application: Application) : AndroidViewModel(application) {
    private val appContext = application.applicationContext
    private val initialSession = loadInitialSession()

    var isAuthenticated by mutableStateOf(initialSession.session != null)
        private set
    var isLoading by mutableStateOf(false)
        private set
    var errorMessage by mutableStateOf(initialSession.errorMessage)
        private set
    var requiresEmailConfirmation by mutableStateOf(false)
        private set
    var displayName by mutableStateOf(initialSession.session?.displayName.orEmpty())
        private set
    var email by mutableStateOf(initialSession.session?.email.orEmpty())
        private set
    var userId by mutableStateOf(initialSession.session?.userId.orEmpty())
        private set

    init {
        AuthSessionManager.publish(initialSession.session)
        viewModelScope.launch {
            AuthSessionManager.session.collect { session ->
                val wasAuthenticated = isAuthenticated
                applySession(session)
                if (wasAuthenticated && session == null) {
                    errorMessage = "Your session expired. Sign in again."
                }
            }
        }
    }

    fun signIn(email: String, password: String) {
        authenticate(email = email, password = password, isSignUp = false)
    }

    fun signUp(name: String, email: String, password: String) {
        authenticate(name.trim(), email, password, isSignUp = true)
    }

    fun signOut() {
        var storageError: Exception? = null
        try {
            AuthSessionStore.clear(appContext)
        } catch (error: Exception) {
            storageError = error
        }
        AuthSessionManager.publish(null)
        applySession(null)
        errorMessage = storageError?.let {
            "Signed out, but secure session cleanup failed: ${it.message ?: "storage error"}"
        }
        requiresEmailConfirmation = false
    }

    fun clearError() {
        errorMessage = null
    }

    fun handleAuthCallback(uri: Uri) {
        if (uri.scheme != "spendwise" || uri.host != "auth" || uri.path != "/callback") {
            errorMessage = "This is not a valid SpendWise sign-in callback."
            return
        }
        val values = parseParameters(uri.encodedQuery) + parseParameters(uri.encodedFragment)
        val callbackError = values["error_description"] ?: values["error"]
        if (!callbackError.isNullOrBlank()) {
            errorMessage = "Email confirmation failed: $callbackError"
            return
        }

        val accessToken = values["access_token"]
        val refreshToken = values["refresh_token"]
        if (accessToken.isNullOrBlank() || refreshToken.isNullOrBlank()) {
            errorMessage = "Email confirmation did not return a complete session. Sign in again or request a new link."
            return
        }

        try {
            val claims = accessToken.jwtClaims()
            val callbackUserId = claims?.optString("sub").orEmpty()
            val previousSession = AuthSessionStore.load(appContext)
                ?.takeIf { it.userId == callbackUserId }
            val session = createAuthSession(
                accessToken = accessToken,
                refreshToken = refreshToken,
                expiresInSeconds = values["expires_in"]?.toLongOrNull(),
                expiresAtEpochSeconds = values["expires_at"]?.toLongOrNull(),
                userId = callbackUserId,
                email = values["email"] ?: previousSession?.email,
                displayName = values["display_name"] ?: previousSession?.displayName
            )
            if (session.expiresAtEpochSeconds <= System.currentTimeMillis() / 1000) {
                error("Confirmation returned an expired session")
            }
            AuthSessionStore.save(appContext, session)
            AuthSessionManager.publish(session)
            applySession(session)
            requiresEmailConfirmation = false
            errorMessage = null
        } catch (error: Exception) {
            errorMessage = error.toAuthMessage()
        }
    }

    private fun authenticate(name: String = "", email: String, password: String, isSignUp: Boolean) {
        if (isSignUp && name.isBlank()) {
            errorMessage = "Enter your name."
            return
        }
        if (email.isBlank() || !email.contains("@")) {
            errorMessage = "Enter a valid email address."
            return
        }
        if (password.length < 6) {
            errorMessage = "Password must be at least 6 characters."
            return
        }
        viewModelScope.launch {
            isLoading = true
            errorMessage = null
            requiresEmailConfirmation = false
            try {
                val response = if (isSignUp) {
                    SupabaseAuthApi.signUp(name, email.trim(), password)
                } else {
                    SupabaseAuthApi.signIn(email.trim(), password)
                }
                val accessToken = response.access_token
                if (!accessToken.isNullOrBlank()) {
                    val refreshToken = response.refresh_token
                        ?.takeIf(String::isNotBlank)
                        ?: error("Supabase did not return a refresh token")
                    val session = createAuthSession(
                        accessToken = accessToken,
                        refreshToken = refreshToken,
                        expiresInSeconds = response.expires_in,
                        expiresAtEpochSeconds = response.expires_at,
                        userId = response.user?.id,
                        email = response.user?.email ?: email.trim(),
                        displayName = response.user?.user_metadata?.get("display_name") ?: name
                    )
                    withContext(Dispatchers.IO) { AuthSessionStore.save(appContext, session) }
                    AuthSessionManager.publish(session)
                    applySession(session)
                } else if (isSignUp) {
                    requiresEmailConfirmation = true
                } else {
                    errorMessage = "Authentication did not return a session."
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                errorMessage = error.toAuthMessage()
            } finally {
                isLoading = false
            }
        }
    }

    private fun loadInitialSession(): SessionLoad =
        try {
            SessionLoad(AuthSessionStore.load(appContext))
        } catch (error: Exception) {
            val cleanupError = try {
                AuthSessionStore.clear(appContext)
                null
            } catch (cleanup: Exception) {
                cleanup
            }
            val detail = cleanupError?.message?.let { " Cleanup failed: $it" }.orEmpty()
            SessionLoad(null, "Saved session could not be restored. Sign in again.$detail")
        }

    private fun applySession(session: AuthSession?) {
        isAuthenticated = session != null
        displayName = session?.displayName.orEmpty()
        email = session?.email.orEmpty()
        userId = session?.userId.orEmpty()
    }

    private fun parseParameters(encoded: String?): Map<String, String> =
        encoded.orEmpty()
            .split("&")
            .mapNotNull { part ->
                val separator = part.indexOf("=")
                if (separator <= 0) null
                else Uri.decode(part.substring(0, separator)) to
                    Uri.decode(part.substring(separator + 1))
            }
            .toMap()

    private fun Throwable.toAuthMessage(): String {
        var current: Throwable? = this
        while (current != null) {
            if (current is SSLHandshakeException ||
                current.message?.contains("Chain validation failed", ignoreCase = true) == true
            ) {
                return "Secure connection failed. Set the emulator date and time automatically, then cold boot the emulator and try again."
            }
            current = current.cause
        }
        return when (this) {
            is HttpException -> when (code()) {
                400 -> "Supabase rejected the request. The email may not be confirmed yet, or the link/session may have expired."
                422 -> "Supabase rejected the email or password. Check the values and try again."
                else -> "Supabase returned HTTP ${code()}. Try again."
            }
            is IOException -> "Could not reach Supabase. Check the emulator internet connection."
            else -> message ?: "Unable to contact Supabase."
        }
    }
}
