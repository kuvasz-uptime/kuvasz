package com.kuvaszuptime.kuvasz.validation

import com.kuvaszuptime.kuvasz.models.dto.MonitorValidationMessages
import com.kuvaszuptime.kuvasz.models.dto.Validation
import com.kuvaszuptime.kuvasz.models.monitor.MonitorTemplates
import io.micronaut.context.annotation.Factory
import io.micronaut.validation.validator.constraints.ConstraintValidator
import jakarta.inject.Singleton
import jakarta.validation.Constraint

/**
 * A template can only be checked once it is rendered with the meta values of the monitor, which happens before it is
 * saved, so only a plain URL is checked here.
 */
@Retention(AnnotationRetention.RUNTIME)
@Constraint(validatedBy = [])
annotation class ValidMonitorUrl(
    val message: String = MonitorValidationMessages.URL_PATTERN,
)

@Factory
class MonitorUrlValidatorFactory {

    private val urlRegex = Regex(Validation.URI_REGEX)

    @Singleton
    fun monitorUrlValidator(): ConstraintValidator<ValidMonitorUrl, String> =
        ConstraintValidator { url, _, _ ->
            url == null || MonitorTemplates.isTemplate(url) || urlRegex.matches(url)
        }
}
