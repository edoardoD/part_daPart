package it.officina.kernel.api.ports.input

import it.officina.kernel.api.licensing.ConnectedDeviceLease
import it.officina.kernel.api.licensing.DemoLicensePreset
import it.officina.kernel.api.licensing.LicenseCertificate
import it.officina.kernel.api.licensing.LicenseOperationResult
import it.officina.kernel.api.model.*
import kotlinx.coroutines.flow.StateFlow
import kotlinx.io.Source

interface MachineUseCases {
    suspend fun listMachines(page: PageRequest, filter: MachineFilter = MachineFilter()): PagedResult<Machine>
    suspend fun getMachine(id: MachineId): Machine?
    suspend fun registerMachine(
        id: MachineId,
        manufacturerAndModel: String,
        protocol: MachineProtocol,
        hourlyCost: HourlyCost,
        endpointPath: String,
    ): Machine

    suspend fun updateMachine(
        id: MachineId,
        manufacturerAndModel: String,
        protocol: MachineProtocol,
        hourlyCost: HourlyCost,
        endpointPath: String,
    ): Machine

    suspend fun deleteMachine(id: MachineId)
    suspend fun getStatusCounts(): Map<MachineWorkerStatus, Int>
}

interface ProductUseCases {
    suspend fun listMachineProducts(
        machineId: MachineId,
        page: PageRequest,
        filter: ProductFilter = ProductFilter(),
    ): PagedResult<Product>

    suspend fun getProduct(code: ProductCode): Product?
    suspend fun createProduct(
        machineId: MachineId,
        code: ProductCode,
        description: String,
        rawMaterial: String,
        initialSetupCount: Int,
    ): Product

    suspend fun updateProduct(
        code: ProductCode,
        description: String,
        rawMaterial: String,
        cycleName: String = "Ciclo Principale",
    ): Product

    suspend fun deleteProduct(code: ProductCode)
    suspend fun saveModifiedFromCnc(productCode: ProductCode): Product?
}

interface SetupUseCases {
    suspend fun listProductSetups(
        productCode: ProductCode,
        page: PageRequest,
        query: String = "",
    ): PagedResult<Setup>

    suspend fun createSetup(
        productCode: ProductCode,
        machineId: MachineId,
        phaseCode: String,
        axisOrigin: String,
        name: String,
        partProgramName: String,
        instructionsFileName: String,
    ): Setup

    suspend fun updateSetup(
        setupId: SetupId,
        phaseCode: String,
        axisOrigin: String,
        name: String,
        estimatedMinutes: Int,
        instructionsApproved: Boolean,
    ): Setup

    suspend fun deleteSetup(setupId: SetupId)
    suspend fun updateInstructions(setupId: SetupId, fileName: String, markdown: String)
    suspend fun listPhotos(setupId: SetupId): List<SetupPhoto>
    suspend fun addPhotoStream(setupId: SetupId, caption: String, fileName: String, source: Source): SetupPhoto
    suspend fun deletePhoto(setupId: SetupId, photoId: String)
    suspend fun getLatestRevision(setupId: SetupId): PartProgramRevision?
    suspend fun listRevisions(setupId: SetupId, page: PageRequest = PageRequest(pageSize = 25)): PagedResult<PartProgramRevision>
    fun computeGcodeDiff(olderContent: String, newerContent: String): List<GcodeDiffLine>
    suspend fun saveNewRevision(
        setupId: SetupId,
        fileName: String,
        content: String,
        baseRevisionId: RevisionId?,
        idempotencyKey: IdempotencyKey,
    ): PartProgramRevision

    suspend fun sendToCnc(
        machineId: MachineId,
        setupId: SetupId,
        mode: CncTransferMode,
    ): CncTransferResult

    suspend fun listCncMemoryFiles(machineId: MachineId): List<CncMemoryFile>
    suspend fun acquireFromCnc(
        machineId: MachineId,
        targetSetupId: SetupId?,
        productCode: ProductCode,
        cncFileName: String,
        idempotencyKey: IdempotencyKey,
    ): PartProgramRevision
}

