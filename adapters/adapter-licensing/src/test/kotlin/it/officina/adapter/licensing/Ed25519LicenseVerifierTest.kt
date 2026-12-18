package it.officina.adapter.licensing

import it.officina.kernel.api.licensing.SignedLicensePayload
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

class Ed25519LicenseVerifierTest {

    @Test
    fun `verifies genuinely signed Ed25519 OFFLIC1 certificate and rejects forged or cross-host certificates`() {
        val kp = Ed25519LicenseSigner.generateKeyPairBase64()
        val verifier = Ed25519LicenseVerifierAdapter(publicKeyX509Base64 = kp.publicKeyX509Base64)

        assertTrue(verifier.verifyProductKey("PART-8K4M-9X2P-44LQ"))
        assertFalse(verifier.verifyProductKey("INVALID-KEY"))

        // Default verifier rejects arbitrary unsigned strings
        val defaultVerifier = Ed25519LicenseVerifierAdapter()
        assertFalse(defaultVerifier.verifySignedCertificate("ED25519-OFFLINE-CERT-WS01-2027").valid)

        val payload = SignedLicensePayload(
            productKey = "PART-PRO1-2027-99AA",
            planName = "Piano Officina Pro",
            maxMachines = 5,
            expiresAtEpochMs = 1_893_456_000_000L,
            expiresAtLabel = "31/12/2029",
            boundRequestCode = "REQ-1122-3344",
            enabledModuleIds = setOf("kernel-dnc", "mod-spare-parts"),
            issuedAtLabel = "17/12/2026",
        )
        val licText = Ed25519LicenseSigner.signCertificate(payload, kp.privateKeyPkcs8Base64)

        // 1. Valid signature + matching host request code
        val ok = verifier.verifySignedCertificate(licText, expectedRequestCode = "REQ-1122-3344-5566-7788")
        assertTrue(ok.valid)
        assertEquals("Piano Officina Pro", ok.payload?.planName)
        assertEquals(5, ok.payload?.maxMachines)
        assertTrue("mod-spare-parts" in ok.payload!!.enabledModuleIds)
        assertFalse("mod-customers" in ok.payload!!.enabledModuleIds)

        // 2. Copied to a different workshop PC -> rejected by hardware requestCode binding
        val wrongHost = verifier.verifySignedCertificate(licText, expectedRequestCode = "REQ-AAAA-BBBB-CCCC-DDDD")
        assertFalse(wrongHost.valid)

        // 3. Forged / tampered payload -> rejected by Ed25519 signature check
        val wrongKp = Ed25519LicenseSigner.generateKeyPairBase64()
        val forgedLic = Ed25519LicenseSigner.signCertificate(payload.copy(maxMachines = 99), wrongKp.privateKeyPkcs8Base64)
        assertFalse(verifier.verifySignedCertificate(forgedLic).valid)
    }

    @Test
    fun `hardware fingerprint is deterministic and LicenseSignerCli signs valid lic file`(@TempDir tempDir: Path) {
        val fp = OsHardwareFingerprintAdapter()
        assertTrue(fp.shortRequestCode().startsWith("REQ-"))
        assertTrue(fp.fullRequestCode().startsWith(fp.shortRequestCode()))
        assertEquals(fp.fullRequestCode(), OsHardwareFingerprintAdapter().fullRequestCode())

        val keysDir = tempDir.resolve("keys")
        val licOut = tempDir.resolve("cliente.lic")
        LicenseSignerCli.main(arrayOf("keygen", "--out", keysDir.toAbsolutePath().toString()))
        val pubB64 = Files.readString(keysDir.resolve("ed25519_public_x509.txt")).trim()
        val privFile = keysDir.resolve("ed25519_private_pkcs8.key")

        LicenseSignerCli.main(
            arrayOf(
                "sign",
                "--private-key-file", privFile.toAbsolutePath().toString(),
                "--plan", "Piano Enterprise",
                "--product-key", "PART-8K4M-9X2P-44LQ",
                "--max-machines", "12",
                "--days", "365",
                "--modules", "kernel-dnc,mod-spare-parts,mod-customers",
                "--request-code", fp.shortRequestCode(),
                "--out", licOut.toAbsolutePath().toString(),
            ),
        )

        val verifier = Ed25519LicenseVerifierAdapter(pubB64)
        val verified = verifier.verifySignedCertificate(Files.readString(licOut), fp.fullRequestCode())
        assertTrue(verified.valid)
        assertEquals(12, verified.payload?.maxMachines)
    }
}
