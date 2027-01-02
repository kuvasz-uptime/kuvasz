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
import jakarta.annotation.PreDestroy
import jakarta.inject.Inject
import jakarta.inject.Singleton
import java.io.IOException
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.NoRouteToHostException
import java.net.Socket
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.URI
import java.net.UnknownHostException
import java.security.cert.X509Certificate
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import javax.net.ssl.SSLParameters
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

@Singleton
class SSLValidator internal constructor(
    private val proxyTunnel: ProxyTunnel,
    private val socketFactory: SSLSocketFactory,
    private val totalTimeoutMs: Long = TOTAL_TIMEOUT_MS,
) : AutoCloseable {

    @Inject
    constructor(proxyTunnel: ProxyTunnel) : this(proxyTunnel, SSLSocketFactory.getDefault() as SSLSocketFactory)

    private val executor: ExecutorService = Executors.newVirtualThreadPerTaskExecutor()

    private val sslParameters = SSLParameters().apply {
        // Enable host verification
        endpointIdentificationAlgorithm = "HTTPS"
    }

    companion object {
        private const val CONNECT_TIMEOUT_MS = 10_000
        private const val SOCKET_TIMEOUT_MS = 5000
        private const val TOTAL_TIMEOUT_MS = 30_000L
        private const val DEFAULT_SSL_PORT = 443
        private const val CONNECT_TIMED_OUT = "timed out"
        private const val CONNECTION_RESET = "Connection reset"
        private val logger = loggerFor<SSLValidator>()
    }

    /**
     * Validates the SSL certificate chain of the given HTTPS URL, within [totalTimeoutMs] as a whole
     *
     * @param url The HTTPS URL to validate.
     * @param isUrlSensitive Whether the host of the URL has to be kept out of the logs and the error.
     * @param proxy The proxy to reach the URL through, or null for a direct connection.
     * @return An [SSLValidationResult.Invalid] with an SSLValidationError or an [SSLValidationResult.Valid] with a
     * CertificateInfo containing details of the server's certificate if the connection and chain validation succeed.
     */
    fun validateHttps(url: URI, isUrlSensitive: Boolean, proxy: ConfiguredProxy? = null): SSLValidationResult {
        if (url.scheme.lowercase() != "https") {
            return SSLValidationResult.Invalid(SSLValidationError(Messages.checkErrorHttpsRequired()))
        }
        val displayHost: String? = if (isUrlSensitive) Messages.maskedUrl() else url.host
        val start = System.currentTimeMillis()

        val future = executor.submit<SSLValidationResult> {
            validateCertificate(url, isUrlSensitive, proxy, displayHost)
        }
        val result = try {
            future.get(totalTimeoutMs, TimeUnit.MILLISECONDS)
        } catch (_: TimeoutException) {
            logger.debug("SSL check for $displayHost did not finish in $totalTimeoutMs ms")
            SSLValidationResult.Invalid(SSLValidationError(Messages.checkErrorResponseTimeout()))
        } finally {
            // A no-op once the validation has finished, otherwise it releases the worker and its connection
            future.cancel(true)
        }
        logger.debug("Finished SSL check for $displayHost in ${System.currentTimeMillis() - start} ms")
        return result
    }

    @PreDestroy
    override fun close() {
        executor.shutdown()
    }

    @Suppress("TooGenericExceptionCaught")
    private fun validateCertificate(
        url: URI,
        isUrlSensitive: Boolean,
        proxy: ConfiguredProxy?,
        displayHost: String?,
    ): SSLValidationResult = try {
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

    private fun createSocket(url: URI, isUrlSensitive: Boolean, proxy: ConfiguredProxy?): SSLSocket {
        // A host that can't be parsed (e.g. it contains an underscore) is null, which the JDK would take as localhost
        val host = url.host ?: throw UnknownHostException()
        val port = url.port.takeIf { it != -1 } ?: DEFAULT_SSL_PORT
        val socket = if (proxy == null) {
            connectDirectly(host, port)
        } else {
            connectThrough(proxy, host, port, isUrlSensitive)
        } as SSLSocket
        socket.sslParameters = sslParameters
        socket.soTimeout = SOCKET_TIMEOUT_MS
        return socket
    }

    private fun connectDirectly(host: String, port: Int): Socket {
        val socket = socketFactory.createSocket()
        try {
            socket.connect(InetSocketAddress(host, port), CONNECT_TIMEOUT_MS)
            return socket
        } catch (ex: SocketTimeoutException) {
            socket.closeQuietly()
            // Otherwise it couldn't be told apart from a read timeout, which has the same type
            throw CheckFailedException(Messages.checkErrorConnectionTimeout(), cause = ex)
        } catch (ex: IOException) {
            socket.closeQuietly()
            throw ex
        }
    }

    private fun connectThrough(proxy: ConfiguredProxy, host: String, port: Int, isUrlSensitive: Boolean): Socket {
        val tunnel = try {
            proxyTunnel.open(proxy, host, port, SOCKET_TIMEOUT_MS)
        } catch (ex: IOException) {
            throw CheckFailedException(
                Messages.proxyCheckFailed(proxy.name, ex.toSslErrorReason(isUrlSensitive)),
                cause = ex,
            )
        }
        return try {
            // Layering TLS over the tunnel keeps the target's name for SNI and for the hostname verification
            socketFactory.createSocket(tunnel, host, port, true)
        } catch (ex: IOException) {
            tunnel.closeQuietly()
            throw ex
        }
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
