@file:Suppress("UNUSED_PARAMETER")

package com.kuvaszuptime.kuvasz.controllers

import com.kuvaszuptime.kuvasz.controllers.ui.WebUIController.Companion.DASHBOARD_PATH
import com.kuvaszuptime.kuvasz.controllers.ui.WebUIController.Companion.LOGIN_PATH
import com.kuvaszuptime.kuvasz.models.ApiErrorCode
import com.kuvaszuptime.kuvasz.models.DuplicationException
import com.kuvaszuptime.kuvasz.models.MonitorCannotBeDeletedException
import com.kuvaszuptime.kuvasz.models.PersistenceException
import com.kuvaszuptime.kuvasz.models.ReadOnlyMonitorNameException
import com.kuvaszuptime.kuvasz.models.ReadOnlyResourceException
import com.kuvaszuptime.kuvasz.models.ResourceNotFoundException
import com.kuvaszuptime.kuvasz.models.SchedulingException
import com.kuvaszuptime.kuvasz.models.ServiceError
import com.kuvaszuptime.kuvasz.models.handlers.InvalidIntegrationIDException
import com.kuvaszuptime.kuvasz.models.monitor.InvalidMonitorIdException
import com.kuvaszuptime.kuvasz.security.ui.AlreadyLoggedInError
import com.kuvaszuptime.kuvasz.security.ui.WebAuthError
import com.kuvaszuptime.kuvasz.util.loggerFor
import com.kuvaszuptime.kuvasz.util.toUri
import com.kuvaszuptime.kuvasz.validation.NonExistingIntegrationIdException
import com.nimbusds.jose.shaded.gson.JsonParseException
import io.micronaut.core.convert.exceptions.ConversionErrorException
import io.micronaut.http.HttpRequest
import io.micronaut.http.HttpResponse
import io.micronaut.http.HttpStatus
import io.micronaut.http.annotation.Controller
import io.micronaut.http.annotation.Error
import io.micronaut.views.htmx.http.HtmxRequestHeaders.HX_REQUEST
import io.micronaut.views.htmx.http.HtmxResponseHeaders
import jakarta.validation.ValidationException
import java.util.UUID

@Controller
class GlobalErrorHandler {

    companion object {
        private val logger = loggerFor<GlobalErrorHandler>()
    }

    @Error(global = true)
    fun notFoundExceptionHandler(request: HttpRequest<*>, ex: ResourceNotFoundException): HttpResponse<ServiceError> {
        val error = ServiceError(ex.message)
        return HttpResponse.notFound(error)
    }

    @Error(global = true)
    fun duplicationExceptionHandler(request: HttpRequest<*>, ex: DuplicationException): HttpResponse<ServiceError> {
        val error = ServiceError(ex.message)
        return HttpResponse.status<ServiceError>(HttpStatus.CONFLICT).body(error)
    }

    @Error(global = true)
    fun validationExceptionHandler(request: HttpRequest<*>, ex: ValidationException): HttpResponse<ServiceError> =
        HttpResponse.badRequest(ServiceError(ex.message))

    @Error(global = true)
    fun conversionExceptionHandler(request: HttpRequest<*>, ex: ConversionErrorException): HttpResponse<ServiceError> {
        val message = "Failed to convert argument: ${ex.message}"
        return HttpResponse.badRequest(ServiceError(message))
    }

    @Error(global = true)
    fun jsonParseExceptionHandler(request: HttpRequest<*>, ex: JsonParseException): HttpResponse<ServiceError> {
        val message = "Can't parse the JSON in the payload"
        return HttpResponse.badRequest(ServiceError(message))
    }

    @Error(global = true)
    fun persistenceExceptionHandler(request: HttpRequest<*>, ex: PersistenceException): HttpResponse<ServiceError> =
        internalServerError(request, ex, PersistenceException.DEFAULT_MESSAGE)

