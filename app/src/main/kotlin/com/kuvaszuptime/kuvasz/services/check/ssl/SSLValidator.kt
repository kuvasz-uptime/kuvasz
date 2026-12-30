package com.kuvaszuptime.kuvasz.services.check.ssl

import com.kuvaszuptime.kuvasz.i18n.Messages
import com.kuvaszuptime.kuvasz.models.CheckFailedException
import com.kuvaszuptime.kuvasz.models.monitor.ssl.CertificateInfo
import com.kuvaszuptime.kuvasz.models.monitor.ssl.SSLValidationError
import com.kuvaszuptime.kuvasz.models.monitor.ssl.SSLValidationResult
import com.kuvaszuptime.kuvasz.services.check.findReason
import com.kuvaszuptime.kuvasz.services.check.unknownReason
import com.kuvaszuptime.kuvasz.services.proxy.ConfiguredProxy
import com.kuvaszuptime.kuvasz.services.proxy.ProxyRefusedException
import com.kuvaszuptime.kuvasz.services.proxy.ProxyTunnel
import com.kuvaszuptime.kuvasz.util.closeQuietly
import com.kuvaszuptime.kuvasz.util.loggerFor
import com.kuvaszuptime.kuvasz.util.toOffsetDateTime
import jakarta.inject.Inject
import jakarta.inject.Singleton
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.URI
import java.net.UnknownHostException
import java.security.cert.X509Certificate
import java.util.concurrent.TimeoutException
import javax.net.ssl.SSLParameters
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

@Singleton
class SSLValidator internal constructor(
    private val proxyTunnel: ProxyTunnel,
    private val socketFactory: SSLSocketFactory,
) {

    @Inject
    constructor(proxyTunnel: ProxyTunnel) : this(proxyTunnel, SSLSocketFactory.getDefault() as SSLSocketFactory)

    private val sslParameters = SSLParameters().apply {
        // Enable host verification
        endpointIdentificationAlgorithm = "HTTPS"
    }

    companion object {
        private const val SOCKET_TIMEOUT_MS = 5000
        private const val DEFAULT_SSL_PORT = 443
        private const val CONNECT_TIMED_OUT = "timed out"
        private const val CONNECTION_RESET = "Connection reset"
        private val logger = loggerFor<SSLValidator>()
    }

    /**
     * Validates the SSL certificate chain of the given HTTPS URL
     *
     * @param url The HTTPS URL to validate.
     * @param isUrlSensitive Whether the host of the URL has to be kept out of the logs and the error.
     * @param proxy The proxy to reach the URL through, or null for a direct connection.
     * @return An [SSLValidationResult.Invalid] with an SSLValidationError or an [SSLValidationResult.Valid] with a
     * CertificateInfo containing details of the server's certificate if the connection and chain validation succeed.
     */
    @Suppress("TooGenericExceptionCaught", "ReturnCount")
    fun validateHttps(url: URI, isUrlSensitive: Boolean, proxy: ConfiguredProxy? = null): SSLValidationResult {
        if (url.scheme.lowercase() != "https") {
            return SSLValidationResult.Invalid(SSLValidationError(Messages.checkErrorHttpsRequired()))
        }
        val displayHost = if (isUrlSensitive) Messages.maskedUrl() else url.host
        val start = System.currentTimeMillis()

        val result = try {
            createSocket(url, isUrlSensitive, proxy).use { sslSocket ->
                sslSocket.startHandshake()
                val session = sslSocket.session
                sslSocket.close()
                val certificates = session.peerCertificates.filterIsInstance<X509Certificate>()
                certificates.firstOrNull()?.let { peerCert ->
                    SSLValidationResult.Valid(CertificateInfo(validTo = peerCert.notAfter.toOffsetDateTime()))
                } ?: SSLValidationResult.Invalid(SSLValidationError(Messages.checkErrorCertificateMissing()))
            }
        } catch (ex: Exception) {
            val message = "SSL check for $displayHost failed with ${ex.javaClass.simpleName}"
            if (isUrlSensitive) logger.debug(message) else logger.debug(message, ex)
            SSLValidationResult.Invalid(SSLValidationError(ex.toSslErrorReason(isUrlSensitive)))
        }
        logger.debug("Finished SSL check for $displayHost in ${System.currentTimeMillis() - start} ms")
        return result
    }

    private fun createSocket(url: URI, isUrlSensitive: Boolean, proxy: ConfiguredProxy?): SSLSocket {
        val port = url.port.takeIf { it != -1 } ?: DEFAULT_SSL_PORT
        val socket = if (proxy == null) {
            socketFactory.createSocket(url.host, port)
        } else {
            val tunnel = try {
                proxyTunnel.open(proxy, url.host, port, SOCKET_TIMEOUT_MS)
            } catch (ex: IOException) {
                throw CheckFailedException(
                    Messages.proxyCheckFailed(proxy.name, ex.toSslErrorReason(isUrlSensitive)),
                    cause = ex,
                )
            }
            try {
                // Layering TLS over the tunnel keeps the target's name for SNI and for the hostname verification
                socketFactory.createSocket(tunnel, url.host, port, true)
            } catch (ex: IOException) {
                tunnel.closeQuietly()
                throw ex
            }
        } as SSLSocket
        socket.sslParameters = sslParameters
        socket.soTimeout = SOCKET_TIMEOUT_MS
        return socket
    }

    private fun Exception.toSslErrorReason(isUrlSensitive: Boolean): String =
        if (this is CheckFailedException) {
            message
        } else {
            findReason { it.certificateReason(isUrlSensitive) ?: it.connectionReason() }
                ?: unknownReason(isUrlSensitive)
        }

    private fun Throwable.connectionReason(): String? = when (this) {
        is UnknownHostException -> Messages.checkErrorUnknownHost()
        is SocketTimeoutException -> Messages.checkErrorResponseTimeout()
        // Only the name resolution of the proxy fails with this type
        is TimeoutException -> Messages.checkErrorHostResolutionTimeout()
        is NoRouteToHostException -> Messages.checkErrorHostUnreachable()
        is ProxyRefusedException -> Messages.checkErrorProxyRefused(answer)
        // The connect timeout of the operating system has the same type
        is ConnectException ->
            if (message.orEmpty().contains(CONNECT_TIMED_OUT)) {
                Messages.checkErrorConnectionTimeout()
            } else {
                Messages.checkErrorConnectionRefused()
            }

        is SocketException ->
            Messages.checkErrorConnectionReset().takeIf { message.orEmpty().contains(CONNECTION_RESET) }

        else -> null
    }
}
