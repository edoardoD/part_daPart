package it.officina.kernel.domain

import it.officina.kernel.api.events.KernelEventBus
import it.officina.kernel.api.licensing.*
import it.officina.kernel.api.model.*
import it.officina.kernel.api.ports.output.*
import it.officina.kernel.domain.licensing.LicenseService
import it.officina.kernel.domain.production.SetupService
import kotlinx.coroutines.test.runTest
import kotlinx.io.Buffer
import kotlinx.io.Source
import kotlinx.io.readString
import kotlinx.io.writeString
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class KernelDomainTest {

    private class FakeClock(var now: Long = 1_765_800_000_000L) : ClockPort {
        override fun nowEpochMillis(): Long = now
        override fun formatDate(epochMs: Long): String = "15/12"
        override fun formatDateTime(epochMs: Long): String = "15/12/2026 11:30"
    }

    private class InMemoryVault : VaultStoragePort {
        private val objects = mutableMapOf<PhysicalObjectKey, String>()
        override suspend fun putStream(source: Source, logicalRelativePath: RelativeVaultPath): StoredObjectRef {
            val content = source.readString()
            val hash = content.hashCode().toUInt().toString(16).padStart(64, '0')
            val key = PhysicalObjectKey("${hash.take(2)}/${hash.drop(2).take(2)}/$hash")
            objects[key] = content
            return StoredObjectRef(
                storageRootId = StorageRootId("mem"),
                logicalRelativePath = logicalRelativePath,
                physicalObjectKey = key,
                sha256 = Sha256Hash(hash),
                byteSize = content.length.toLong(),
            )
        }

        override suspend fun openStream(physicalObjectKey: PhysicalObjectKey): Source =
            Buffer().apply { writeString(objects.getValue(physicalObjectKey)) }

        override suspend fun exists(physicalObjectKey: PhysicalObjectKey): Boolean =
            objects.containsKey(physicalObjectKey)
    }

    @Test
    fun `license anti-rollback detects clock tamper`() = runTest {
        val clock = FakeClock(now = 1_000_000_000L)
        var lastVerified = 1_005_000_000L
        var cert = LicenseCertificate(
            productKey = "PART-8K4M-9X2P-44LQ",
            status = LicenseStatus.ACTIVE,
            planName = "Piano Enterprise",
            signatureAlgorithm = "Ed25519 • v2.4",
            signatureVerified = true,
            antiRollbackClockOk = true,
            expiresAtLabel = "31/12/2027",
            assignedMachines = 8,
            maxMachines = 10,
            requestCode = "REQ-WS01-994A",
            fullRequestCode = "REQ-WS01-994A-F21B-88C0",
            modules = emptyList(),
            lastSyncedLabel = "15/12/2026",
        )
        val repo = object : LicenseRepositoryPort {
            override suspend fun getCertificate() = cert
            override suspend fun saveCertificate(certificate: LicenseCertificate) { cert = certificate }
            override suspend fun listDeviceLeases(page: PageRequest) = PagedResult<ConnectedDeviceLease>(emptyList(), 0, 0, page.pageSize)
            override suspend fun renewLease(stationId: String, additionalDays: Int) = null
            override suspend fun revokeSeat(stationId: String) = null
            override suspend fun getLastVerifiedEpochMs() = lastVerified
            override suspend fun updateLastVerifiedEpochMs(epochMs: Long) { lastVerified = epochMs }
        }
        val verifier = object : LicenseVerifierPort {
            override fun verifyProductKey(productKey: String) = productKey.startsWith("PART-")
            override fun verifySignedCertificate(certificateToken: String, expectedRequestCode: String?) =
                LicenseVerificationResult(valid = certificateToken.isNotBlank())
        }

        val service = LicenseService(repo, verifier, clock)
        val evaluated = service.getCertificate()
        assertEquals(LicenseStatus.TAMPERED, evaluated.status)
        assertFalse(evaluated.antiRollbackClockOk)
    }

    @Test
    fun `setup service detects conflict on stale baseRevisionId and normalizes CRLF`() = runTest {
        val clock = FakeClock()
        val vault = InMemoryVault()
        val revisions = mutableListOf<PartProgramRevision>()
        val setupRepo = object : SetupRepositoryPort {
            override suspend fun listSetupsByProduct(productCode: ProductCode, page: PageRequest, query: String) =
                PagedResult<Setup>(emptyList(), 0, 0, page.pageSize)
            override suspend fun getSetup(id: SetupId) = null
            override suspend fun saveSetup(setup: Setup) = setup
            override suspend fun deleteSetup(id: SetupId) {}
            override suspend fun updateInstructions(setupId: SetupId, instructionsFileName: String, instructionsMarkdown: String) {}
            override suspend fun listPhotos(setupId: SetupId) = emptyList<SetupPhoto>()
            override suspend fun addPhoto(photo: SetupPhoto) = photo
            override suspend fun deletePhoto(setupId: SetupId, photoId: String) {}
            override suspend fun getLatestRevision(setupId: SetupId) = revisions.lastOrNull()
            override suspend fun listRevisions(setupId: SetupId, page: PageRequest) =
                PagedResult(revisions.toList(), revisions.size, 0, page.pageSize)
            override suspend fun saveRevision(revision: PartProgramRevision): PartProgramRevision {
                revisions += revision
                return revision
            }
        }
        val cnc = object : CncTransportPort {
            override suspend fun sendProgram(machineId: MachineId, fileName: String, content: String, expectedSha256: Sha256Hash, mode: CncTransferMode) =
                CncTransferResult(true, machineId, fileName, true, "OK")
            override suspend fun listMachineMemoryFiles(machineId: MachineId) = emptyList<CncMemoryFile>()
            override suspend fun receiveProgram(machineId: MachineId, fileName: String) =
                CncMemoryFile(fileName, "ora", 2, "Nuovo", "%\nM30\n")
        }

        val service = SetupService(setupRepo, vault, cnc, KernelEventBus(), clock)
        val rev1 = service.saveNewRevision(
            setupId = SetupId("COD-4410_OP10"),
            fileName = "O4410_OP10.nc",
            content = "\uFEFF%\r\nO4410\r\nM30\r\n",
            baseRevisionId = null,
            idempotencyKey = IdempotencyKey("k1"),
        )
        assertEquals(1, rev1.revisionNumber)
        assertFalse(rev1.hasConflict)
        assertFalse(rev1.contentPreview.contains("\r"))
        assertFalse(rev1.contentPreview.startsWith("\uFEFF"))

        val rev2 = service.saveNewRevision(
            setupId = SetupId("COD-4410_OP10"),
            fileName = "O4410_OP10.nc",
            content = "%\nO4410\nN10 G90\nM30\n",
            baseRevisionId = RevisionId("stale-rev-id"),
            idempotencyKey = IdempotencyKey("k2"),
        )
        assertEquals(2, rev2.revisionNumber)
        assertTrue(rev2.hasConflict)
    }
}
