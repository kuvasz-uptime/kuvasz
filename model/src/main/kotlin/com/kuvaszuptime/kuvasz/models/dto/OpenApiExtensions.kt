package com.kuvaszuptime.kuvasz.models.dto

object OpenApiExtensions {
    // Redoc reads it as a map of the enum values and their descriptions, so it needs
    // ExtensionProperty(parseValue = true) with a JSON object as its value
    const val ENUM_DESCRIPTIONS = "x-enumDescriptions"
}
