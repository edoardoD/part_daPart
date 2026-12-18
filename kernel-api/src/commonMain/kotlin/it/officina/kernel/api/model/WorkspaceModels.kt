package it.officina.kernel.api.model

import kotlinx.serialization.Serializable

@Serializable
enum class WorkspaceEnvironmentMode(val displayName: String) {
    PRODUCTION_WORKSPACE("Officina Reale"),
    DEMO_SHOWROOM("Showroom Demo"),
}

@Serializable
data class WorkshopProfile(
    val companyName: String,
    val onboardingCompleted: Boolean,
    val activeMode: WorkspaceEnvironmentMode,
    val workspacePathLabel: String = "",
)

@Serializable
data class CncConnectionTestResult(
    val reachable: Boolean,
    val protocol: MachineProtocol,
    val endpointPath: String,
    val latencyMs: Long,
    val diagnosticMessage: String,
)

@Serializable
data class DatabaseSnapshotInfo(
    val snapshotId: String,
    val label: String,
    val createdAtLabel: String,
    val byteSize: Long,
    val filePath: String,
)
