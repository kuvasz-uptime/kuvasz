package com.kuvaszuptime.kuvasz.services

import com.kuvaszuptime.kuvasz.i18n.Messages
import com.kuvaszuptime.kuvasz.models.dto.proxy.ProxyType
import com.kuvaszuptime.kuvasz.models.monitor.ssl.SSLValidationResult
import com.kuvaszuptime.kuvasz.services.check.ssl.SSLValidator
import com.kuvaszuptime.kuvasz.services.network.BoundedHostnameResolver
import com.kuvaszuptime.kuvasz.services.network.SystemHostnameResolver
import com.kuvaszuptime.kuvasz.services.proxy.ConfiguredProxy
import com.kuvaszuptime.kuvasz.services.proxy.ProxyRefusedException
import com.kuvaszuptime.kuvasz.services.proxy.ProxyTunnel
import com.kuvaszuptime.kuvasz.util.toUri
import io.kotest.assertions.retry
import io.kotest.core.spec.style.StringSpec
import io.kotest.data.forAll
import io.kotest.data.headers
import io.kotest.data.row
import io.kotest.data.table
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith
import io.kotest.matchers.types.shouldBeInstanceOf
import io.mockk.every
import io.mockk.mockk
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.ServerSocket
import java.net.SocketException
import java.net.SocketTimeoutException
import java.security.cert.CertificateExpiredException
import java.util.concurrent.TimeoutException
import javax.net.ssl.SSLException
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import kotlin.concurrent.thread
import kotlin.time.Duration.Companion.minutes

