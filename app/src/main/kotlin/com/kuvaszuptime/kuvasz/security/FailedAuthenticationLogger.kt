package com.kuvaszuptime.kuvasz.security

import com.kuvaszuptime.kuvasz.util.loggerFor
import io.micronaut.context.annotation.Requires
import io.micronaut.core.order.Ordered
import io.micronaut.core.util.StringUtils
import io.micronaut.http.HttpRequest
import io.micronaut.http.MutableHttpResponse
import io.micronaut.http.annotation.ResponseFilter
import io.micronaut.http.annotation.ServerFilter
import io.micronaut.http.filter.ServerFilterPhase
import io.micronaut.http.server.util.ProxyHeaderParser
import io.micronaut.security.endpoints.LoginControllerConfiguration
import io.micronaut.security.token.cookie.AccessTokenCookieConfiguration
import io.micronaut.security.token.reader.HttpHeaderTokenReader

/**
 * Logs the requests that presented credentials (the login form, or a token in a header that Kuvasz reads, e.g. an API
 * key), but weren't authenticated by them, so tools like fail2ban can block the addresses that try to guess them. The
 * session cookie doesn't count as credentials, because every open browser sends an outdated one after a restart.
 **/
@ServerFilter("/**")
@Requires(property = "micronaut.security.enabled", value = StringUtils.TRUE)
@Requires(property = "app-config.log-failed-authentications", value = StringUtils.TRUE)
class FailedAuthenticationLogger(
    private val loginConfiguration: LoginControllerConfiguration,
    private val headerTokenReaders: List<HttpHeaderTokenReader>,
    private val cookieConfiguration: AccessTokenCookieConfiguration,
) : Ordered {

    companion object {
        private val logger = loggerFor<FailedAuthenticationLogger>()
    }

    // After CrossSiteRequestFilter, so the requests it rejects (before any authentication) aren't logged, but around
    // the security filter, so the final outcome of the authentication is known
    override fun getOrder(): Int = ServerFilterPhase.SECURITY.before() + 1

    @ResponseFilter
    fun logFailedAuthentication(request: HttpRequest<*>, response: MutableHttpResponse<*>) {
        val isAuthenticated = request.userPrincipal.isPresent ||
            response.getCookie(cookieConfiguration.cookieName).isPresent
        if (!request.presentsCredentials() || isAuthenticated) return

        logger.warn("Failed authentication attempt ${request.describeClient()} (${request.method} [${request.path}])")
    }

    private fun HttpRequest<*>.presentsCredentials() =
        isRoutedTo(loginConfiguration.path) || headerTokenReaders.any { it.findToken(this).isPresent }

    /**
     * The address of the connection comes first, because unlike the forwarded addresses, the client can't fake it, so
     * tools like fail2ban can't be tricked into banning someone else
     */
    private fun HttpRequest<*>.describeClient(): String {
        // The parser throws on some malformed headers, which must not prevent the logging of the attempt
        val forwardedFor = runCatching { ProxyHeaderParser(this).getFor() }.getOrNull()
        val forwarding = when {
            forwardedFor == null -> "unreadable forwarded-for header"
            forwardedFor.isEmpty() -> "no forwarded-for header"
            else -> "forwarded for: $forwardedFor"
        }
        return "from [${remoteAddress.hostString}], $forwarding"
    }
}
