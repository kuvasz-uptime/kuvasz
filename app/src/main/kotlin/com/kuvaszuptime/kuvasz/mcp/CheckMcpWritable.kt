package com.kuvaszuptime.kuvasz.mcp

import com.kuvaszuptime.kuvasz.config.AppConfig
import com.kuvaszuptime.kuvasz.models.ReadOnlyMcpServerException
import io.micronaut.aop.Around
import io.micronaut.aop.InterceptorBean
import io.micronaut.aop.MethodInterceptor
import io.micronaut.aop.MethodInvocationContext
import io.micronaut.mcp.annotations.Tool
import jakarta.inject.Singleton

/**
 * Has to be on every class that has MCP tools, so their tools that change something are rejected in the read-only
 * mode of the MCP server.
 */
@MustBeDocumented
@Retention(AnnotationRetention.RUNTIME)
@Target(AnnotationTarget.CLASS)
@Around
annotation class CheckMcpWritable

@Singleton
@InterceptorBean(CheckMcpWritable::class)
class McpWriteInterceptor(private val appConfig: AppConfig) : MethodInterceptor<Any, Any> {

    override fun intercept(context: MethodInvocationContext<Any, Any>): Any? {
        if (appConfig.mcpReadOnly && context.isWritingTool()) throw ReadOnlyMcpServerException()
        return context.proceed()
    }

    // A tool that doesn't declare itself read-only is treated as one that changes something
    private fun MethodInvocationContext<Any, Any>.isWritingTool(): Boolean {
        val tool = getAnnotation(Tool::class.java) ?: return false
        return tool.getAnnotation("annotations", Tool.ToolAnnotations::class.java)
            .filter { it.isTrue("readOnlyHint") }
            .isEmpty
    }
}
