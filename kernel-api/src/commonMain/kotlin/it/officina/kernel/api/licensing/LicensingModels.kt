package it.officina.kernel.api.licensing

import it.officina.kernel.api.model.MachineId
import kotlinx.serialization.Serializable

@Serializable
enum class LicenseStatus {
    ACTIVE,
    TRIAL,
    GRACE_PERIOD,
    EXPIRED,
    TAMPERED,
    UNLICENSED,
}

@Serializable
data class ModuleEntitlement(
    val moduleId: String,
    val displayName: String,
    val enabled: Boolean,
)

@Serializable
data class LicenseCertificate(
    val productKey: String,
    val status: LicenseStatus,
    val planName: String,
    val signatureAlgorithm: String,
    val signatureVerified: Boolean,
    val antiRollbackClockOk: Boolean,
    val expiresAtLabel: String,
    val assignedMachines: Int,
    val maxMachines: Int,
    val requestCode: String,
    val fullRequestCode: String,
    val modules: List<ModuleEntitlement>,
    val lastSyncedLabel: String,
)

@Serializable
enum class DeviceSyncStatus {
    ONLINE_LAN,
    OFFLINE_LEASE,
    REVOKED,
}

@Serializable
data class ConnectedDeviceLease(
    val stationId: String,
    val machineId: MachineId,
    val machineLabel: String,
    val lanIp: String,
    val syncStatus: DeviceSyncStatus,
    val leaseExpiresLabel: String,
    val remainingDays: Int,
)

@Serializable
data class LicenseOperationResult(
    val success: Boolean,
    val message: String,
    val updatedCertificate: LicenseCertificate? = null,
)
