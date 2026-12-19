package com.kuvaszuptime.kuvasz.security

import com.kuvaszuptime.kuvasz.controllers.API_V2_PREFIX
import com.kuvaszuptime.kuvasz.models.ServiceError
import com.kuvaszuptime.kuvasz.util.loggerFor
import io.micronaut.context.annotation.Requires
import io.micronaut.core.order.Ordered
import io.micronaut.core.util.StringUtils
import io.micronaut.http.HttpHeaders
import io.micronaut.http.HttpMethod
import io.micronaut.http.HttpRequest
import io.micronaut.http.HttpResponse
import io.micronaut.http.HttpStatus
import io.micronaut.http.annotation.RequestFilter
import io.micronaut.http.annotation.ServerFilter
import io.micronaut.http.filter.ServerFilterPhase
import io.micronaut.security.endpoints.LoginControllerConfiguration
import io.micronaut.security.token.cookie.AccessTokenCookieConfiguration

/**
 * Rejects the state-changing requests that carry the session cookie, but were initiated by another site (cross-site
 * request forgery). The SameSite attribute of the cookie doesn't cover the sites on the same registrable domain (e.g.
 * a sibling subdomain), and some browsers send a cookie without that attribute even cross-site.
 *
 * The browsers tell where a request comes from in the `Sec-Fetch-Site` header. Requests without it (non-browser
 * clients) or without the cookie (API key, bearer token) are never rejected. Neither are the OAuth endpoints, which are
 * protected by their own `state` parameter, nor the anonymous heartbeat endpoints of the push monitors.
 **/
@ServerFilter("/**")
@Requires(property = "micronaut.security.enabled", value = StringUtils.TRUE)
class CrossSiteRequestFilter(
    private val cookieConfiguration: AccessTokenCookieConfiguration,
    private val loginConfiguration: LoginControllerConfiguration,
) : Ordered {

    companion object {
        private val logger = loggerFor<CrossSiteRequestFilter>()

        private val REJECTED_SITES = setOf("cross-site", "same-site")
        private val SAFE_METHODS = setOf(HttpMethod.GET, HttpMethod.HEAD, HttpMethod.OPTIONS, HttpMethod.TRACE)
        private val EXCLUDED_PATH_PREFIXES = listOf("/oauth/", "$API_V2_PREFIX/push-monitors/heartbeats/")
    }

    override fun getOrder(): Int = ServerFilterPhase.SECURITY.before()

    @RequestFilter
    fun rejectCrossSiteRequests(request: HttpRequest<*>): HttpResponse<ServiceError>? {
        val isRejected = request.method !in SAFE_METHODS &&
            request.headers.get(HttpHeaders.SEC_FETCH_SITE)?.lowercase() in REJECTED_SITES &&
            (request.cookies.contains(cookieConfiguration.cookieName) || request.isRoutedTo(loginConfiguration.path)) &&
            EXCLUDED_PATH_PREFIXES.none { request.path.startsWith(it) }
        if (!isRejected) return null

        logger.warn("Rejected a cross-site ${request.method} request to [${request.path}]")
        return HttpResponse.status<ServiceError>(HttpStatus.FORBIDDEN)
            .body(ServiceError("Cross-site requests are not allowed"))
    }
}
