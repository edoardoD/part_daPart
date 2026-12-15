package it.officina.mod.tooling

import it.officina.kernel.api.model.PageRequest
import it.officina.kernel.api.model.PagedResult
import it.officina.kernel.api.model.SetupId
import it.officina.kernel.api.model.StoredObjectRef
import kotlinx.serialization.Serializable

@Serializable
enum class ToolCategory(val label: String) {
    CLAMPING("Bloccaggio"),
    CUTTING("Taglio"),
}

@Serializable
enum class ToolUsageStatus(val label: String) {
    AVAILABLE("Disponibile"),
    IN_USE("In uso"),
    MAINTENANCE("Manutenzione"),
}

@Serializable
data class ToolItem(
    val id: String,
    val companySerial: String,
    val catalogCode: String,
    val modelAndBrand: String,
    val category: ToolCategory,
    val technicalParams: String,
    val usageStatus: ToolUsageStatus,
    val assignedSetupLabel: String,
    val mountingPosition: String,
    val lowStockSpareCount: Int = 0,
    val explodedDiagramRef: StoredObjectRef? = null,
    val explodedDiagramTitle: String = "",
)

@Serializable
data class ToolFilter(
    val query: String = "",
    val category: ToolCategory? = null,
    val onlyLowStock: Boolean = false,
)

@Serializable
data class ToolBatchValidationError(
    val toolId: String,
    val field: String,
    val message: String,
)

@Serializable
data class SetupToolAssignment(
    val toolId: String,
    val companySerial: String,
    val modelAndBrand: String,
    val category: ToolCategory,
    val mountingPosition: String,
    val usageStatus: ToolUsageStatus,
    val assigned: Boolean,
)

interface ToolingRepositoryPort {
    suspend fun listTools(page: PageRequest, filter: ToolFilter = ToolFilter()): PagedResult<ToolItem>
    suspend fun getById(toolId: String): ToolItem?
    suspend fun saveTool(tool: ToolItem): ToolItem
    suspend fun updateToolsBatch(tools: List<ToolItem>): List<ToolItem>
    suspend fun listAssignmentsForSetup(setupId: SetupId): List<SetupToolAssignment>
    suspend fun saveSetupAssignments(setupId: SetupId, assignedToolIds: Set<String>)
    suspend fun updateExplodedDiagram(toolId: String, ref: StoredObjectRef)
}

interface ToolingUseCases {
    suspend fun listTools(page: PageRequest, filter: ToolFilter = ToolFilter()): PagedResult<ToolItem>
    suspend fun createTool(
        companySerial: String,
        catalogCode: String,
        modelAndBrand: String,
        category: ToolCategory,
        technicalParams: String,
        mountingPosition: String,
    ): ToolItem

    fun validateBatchDraft(tools: List<ToolItem>): List<ToolBatchValidationError>
    suspend fun commitBatchDraft(tools: List<ToolItem>): Result<List<ToolItem>>
    suspend fun listSetupAssignments(setupId: SetupId): List<SetupToolAssignment>
    suspend fun saveSetupAssignments(setupId: SetupId, assignedToolIds: Set<String>)
}

class ToolingService(
    private val repository: ToolingRepositoryPort,
) : ToolingUseCases {

    override suspend fun listTools(page: PageRequest, filter: ToolFilter): PagedResult<ToolItem> =
        repository.listTools(page, filter)

    override suspend fun createTool(
        companySerial: String,
        catalogCode: String,
        modelAndBrand: String,
        category: ToolCategory,
        technicalParams: String,
        mountingPosition: String,
    ): ToolItem {
        val serial = companySerial.trim().uppercase()
        require(serial.isNotBlank()) { "Matricola aziendale obbligatoria" }
        val tool = ToolItem(
            id = "tool_${serial.lowercase().replace("-", "_")}",
            companySerial = serial,
            catalogCode = catalogCode.trim().uppercase().ifEmpty { serial },
            modelAndBrand = modelAndBrand.trim(),
            category = category,
            technicalParams = technicalParams.trim(),
            usageStatus = ToolUsageStatus.AVAILABLE,
            assignedSetupLabel = "—",
            mountingPosition = mountingPosition.trim(),
        )
        return repository.saveTool(tool)
    }

    override fun validateBatchDraft(tools: List<ToolItem>): List<ToolBatchValidationError> {
        val errors = mutableListOf<ToolBatchValidationError>()
        val byPosition = tools
            .filter { it.mountingPosition.isNotBlank() && it.mountingPosition != "—" }
            .groupBy { it.mountingPosition.trim().lowercase() }

        byPosition.values
            .filter { it.size > 1 }
            .forEach { duplicates ->
                val owner = duplicates.first()
                duplicates.drop(1).forEach { dup ->
                    errors += ToolBatchValidationError(
                        toolId = dup.id,
                        field = "mountingPosition",
                        message = "Posizione duplicata: già occupata da ${owner.companySerial}",
                    )
                }
            }
        return errors
    }

    override suspend fun commitBatchDraft(tools: List<ToolItem>): Result<List<ToolItem>> {
        val errors = validateBatchDraft(tools)
        if (errors.isNotEmpty()) {
            return Result.failure(IllegalArgumentException(errors.first().message))
        }
        return Result.success(repository.updateToolsBatch(tools))
    }

    override suspend fun listSetupAssignments(setupId: SetupId): List<SetupToolAssignment> =
        repository.listAssignmentsForSetup(setupId)

    override suspend fun saveSetupAssignments(setupId: SetupId, assignedToolIds: Set<String>) {
        repository.saveSetupAssignments(setupId, assignedToolIds)
    }
}
