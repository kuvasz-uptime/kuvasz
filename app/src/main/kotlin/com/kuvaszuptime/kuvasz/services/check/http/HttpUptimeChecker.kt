package com.kuvaszuptime.kuvasz.services.check.http

import com.kuvaszuptime.kuvasz.config.AppConfig
import com.kuvaszuptime.kuvasz.i18n.Messages
import com.kuvaszuptime.kuvasz.jooq.tables.records.HttpMonitorRecord
import com.kuvaszuptime.kuvasz.models.checks.HttpCheckResponse
import com.kuvaszuptime.kuvasz.models.checks.HttpCheckResult
import com.kuvaszuptime.kuvasz.models.monitor.InvalidMonitorTargetException
import com.kuvaszuptime.kuvasz.models.monitor.http.resolvedUrl
import com.kuvaszuptime.kuvasz.models.monitor.http.safeDisplayUrl
import com.kuvaszuptime.kuvasz.repositories.HttpMonitorRepository
import com.kuvaszuptime.kuvasz.services.proxy.ProxyNotConfiguredException
import com.kuvaszuptime.kuvasz.util.isServerRelatedError
import com.kuvaszuptime.kuvasz.util.loggerFor
import io.micronaut.core.io.buffer.ByteBuffer
import io.micronaut.core.type.Argument
import io.micronaut.http.client.DefaultHttpClientConfiguration
import io.micronaut.http.client.HttpClient
import io.micronaut.http.client.HttpClientConfiguration
import io.micronaut.http.client.annotation.Client
import io.micronaut.http.client.exceptions.HttpClientException
import io.micronaut.http.client.exceptions.HttpClientResponseException
import io.micronaut.http.exceptions.HttpException
import io.micronaut.retry.annotation.Retryable
import io.micronaut.runtime.ApplicationConfiguration
import jakarta.inject.Singleton
import kotlinx.coroutines.reactive.awaitSingle
import java.net.URI
import java.time.Duration
import java.util.Optional
import kotlin.coroutines.cancellation.CancellationException

