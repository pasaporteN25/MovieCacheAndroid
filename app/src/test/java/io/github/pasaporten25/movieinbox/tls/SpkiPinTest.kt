package io.github.pasaporten25.movieinbox.tls

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate

/**
 * Invariant 7: the pin is checked against the server's own vectors
 * (`contract/pairing-certificate-v1-vectors.json`, [X1.1]), not a reinterpretation. The
 * SPKI is taken the way the shell takes it on the device -- `X509Certificate.publicKey
 * .encoded` -- so a match here means the phone derives what the server derives.
 */
class SpkiPinTest {
    private data class Vector(val label: String, val spki: ByteArray, val pin: String)

    private val vectors: List<Vector> by lazy {
        val dir = System.getProperty("movieinbox.contractDir")?.let(::File) ?: File("../contract")
        val json = JSONObject(File(dir, "pairing-certificate-v1-vectors.json").readText())
        val certificates = json.getJSONArray("certificates")
        val factory = CertificateFactory.getInstance("X.509")
        (0 until certificates.length()).map { index ->
            val entry = certificates.getJSONObject(index)
            val certificate = factory.generateCertificate(
                entry.getString("pem").byteInputStream(),
            ) as X509Certificate
            Vector(entry.getString("label"), certificate.publicKey.encoded, entry.getString("spki_pin"))
        }
    }

    @Test
    fun `vectors cover a short and a long DER length`() {
        assertEquals(2, vectors.size)
    }

    @Test
    fun `derives the same pin as the server for every vector`() {
        for (vector in vectors) {
            assertEquals(vector.label, vector.pin, SpkiPin.of(vector.spki))
        }
    }

    @Test
    fun `matching pin is a match`() {
        for (vector in vectors) {
            assertEquals(vector.label, PinCheck.Match, SpkiPin.check(vector.pin, vector.spki))
        }
    }

    @Test
    fun `surrounding whitespace in the stored pin is tolerated`() {
        val vector = vectors.first()
        assertEquals(PinCheck.Match, SpkiPin.check("  ${vector.pin}\n", vector.spki))
    }

    @Test
    fun `another certificate's pin is a mismatch that names the presented pin`() {
        val (ec, rsa) = vectors
        assertEquals(PinCheck.Mismatch(rsa.pin), SpkiPin.check(ec.pin, rsa.spki))
        assertEquals(PinCheck.Mismatch(ec.pin), SpkiPin.check(rsa.pin, ec.spki))
    }

    @Test
    fun `well-formed pin of nothing we know is a mismatch`() {
        val zeros = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="
        assertTrue(SpkiPin.check(zeros, vectors.first().spki) is PinCheck.Mismatch)
    }

    @Test
    fun `empty pin is no pin, never a match`() {
        val spki = vectors.first().spki
        assertEquals(PinCheck.NoPin, SpkiPin.check("", spki))
        assertEquals(PinCheck.NoPin, SpkiPin.check("   ", spki))
        assertEquals(PinFormat.Empty, SpkiPin.parse(""))
    }

    @Test
    fun `malformed pins are invalid, never a match`() {
        val spki = vectors.first().spki
        val pin = vectors.first().pin
        val malformed = listOf(
            pin.dropLast(1), // 43 characters
            pin + "A", // 45 characters
            pin.dropLast(1) + "A", // no padding
            "-" + pin.drop(1), // base64url alphabet, not base64
            "F8vo74MFdMBlfc3rAORbve09MS+A4TvZGHEhVA7vVW==", // decodes to 31 bytes
            "sha256/$pin", // OkHttp's prefix is not part of the pin
            "not a pin",
        )
        for (candidate in malformed) {
            assertEquals(candidate, PinFormat.Invalid, SpkiPin.parse(candidate))
            assertEquals(candidate, PinCheck.InvalidPin, SpkiPin.check(candidate, spki))
        }
    }

    @Test
    fun `missing certificate is never a match`() {
        val pin = vectors.first().pin
        assertEquals(PinCheck.NoCertificate, SpkiPin.check(pin, null))
        assertEquals(PinCheck.NoCertificate, SpkiPin.check(pin, ByteArray(0)))
    }

    // --- The decision the WebView acts on ---------------------------------------------

    private val untrusted = setOf(TlsProblem.UNTRUSTED)

    @Test
    fun `proceeds only for an untrusted issuer on the instance with a matching pin`() {
        val vector = vectors.first()
        assertEquals(TlsDecision.Proceed, SpkiPin.decide(vector.pin, vector.spki, untrusted, isInstanceOrigin = true))
    }

    @Test
    fun `mismatch cancels`() {
        val (ec, rsa) = vectors
        assertEquals(
            TlsDecision.Cancel(TlsRefusal.Mismatch(rsa.pin)),
            SpkiPin.decide(ec.pin, rsa.spki, untrusted, isInstanceOrigin = true),
        )
    }

    @Test
    fun `no pin cancels`() {
        val vector = vectors.first()
        assertEquals(TlsDecision.Cancel(TlsRefusal.NoPin), SpkiPin.decide("", vector.spki, untrusted, true))
    }

    @Test
    fun `invalid pin cancels`() {
        val vector = vectors.first()
        assertEquals(TlsDecision.Cancel(TlsRefusal.InvalidPin), SpkiPin.decide("abc", vector.spki, untrusted, true))
    }

    @Test
    fun `a matching pin does not excuse a wrong host name or a bad date`() {
        val vector = vectors.first()
        for (problem in TlsProblem.entries - TlsProblem.UNTRUSTED) {
            val decision = SpkiPin.decide(vector.pin, vector.spki, setOf(TlsProblem.UNTRUSTED, problem), true)
            assertEquals(problem.name, TlsDecision.Cancel(TlsRefusal.CertificateProblem(setOf(problem))), decision)
        }
    }

    @Test
    fun `a matching pin does not extend to other origins`() {
        val vector = vectors.first()
        assertEquals(
            TlsDecision.Cancel(TlsRefusal.NotInstanceOrigin),
            SpkiPin.decide(vector.pin, vector.spki, untrusted, isInstanceOrigin = false),
        )
    }
}