class SSLValidatorTest : StringSpec(
    {
        val validator = SSLValidator(ProxyTunnel(BoundedHostnameResolver(SystemHostnameResolver())))

        // Depends on external sites
        "validate should return the right result".config(enabled = false) {
            retry(maxRetry = 3, timeout = 3.minutes) {
                table(
                    headers("url", "isValid"),
                    row("https://kuvasz-uptime.dev", true),

                    row("https://test-ev-rsa.ssl.com/", true),
                    row("https://test-dv-rsa.ssl.com/", true),
                    row("https://test-ev-ecc.ssl.com/", true),
                    row("https://test-dv-ecc.ssl.com/", true),

                    row("https://sha256.badssl.com/", true),
                    row("https://ecc256.badssl.com/", true),
                    row("https://ecc384.badssl.com/", true),
                    row("https://rsa2048.badssl.com/", true),
                    row("https://rsa4096.badssl.com/", true),

                    row("http://test-ev-rsa.ssl.com/", false),
                    row("https://expired-rsa-dv.ssl.com", false),
                    row("https://expired-rsa-ev.ssl.com", false),
                    row("https://expired-ecc-dv.ssl.com", false),
                    row("https://expired-ecc-ev.ssl.com", false),

                    row("https://expired.badssl.com/", false),
                    row("https://wrong.host.badssl.com/", false),
                    row("https://self-signed.badssl.com/", false),
                    row("https://untrusted-root.badssl.com/", false),
                    row("https://no-common-name.badssl.com/", false),
                    row("https://no-subject.badssl.com/", false),
                    row("https://incomplete-chain.badssl.com/", false)
                ).forAll { url, isValid ->
                    val result = validator.validateHttps(url.toUri(), isUrlSensitive = false)

                    if (isValid) {
                        result.shouldBeInstanceOf<SSLValidationResult.Valid>()
                    } else {
                        result.shouldBeInstanceOf<SSLValidationResult.Invalid>()
                    }
                }
            }
        }

        fun errorOf(url: String, isUrlSensitive: Boolean): String? =
            validator.validateHttps(url.toUri(), isUrlSensitive)
                .shouldBeInstanceOf<SSLValidationResult.Invalid>()
                .error.message

        fun validatorFailingWith(failure: IOException): SSLValidator {
            val socketFactory = mockk<SSLSocketFactory>()
            every { socketFactory.createSocket(any<String>(), any<Int>()) } throws failure
            return SSLValidator(mockk<ProxyTunnel>(), socketFactory)
        }

        fun SSLValidator.errorOf(isUrlSensitive: Boolean): String? =
            validateHttps("https://secret.example".toUri(), isUrlSensitive)
                .shouldBeInstanceOf<SSLValidationResult.Invalid>()
                .error.message

        listOf(true, false).forEach { isUrlSensitive ->
            "the error of a closed port should not contain the host (sensitive: $isUrlSensitive)" {
                val closedPort = ServerSocket(0).use { it.localPort }

                errorOf("https://localhost:$closedPort", isUrlSensitive) shouldBe Messages.checkErrorConnectionRefused()
            }

            "the error of an unknown host should not contain the host (sensitive: $isUrlSensitive)" {
                errorOf("https://does-not-exist.invalid", isUrlSensitive) shouldBe Messages.checkErrorUnknownHost()
            }

            "the error of a server without TLS should be a TLS failure (sensitive: $isUrlSensitive)" {
                ServerSocket(0).use { server ->
                    thread(isDaemon = true) {
                        server.accept().use { socket ->
                            socket.getInputStream().read()
                            socket.getOutputStream().write("this is not TLS".toByteArray())
                            socket.getOutputStream().flush()
                            // Closing it with unread input would reset the connection
                            while (socket.getInputStream().read() != -1) Unit
                        }
                    }

                    val error = errorOf("https://localhost:${server.localPort}", isUrlSensitive).shouldNotBeNull()

                    if (isUrlSensitive) {
                        error shouldBe Messages.checkErrorTlsFailed()
                    } else {
                        error shouldStartWith "${Messages.checkErrorTlsFailed()}: "
                    }
                }
            }
        }

        "the failure of the proxy should name the proxy" {
            val closedPort = ServerSocket(0).use { it.localPort }
            val proxy = ConfiguredProxy("egress", ProxyType.HTTP, "localhost", closedPort, credentials = null)

            validator.validateHttps("https://example.com".toUri(), isUrlSensitive = true, proxy)
                .shouldBeInstanceOf<SSLValidationResult.Invalid>()
                .error.message shouldBe
                Messages.proxyCheckFailed("egress", Messages.checkErrorConnectionRefused())
        }

        "the refusal of the proxy should only have its answer, without the target" {
            val refusal = ProxyRefusedException("502 Bad Gateway", "The proxy refused to connect to secret.example:443")
            val proxyTunnel = mockk<ProxyTunnel>()
            every { proxyTunnel.open(any(), any(), any(), any()) } throws refusal
            val proxy = ConfiguredProxy("egress", ProxyType.HTTP, "localhost", 3128, credentials = null)

            SSLValidator(proxyTunnel).validateHttps("https://secret.example".toUri(), isUrlSensitive = true, proxy)
                .shouldBeInstanceOf<SSLValidationResult.Invalid>()
                .error.message shouldBe
                Messages.proxyCheckFailed("egress", Messages.checkErrorProxyRefused("502 Bad Gateway"))
        }

        listOf(
            SocketTimeoutException("Read timed out") to Messages.checkErrorResponseTimeout(),
            IOException("too slow", TimeoutException()) to Messages.checkErrorHostResolutionTimeout(),
            NoRouteToHostException("No route to host") to Messages.checkErrorHostUnreachable(),
            ConnectException("Operation timed out") to Messages.checkErrorConnectionTimeout(),
            ConnectException() to Messages.checkErrorConnectionRefused(),
            SocketException("Connection reset") to Messages.checkErrorConnectionReset(),
            SocketException() to Messages.checkErrorUnexpected(),
            IOException("Something unknown") to Messages.checkErrorUnexpected(),
            SSLException("handshake", CertificateExpiredException()) to Messages.checkErrorCertificateExpired(),
        ).forEachIndexed { index, (failure, reason) ->
            "connection failure #$index (${failure.javaClass.simpleName}) should have the reason: $reason" {
                validatorFailingWith(failure).errorOf(isUrlSensitive = true) shouldBe reason
            }
        }

        "the message of an unknown failure should only be used if the URL is not sensitive" {
            val failingValidator = validatorFailingWith(SocketException("Something about secret.example"))

            failingValidator.errorOf(isUrlSensitive = false) shouldBe "Something about secret.example"
            failingValidator.errorOf(isUrlSensitive = true) shouldBe Messages.checkErrorUnexpected()
        }

        "a server without a certificate should be rejected" {
            val socket = mockk<SSLSocket>(relaxed = true)
            every { socket.session.peerCertificates } returns emptyArray()
            val socketFactory = mockk<SSLSocketFactory>()
            every { socketFactory.createSocket(any<String>(), any<Int>()) } returns socket

            SSLValidator(mockk<ProxyTunnel>(), socketFactory).errorOf(isUrlSensitive = false) shouldBe
                Messages.checkErrorCertificateMissing()
        }

        "a URL without HTTPS should be rejected" {
            errorOf("http://localhost", isUrlSensitive = false) shouldBe Messages.checkErrorHttpsRequired()
        }
    }
)