@Singleton
class HttpUptimeChecker(
    @param:Client(configuration = HttpCheckerClientConfiguration::class)
    private val httpClient: HttpClient,
    private val monitorRepository: HttpMonitorRepository,
    private val checkRequestConfigurator: HttpCheckRequestConfigurator,
    private val checkResponseEvaluator: HttpCheckResponseEvaluator,
    private val proxiedHttpClients: ProxiedHttpClientRegistry,
) {

    companion object {
        private const val RETRY_COUNT = 2L
        private const val RETRY_INITIAL_DELAY = "500ms"
        private const val RETRY_BACKOFF_MULTIPLIER = 3L
        private val logger = loggerFor<HttpUptimeChecker>()
    }

    suspend fun check(
        monitor: HttpMonitorRecord,
        uriOverride: URI? = null,
        visitedUrls: MutableList<URI> = mutableListOf(),
        cookieJar: HttpCheckCookieJar = HttpCheckCookieJar(),
        doAfter: ((monitor: HttpMonitorRecord) -> Unit)? = null,
    ) {
        if (uriOverride == null && logger.isDebugEnabled) {
            logger.debug("Starting uptime check for monitor (${monitor.name}) on URL: ${monitor.safeDisplayUrl}")
        }

        @Suppress("TooGenericExceptionCaught")
        try {
            val effectiveUrl = uriOverride ?: URI(monitor.resolvedUrl())
            visitedUrls.add(effectiveUrl)

            val checkResponse = sendHttpRequest(monitor, uri = effectiveUrl, cookieJar = cookieJar)
            cookieJar.storeFrom(checkResponse.httpResponse, requestUri = effectiveUrl)
            val result = checkResponseEvaluator.evaluateResponse(monitor, checkResponse, visitedUrls, cookieJar)
            when (result) {
                is HttpCheckResult.Redirected -> check(monitor, result.redirectionUri, result.visitedUrls, cookieJar)
                HttpCheckResult.Continue -> {
                    logger.warn("HTTP uptime check for monitor with ID: ${monitor.id} returned Continue unexpectedly")
                }

                HttpCheckResult.Finished -> {
                    logger.debug("HTTP uptime check for monitor with ID: ${monitor.id} finished successfully")
                }
            }
        } catch (ex: CancellationException) {
            // E.g. the dispatcher is shut down under a check that outlived the shutdown's grace period
            throw ex
        } catch (error: Exception) {
            checkResponseEvaluator.evaluateError(monitor, error.withProxyOf(monitor))
        }
        logger.debug("HTTP uptime check for monitor (${monitor.name}) finished")
        if (doAfter != null) {
            monitorRepository.findById(monitor.id, null)?.let { upToDateMonitor ->
                logger.debug("Calling doAfter() hook on monitor with name [${upToDateMonitor.name}]")
                doAfter(upToDateMonitor)
            }
        }
    }

    @Retryable(
        delay = RETRY_INITIAL_DELAY,
        attempts = "$RETRY_COUNT",
        multiplier = "$RETRY_BACKOFF_MULTIPLIER",
        includes = [HttpException::class],
    )
    suspend fun sendHttpRequest(
        monitor: HttpMonitorRecord,
        uri: URI,
        cookieJar: HttpCheckCookieJar,
    ): HttpCheckResponse {
        logger.debug("Sending HTTP request to $uri (${monitor.name})")
        val client = clientFor(monitor)
        val request = checkRequestConfigurator.fromMonitor(monitor, uri, cookieJar)
        val start = System.currentTimeMillis()
        val httpResponse = client.exchange(
            request,
            Argument.of(ByteBuffer::class.java),
            Argument.of(ByteBuffer::class.java),
        ).awaitSingle()
        val latency = (System.currentTimeMillis() - start).toInt()
        if (httpResponse.isServerRelatedError()) {
            throw HttpClientResponseException(httpResponse.status.reason, httpResponse)
        }

        return HttpCheckResponse(
            httpResponse = httpResponse,
            latency = latency
        )
    }

    /**
     * Names the proxy in a failure of a proxied check, unless the target answered: the client does not, e.g. it
     * reports a proxy whose name can't be resolved as a bare "Connect Error".
     */
    private fun Exception.withProxyOf(monitor: HttpMonitorRecord): Exception {
        val proxy = monitor.proxy
        val isUnrelatedToProxy = this is HttpClientResponseException ||
            this is ProxyNotConfiguredException ||
            this is InvalidMonitorTargetException
        return if (proxy == null || isUnrelatedToProxy) {
            this
        } else {
            HttpClientException(Messages.proxyCheckFailed(proxy, message.orEmpty()), this)
        }
    }

    private fun clientFor(monitor: HttpMonitorRecord): HttpClient =
        monitor.proxy?.let { proxy -> proxiedHttpClients.clientFor(proxy) ?: throw ProxyNotConfiguredException(proxy) }
            ?: httpClient
}

/**
 * The settings shared by every client that checks HTTP monitors, whether it connects directly or through a proxy.
 */
abstract class BaseHttpCheckerClientConfiguration(
    config: ApplicationConfiguration,
    private val appConfig: AppConfig,
) : HttpClientConfiguration(config) {

    override fun getEventLoopGroup(): String = EVENT_LOOP_GROUP

    override fun isFollowRedirects(): Boolean = false

    override fun getReadTimeout(): Optional<Duration> =
        Optional.of(Duration.ofSeconds(appConfig.httpCheckTimeoutSeconds))

    override fun getConnectionPoolConfiguration(): ConnectionPoolConfiguration = ConnectionPoolConfiguration()

    override fun isExceptionOnErrorStatus(): Boolean = false

    override fun getHttp2Configuration(): Http2ClientConfiguration? =
        DefaultHttpClientConfiguration.DefaultHttp2ClientConfiguration()

    companion object {
        const val EVENT_LOOP_GROUP = "uptime-check"
        const val DEFAULT_READ_TIMEOUT_SECONDS = 30L
    }
}

@Singleton
class HttpCheckerClientConfiguration(
    config: ApplicationConfiguration,
    appConfig: AppConfig,
) : BaseHttpCheckerClientConfiguration(config, appConfig)
