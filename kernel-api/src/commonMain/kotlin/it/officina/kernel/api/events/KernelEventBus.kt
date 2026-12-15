package it.officina.kernel.api.events

import it.officina.kernel.api.model.IdempotencyKey
import it.officina.kernel.api.model.MachineId
import it.officina.kernel.api.model.ProductCode
import it.officina.kernel.api.model.SetupId
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

interface DomainEvent {
    val idempotencyKey: IdempotencyKey
    val occurredAtEpochMs: Long
}

data class PartProgramSentToCncEvent(
    val machineId: MachineId,
    val setupId: SetupId,
    val fileName: String,
    override val idempotencyKey: IdempotencyKey,
    override val occurredAtEpochMs: Long,
) : DomainEvent

data class PartProgramReceivedFromCncEvent(
    val machineId: MachineId,
    val setupId: SetupId,
    val fileName: String,
    val revisionNumber: Int,
    override val idempotencyKey: IdempotencyKey,
    override val occurredAtEpochMs: Long,
) : DomainEvent

data class SetupUpdatedEvent(
    val productCode: ProductCode,
    val setupId: SetupId,
    override val idempotencyKey: IdempotencyKey,
    override val occurredAtEpochMs: Long,
) : DomainEvent

class KernelEventBus {
    private val _events = MutableSharedFlow<DomainEvent>(extraBufferCapacity = 64)
    val events: SharedFlow<DomainEvent> = _events.asSharedFlow()

    suspend fun publish(event: DomainEvent) {
        _events.emit(event)
    }
}
