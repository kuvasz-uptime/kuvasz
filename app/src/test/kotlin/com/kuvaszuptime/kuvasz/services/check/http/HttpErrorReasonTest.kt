package com.kuvaszuptime.kuvasz.services.check.http

import com.kuvaszuptime.kuvasz.i18n.Messages
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.micronaut.http.client.exceptions.ContentLengthExceededException
import io.micronaut.http.client.exceptions.HttpClientException
import io.micronaut.http.client.exceptions.ReadTimeoutException
import io.micronaut.http.client.exceptions.ResponseClosedException
import io.netty.channel.ConnectTimeoutException
import io.netty.handler.proxy.ProxyConnectException
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketException
import java.net.UnknownHostException
import java.nio.channels.UnresolvedAddressException
import java.security.cert.CertificateException
import java.security.cert.CertificateExpiredException
import javax.net.ssl.SSLHandshakeException

private const val TARGET = "secret.example/10.0.0.5:443"

class HttpErrorReasonTest : FunSpec({

    fun connectError(cause: Exception) = HttpClientException("Connect Error: $TARGET", cause)

    fun tlsError(cause: Exception) = connectError(SSLHandshakeException(TARGET).apply { initCause(cause) })

    listOf(
        ReadTimeoutException.TIMEOUT_EXCEPTION to Messages.checkErrorResponseTimeout(),
        ResponseClosedException(TARGET) to Messages.checkErrorConnectionClosed(),
        ContentLengthExceededException(TARGET) to Messages.checkErrorResponseTooLarge(),
        connectError(UnknownHostException(TARGET)) to Messages.checkErrorUnknownHost(),
        connectError(UnresolvedAddressException()) to Messages.checkErrorUnknownHost(),
        connectError(NoRouteToHostException(TARGET)) to Messages.checkErrorHostUnreachable(),
        connectError(ConnectTimeoutException("connection timed out after 2000 ms: $TARGET")) to
            Messages.checkErrorConnectionTimeout(),
        connectError(ProxyConnectException("http, none, proxy => $TARGET, timeout")) to
            Messages.checkErrorConnectionTimeout(),
        connectError(ConnectException("Connection refused: $TARGET")) to Messages.checkErrorConnectionRefused(),
        connectError(SocketException("Connection reset by peer: $TARGET")) to Messages.checkErrorConnectionReset(),
        tlsError(CertificateExpiredException(TARGET)) to Messages.checkErrorCertificateExpired(),
    ).forEachIndexed { index, (error, reason) ->
        test("failure #$index (${error.javaClass.simpleName}) should have the reason: $reason") {
            error.toHttpErrorReason(isUrlSensitive = false) shouldBe reason
            error.toHttpErrorReason(isUrlSensitive = true) shouldBe reason
        }
    }

    test("an unknown TLS failure should only have its details if the URL is not sensitive") {
        val error = tlsError(CertificateException(TARGET))

        error.toHttpErrorReason(isUrlSensitive = false) shouldBe Messages.checkErrorTlsFailedWithMessage(TARGET)
        error.toHttpErrorReason(isUrlSensitive = true) shouldBe Messages.checkErrorTlsFailed()
    }

    listOf(
        IOException("Something about $TARGET") to "Something about $TARGET",
        IOException() to "IOException",
        ProxyConnectException() to "ProxyConnectException",
    ).forEach { (error, reason) ->
        test("unknown failure (${error.javaClass.simpleName}: ${error.message}) should have the reason: $reason") {
            error.toHttpErrorReason(isUrlSensitive = false) shouldBe reason
            error.toHttpErrorReason(isUrlSensitive = true) shouldBe Messages.checkErrorUnexpected()
        }
    }

    listOf(
        "407 Proxy Authentication Required" to "407 Proxy Authentication Required",
        "502 Can't reach $TARGET" to "502 Bad Gateway",
        "502 Upstream failed, status: $TARGET is unreachable" to "502 Bad Gateway",
        "CONNECTION_REFUSED(5)" to "CONNECTION_REFUSED(5)",
    ).forEach { (status, expectedStatus) ->
        test("the refusal of a proxy ($status) should only have its status: $expectedStatus") {
            val error = connectError(ProxyConnectException("http, none, proxy => $TARGET, status: $status"))

            listOf(true, false).forEach { isUrlSensitive ->
                error.toHttpErrorReason(isUrlSensitive) shouldBe Messages.checkErrorProxyRefused(expectedStatus)
            }
        }
    }
})
