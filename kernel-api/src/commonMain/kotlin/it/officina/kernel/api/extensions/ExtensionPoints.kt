package it.officina.kernel.api.extensions

import it.officina.kernel.api.model.MachineId

/**
 * Open Extension Points (OCP) — no sealed classes so Lego modules and client plugins
 * can extend the Kernel without recompiling it.
 */
interface ProgramHook {
    val id: String
    val priority: Int
    fun supports(machineId: MachineId): Boolean = true
    fun beforeSendToCnc(machineId: MachineId, fileName: String, content: String): String = content
    fun afterReceiveFromCnc(machineId: MachineId, fileName: String, content: String): String = content
}

interface UiSlotProvider {
    val slotId: String
    val moduleId: String
    val priority: Int
    val title: String
}

interface CustomFieldProvider {
    val entityType: String
    val fieldKey: String
    val displayLabel: String
}

class ProgramHookRegistry(hooks: List<ProgramHook> = emptyList()) {
    private val orderedHooks = hooks.sortedBy { it.priority }

    fun applyBeforeSend(machineId: MachineId, fileName: String, rawContent: String): String {
        return orderedHooks
            .filter { it.supports(machineId) }
            .fold(rawContent) { acc, hook -> hook.beforeSendToCnc(machineId, fileName, acc) }
    }

    fun applyAfterReceive(machineId: MachineId, fileName: String, rawContent: String): String {
        return orderedHooks
            .filter { it.supports(machineId) }
            .fold(rawContent) { acc, hook -> hook.afterReceiveFromCnc(machineId, fileName, acc) }
    }
}
