package com.kuvaszuptime.kuvasz.services.check.http

import com.kuvaszuptime.kuvasz.i18n.Messages
import com.kuvaszuptime.kuvasz.services.check.findReason
import com.kuvaszuptime.kuvasz.services.check.ssl.certificateReason
import com.kuvaszuptime.kuvasz.services.check.unknownReason
import io.micronaut.http.client.exceptions.ContentLengthExceededException
import io.micronaut.http.client.exceptions.ReadTimeoutException
import io.micronaut.http.client.exceptions.ResponseClosedException
import io.netty.channel.ConnectTimeoutException
import io.netty.handler.codec.http.HttpResponseStatus
import io.netty.handler.proxy.ProxyConnectException
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.UnknownHostException
import java.nio.channels.UnresolvedAddressException

private const val PROXY_TIMEOUT_SUFFIX = ", timeout"
private const val PROXY_STATUS_PREFIX = ", status: "
private const val CONNECTION_RESET = "Connection reset"

internal fun Throwable.toHttpErrorReason(isUrlSensitive: Boolean): String =
    findReason { it.certificateReason(isUrlSensitive) ?: it.responseReason() ?: it.connectionReason() }
        ?: unknownReason(isUrlSensitive)

private fun Throwable.responseReason(): String? = when (this) {
    is ReadTimeoutException -> Messages.checkErrorResponseTimeout()
    is ResponseClosedException -> Messages.checkErrorConnectionClosed()
    is ContentLengthExceededException -> Messages.checkErrorResponseTooLarge()
    else -> null
}

private fun Throwable.connectionReason(): String? = when (this) {
    // The latter is thrown if the name of the proxy can't be resolved
    is UnknownHostException, is UnresolvedAddressException -> Messages.checkErrorUnknownHost()
    is NoRouteToHostException -> Messages.checkErrorHostUnreachable()
    is ConnectTimeoutException -> Messages.checkErrorConnectionTimeout()
    // Every failure of a proxy has this type, the others are only explained by their message
    is ProxyConnectException -> proxyReason()
    is ConnectException -> Messages.checkErrorConnectionRefused()
    is IOException -> Messages.checkErrorConnectionReset().takeIf { message.orEmpty().contains(CONNECTION_RESET) }
    else -> null
}

private fun ProxyConnectException.proxyReason(): String? {
    val details = message.orEmpty()
    return when {
        details.endsWith(PROXY_TIMEOUT_SUFFIX) -> Messages.checkErrorConnectionTimeout()
        PROXY_STATUS_PREFIX in details ->
            Messages.checkErrorProxyRefused(details.substringAfter(PROXY_STATUS_PREFIX).toStandardStatus())

        else -> null
    }
}

/**
 * The text after an HTTP status code is up to the proxy, so it's replaced with the standard one. The status of a SOCKS5
 * proxy has no such code, and it's already one of Netty's own constants.
 */
private fun String.toStandardStatus(): String =
    substringBefore(' ').toIntOrNull()?.let { HttpResponseStatus.valueOf(it).toString() } ?: this
