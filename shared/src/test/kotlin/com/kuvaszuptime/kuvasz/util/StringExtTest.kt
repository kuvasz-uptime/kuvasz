package com.kuvaszuptime.kuvasz.util

import io.kotest.core.spec.style.StringSpec
import io.kotest.data.forAll
import io.kotest.data.headers
import io.kotest.data.row
import io.kotest.data.table
import io.kotest.matchers.shouldBe

class StringExtTest : StringSpec({

    "nullIfBlank should trim the string, and turn it into null if nothing is left" {
        table(
            headers("input", "expected"),
            row(null, null),
            row("", null),
            row("   ", null),
            row("\t\n", null),
            row("value", "value"),
            row(" value ", "value"),
            row("\tsome value\n", "some value"),
        ).forAll { input, expected ->
            input.nullIfBlank() shouldBe expected
        }
    }

    "truncatedTo should only cut the strings that are longer than the limit" {
        table(
            headers("input", "expected"),
            row("", ""),
            row("12345", "12345"),
            row("123456", "1234…"),
            row("123 56", "123…"),
        ).forAll { input, expected ->
            input.truncatedTo(5) shouldBe expected
        }
    }
})
