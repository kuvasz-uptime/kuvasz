package com.kuvaszuptime.kuvasz.mcp

import io.micronaut.context.event.BeanCreatedEvent
import io.micronaut.context.event.BeanCreatedEventListener
import io.modelcontextprotocol.server.McpServer
import jakarta.inject.Singleton

/**
 * Micronaut MCP has no configuration for the instructions of the server, so they're set on the specification it builds
 * the server from.
 */
@Singleton
class McpServerInstructions : BeanCreatedEventListener<McpServer.StatelessSyncSpecification> {

    override fun onCreated(
        event: BeanCreatedEvent<McpServer.StatelessSyncSpecification>,
    ): McpServer.StatelessSyncSpecification = event.bean.instructions(UntrustedText.SERVER_INSTRUCTIONS)
}
