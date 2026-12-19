package com.kuvaszuptime.kuvasz.mcp

import com.kuvaszuptime.kuvasz.config.AppConfig
import io.micronaut.context.event.BeanCreatedEvent
import io.micronaut.context.event.BeanCreatedEventListener
import io.modelcontextprotocol.server.McpServer
import jakarta.inject.Singleton

/**
 * Micronaut MCP has no configuration for the instructions of the server, so they're set on the specification it builds
 * the server from.
 */
@Singleton
class McpServerInstructions(
    private val appConfig: AppConfig,
) : BeanCreatedEventListener<McpServer.StatelessSyncSpecification> {

    companion object {
        const val READ_ONLY_NOTE =
            " This server is read-only: the tools that create, change or delete anything return an error."
    }

    override fun onCreated(
        event: BeanCreatedEvent<McpServer.StatelessSyncSpecification>,
    ): McpServer.StatelessSyncSpecification {
        val readOnlyNote = if (appConfig.mcpReadOnly) READ_ONLY_NOTE else ""
        return event.bean.instructions(UntrustedText.SERVER_INSTRUCTIONS + readOnlyNote)
    }
}
