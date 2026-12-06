package com.kuvaszuptime.kuvasz.models.monitor

import com.github.benmanes.caffeine.cache.Caffeine
import io.pebbletemplates.pebble.PebbleEngine
import io.pebbletemplates.pebble.attributes.methodaccess.AllowlistMethodAccessValidator
import io.pebbletemplates.pebble.cache.tag.NoOpTagCache
import io.pebbletemplates.pebble.cache.template.CaffeineTemplateCache
import io.pebbletemplates.pebble.error.AttributeNotFoundException
import io.pebbletemplates.pebble.error.ParserException
import io.pebbletemplates.pebble.error.RootAttributeNotFoundException
import io.pebbletemplates.pebble.loader.StringLoader
import java.io.StringWriter

/**
 * Renders the target fields of monitors over their meta values. The errors never echo the template or the values, as
 * both can carry secrets.
 */
object MonitorTemplates {

    const val META_VALUES_VARIABLE = "metaValues"

    private const val TEMPLATE_CACHE_SIZE = 1_000L

    private val engine = PebbleEngine.Builder()
        .loader(StringLoader())
        .strictVariables(true)
        .autoEscaping(false)
        .methodAccessValidator(AllowlistMethodAccessValidator.builder().allowDefaults().build())
        .templateCache(CaffeineTemplateCache(Caffeine.newBuilder().maximumSize(TEMPLATE_CACHE_SIZE).build()))
        // The default cache of the `cache` tag never evicts anything
        .tagCache(NoOpTagCache())
        .build()

    fun isTemplate(value: String): Boolean = '{' in value

    fun render(template: String, metaValues: Map<String, String>): String {
        if (!isTemplate(template)) return template

        // Pebble throws all kinds of unchecked exceptions on bad operands, and its messages contain the template, so
        // they are never passed on, not even as a cause
        @Suppress("TooGenericExceptionCaught")
        val reason = try {
            val context = mapOf(META_VALUES_VARIABLE to metaValues)

            return StringWriter().also { writer ->
                engine.getTemplate(template).evaluate(writer, context)
            }.toString()
        } catch (ex: RootAttributeNotFoundException) {
            // Also thrown for a key read from a null (e.g. `null[metaValues.token]`), where the name is computed
            if (ex.attributeName in template) {
                "it references `${ex.attributeName}`, which is not defined, only `$META_VALUES_VARIABLE` is"
            } else {
                "it references something that is not defined"
            }
        } catch (ex: AttributeNotFoundException) {
            // The key can be computed from a meta value, so it's only named if the template contains it anyway
            if (ex.attributeName in template) {
                "it references `${ex.attributeName}`, which is not one of its meta values"
            } else {
                "it references a key that is not one of its meta values"
            }
        } catch (ex: ParserException) {
            "its template syntax is invalid at line ${ex.lineNumber}"
        } catch (_: RuntimeException) {
            "its template could not be rendered"
        } catch (_: StackOverflowError) {
            "its template recurses or is nested too deeply"
        }
        throw MonitorTemplateException(reason)
    }

    fun renderOrNull(template: String, metaValues: Map<String, String>): String? =
        try {
            render(template, metaValues)
        } catch (_: MonitorTemplateException) {
            null
        }
}

/**
 * Its message is safe to show anywhere: it never contains the template or the values it was rendered with.
 */
class MonitorTemplateException(message: String) : RuntimeException(message)
