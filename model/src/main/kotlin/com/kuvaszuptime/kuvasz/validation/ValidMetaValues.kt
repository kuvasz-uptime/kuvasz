package com.kuvaszuptime.kuvasz.validation

import com.kuvaszuptime.kuvasz.models.dto.Validation
import com.kuvaszuptime.kuvasz.models.dto.ValidationMessages
import io.micronaut.context.annotation.Factory
import io.micronaut.validation.validator.constraints.ConstraintValidator
import jakarta.inject.Singleton
import jakarta.validation.Constraint

@Retention(AnnotationRetention.RUNTIME)
@Constraint(validatedBy = [])
annotation class ValidMetaValues(
    val message: String = ValidationMessages.VALID_META_VALUES,
)

@Factory
class MetaValuesValidatorFactory {

    private val keyPattern = Regex(Validation.META_VALUE_KEY_REGEX)

    @Singleton
    fun metaValuesValidator(): ConstraintValidator<ValidMetaValues, Map<String, String?>> =
        ConstraintValidator { metaValues, _, _ ->
            metaValues.orEmpty().all { (key, value) ->
                key.matches(keyPattern) && value != null && value.none { it.isISOControl() }
            }
        }
}
