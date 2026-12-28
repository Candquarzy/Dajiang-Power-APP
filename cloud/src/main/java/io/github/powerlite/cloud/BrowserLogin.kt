package io.github.powerlite.cloud

import android.content.Context
import android.content.Intent
import android.net.Uri
import net.openid.appauth.*
import java.io.Closeable
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/** Configuration from a provider's native-app registration. No built-in DJI endpoints. */
class Registration(
    val authorize: Uri,
    val token: Uri,
    val callback: Uri,
    val clientId: String,
    val scopes: Set<String>
) {
    init {
        require(clientId.isNotBlank() && scopes.isNotEmpty())
        require(scopes.all { scope -> scope.isNotBlank() && scope.none { it.isWhitespace() } })
        for (uri in listOf(authorize, token, callback)) {
            require(uri.scheme == "https" && !uri.host.isNullOrEmpty() && uri.userInfo == null &&
                uri.fragment == null && uri.query == null)
        }
        require(!callback.path.isNullOrBlank())
    }
}

internal fun Registration.request(): AuthorizationRequest {
    val endpoints = AuthorizationServiceConfiguration(authorize, token)
    return AuthorizationRequest.Builder(endpoints, clientId, ResponseTypeValues.CODE, callback)
        .setScopes(scopes)
        .build()
        .also { check(it.codeVerifier != null && it.codeVerifierChallengeMethod == "S256" && it.state != null) }
}

/** One in-memory browser authorization per instance. Own this in a lifecycle-scoped holder. */
class BrowserLogin internal constructor(
    private val registration: Registration,
    private val service: AuthorizationService
) : Closeable {
    constructor(context: Context, registration: Registration) :
        this(registration, AuthorizationService(context.applicationContext))

    private var pending: AuthorizationRequest? = null
    private var session: AuthState? = null
    @Volatile private var generation = 0L
    private var closed = false

    internal fun prepare(): AuthorizationRequest {
        check(!closed)
        logout()
        return registration.request().also { pending = it }
    }

    fun begin(): Intent = service.getAuthorizationRequestIntent(prepare())

    /** Consume the result of the browser activity once. Ignore callbacks after logout. */
    fun finish(result: Intent?, complete: (Boolean) -> Unit) {
        val expected = pending ?: return complete(false)
        pending = null
        val response = result?.let { AuthorizationResponse.fromIntent(it) }
        if (response == null || response.state != expected.state || response.authorizationCode.isNullOrEmpty()
            || response.request.clientId != expected.clientId || response.request.redirectUri != expected.redirectUri) {
            return complete(false)
        }
        // Bind the exchange to the locally selected endpoints and verifier.
        val grant = AuthorizationResponse.Builder(expected)
            .setState(expected.state).setAuthorizationCode(response.authorizationCode).build()
        val attempt = generation
        service.performTokenRequest(grant.createTokenExchangeRequest()) { tokens, error ->
            if (attempt != generation) return@performTokenRequest complete(false)
            if (error != null || tokens?.accessToken.isNullOrBlank() ||
                !tokens?.tokenType.equals("Bearer", ignoreCase = true)) {
                complete(false)
            } else {
                session = AuthState(grant, tokens, null)
                complete(true)
            }
        }
    }

    internal fun withAuthorization(use: (String?) -> Unit) {
        val current = session ?: return use(null)
        current.performActionWithFreshTokens(service) { access, _, error ->
            if (current !== session) return@performActionWithFreshTokens use(null)
            if (error != null || access.isNullOrBlank()) {
                logout()
                use(null)
            } else use(access)
        }
    }

    /** Re-check this exact sign-in before and after each request, including token refresh. */
    internal fun authorizedProvider(api: PowerApi): PowerAccess {
        check(session != null)
        val original = generation
        return object : PowerAccess {
            override fun active() = generation == original
            private suspend fun <T> authorized(block: suspend (String) -> T): T {
                check(generation == original)
                val bearer = suspendCancellableCoroutine<String?> { continuation ->
                    withAuthorization { continuation.resume(it) }
                }
                check(generation == original && bearer != null)
                return block(bearer).also { check(generation == original) }
            }
            override suspend fun devices() = authorized { api.devices(it) }
            override suspend fun read(id: String) = authorized { api.read(it, id) }
            override suspend fun setAc(id: String, on: Boolean, requestId: String, valid: () -> Boolean) =
                authorized { if (valid()) api.setAc(it, id, on, requestId) else null }
        }
    }

    fun logout() {
        generation++
        pending = null
        session = null
    }

    override fun close() {
        logout()
        if (!closed) service.dispose()
        closed = true
    }
}
