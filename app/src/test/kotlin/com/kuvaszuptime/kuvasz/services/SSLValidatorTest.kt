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
import com.kuvaszuptime.kuvasz.util.elapsedMsSince
import com.kuvaszuptime.kuvasz.util.toUri
import io.kotest.assertions.retry
import io.kotest.core.spec.style.StringSpec
import io.kotest.data.forAll
import io.kotest.data.headers
import io.kotest.data.row
import io.kotest.data.table
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.ints.shouldBeInRange
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith
import io.kotest.matchers.types.shouldBeInstanceOf
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.SocketTimeoutException
import java.security.cert.CertificateExpiredException
import java.security.cert.X509Certificate
import java.util.Date
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import javax.net.ssl.SSLException
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import kotlin.concurrent.thread
import kotlin.time.Duration.Companion.minutes

/**
 * Starts a TLS handshake message that it never finishes: every byte arrives well within the read timeout of a single
 * read, so only a limit on the whole handshake can stop waiting for it.
 */
private class TricklingTlsServer : AutoCloseable {

    private val server = ServerSocket(0)
    private val disconnected = CountDownLatch(1)

    val port: Int = server.localPort

    init {
        thread(isDaemon = true) {
            runCatching {
                server.accept().use { socket ->
                    socket.getInputStream().read()
                    val output = socket.getOutputStream()
                    output.write(HANDSHAKE_RECORD_HEADER)
                    repeat(TRICKLED_BYTES) {
                        output.write(0)
                        Thread.sleep(TRICKLE_DELAY_MS)
                    }
                }
            }.onFailure { disconnected.countDown() }
        }
    }

    fun awaitDisconnect(): Boolean = disconnected.await(2, TimeUnit.SECONDS)

    override fun close() = server.close()

    companion object {
        private const val TRICKLED_BYTES = 100
        private const val TRICKLE_DELAY_MS = 50L
        const val TOTAL_DURATION_MS = TRICKLED_BYTES * TRICKLE_DELAY_MS.toInt()

        // A TLS 1.2 handshake record that announces a 16 KB body
        private val HANDSHAKE_RECORD_HEADER = byteArrayOf(0x16, 0x03, 0x03, 0x40, 0x00)
    }
}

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
            every { socketFactory.createSocket() } throws failure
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
            every { socketFactory.createSocket() } returns socket

            SSLValidator(mockk<ProxyTunnel>(), socketFactory).errorOf(isUrlSensitive = false) shouldBe
                Messages.checkErrorCertificateMissing()
        }

        listOf(true, false).forEach { isProxied ->
            listOf(true, false).forEach { isUrlSensitive ->
                "a trickled handshake should time out (proxied: $isProxied, sensitive: $isUrlSensitive)" {
                    TricklingTlsServer().use { server ->
                        val proxyTunnel = mockk<ProxyTunnel>()
                        every { proxyTunnel.open(any(), any(), any(), any()) } answers {
                            Socket("localhost", server.port)
                        }
                        val proxy = ConfiguredProxy("egress", ProxyType.HTTP, "localhost", 3128, credentials = null)
                        val impatientValidator = SSLValidator(
                            proxyTunnel = proxyTunnel,
                            socketFactory = SSLSocketFactory.getDefault() as SSLSocketFactory,
                            totalTimeoutMs = 500,
                        )
                        val start = System.nanoTime()

                        val result = impatientValidator.validateHttps(
                            url = "https://localhost:${server.port}".toUri(),
                            isUrlSensitive = isUrlSensitive,
                            proxy = proxy.takeIf { isProxied },
                        )

                        elapsedMsSince(start) shouldBeInRange 500..TricklingTlsServer.TOTAL_DURATION_MS / 2
                        result.shouldBeInstanceOf<SSLValidationResult.Invalid>()
                            .error.message shouldBe Messages.checkErrorResponseTimeout()
                        // Otherwise the connection would outlive the check
                        server.awaitDisconnect().shouldBeTrue()
                    }
                }
            }
        }

        "a connect timeout should not be reported as a missing response" {
            val socket = mockk<SSLSocket>(relaxed = true)
            every { socket.connect(any(), any()) } throws SocketTimeoutException("Connect timed out")
            val socketFactory = mockk<SSLSocketFactory>()
            every { socketFactory.createSocket() } returns socket

            SSLValidator(mockk<ProxyTunnel>(), socketFactory).errorOf(isUrlSensitive = false) shouldBe
                Messages.checkErrorConnectionTimeout()
            verify { socket.close() }
        }

        listOf(true, false).forEach { isUrlSensitive ->
            "a host that can't be parsed should be rejected (sensitive: $isUrlSensitive)" {
                errorOf("https://my_service", isUrlSensitive) shouldBe Messages.checkErrorUnknownHost()
            }
        }

        "closing the validator should not change the result of a running check" {
            val handshakeStarted = CountDownLatch(1)
            val targetAnswered = CountDownLatch(1)
            val certificate = mockk<X509Certificate> { every { notAfter } returns Date() }
            val socket = mockk<SSLSocket>(relaxed = true)
            every { socket.session.peerCertificates } returns arrayOf(certificate)
            every { socket.startHandshake() } answers {
                handshakeStarted.countDown()
                targetAnswered.await()
            }
            val socketFactory = mockk<SSLSocketFactory>()
            every { socketFactory.createSocket() } returns socket
            val closedValidator = SSLValidator(mockk<ProxyTunnel>(), socketFactory)

            val result = CompletableFuture.supplyAsync {
                closedValidator.validateHttps("https://localhost".toUri(), isUrlSensitive = false)
            }
            handshakeStarted.await(5, TimeUnit.SECONDS).shouldBeTrue()
            closedValidator.close()
            targetAnswered.countDown()

            result.get(5, TimeUnit.SECONDS).shouldBeInstanceOf<SSLValidationResult.Valid>()
        }

        "a URL without HTTPS should be rejected" {
            errorOf("http://localhost", isUrlSensitive = false) shouldBe Messages.checkErrorHttpsRequired()
        }
    }
)
