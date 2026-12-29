package com.kuvaszuptime.kuvasz.mcp

import com.kuvaszuptime.kuvasz.models.DuplicationException
import com.kuvaszuptime.kuvasz.models.MonitorCannotBeDeletedException
import com.kuvaszuptime.kuvasz.models.PersistenceException
import com.kuvaszuptime.kuvasz.models.ReadOnlyIncidentNoteException
import com.kuvaszuptime.kuvasz.models.ReadOnlyMaintenanceWindowException
import com.kuvaszuptime.kuvasz.models.ReadOnlyMcpServerException
import com.kuvaszuptime.kuvasz.models.ReadOnlyMonitorException
import com.kuvaszuptime.kuvasz.models.ResourceNotFoundException
import com.kuvaszuptime.kuvasz.models.SchedulingException
import com.kuvaszuptime.kuvasz.models.handlers.InvalidIntegrationIDException
import com.kuvaszuptime.kuvasz.models.monitor.InvalidMonitorIdException
import com.kuvaszuptime.kuvasz.util.errorWithId
import com.kuvaszuptime.kuvasz.util.loggerFor
import com.kuvaszuptime.kuvasz.validation.NonExistingIntegrationIdException
import io.micronaut.core.annotation.Order
import io.micronaut.core.order.Ordered
import io.micronaut.mcp.server.exceptions.McpErrorExceptionMapper
import io.modelcontextprotocol.spec.McpError
import io.modelcontextprotocol.spec.McpSchema
import jakarta.inject.Singleton
import jakarta.validation.ValidationException
import java.time.format.DateTimeParseException

@Singleton
internal class ResourceNotFoundExceptionMcpMapper : McpErrorExceptionMapper<ResourceNotFoundException> {
    override fun canMap(clazz: Class<out Throwable>) =
        ResourceNotFoundException::class.java.isAssignableFrom(clazz)

    override fun map(exception: ResourceNotFoundException): McpError =
        McpError.builder(McpSchema.ErrorCodes.RESOURCE_NOT_FOUND)
            .message(exception.message ?: "Resource not found")
            .build()
}

@Singleton
internal class DuplicationExceptionMcpMapper : McpErrorExceptionMapper<DuplicationException> {
    override fun canMap(clazz: Class<out Throwable>) =
        DuplicationException::class.java.isAssignableFrom(clazz)

    override fun map(exception: DuplicationException): McpError =
        McpError.builder(McpSchema.ErrorCodes.INVALID_PARAMS)
            .message(exception.message ?: "Resource already exists")
            .build()
}

@Singleton
internal class ReadOnlyMonitorExceptionMcpMapper : McpErrorExceptionMapper<ReadOnlyMonitorException> {
    override fun canMap(clazz: Class<out Throwable>) =
        ReadOnlyMonitorException::class.java.isAssignableFrom(clazz)

    override fun map(exception: ReadOnlyMonitorException): McpError =
        McpError.builder(McpSchema.ErrorCodes.INVALID_REQUEST)
            .message(exception.message)
            .build()
}

@Singleton
internal class ReadOnlyIncidentNoteExceptionMcpMapper : McpErrorExceptionMapper<ReadOnlyIncidentNoteException> {
    override fun canMap(clazz: Class<out Throwable>) =
        ReadOnlyIncidentNoteException::class.java.isAssignableFrom(clazz)

    override fun map(exception: ReadOnlyIncidentNoteException): McpError =
        McpError.builder(McpSchema.ErrorCodes.INVALID_REQUEST)
            .message(exception.message)
            .build()
}

@Singleton
internal class ReadOnlyMcpServerExceptionMcpMapper : McpErrorExceptionMapper<ReadOnlyMcpServerException> {
    override fun canMap(clazz: Class<out Throwable>) =
        ReadOnlyMcpServerException::class.java.isAssignableFrom(clazz)

    override fun map(exception: ReadOnlyMcpServerException): McpError =
        McpError.builder(McpSchema.ErrorCodes.INVALID_REQUEST)
            .message(exception.message)
            .build()
}

