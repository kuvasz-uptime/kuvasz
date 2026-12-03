package com.kuvaszuptime.kuvasz.validation

import com.kuvaszuptime.kuvasz.models.dto.ValidationMessages
import com.kuvaszuptime.kuvasz.models.shouldHaveSingleError
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.micronaut.core.annotation.Introspected
import io.micronaut.test.extensions.kotest5.annotation.MicronautTest
import io.micronaut.validation.validator.DefaultValidator

@Introspected
data class MetaValuesHolder(
    @get:ValidMetaValues
    val metaValues: Map<String, String?>?,
)

@MicronautTest(startApplication = false)
class ValidMetaValuesTest(validator: DefaultValidator) : BehaviorSpec({

    fun shouldBeInvalid(metaValues: Map<String, String?>) =
        validator.validate(MetaValuesHolder(metaValues))
            .shouldHaveSingleError(propertyPath = "metaValues", message = ValidationMessages.VALID_META_VALUES)

    given("a map annotated with @ValidMetaValues") {

        `when`("it is null or empty") {
            then("bean validation should NOT signal an error") {
                validator.validate(MetaValuesHolder(null)).shouldBeEmpty()
                validator.validate(MetaValuesHolder(emptyMap())).shouldBeEmpty()
            }
        }

        `when`("every key is a valid identifier") {
            then("bean validation should NOT signal an error, regardless of the values") {
                val metaValues = mapOf(
                    "env" to "production",
                    "customerId" to "acme",
                    "_internal_id_2" to "42",
                    "empty" to "",
                    "template_like" to "{{ not rendered }}",
                    "unicode" to "Größe ✓",
                )
                validator.validate(MetaValuesHolder(metaValues)).shouldBeEmpty()
            }
        }

        `when`("a key is not a valid identifier") {
            then("bean validation should signal an error") {
                listOf("", "1st", "with-hyphen", "with.dot", "with space", "with[bracket]", "ékezet").forEach { key ->
                    shouldBeInvalid(mapOf("valid" to "value", key to "value"))
                }
            }
        }

        `when`("a value is null") {
            then("bean validation should signal an error") {
                shouldBeInvalid(mapOf("env" to null))
            }
        }

        `when`("a value contains a control character") {
            then("bean validation should signal an error") {
                listOf("line\nbreak", "carriage\rreturn", "tab\tulator", "nul\u0000l").forEach { value ->
                    shouldBeInvalid(mapOf("env" to value))
                }
            }
        }
    }
})
