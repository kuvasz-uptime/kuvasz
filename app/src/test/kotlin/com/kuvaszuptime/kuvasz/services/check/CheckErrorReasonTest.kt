package com.kuvaszuptime.kuvasz.services.check

import com.kuvaszuptime.kuvasz.i18n.Messages
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import java.io.IOException

class CheckErrorReasonTest : FunSpec({

    test("the reason of the deepest known cause should be used") {
        val error = IOException("outer", IllegalStateException("middle", IOException("inner")))

        error.findReason { cause -> cause.message.takeIf { cause is IOException } } shouldBe "inner"
        error.findReason { null }.shouldBeNull()
    }

    test("a circular cause chain should not be followed forever") {
        val outer = IOException("outer")
        outer.initCause(IOException("inner", outer))

        outer.findReason { null }.shouldBeNull()
    }

    test("the message of an unknown failure should only be used if the target is not sensitive") {
        val error = IOException("Something about\n secret.example")

        error.unknownReason() shouldBe "Something about secret.example"
        error.unknownReason(isTargetSensitive = true) shouldBe Messages.checkErrorUnexpected()
    }

    test("an unknown failure without a message should be named by its type") {
        IOException().unknownReason() shouldBe "IOException"
        IOException(" ").unknownReason() shouldBe "IOException"
    }

    test("a too long message should be truncated") {
        IOException("x".repeat(500)).unknownReason() shouldBe Messages.redacted("x".repeat(255))
    }
})