    @Error(global = true)
    fun schedulingErrorHandler(request: HttpRequest<*>, ex: SchedulingException): HttpResponse<ServiceError> =
        internalServerError(request, ex, SchedulingException.DEFAULT_MESSAGE)

    private fun internalServerError(
        request: HttpRequest<*>,
        ex: Exception,
        genericMessage: String,
    ): HttpResponse<ServiceError> {
        val errorId = UUID.randomUUID().toString().substringBefore("-")
        // PostgreSQL lists the values of the failing row in the lines after the error (e.g. URLs, headers with secrets)
        val error = ex.message?.lineSequence()?.first() ?: ex::class.simpleName
        logger.error("[error ID: $errorId] ${request.method} [${request.path}] failed: $error")
        return HttpResponse.status<ServiceError>(HttpStatus.INTERNAL_SERVER_ERROR)
            .body(ServiceError("$genericMessage (error ID: $errorId)"))
    }

    @Error(global = true)
    fun readOnlyResourceExceptionHandler(
        request: HttpRequest<*>,
        ex: ReadOnlyResourceException
    ): HttpResponse<ServiceError> {
        val error = ServiceError(ex.message)
        return HttpResponse.status<ServiceError>(HttpStatus.METHOD_NOT_ALLOWED).body(error)
    }

    @Error(global = true)
    fun nonExistingIntegrationIdExceptionHandler(
        request: HttpRequest<*>,
        ex: NonExistingIntegrationIdException
    ): HttpResponse<ServiceError> {
        val error = ServiceError(ex.message)
        return HttpResponse.status<ServiceError>(HttpStatus.BAD_REQUEST).body(error)
    }

    @Error(global = true)
    fun invalidIntegrationIdExceptionHandler(
        request: HttpRequest<*>,
        ex: InvalidIntegrationIDException
    ): HttpResponse<ServiceError> {
        val error = ServiceError(ex.message)
        return HttpResponse.status<ServiceError>(HttpStatus.BAD_REQUEST).body(error)
    }

    @Error(global = true)
    fun invalidMonitorIdExceptionHandler(
        request: HttpRequest<*>,
        ex: InvalidMonitorIdException,
    ): HttpResponse<ServiceError> {
        val error = ServiceError(ex.message)
        return HttpResponse.status<ServiceError>(HttpStatus.BAD_REQUEST).body(error)
    }

    /**
     * Handles authentication errors by redirecting to the login page
     */
    @Error(global = true)
    @Suppress("UnusedParameter")
    fun authError(request: HttpRequest<*>, authError: WebAuthError): HttpResponse<*> =
        if (request.headers.contains(HX_REQUEST)) {
            // HTMX handles redirects differently, need to return a 2xx response with the right header
            HttpResponse.noContent<Any>().header(HtmxResponseHeaders.HX_REDIRECT, LOGIN_PATH)
        } else {
            HttpResponse.seeOther<Any>(LOGIN_PATH.toUri())
        }

    @Error(global = true)
    @Suppress("UnusedParameter")
    fun alreadyLoggedInError(request: HttpRequest<*>, authError: AlreadyLoggedInError): HttpResponse<*> =
        HttpResponse.seeOther<Any>(DASHBOARD_PATH.toUri())

    @Error(global = true)
    @Suppress("UnusedParameter")
    fun readOnlyMonitorNameError(request: HttpRequest<*>, ex: ReadOnlyMonitorNameException): HttpResponse<*> =
        HttpResponse.badRequest(ServiceError(ex.message, ApiErrorCode.MONITOR_NAME_CANNOT_BE_CHANGED))

    @Error(global = true)
    @Suppress("UnusedParameter")
    fun monitorCannotBeDeletedError(request: HttpRequest<*>, ex: MonitorCannotBeDeletedException): HttpResponse<*> =
        HttpResponse.badRequest(ServiceError(ex.message, ApiErrorCode.MONITOR_CANNOT_BE_DELETED))
}
