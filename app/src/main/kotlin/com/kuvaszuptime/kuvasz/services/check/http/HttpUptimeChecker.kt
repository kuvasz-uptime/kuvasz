package com.kuvaszuptime.kuvasz.services.check.http

import com.kuvaszuptime.kuvasz.config.AppConfig
import com.kuvaszuptime.kuvasz.i18n.Messages
import com.kuvaszuptime.kuvasz.jooq.tables.records.HttpMonitorRecord
import com.kuvaszuptime.kuvasz.models.CheckFailedException
import com.kuvaszuptime.kuvasz.models.InvalidStatusCodeException
import com.kuvaszuptime.kuvasz.models.ProxyNotConfiguredException
import com.kuvaszuptime.kuvasz.models.UptimeCheckException
import com.kuvaszuptime.kuvasz.models.checks.HttpCheckResponse
import com.kuvaszuptime.kuvasz.models.checks.HttpCheckResult
import com.kuvaszuptime.kuvasz.models.monitor.InvalidMonitorTargetException
import com.kuvaszuptime.kuvasz.models.monitor.http.resolvedUrl
import com.kuvaszuptime.kuvasz.models.monitor.http.safeDisplayUrl
import com.kuvaszuptime.kuvasz.repositories.HttpMonitorRepository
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

            val checkResponse = requestOrTranslatedError(monitor, effectiveUrl, cookieJar)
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
            checkResponseEvaluator.evaluateError(monitor, error.withoutInternals(monitor))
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
        val client = clientFor(monitor)
        val request = checkRequestConfigurator.fromMonitor(monitor, uri, cookieJar)
        val start = System.currentTimeMillis()
        val httpResponse = client.exchange(
            request,
            Argument.of(ByteBuffer::class.java),
            Argument.of(ByteBuffer::class.java),
        ).awaitSingle()
        val latency = (System.currentTimeMillis() - start).toInt()
        // Reading a non-standard status throws an exception that is not translated
        if (runCatching { httpResponse.status }.isFailure) {
            throw InvalidStatusCodeException(httpResponse.code())
        }
        if (httpResponse.isServerRelatedError()) {
            throw HttpClientResponseException(httpResponse.status.reason, httpResponse)
        }

        return HttpCheckResponse(
            httpResponse = httpResponse,
            latency = latency
        )
    }

    private suspend fun requestOrTranslatedError(
        monitor: HttpMonitorRecord,
        uri: URI,
        cookieJar: HttpCheckCookieJar,
    ): HttpCheckResponse =
        try {
            sendHttpRequest(monitor, uri, cookieJar)
        } catch (ex: HttpClientResponseException) {
            // The target answered, so the status is the reason
            throw ex
        } catch (ex: HttpClientException) {
            throw ex.translated(monitor)
        }

    /**
     * Translates a failure of the client, and names the proxy in it, because the client does not. The result is a
     * simplified reason, so the original error is only available in the logs.
     */
    private fun HttpClientException.translated(monitor: HttpMonitorRecord): CheckFailedException {
        logger.debug(failureMessage(monitor), takeUnless { monitor.sensitiveUrl })
        val reason = toHttpErrorReason(monitor.sensitiveUrl)
        return CheckFailedException(
            message = monitor.proxy?.let { Messages.proxyCheckFailed(it, reason) } ?: reason,
            cause = this,
        )
    }

    private fun Exception.withoutInternals(monitor: HttpMonitorRecord): Exception = when (this) {
        is UptimeCheckException, is InvalidMonitorTargetException, is HttpClientResponseException -> this
        else -> {
            logger.error(failureMessage(monitor), takeUnless { monitor.sensitiveUrl })
            CheckFailedException(Messages.checkErrorUnexpected(), cause = this)
        }
    }

    private fun Exception.failureMessage(monitor: HttpMonitorRecord) =
        "HTTP uptime check for monitor with ID: ${monitor.id} failed with ${javaClass.simpleName}"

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
