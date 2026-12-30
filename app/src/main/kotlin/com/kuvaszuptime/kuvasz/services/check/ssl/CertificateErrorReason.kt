package com.kuvaszuptime.kuvasz.services.check.ssl

import com.kuvaszuptime.kuvasz.i18n.Messages
import com.kuvaszuptime.kuvasz.models.events.sanitizeAsError
import java.security.cert.CertPathBuilderException
import java.security.cert.CertificateException
import java.security.cert.CertificateExpiredException
import java.security.cert.CertificateNotYetValidException
import javax.net.ssl.SSLException

// There is no separate exception for this, only its message tells it apart
private val HOST_MISMATCH_PREFIXES = listOf("No subject alternative", "No name matching")

internal fun Throwable.certificateReason(isTargetSensitive: Boolean): String? = when (this) {
    is CertificateExpiredException -> Messages.checkErrorCertificateExpired()
    is CertificateNotYetValidException -> Messages.checkErrorCertificateNotYetValid()
    is CertPathBuilderException -> Messages.checkErrorCertificateNotTrusted()
    is CertificateException -> Messages.checkErrorCertificateHostMismatch()
        .takeIf { HOST_MISMATCH_PREFIXES.any { prefix -> message.orEmpty().startsWith(prefix) } }

    is SSLException -> message
        ?.takeUnless { isTargetSensitive || it.isBlank() }
        ?.let { Messages.checkErrorTlsFailedWithMessage(it.sanitizeAsError()) }
        ?: Messages.checkErrorTlsFailed()

    else -> null
}