interface LicenseUseCases {
    suspend fun getCertificate(): LicenseCertificate
    suspend fun listDeviceLeases(page: PageRequest): PagedResult<ConnectedDeviceLease>
    suspend fun activateProductKey(productKey: String): LicenseOperationResult
    suspend fun importOfflineLicense(payload: String): LicenseOperationResult
    suspend fun applyDemoPreset(preset: DemoLicensePreset): LicenseOperationResult
    suspend fun renewDeviceLease(stationId: String, additionalDays: Int = 14): LicenseOperationResult
    suspend fun revokeDeviceSeat(stationId: String): LicenseOperationResult
    suspend fun syncWithEcommerce(): LicenseOperationResult
}

interface AssetStreamUseCases {
    suspend fun openAssetStream(physicalObjectKey: PhysicalObjectKey): Source
}

data class PickedAssetStream(
    val fileName: String,
    val source: Source,
)

interface ImagePickerUseCase {
    suspend fun pickImage(dialogTitle: String): PickedAssetStream?
}

data class ArchiveExportRequest(
    val destinationDirectory: String,
    val machineIdFilter: MachineId? = null,
    val includeAllProgramRevisions: Boolean = false,
    val includePhotosAndInstructions: Boolean = true,
    val includeManifestJson: Boolean = true,
    val createTimestampedSubfolder: Boolean = true,
)

data class ArchiveExportProgress(
    val processedFiles: Int,
    val totalEstimatedFiles: Int,
    val currentLabel: String,
)

data class ArchiveExportResult(
    val outputDirectory: String,
    val exportedMachines: Int,
    val exportedProducts: Int,
    val exportedSetups: Int,
    val exportedFiles: Int,
    val totalBytes: Long,
    val warnings: List<String> = emptyList(),
)

interface ArchiveExportUseCases {
    suspend fun exportArchive(
        request: ArchiveExportRequest,
        onProgress: (ArchiveExportProgress) -> Unit = {},
    ): ArchiveExportResult
}

interface DirectoryPickerUseCase {
    suspend fun pickDirectory(dialogTitle: String): String?
}

interface SystemFolderOpenerUseCase {
    suspend fun openFolder(path: String): Boolean
    suspend fun openFile(path: String): Boolean = openFolder(path)
}

data class PickedTextFile(
    val fileName: String,
    val fullPath: String,
    val content: String,
)

interface FileDialogUseCase {
    suspend fun pickTextFile(dialogTitle: String, allowedExtensions: List<String>): PickedTextFile?
    suspend fun saveTextFile(dialogTitle: String, suggestedFileName: String, content: String): String?
    suspend fun pickSavePath(dialogTitle: String, suggestedFileName: String, extension: String): String?
}

interface SystemClipboardUseCase {
    fun copyToClipboard(text: String): Boolean
}

data class ProductPdfExportResult(
    val outputFilePath: String,
    val byteSize: Long,
    val pageCount: Int,
    val vaultRef: StoredObjectRef,
)

interface ProductPdfExportUseCases {
    suspend fun exportProductPdf(
        productCode: ProductCode,
        destinationFilePath: String,
        companyName: String,
        assignedToolsBySetup: Map<SetupId, List<String>> = emptyMap(),
    ): ProductPdfExportResult

    suspend fun printProductPdf(
        productCode: ProductCode,
        companyName: String,
        assignedToolsBySetup: Map<SetupId, List<String>> = emptyMap(),
    ): Boolean
}

interface CncDiscoveryUseCase {
    suspend fun scanAvailableDevices(customTcpPort: Int? = null): CncDiscoveryResult
    suspend fun testConnection(protocol: MachineProtocol, endpointPath: String): CncConnectionTestResult
}

interface WorkspaceEnvironmentUseCases {
    val profileFlow: StateFlow<WorkshopProfile>
    val activeCncTransfersFlow: StateFlow<Int>
    suspend fun getProfile(): WorkshopProfile = profileFlow.value
    suspend fun completeOnboarding(companyName: String, targetMode: WorkspaceEnvironmentMode): WorkshopProfile
    suspend fun updateCompanyName(companyName: String): WorkshopProfile
    suspend fun switchMode(targetMode: WorkspaceEnvironmentMode): WorkshopProfile
    suspend fun resetDemoShowroom(): WorkshopProfile
    suspend fun createDatabaseSnapshot(reasonLabel: String = "Manuale"): DatabaseSnapshotInfo? = null
    suspend fun listDatabaseSnapshots(): List<DatabaseSnapshotInfo> = emptyList()
    suspend fun restoreDatabaseSnapshot(snapshotId: String): Boolean = false
}
