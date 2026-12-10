package io.github.pasaporten25.movieinbox.tls

import java.security.MessageDigest
import java.util.Base64

/**
 * The SPKI pin a self-signed instance is trusted by: SHA-256 of the certificate's
 * SubjectPublicKeyInfo, base64 with padding -- 44 characters, one trailing '='. Same
 * derivation as the server's `certificate_pin_from_pem`, checked against its vectors in
 * `contract/pairing-certificate-v1-vectors.json`.
 *
 * Pure Kotlin on purpose: the decision of whether a TLS error may be overridden is the
 * one piece of the shell that must never be wrong, so it is tested on the JVM without a
 * device. Invariant 5: a certificate is valid, or its pin matches the one the person
 * stored. Nothing else proceeds.
 */
object SpkiPin {
    private val SHAPE = Regex("^[A-Za-z0-9+/]{43}=$")

    /** Validates what a person typed. Blank is a legitimate "no pin". */
    fun parse(raw: String): PinFormat {
        val pin = raw.trim()
        if (pin.isEmpty()) return PinFormat.Empty
        if (!SHAPE.matches(pin)) return PinFormat.Invalid
        val decoded = try {
            Base64.getDecoder().decode(pin)
        } catch (_: IllegalArgumentException) {
            return PinFormat.Invalid
        }
        return if (decoded.size == 32) PinFormat.Valid(pin) else PinFormat.Invalid
    }

    /** The pin of a DER-encoded SubjectPublicKeyInfo (`X509Certificate.publicKey.encoded`). */
    fun of(subjectPublicKeyInfo: ByteArray): String =
        Base64.getEncoder().encodeToString(
            MessageDigest.getInstance("SHA-256").digest(subjectPublicKeyInfo),
        )

    /** Compares the presented certificate's key with the stored pin. */
    fun check(storedPin: String, presentedSpki: ByteArray?): PinCheck {
        val pin = when (val format = parse(storedPin)) {
            PinFormat.Empty -> return PinCheck.NoPin
            PinFormat.Invalid -> return PinCheck.InvalidPin
            is PinFormat.Valid -> format.pin
        }
        if (presentedSpki == null || presentedSpki.isEmpty()) return PinCheck.NoCertificate
        val presented = of(presentedSpki)
        // Both sides are public values; a constant-time compare costs nothing anyway.
        return if (MessageDigest.isEqual(presented.toByteArray(), pin.toByteArray())) {
            PinCheck.Match
        } else {
            PinCheck.Mismatch(presented)
        }
    }

    /**
     * Whether a TLS error the WebView reports may be overridden.
     *
     * Only an *untrusted issuer* is ever overridden -- that is what a self-signed
     * certificate is -- and only for the instance's own origin, and only when the key
     * matches the pin. A wrong host name, an expired or not-yet-valid certificate, or any
     * other error cancels even with a matching pin: the pin replaces the CA, not the rest
     * of the checks.
     */
    fun decide(
        storedPin: String,
        presentedSpki: ByteArray?,
        problems: Set<TlsProblem>,
        isInstanceOrigin: Boolean,
    ): TlsDecision {
        if (!isInstanceOrigin) return TlsDecision.Cancel(TlsRefusal.NotInstanceOrigin)
        val other = problems - TlsProblem.UNTRUSTED
        if (other.isNotEmpty()) return TlsDecision.Cancel(TlsRefusal.CertificateProblem(other))
        return when (val check = check(storedPin, presentedSpki)) {
            PinCheck.Match -> TlsDecision.Proceed
            PinCheck.NoPin -> TlsDecision.Cancel(TlsRefusal.NoPin)
            PinCheck.InvalidPin -> TlsDecision.Cancel(TlsRefusal.InvalidPin)
            PinCheck.NoCertificate -> TlsDecision.Cancel(TlsRefusal.NoCertificate)
            is PinCheck.Mismatch -> TlsDecision.Cancel(TlsRefusal.Mismatch(check.presentedPin))
        }
    }
}

sealed interface PinFormat {
    data object Empty : PinFormat
    data object Invalid : PinFormat
    data class Valid(val pin: String) : PinFormat
}

sealed interface PinCheck {
    data object Match : PinCheck
    data class Mismatch(val presentedPin: String) : PinCheck
    data object NoPin : PinCheck
    data object InvalidPin : PinCheck
    data object NoCertificate : PinCheck
}

/** The platform's TLS errors, mapped from `android.net.http.SslError` by the shell. */
enum class TlsProblem { UNTRUSTED, HOSTNAME_MISMATCH, EXPIRED, NOT_YET_VALID, DATE_INVALID, INVALID }

sealed interface TlsDecision {
    data object Proceed : TlsDecision
    data class Cancel(val reason: TlsRefusal) : TlsDecision
}

sealed interface TlsRefusal {
    data object NotInstanceOrigin : TlsRefusal
    data class CertificateProblem(val problems: Set<TlsProblem>) : TlsRefusal
    data object NoPin : TlsRefusal
    data object InvalidPin : TlsRefusal
    data object NoCertificate : TlsRefusal
    data class Mismatch(val presentedPin: String) : TlsRefusal
}
