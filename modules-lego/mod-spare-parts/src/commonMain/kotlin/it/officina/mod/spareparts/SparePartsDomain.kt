package it.officina.mod.spareparts

import it.officina.kernel.api.model.PageRequest
import it.officina.kernel.api.model.PagedResult
import it.officina.kernel.api.model.RelativeVaultPath
import it.officina.kernel.api.ports.output.VaultStoragePort
import it.officina.mod.tooling.ToolingRepositoryPort
import kotlinx.io.Source
import kotlinx.serialization.Serializable

@Serializable
data class SparePartItem(
    val id: String,
    val toolId: String,
    val explodedPosition: Int,
    val partCode: String,
    val description: String,
    val category: String,
    val unitCostEur: Double,
    val requiredPerTool: Int,
    val availableQuantity: Int,
    val minStock: Int,
) {
    val isLowStock: Boolean get() = availableQuantity < minStock
}

interface SparePartsRepositoryPort {
    suspend fun listByTool(toolId: String, page: PageRequest): PagedResult<SparePartItem>
    suspend fun saveSparePart(part: SparePartItem): SparePartItem
    suspend fun updateQuantity(partId: String, newAvailableQuantity: Int): SparePartItem?
    suspend fun deleteSparePart(partId: String, toolId: String)
}

interface SparePartsUseCases {
    suspend fun listSpareParts(toolId: String, page: PageRequest): PagedResult<SparePartItem>
    suspend fun addSparePart(
        toolId: String,
        explodedPosition: Int,
        partCode: String,
        description: String,
        availableQuantity: Int,
        minStock: Int,
    ): SparePartItem

    suspend fun saveSparePartsBatch(toolId: String, parts: List<SparePartItem>): List<SparePartItem>
    suspend fun deleteSparePart(partId: String, toolId: String)
    suspend fun updateStock(partId: String, delta: Int, currentAvailable: Int): SparePartItem?
    suspend fun replaceExplodedDiagram(toolId: String, fileName: String, source: Source)
}

class SparePartsService(
    private val sparePartsRepository: SparePartsRepositoryPort,
    private val toolingRepository: ToolingRepositoryPort,
    private val vaultStorage: VaultStoragePort,
    private val isModuleEntitled: suspend () -> Boolean = { true },
) : SparePartsUseCases {

    private suspend fun requireEntitled() {
        check(isModuleEntitled()) {
            "Modulo 'mod-spare-parts' non attivo nella licenza corrente. I dati esistenti restano salvati in SQLite e torneranno modificabili all'attivazione del modulo."
        }
    }

    override suspend fun listSpareParts(toolId: String, page: PageRequest): PagedResult<SparePartItem> =
        sparePartsRepository.listByTool(toolId, page)

    override suspend fun addSparePart(
        toolId: String,
        explodedPosition: Int,
        partCode: String,
        description: String,
        availableQuantity: Int,
        minStock: Int,
    ): SparePartItem {
        requireEntitled()
        val part = SparePartItem(
            id = "sp_${toolId}_${partCode.trim().lowercase().replace("-", "_")}_$explodedPosition",
            toolId = toolId,
            explodedPosition = explodedPosition.coerceAtLeast(1),
            partCode = partCode.trim().uppercase(),
            description = description.trim(),
            category = "Ricambio",
            unitCostEur = 12.50,
            requiredPerTool = 1,
            availableQuantity = availableQuantity.coerceAtLeast(0),
            minStock = minStock.coerceAtLeast(0),
        )
        return sparePartsRepository.saveSparePart(part)
    }

    override suspend fun updateStock(partId: String, delta: Int, currentAvailable: Int): SparePartItem? {
        requireEntitled()
        val next = (currentAvailable + delta).coerceAtLeast(0)
        return sparePartsRepository.updateQuantity(partId, next)
    }

    override suspend fun saveSparePartsBatch(toolId: String, parts: List<SparePartItem>): List<SparePartItem> {
        requireEntitled()
        return parts.map { raw ->
            val code = raw.partCode.trim().uppercase()
            require(code.isNotEmpty()) { "Il codice ricambio non può essere vuoto (Pos. #${raw.explodedPosition})." }
            val normalized = raw.copy(
                toolId = toolId,
                explodedPosition = raw.explodedPosition.coerceAtLeast(1),
                partCode = code,
                description = raw.description.trim().ifEmpty { code },
                requiredPerTool = raw.requiredPerTool.coerceAtLeast(1),
                availableQuantity = raw.availableQuantity.coerceAtLeast(0),
                minStock = raw.minStock.coerceAtLeast(0),
                unitCostEur = raw.unitCostEur.coerceAtLeast(0.0),
            )
            sparePartsRepository.saveSparePart(normalized)
        }
    }

    override suspend fun deleteSparePart(partId: String, toolId: String) {
        requireEntitled()
        sparePartsRepository.deleteSparePart(partId, toolId)
    }

    override suspend fun replaceExplodedDiagram(toolId: String, fileName: String, source: Source) {
        requireEntitled()
        val safeName = fileName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val ref = vaultStorage.putStream(source, RelativeVaultPath("tooling/$toolId/exploded/$safeName"))
        toolingRepository.updateExplodedDiagram(toolId, ref)
    }
}
