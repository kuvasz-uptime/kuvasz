package com.kuvaszuptime.kuvasz.security

import com.kuvaszuptime.kuvasz.util.UIDefaults.STATUS_PAGE_PATH
import io.micronaut.http.HttpHeaders
import io.micronaut.http.HttpRequest
import io.micronaut.http.MutableHttpResponse
import io.micronaut.http.annotation.ResponseFilter
import io.micronaut.http.annotation.ServerFilter

/**
 * Adds the security related headers to every response. The pages of Kuvasz can't be embedded by other sites (to
 * prevent clickjacking), except for the public status pages, which are meant to be embeddable anywhere.
 **/
@ServerFilter("/**")
class SecurityHeadersFilter {

    companion object {
        const val X_CONTENT_TYPE_OPTIONS = "X-Content-Type-Options"
        const val X_FRAME_OPTIONS = "X-Frame-Options"
        const val NOSNIFF = "nosniff"
        const val SAME_ORIGIN = "SAMEORIGIN"
        const val FRAME_ANCESTORS_SELF = "frame-ancestors 'self'"
    }

    @ResponseFilter
    fun addSecurityHeaders(request: HttpRequest<*>, response: MutableHttpResponse<*>) {
        response.setHeaderIfMissing(X_CONTENT_TYPE_OPTIONS, NOSNIFF)
        if (!request.hasStatusPagePath()) {
            // X-Frame-Options is only there for the browsers that don't support the frame-ancestors directive
            response.setHeaderIfMissing(HttpHeaders.CONTENT_SECURITY_POLICY, FRAME_ANCESTORS_SELF)
            response.setHeaderIfMissing(X_FRAME_OPTIONS, SAME_ORIGIN)
        }
    }

    private fun HttpRequest<*>.hasStatusPagePath() = path == STATUS_PAGE_PATH || path.startsWith("$STATUS_PAGE_PATH/")

    private fun MutableHttpResponse<*>.setHeaderIfMissing(name: String, value: String) {
        if (!headers.contains(name)) header(name, value)
    }
}