@Singleton
internal class ReadOnlyMaintenanceWindowExceptionMcpMapper :
    McpErrorExceptionMapper<ReadOnlyMaintenanceWindowException> {
    override fun canMap(clazz: Class<out Throwable>) =
        ReadOnlyMaintenanceWindowException::class.java.isAssignableFrom(clazz)

    override fun map(exception: ReadOnlyMaintenanceWindowException): McpError =
        McpError.builder(McpSchema.ErrorCodes.INVALID_REQUEST)
            .message(exception.message)
            .build()
}

@Singleton
internal class MonitorCannotBeDeletedExceptionMcpMapper : McpErrorExceptionMapper<MonitorCannotBeDeletedException> {
    override fun canMap(clazz: Class<out Throwable>) =
        MonitorCannotBeDeletedException::class.java.isAssignableFrom(clazz)

    override fun map(exception: MonitorCannotBeDeletedException): McpError =
        McpError.builder(McpSchema.ErrorCodes.INVALID_REQUEST)
            .message(exception.message)
            .build()
}

@Singleton
internal class DateTimeParseExceptionMcpMapper : McpErrorExceptionMapper<DateTimeParseException> {
    override fun canMap(clazz: Class<out Throwable>) =
        DateTimeParseException::class.java.isAssignableFrom(clazz)

    override fun map(exception: DateTimeParseException): McpError =
        McpError.builder(McpSchema.ErrorCodes.INVALID_REQUEST)
            .message(exception.message)
            .build()
}

@Singleton
internal class ValidationExceptionMcpMapper : McpErrorExceptionMapper<ValidationException> {
    override fun canMap(clazz: Class<out Throwable>) =
        ValidationException::class.java.isAssignableFrom(clazz)

    override fun map(exception: ValidationException): McpError =
        McpError.builder(McpSchema.ErrorCodes.INVALID_PARAMS)
            .message(exception.message)
            .build()
}

@Singleton
internal class InvalidMonitorIdExceptionMcpMapper : McpErrorExceptionMapper<InvalidMonitorIdException> {
    override fun canMap(clazz: Class<out Throwable>) =
        InvalidMonitorIdException::class.java.isAssignableFrom(clazz)

    override fun map(exception: InvalidMonitorIdException): McpError =
        McpError.builder(McpSchema.ErrorCodes.INVALID_PARAMS)
            .message(exception.message)
            .build()
}

@Singleton
internal class InvalidIntegrationIDExceptionMcpMapper : McpErrorExceptionMapper<InvalidIntegrationIDException> {
    override fun canMap(clazz: Class<out Throwable>) =
        InvalidIntegrationIDException::class.java.isAssignableFrom(clazz)

    override fun map(exception: InvalidIntegrationIDException): McpError =
        McpError.builder(McpSchema.ErrorCodes.INVALID_PARAMS)
            .message(exception.message)
            .build()
}

@Singleton
internal class NonExistingIntegrationIdExceptionMcpMapper : McpErrorExceptionMapper<NonExistingIntegrationIdException> {
    override fun canMap(clazz: Class<out Throwable>) =
        NonExistingIntegrationIdException::class.java.isAssignableFrom(clazz)

    override fun map(exception: NonExistingIntegrationIdException): McpError =
        McpError.builder(McpSchema.ErrorCodes.INVALID_PARAMS)
            .message(exception.message)
            .build()
}

@Singleton
@Order(Ordered.LOWEST_PRECEDENCE)
internal class FallbackExceptionMcpMapper : McpErrorExceptionMapper<Throwable> {

    companion object {
        const val DEFAULT_MESSAGE = "Something unexpected happened"
        private val logger = loggerFor<FallbackExceptionMcpMapper>()
    }

    override fun canMap(clazz: Class<out Throwable>) = true

    override fun map(exception: Throwable): McpError {
        val genericMessage = when (exception) {
            is PersistenceException -> PersistenceException.DEFAULT_MESSAGE
            is SchedulingException -> SchedulingException.DEFAULT_MESSAGE
            else -> DEFAULT_MESSAGE
        }
        val errorId = logger.errorWithId("MCP request (${exception::class.simpleName})", exception)
        return McpError.builder(McpSchema.ErrorCodes.INTERNAL_ERROR)
            .message("$genericMessage (error ID: $errorId)")
            .build()
    }
}
