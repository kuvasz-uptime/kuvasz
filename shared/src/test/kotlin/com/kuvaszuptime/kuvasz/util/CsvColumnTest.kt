package com.kuvaszuptime.kuvasz.util

import io.kotest.assertions.withClue
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import java.time.DayOfWeek
import java.time.Instant

class CsvColumnTest : BehaviorSpec({

    data class Item(val name: String, val count: Int)

    val valueColumn = listOf(CsvColumn<Any?>("value") { it })

    fun csvOf(value: Any?) = buildString { appendCsvRow(value, valueColumn) }.removeSuffix("\r\n")

    given("the items of a CSV") {

        then("a header row and a row per item should be written, every line ending with CRLF") {
            val columns = listOf(CsvColumn<Item>("name") { it.name }, CsvColumn("count") { it.count })

            buildString {
                appendCsvHeader(columns)
                appendCsvRow(Item("foo", 1), columns)
                appendCsvRow(Item("bar", 2), columns)
            } shouldBe "name,count\r\nfoo,1\r\nbar,2\r\n"
        }
    }

    given("the values of a CSV") {

        then("they should be machine-readable") {
            mapOf(
                null to "",
                "" to "",
                42 to "42",
                -42L to "-42",
                true to "true",
                DayOfWeek.MONDAY to "MONDAY",
                Instant.parse("2026-12-07T10:15:30Z") to "2026-12-07T10:15:30Z",
            ).forEach { (value, expected) ->
                withClue("$value") { csvOf(value) shouldBe expected }
            }
        }

        then("they should be quoted only if they need it, with their quotes doubled") {
            mapOf(
                "plain text" to "plain text",
                "a; b" to "a; b",
                "Café ✓" to "Café ✓",
                "a, b" to "\"a, b\"",
                "the \"best\" one" to "\"the \"\"best\"\" one\"",
                "\"" to "\"\"\"\"",
                "first\nsecond" to "\"first\nsecond\"",
                "first\r\nsecond" to "\"first\r\nsecond\"",
                " leading" to "\" leading\"",
                "trailing " to "\"trailing \"",
            ).forEach { (value, expected) ->
                withClue(value) { csvOf(value) shouldBe expected }
            }
        }

        then("a text that a spreadsheet would run as a formula should get a leading apostrophe") {
            mapOf(
                "=1+1" to "'=1+1",
                "+1" to "'+1",
                "-1" to "'-1",
                "@SUM(A1)" to "'@SUM(A1)",
                "=HYPERLINK(\"http://evil\",\"x\")" to "\"'=HYPERLINK(\"\"http://evil\"\",\"\"x\"\")\"",
                " =1" to "\" '=1\"",
                "\t=1" to "\"\t'=1\"",
                "\r=1" to "\"\r'=1\"",
                "\n=1" to "\"\n'=1\"",
                "a=1" to "a=1",
                "'=1" to "'=1",
            ).forEach { (value, expected) ->
                withClue(value) { csvOf(value) shouldBe expected }
            }
        }

        then("a formula inside a text should get an apostrophe too, if a spreadsheet can start a new cell there") {
            mapOf(
                "a;=1" to "a;'=1",
                "a; +1" to "a; '+1",
                "a;;@SUM(A1)" to "a;;'@SUM(A1)",
                ";-1" to ";'-1",
                "=1;=2" to "'=1;'=2",
                "a\t=1" to "a\t'=1",
                "a\n=1" to "\"a\n'=1\"",
                "a\r\n=1" to "\"a\r\n'=1\"",
                "a;\"=1\"" to "\"a;\"\"'=1\"\"\"",
                "a, =1" to "\"a, =1\"",
                "a; b=1" to "a; b=1",
                "a\n\tat b" to "\"a\n\tat b\"",
            ).forEach { (value, expected) ->
                withClue(value) { csvOf(value) shouldBe expected }
            }
        }
    }
})
