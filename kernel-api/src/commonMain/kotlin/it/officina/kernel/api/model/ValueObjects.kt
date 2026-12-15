package it.officina.kernel.api.model

import kotlinx.serialization.Serializable

@JvmInline
@Serializable
value class MachineId(val value: String) {
    init {
        require(value.isNotBlank()) { "MachineId non può essere vuoto" }
    }
}

@JvmInline
@Serializable
value class ProductCode(val value: String) {
    init {
        require(value.isNotBlank()) { "ProductCode non può essere vuoto" }
    }
}

@JvmInline
@Serializable
value class CycleId(val value: String)

@JvmInline
@Serializable
value class SetupId(val value: String)

@JvmInline
@Serializable
value class RevisionId(val value: String)

@JvmInline
@Serializable
value class Sha256Hash(val value: String) {
    val shortDigest: String
        get() = if (value.length >= 8) "${value.take(4)}...${value.takeLast(4)}" else value
}

@JvmInline
@Serializable
value class StorageRootId(val value: String)

@JvmInline
@Serializable
value class RelativeVaultPath(val value: String) {
    init {
        require(!value.startsWith("/") && !value.contains(":\\") && !value.contains("..")) {
            "Il percorso Vault deve essere relativo e normalizzato: $value"
        }
    }
}

@JvmInline
@Serializable
value class PhysicalObjectKey(val value: String)

@JvmInline
@Serializable
value class IdempotencyKey(val value: String)

@JvmInline
@Serializable
value class SyncCursor(val value: String)

@JvmInline
@Serializable
value class HourlyCost(val eurPerHour: Double) {
    init {
        require(eurPerHour >= 0.0) { "Costo orario non può essere negativo" }
    }
}

@Serializable
enum class RuntimeCapabilities {
    STANDALONE_LOCAL,
    LAN_DISTRIBUTED,
}

@Serializable
data class PageRequest(
    val cursor: SyncCursor? = null,
    val pageSize: Int = 25,
    val sortField: String? = null,
    val sortAscending: Boolean = true,
) {
    init {
        require(pageSize in 1..200) { "pageSize deve essere compreso tra 1 e 200" }
    }
}

@Serializable
data class PagedResult<T>(
    val items: List<T>,
    val totalCount: Int,
    val offset: Int,
    val pageSize: Int,
    val nextCursor: SyncCursor? = null,
    val previousCursor: SyncCursor? = null,
) {
    val hasNext: Boolean get() = nextCursor != null
    val hasPrevious: Boolean get() = previousCursor != null
    val rangeStart: Int get() = if (items.isEmpty()) 0 else offset + 1
    val rangeEnd: Int get() = offset + items.size
}

@Serializable
data class StoredObjectRef(
    val storageRootId: StorageRootId,
    val logicalRelativePath: RelativeVaultPath,
    val physicalObjectKey: PhysicalObjectKey,
    val sha256: Sha256Hash,
    val byteSize: Long,
)
