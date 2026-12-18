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

object StandardLegoModules {
    private val catalog: List<Pair<String, String>> = listOf(
        "kernel-dnc" to "Kernel DNC, Piazzamenti & Attrezzi",
        "mod-spare-parts" to "mod-spare-parts (Esploso & Ricambi)",
        "mod-customers" to "mod-customers (Clienti & Analisi Domanda)",
        "mod-gcode-diff" to "mod-gcode-diff (Storico & Diff G-Code)",
        "mod-barcode" to "mod-barcode",
        "mod-erp-bridge" to "mod-erp-bridge",
    )

    fun buildEntitlements(enabledIds: Set<String>): List<ModuleEntitlement> {
        val alwaysWithKernel = enabledIds + "kernel-dnc"
        return catalog.map { (id, label) ->
            val enabled = id in alwaysWithKernel
            val display = if (!enabled && id == "mod-erp-bridge") "$label (Non incluso nel piano)" else label
            ModuleEntitlement(moduleId = id, displayName = display, enabled = enabled)
        }
    }
}

@Serializable
data class SignedLicensePayload(
    val productKey: String,
    val planName: String,
    val maxMachines: Int,
    val expiresAtEpochMs: Long,
    val expiresAtLabel: String,
    val boundRequestCode: String? = null,
    val enabledModuleIds: Set<String>,
    val issuedAtLabel: String = "",
)

@Serializable
data class LicenseVerificationResult(
    val valid: Boolean,
    val payload: SignedLicensePayload? = null,
    val errorMessage: String? = null,
)

@Serializable
data class OnlineActivationResponse(
    val reachable: Boolean,
    val signedCertificateToken: String? = null,
    val diagnosticMessage: String,
)

@Serializable
enum class DemoLicensePreset(
    val shortBadge: String,
    val displayLabel: String,
    val planName: String,
    val productKey: String,
    val maxMachines: Int,
    val enabledModuleIds: Set<String>,
    val simulateExpired: Boolean = false,
) {
    BASE(
        shortBadge = "Base (3 CNC)",
        displayLabel = "Piano Base (3 CNC • Solo Kernel DNC)",
        planName = "Piano Base Officina",
        productKey = "PART-BASE-0003-DEMO",
        maxMachines = 3,
        enabledModuleIds = setOf("kernel-dnc"),
    ),
    PRO(
        shortBadge = "Pro (5 CNC + Ricambi)",
        displayLabel = "Piano Officina Pro (5 CNC • + Esplosi & Ricambi)",
        planName = "Piano Officina Pro",
        productKey = "PART-TOOL-0005-DEMO",
        maxMachines = 5,
        enabledModuleIds = setOf("kernel-dnc", "mod-spare-parts", "mod-gcode-diff"),
    ),
    ENTERPRISE(
        shortBadge = "Enterprise (15 CNC • Full)",
        displayLabel = "Piano Enterprise (15 CNC • Tutti i Moduli Lego)",
        planName = "Piano Enterprise",
        productKey = "PART-8K4M-9X2P-44LQ",
        maxMachines = 15,
        enabledModuleIds = setOf("kernel-dnc", "mod-spare-parts", "mod-customers", "mod-gcode-diff", "mod-barcode"),
    ),
    EXPIRED_SIMULATION(
        shortBadge = "Simula Scadenza",
        displayLabel = "Simula Licenza Scaduta (Dati protetti in sola lettura)",
        planName = "Piano Base (Scaduto)",
        productKey = "PART-EXPR-0000-DEMO",
        maxMachines = 3,
        enabledModuleIds = setOf("kernel-dnc"),
        simulateExpired = true,
    ),
}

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
