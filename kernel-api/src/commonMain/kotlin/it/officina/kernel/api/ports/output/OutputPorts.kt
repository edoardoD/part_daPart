package it.officina.kernel.api.ports.output

import it.officina.kernel.api.licensing.ConnectedDeviceLease
import it.officina.kernel.api.licensing.LicenseCertificate
import it.officina.kernel.api.model.*
import kotlinx.io.Source

interface MachineRepositoryPort {
    suspend fun listMachines(page: PageRequest, filter: MachineFilter = MachineFilter()): PagedResult<Machine>
    suspend fun getById(id: MachineId): Machine?
    suspend fun save(machine: Machine): Machine
    suspend fun countByStatus(): Map<MachineWorkerStatus, Int>
}

interface ProductRepositoryPort {
    suspend fun listProductsByMachine(
        machineId: MachineId,
        page: PageRequest,
        filter: ProductFilter = ProductFilter(),
    ): PagedResult<Product>

    suspend fun getByCode(code: ProductCode): Product?
    suspend fun save(product: Product): Product
    suspend fun clearModifiedOnCncFlag(code: ProductCode, savedDateLabel: String)
}

interface SetupRepositoryPort {
    suspend fun listSetupsByProduct(
        productCode: ProductCode,
        page: PageRequest,
        query: String = "",
    ): PagedResult<Setup>

    suspend fun getSetup(id: SetupId): Setup?
    suspend fun saveSetup(setup: Setup): Setup
    suspend fun updateInstructions(setupId: SetupId, instructionsFileName: String, instructionsMarkdown: String)
    suspend fun listPhotos(setupId: SetupId): List<SetupPhoto>
    suspend fun addPhoto(photo: SetupPhoto): SetupPhoto
    suspend fun getLatestRevision(setupId: SetupId): PartProgramRevision?
    suspend fun listRevisions(setupId: SetupId, page: PageRequest): PagedResult<PartProgramRevision>
    suspend fun saveRevision(revision: PartProgramRevision): PartProgramRevision
}

interface VaultStoragePort {
    suspend fun putStream(source: Source, logicalRelativePath: RelativeVaultPath): StoredObjectRef
    suspend fun openStream(physicalObjectKey: PhysicalObjectKey): Source
    suspend fun exists(physicalObjectKey: PhysicalObjectKey): Boolean
}

interface CncTransportPort {
    suspend fun sendProgram(
        machineId: MachineId,
        fileName: String,
        content: String,
        expectedSha256: Sha256Hash,
        mode: CncTransferMode,
    ): CncTransferResult

    suspend fun listMachineMemoryFiles(machineId: MachineId): List<CncMemoryFile>
    suspend fun receiveProgram(machineId: MachineId, fileName: String): CncMemoryFile
}

interface LicenseRepositoryPort {
    suspend fun getCertificate(): LicenseCertificate
    suspend fun saveCertificate(certificate: LicenseCertificate)
    suspend fun listDeviceLeases(page: PageRequest): PagedResult<ConnectedDeviceLease>
    suspend fun renewLease(stationId: String, additionalDays: Int): ConnectedDeviceLease?
    suspend fun revokeSeat(stationId: String): ConnectedDeviceLease?
    suspend fun getLastVerifiedEpochMs(): Long
    suspend fun updateLastVerifiedEpochMs(epochMs: Long)
}

interface LicenseVerifierPort {
    fun verifyProductKey(productKey: String): Boolean
    fun verifyOfflineCertificatePayload(payload: String): Boolean
}

interface ClockPort {
    fun nowEpochMillis(): Long
    fun formatDate(epochMs: Long): String
    fun formatDateTime(epochMs: Long): String
}
