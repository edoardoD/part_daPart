package it.officina.kernel.api.ports.output

import it.officina.kernel.api.licensing.ConnectedDeviceLease
import it.officina.kernel.api.licensing.LicenseCertificate
import it.officina.kernel.api.licensing.LicenseVerificationResult
import it.officina.kernel.api.licensing.OnlineActivationResponse
import it.officina.kernel.api.model.*
import kotlinx.io.Source

interface MachineRepositoryPort {
    suspend fun listMachines(page: PageRequest, filter: MachineFilter = MachineFilter()): PagedResult<Machine>
    suspend fun getById(id: MachineId): Machine?
    suspend fun save(machine: Machine): Machine
    suspend fun delete(id: MachineId)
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
    suspend fun delete(code: ProductCode)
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
    suspend fun deleteSetup(id: SetupId)
    suspend fun updateInstructions(setupId: SetupId, instructionsFileName: String, instructionsMarkdown: String)
    suspend fun listPhotos(setupId: SetupId): List<SetupPhoto>
    suspend fun addPhoto(photo: SetupPhoto): SetupPhoto
    suspend fun deletePhoto(setupId: SetupId, photoId: String)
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
    fun verifyOfflineCertificatePayload(payload: String): Boolean =
        verifySignedCertificate(payload, expectedRequestCode = null).valid

    fun verifySignedCertificate(
        certificateToken: String,
        expectedRequestCode: String? = null,
    ): LicenseVerificationResult
}

interface HardwareFingerprintPort {
    fun shortRequestCode(): String
    fun fullRequestCode(): String
}

interface LicenseGatewayPort {
    suspend fun requestSignedCertificate(
        productKey: String,
        fullRequestCode: String,
    ): OnlineActivationResponse
}

interface ClockPort {
    fun nowEpochMillis(): Long
    fun formatDate(epochMs: Long): String
    fun formatDateTime(epochMs: Long): String
}

interface ArchiveExportTargetPort {
    suspend fun prepareRoot(baseDirectory: String, subfolderName: String?): String
    suspend fun writeStream(rootPath: String, relativePath: String, source: Source): Long
    suspend fun writeText(rootPath: String, relativePath: String, content: String): Long
}

interface CncDiscoveryPort {
    suspend fun scanDevices(customTcpPort: Int? = null): CncDiscoveryResult
    suspend fun testConnection(protocol: MachineProtocol, endpointPath: String): CncConnectionTestResult
}

data class PdfSetupSection(
    val phaseCode: String,
    val axisOrigin: String,
    val name: String,
    val machineId: String,
    val partProgramName: String,
    val estimatedMinutes: Int,
    val approved: Boolean,
    val instructionsMarkdown: String,
    val assignedTools: List<String>,
    val photos: List<SetupPhoto>,
)

data class ProductPdfDocumentSpec(
    val companyName: String,
    val product: Product,
    val generatedAtLabel: String,
    val setups: List<PdfSetupSection>,
)

interface ProductPdfRendererPort {
    suspend fun renderToPdfBytes(spec: ProductPdfDocumentSpec, vault: VaultStoragePort): ByteArray
    suspend fun writePdfAtomically(pdfBytes: ByteArray, destinationFilePath: String): Long
    suspend fun printNatively(spec: ProductPdfDocumentSpec, vault: VaultStoragePort): Boolean
}
