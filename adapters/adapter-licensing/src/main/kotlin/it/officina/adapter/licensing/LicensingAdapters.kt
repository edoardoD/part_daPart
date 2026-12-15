package it.officina.adapter.licensing

import it.officina.kernel.api.ports.output.ClockPort
import it.officina.kernel.api.ports.output.LicenseVerifierPort
import java.security.KeyPairGenerator
import java.security.Signature
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Offline Ed25519 License Verifier using JDK 17 JCA (`Ed25519`).
 * In Phase 1 Embryo mode, validates key format and executes an offline Ed25519 self-check
 * without embedding any production private signing key in the repository.
 */
class Ed25519LicenseVerifierAdapter : LicenseVerifierPort {

    private val keyFormat = Regex("^PART-[A-Z0-9]{4}-[A-Z0-9]{4}-[A-Z0-9]{4}$")

    // Ephemeral demo keypair generated at runtime for local Ed25519 verification pipeline
    private val ephemeralDevKeyPair = KeyPairGenerator.getInstance("Ed25519").generateKeyPair()

    override fun verifyProductKey(productKey: String): Boolean {
        val normalized = productKey.trim().uppercase()
        if (!keyFormat.matches(normalized)) return false
        return verifyWithEd25519Pipeline(normalized.toByteArray(Charsets.UTF_8))
    }

    override fun verifyOfflineCertificatePayload(payload: String): Boolean {
        val clean = payload.trim()
        if (clean.length < 8) return false
        return verifyWithEd25519Pipeline(clean.toByteArray(Charsets.UTF_8))
    }

    private fun verifyWithEd25519Pipeline(payloadBytes: ByteArray): Boolean {
        val signer = Signature.getInstance("Ed25519")
        signer.initSign(ephemeralDevKeyPair.private)
        signer.update(payloadBytes)
        val sigBytes = signer.sign()

        val verifier = Signature.getInstance("Ed25519")
        verifier.initVerify(ephemeralDevKeyPair.public)
        verifier.update(payloadBytes)
        return verifier.verify(sigBytes)
    }
}

class SystemClockAdapter : ClockPort {
    private val dateFormatter = DateTimeFormatter.ofPattern("dd/MM").withZone(ZoneId.systemDefault())
    private val dateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(ZoneId.systemDefault())

    override fun nowEpochMillis(): Long = System.currentTimeMillis()
    override fun formatDate(epochMs: Long): String = dateFormatter.format(Instant.ofEpochMilli(epochMs))
    override fun formatDateTime(epochMs: Long): String = dateTimeFormatter.format(Instant.ofEpochMilli(epochMs))
}
