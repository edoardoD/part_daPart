package it.officina.kernel.api.model

import kotlinx.serialization.Serializable

@Serializable
enum class MachineProtocol(val displayName: String) {
    ETHERNET_FTP("Ethernet/FTP"),
    RS_232("RS-232"),
    PROFIBUS("Profibus"),
    TCP_SOCKET("Socket TCP"),
}

@Serializable
enum class MachineWorkerStatus(val label: String) {
    IDLE("IDLE"),
    TRANSFERRING("TRANSFERRING"),
    OFFLINE("OFFLINE"),
    ERROR("ERROR"),
}

@Serializable
data class Machine(
    val id: MachineId,
    val manufacturerAndModel: String,
    val protocol: MachineProtocol,
    val hourlyCost: HourlyCost,
    val historizedProductCount: Int,
    val workerStatus: MachineWorkerStatus,
    val statusDetail: String = "",
    val queueSummary: String = "Pronto • ora",
    val endpointPath: String = "",
)

@Serializable
data class MachineFilter(
    val query: String = "",
    val status: MachineWorkerStatus? = null,
    val includeErrorInOffline: Boolean = true,
    val protocol: MachineProtocol? = null,
)

@Serializable
enum class ProductBadgeStatus {
    NONE,
    EQUIPPED,
    MODIFIED_ON_CNC,
}

@Serializable
data class Product(
    val code: ProductCode,
    val machineId: MachineId,
    val description: String,
    val rawMaterial: String = "",
    val agreedPriceEur: Double = 0.0,
    val cycleName: String = "Ciclo Principale",
    val setupCount: Int = 0,
    val setupRangeLabel: String = "",
    val primaryProgramName: String = "",
    val lastSavedLabel: String = "",
    val badgeStatus: ProductBadgeStatus = ProductBadgeStatus.NONE,
    val primaryPhotoRef: StoredObjectRef? = null,
    val modifiedOnCncTimestamp: String? = null,
)

@Serializable
data class ProductFilter(
    val query: String = "",
    val onlyWithPhotos: Boolean = false,
    val onlyModifiedOnCnc: Boolean = false,
)

@Serializable
data class SetupPhoto(
    val id: String,
    val setupId: SetupId,
    val caption: String,
    val storageRef: StoredObjectRef,
    val sortOrder: Int = 0,
)

@Serializable
data class PartProgramRevision(
    val id: RevisionId,
    val setupId: SetupId,
    val fileName: String,
    val revisionNumber: Int,
    val baseRevisionId: RevisionId? = null,
    val idempotencyKey: IdempotencyKey,
    val storageRef: StoredObjectRef,
    val contentPreview: String,
    val updatedAtLabel: String,
    val hasConflict: Boolean = false,
) {
    val revisionLabel: String
        get() = "REV ${revisionNumber.toString().padStart(3, '0')}"
}

@Serializable
data class Setup(
    val id: SetupId,
    val productCode: ProductCode,
    val machineId: MachineId,
    val cycleName: String = "Ciclo Principale",
    val phaseCode: String,
    val axisOrigin: String,
    val name: String,
    val estimatedMinutes: Int,
    val instructionsFileName: String,
    val instructionsMarkdown: String,
    val instructionsApproved: Boolean = true,
    val partProgramName: String,
    val latestRevisionNumber: Int = 1,
    val latestRevisionSha256: Sha256Hash = Sha256Hash("a3f90000000000000000000000000000000000000000000000000000000081c2"),
    val latestRevisionUpdatedAt: String = "11/12/2026 16:40",
    val photoCount: Int = 0,
    val assignedToolCount: Int = 0,
    val sortOrder: Int = 0,
)

@Serializable
enum class CncTransferMode {
    OVERWRITE_ACTIVE,
    QUEUE_DEFERRED,
}

@Serializable
data class CncMemoryFile(
    val fileName: String,
    val modifiedLabel: String,
    val lineCount: Int,
    val badgeLabel: String,
    val content: String,
)

@Serializable
data class CncTransferResult(
    val success: Boolean,
    val machineId: MachineId,
    val fileName: String,
    val sha256Verified: Boolean,
    val message: String,
)

@Serializable
enum class DiscoveredDeviceKind {
    SERIAL_PORT,
    NETWORK_ENDPOINT,
}

@Serializable
data class DiscoveredCncDevice(
    val id: String,
    val displayName: String,
    val detail: String,
    val suggestedProtocol: MachineProtocol,
    val suggestedEndpointPath: String,
    val kind: DiscoveredDeviceKind,
)

@Serializable
data class CncDiscoveryResult(
    val devices: List<DiscoveredCncDevice>,
    val scannedSubnet: String? = null,
    val warnings: List<String> = emptyList(),
)

@Serializable
enum class GcodeDiffKind {
    UNCHANGED,
    ADDED,
    REMOVED,
}

@Serializable
data class GcodeDiffLine(
    val kind: GcodeDiffKind,
    val leftLineNumber: Int?,
    val rightLineNumber: Int?,
    val text: String,
)
