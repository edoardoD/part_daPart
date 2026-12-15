package it.officina.kernel.api.ports.input

import it.officina.kernel.api.licensing.ConnectedDeviceLease
import it.officina.kernel.api.licensing.LicenseCertificate
import it.officina.kernel.api.licensing.LicenseOperationResult
import it.officina.kernel.api.model.*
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

    suspend fun updateInstructions(setupId: SetupId, fileName: String, markdown: String)
    suspend fun listPhotos(setupId: SetupId): List<SetupPhoto>
    suspend fun addPhotoStream(setupId: SetupId, caption: String, fileName: String, source: Source): SetupPhoto
    suspend fun getLatestRevision(setupId: SetupId): PartProgramRevision?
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
