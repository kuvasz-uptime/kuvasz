package com.kuvaszuptime.kuvasz.services.check.ssl

import com.kuvaszuptime.kuvasz.i18n.Messages
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import java.io.IOException
import java.security.cert.CertPathBuilderException
import java.security.cert.CertificateException
import java.security.cert.CertificateExpiredException
import java.security.cert.CertificateNotYetValidException
import javax.net.ssl.SSLHandshakeException

private const val TARGET = "secret.example"

class CertificateErrorReasonTest : FunSpec({

    listOf(
        CertificateExpiredException(TARGET) to Messages.checkErrorCertificateExpired(),
        CertificateNotYetValidException(TARGET) to Messages.checkErrorCertificateNotYetValid(),
        CertPathBuilderException(TARGET) to Messages.checkErrorCertificateNotTrusted(),
        CertificateException("No subject alternative DNS name matching $TARGET found.") to
            Messages.checkErrorCertificateHostMismatch(),
        CertificateException("No name matching $TARGET found") to Messages.checkErrorCertificateHostMismatch(),
    ).forEachIndexed { index, [error, reason] ->
        test("failure #$index (${error.javaClass.simpleName}) should have the reason: $reason") {
            error.certificateReason(isTargetSensitive = false) shouldBe reason
            error.certificateReason(isTargetSensitive = true) shouldBe reason
        }
    }

    test("the details of an unknown TLS failure should only be added if the target is not sensitive") {
        val error = SSLHandshakeException("Received fatal alert: bad_certificate")

        error.certificateReason(isTargetSensitive = false) shouldBe
            Messages.checkErrorTlsFailedWithMessage("Received fatal alert: bad_certificate")
        error.certificateReason(isTargetSensitive = true) shouldBe Messages.checkErrorTlsFailed()
        SSLHandshakeException(" ").certificateReason(isTargetSensitive = false) shouldBe Messages.checkErrorTlsFailed()
        SSLHandshakeException(null).certificateReason(isTargetSensitive = false) shouldBe Messages.checkErrorTlsFailed()
    }

    test("other failures should not have a reason") {
        CertificateException(TARGET).certificateReason(isTargetSensitive = false).shouldBeNull()
        CertificateException().certificateReason(isTargetSensitive = false).shouldBeNull()
        IOException(TARGET).certificateReason(isTargetSensitive = false).shouldBeNull()
    }
})
