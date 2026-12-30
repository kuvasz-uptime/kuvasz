package com.kuvaszuptime.kuvasz.services.check.http

import com.kuvaszuptime.kuvasz.handlers.DatabaseEventHandler
import com.kuvaszuptime.kuvasz.i18n.Messages
import com.kuvaszuptime.kuvasz.models.ExpectedKeywordNotFoundException
import com.kuvaszuptime.kuvasz.models.checks.HttpCheckResult
import com.kuvaszuptime.kuvasz.repositories.HttpUptimeEventRepository
import com.kuvaszuptime.kuvasz.repositories.PendingFailureRepository
import com.kuvaszuptime.kuvasz.services.EventDispatcher
import com.kuvaszuptime.kuvasz.util.getBodyAs
import com.kuvaszuptime.kuvasz.util.loggerFor
import jakarta.inject.Singleton

@Singleton
class HttpResponseBodyChecker(
    eventDispatcher: EventDispatcher,
    uptimeEventRepository: HttpUptimeEventRepository,
    databaseEventHandler: DatabaseEventHandler,
    pendingFailureRepository: PendingFailureRepository,
) : HttpResponseChecker(eventDispatcher, uptimeEventRepository, databaseEventHandler, pendingFailureRepository) {

    companion object {
        private val logger = loggerFor<HttpResponseBodyChecker>()
    }

    /**
     * Checks the response body for the expected keyword.
     * If the keyword is found and not negated, it returns a [HttpCheckResult.Continue] result.
     * If the keyword is not found or negated, it dispatches a down event with the error
     * and returns a [HttpCheckResult.Finished] result.
     */
    @Suppress("ReturnCount", "TooGenericExceptionCaught")
    override fun evaluate(ctx: HttpResponseCheckContext): HttpCheckResult {
        val response = ctx.response
        val monitor = ctx.monitor
        val expectedKeyword = monitor.expectedKeyword?.ifEmpty { null } ?: return HttpCheckResult.Continue

        return try {
            val responseBody = response.httpResponse.getBodyAs<String>()
                ?: return dispatchDownEvent(
                    ctx,
                    error = ExpectedKeywordNotFoundException(Messages.checkErrorBodyEmpty())
                )

            val containsKeyword = if (monitor.expectedKeywordCaseSensitive) {
                responseBody.contains(expectedKeyword)
            } else {
                responseBody.contains(expectedKeyword, ignoreCase = true)
            }

            if (containsKeyword != !monitor.expectedKeywordNegated) {
                logger.debug(
                    "Response body check failed for monitor with ID: ${monitor.id}, expected keyword: $expectedKeyword"
                )
                val caseSensitiveHint = if (monitor.expectedKeywordCaseSensitive) {
                    Messages.checkErrorCaseSensitiveHint()
                } else {
                    Messages.checkErrorCaseInsensitiveHint()
                }
                val errorMessage = if (monitor.expectedKeywordNegated) {
                    Messages.checkErrorKeywordPresent(expectedKeyword, caseSensitiveHint)
                } else {
                    Messages.checkErrorKeywordMissing(expectedKeyword, caseSensitiveHint)
                }
                dispatchDownEvent(ctx, error = ExpectedKeywordNotFoundException(errorMessage))
            } else {
                logger.debug(
                    "Response body check passed for monitor with ID: ${monitor.id}, " +
                        "expected keyword: $expectedKeyword, found: $containsKeyword"
                )
                HttpCheckResult.Continue
            }
        } catch (ex: Exception) {
            val message = "Error while checking response body for monitor with ID: ${monitor.id}, " +
                "expected keyword: $expectedKeyword, error: ${ex.message}"
            logger.error(message, ex)
            dispatchDownEvent(ctx, error = ExpectedKeywordNotFoundException(Messages.checkErrorBodyUnreadable()))
        }
    }
}
