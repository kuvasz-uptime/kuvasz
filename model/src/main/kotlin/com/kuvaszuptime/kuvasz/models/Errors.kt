package com.kuvaszuptime.kuvasz.models

import com.kuvaszuptime.kuvasz.i18n.Messages
import io.micronaut.core.annotation.Introspected

@Introspected
data class ServiceError(
    val message: String? = "Something bad happened :(",
    val errorCode: ApiErrorCode? = null
)

sealed class ResourceNotFoundException : Exception()

class MonitorNotFoundException(
    val monitorId: Long,
    override val message: String? = "There is no monitor with ID: $monitorId",
) : ResourceNotFoundException()

open class PersistenceException(
    override val message: String? = DEFAULT_MESSAGE
) : Exception() {
    companion object {
        const val DEFAULT_MESSAGE = "Something bad happened in the database :("
    }
}

open class DuplicationException(
    override val message: String? = "The given resource already exists"
) : PersistenceException()

class MonitorDuplicatedException(
    override val message: String? = "There is already a monitor with the given name/client secret"
) : DuplicationException()

class SchedulingException(
    override val message: String? = DEFAULT_MESSAGE
) : Exception() {
    companion object {
        const val DEFAULT_MESSAGE = "Scheduling checks for the monitor did not succeed"
    }
}

sealed class UptimeCheckException : Exception()

class RedirectLoopException(
    override val message: String? = Messages.checkErrorRedirectLoop()
) : UptimeCheckException()

class InvalidRedirectionException(
    override val message: String
) : UptimeCheckException()

class TooManyRedirectsException(
    val limit: Int,
    override val message: String? = Messages.checkErrorTooManyRedirects(limit.toString())
) : UptimeCheckException()

class IneligibleStatusCodeException(
    val statusCode: Int,
    override val message: String? = Messages.checkErrorUnexpectedStatusCode(statusCode.toString())
) : UptimeCheckException()

/**
 * The status code is not a standard one (e.g. 489), so there is no [io.micronaut.http.HttpStatus] for it
 */
class InvalidStatusCodeException(
    val statusCode: Int,
    override val message: String? = Messages.checkErrorInvalidStatusCode(statusCode.toString())
) : UptimeCheckException()

class ResponseTimeThresholdExceededException(
    val responseTimeMillis: Int,
    val thresholdMillis: Int,
    override val message: String? =
        Messages.checkErrorResponseTimeExceeded(thresholdMillis.toString(), responseTimeMillis.toString())
) : UptimeCheckException()

class ExpectedKeywordNotFoundException(override val message: String) : UptimeCheckException()

class ExpectedHeaderNotFoundException(
    val failingHeaders: List<String>,
    override val message: String? = Messages.checkErrorHeadersMismatch(failingHeaders.toString())
) : UptimeCheckException()

class ProxyNotConfiguredException(
    proxy: String,
    override val message: String? = Messages.proxyNotConfigured(proxy)
) : UptimeCheckException()

/**
 * A failure of the connection or the client, already translated by the checker that met it
 */
class CheckFailedException(
    override val message: String,
    override val cause: Throwable,
) : UptimeCheckException()

class StatusPageDuplicatedException(
    override val message: String? = "There is already a status page with the given slug"
) : DuplicationException()

class StatusPageNotFoundException(
    val statusPageId: String,
    override val message: String? = "There is no status page with ID/slug: $statusPageId",
) : ResourceNotFoundException()

class MaintenanceWindowDuplicatedException(
    override val message: String? = "There is already a maintenance window with the given name"
) : DuplicationException()

class MaintenanceWindowNotFoundException(
    val maintenanceWindowId: String,
    override val message: String? = "There is no maintenance window with ID: $maintenanceWindowId",
) : ResourceNotFoundException()

class IncidentNotFoundException(
    val incidentType: IncidentType,
    val eventId: Long,
    override val message: String? = "There is no $incidentType incident with event ID: $eventId",
) : ResourceNotFoundException()

class IncidentNoteNotFoundException(
    val incidentNoteId: Long,
    override val message: String? = "There is no incident note with ID: $incidentNoteId",
) : ResourceNotFoundException()

sealed class ReadOnlyResourceException(override val message: String) : Exception()

class ReadOnlyMonitorException : ReadOnlyResourceException(
    "The given type of monitors were configured via a YAML file. " +
        "You cannot modify them via the API. Please change the configuration in the YAML file and restart the server."
)

class ReadOnlyStatusPageException : ReadOnlyResourceException(
    "The status pages were configured via a YAML file. " +
        "You cannot modify them via the API. Please change the configuration in the YAML file and restart the server."
)

class ReadOnlyMaintenanceWindowException : ReadOnlyResourceException(
    "The maintenance windows were configured via a YAML file. " +
        "You cannot modify them via the API. Please change the configuration in the YAML file and restart the server."
)

class ReadOnlyIncidentNoteException : ReadOnlyResourceException(
    "Incident notes are disabled on this instance, so they can't be created, updated or deleted."
)

class ReadOnlyMcpServerException : ReadOnlyResourceException(
    "The MCP server of this instance is read-only, so its tools can't create, change or delete anything. " +
        "Only the operator of the instance can turn this off, in its configuration."
)

class ReadOnlyMonitorNameException : RuntimeException(
    "The monitor's name cannot be changed, because it's already referenced in the YAML file by a status page."
)

class MonitorCannotBeDeletedException(override val message: String) : RuntimeException(message)
