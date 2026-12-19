package com.kuvaszuptime.kuvasz.security

import com.kuvaszuptime.kuvasz.DatabaseBehaviorSpec
import com.kuvaszuptime.kuvasz.mocks.createStatusPage
import com.kuvaszuptime.kuvasz.security.SecurityHeadersFilter.Companion.FRAME_ANCESTORS_SELF
import com.kuvaszuptime.kuvasz.security.SecurityHeadersFilter.Companion.NOSNIFF
import com.kuvaszuptime.kuvasz.security.SecurityHeadersFilter.Companion.SAME_ORIGIN
import com.kuvaszuptime.kuvasz.security.SecurityHeadersFilter.Companion.X_CONTENT_TYPE_OPTIONS
import com.kuvaszuptime.kuvasz.security.SecurityHeadersFilter.Companion.X_FRAME_OPTIONS
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith
import io.micronaut.context.annotation.Property
import io.micronaut.http.HttpHeaders
import io.micronaut.http.HttpRequest
import io.micronaut.http.HttpResponse
import io.micronaut.http.HttpStatus
import io.micronaut.http.client.HttpClient
import io.micronaut.http.client.annotation.Client
import io.micronaut.http.client.exceptions.HttpClientResponseException
import io.micronaut.http.cookie.Cookie
import io.micronaut.test.extensions.kotest5.annotation.MicronautTest
import kotlinx.coroutines.reactive.awaitFirst

@MicronautTest
@Property(name = "micronaut.security.enabled", value = "true")
@Property(name = "admin-auth.username", value = TEST_USERNAME)
@Property(name = "admin-auth.password", value = TEST_PASSWORD)
@Property(name = "default-status-page.public", value = "true")
@Property(name = "micronaut.http.client.follow-redirects", value = "false")
class SecurityHeadersFilterTest(
    @Client("/") client: HttpClient,
) : DatabaseBehaviorSpec() {

    init {
        suspend fun headersOf(path: String): HttpHeaders = client.exchange(path).awaitFirst().headers

        fun HttpHeaders.shouldBeProtectedAgainstFraming() {
            get(X_CONTENT_TYPE_OPTIONS) shouldBe NOSNIFF
            get(HttpHeaders.CONTENT_SECURITY_POLICY) shouldBe FRAME_ANCESTORS_SELF
            get(X_FRAME_OPTIONS) shouldBe SAME_ORIGIN
        }

        fun HttpHeaders.shouldBeEmbeddable() {
            get(X_CONTENT_TYPE_OPTIONS) shouldBe NOSNIFF
            get(HttpHeaders.CONTENT_SECURITY_POLICY).shouldBeNull()
            get(X_FRAME_OPTIONS).shouldBeNull()
        }

        given("the pages and endpoints of the app") {

            `when`("the login page is requested") {
                val headers = headersOf("/login")

                then("it can't be framed by other sites, and its content type can't be sniffed") {
                    headers.shouldBeProtectedAgainstFraming()
                }
            }

            `when`("a public API endpoint is requested") {
                val headers = headersOf("/api/v2/health")

                then("it can't be framed by other sites, and its content type can't be sniffed") {
                    headers.shouldBeProtectedAgainstFraming()
                }
            }

            `when`("a secured API endpoint is requested anonymously") {
                val exception = shouldThrow<HttpClientResponseException> {
                    client.exchange("/api/v2/http-monitors").awaitFirst()
                }

                then("the error response gets the headers too") {
                    exception.status shouldBe HttpStatus.UNAUTHORIZED
                    exception.response.headers.shouldBeProtectedAgainstFraming()
                }
            }

            `when`("a cross-site request is rejected by another filter") {
                val request = HttpRequest.POST("/api/v2/monitors/import/yaml", "")
                    .cookie(Cookie.of("JWT", "irrelevant"))
                    .header(HttpHeaders.SEC_FETCH_SITE, "cross-site")
                val exception = shouldThrow<HttpClientResponseException> {
                    client.exchange(request).awaitFirst()
                }

                then("the rejection gets the headers too") {
                    exception.status shouldBe HttpStatus.FORBIDDEN
                    exception.response.headers.shouldBeProtectedAgainstFraming()
                }
            }

            `when`("the status pages of the admin UI are requested, whose path starts with the public ones'") {
                val response = client.exchange("/status-pages").awaitFirst()

                then("they can't be framed by other sites") {
                    response.status shouldBe HttpStatus.SEE_OTHER
                    response.headers.shouldBeProtectedAgainstFraming()
                }
            }

            `when`("static scripts and stylesheets are requested") {
                val script = client.exchange("/public/ext/js/htmx.2.0.11.min.js").awaitFirst()
                val stylesheet = client.exchange("/public/css/kuvasz.css").awaitFirst()

                then("they are served with their real content type, so nosniff doesn't block them") {
                    script.headers.get(HttpHeaders.CONTENT_TYPE).orEmpty() shouldStartWith "application/javascript"
                    stylesheet.headers.get(HttpHeaders.CONTENT_TYPE).orEmpty() shouldStartWith "text/css"
                    script.headers.get(X_CONTENT_TYPE_OPTIONS) shouldBe NOSNIFF
                    stylesheet.headers.get(X_CONTENT_TYPE_OPTIONS) shouldBe NOSNIFF
                }
            }
        }

        given("the public status pages") {

            `when`("the default status page is requested") {
                val headers = headersOf("/status")

                then("it can be embedded by any site") {
                    headers.shouldBeEmbeddable()
                }
            }

            `when`("a custom status page is requested") {
                val statusPage = createStatusPage(dslContext, public = true)
                val headers = headersOf("/status/${statusPage.slug}")

                then("it can be embedded by any site") {
                    headers.shouldBeEmbeddable()
                }
            }
        }

        given("a response that already has the headers") {

            `when`("the filter processes it") {
                val response = HttpResponse.ok<Any>()
                    .header(X_CONTENT_TYPE_OPTIONS, "custom")
                    .header(HttpHeaders.CONTENT_SECURITY_POLICY, "frame-ancestors 'none'")
                    .header(X_FRAME_OPTIONS, "DENY")
                SecurityHeadersFilter().addSecurityHeaders(HttpRequest.GET<Any>("/login"), response)

                then("it keeps the values of the response") {
                    response.headers.get(X_CONTENT_TYPE_OPTIONS) shouldBe "custom"
                    response.headers.get(HttpHeaders.CONTENT_SECURITY_POLICY) shouldBe "frame-ancestors 'none'"
                    response.headers.get(X_FRAME_OPTIONS) shouldBe "DENY"
                }
            }
        }
    }
}
