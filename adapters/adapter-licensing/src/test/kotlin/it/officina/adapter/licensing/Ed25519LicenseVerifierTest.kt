package it.officina.adapter.licensing

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class Ed25519LicenseVerifierTest {

    @Test
    fun `verifies valid product key format with offline Ed25519 pipeline and rejects invalid`() {
        val verifier = Ed25519LicenseVerifierAdapter()
        assertTrue(verifier.verifyProductKey("PART-8K4M-9X2P-44LQ"))
        assertFalse(verifier.verifyProductKey("INVALID-KEY"))
        assertTrue(verifier.verifyOfflineCertificatePayload("ED25519-OFFLINE-CERT-WS01-2027"))
        assertFalse(verifier.verifyOfflineCertificatePayload("short"))
    }
}
