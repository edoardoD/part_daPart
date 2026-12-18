package it.officina.kernel.domain.production

import it.officina.kernel.api.model.*
import it.officina.kernel.api.ports.input.ArchiveExportProgress
import it.officina.kernel.api.ports.input.ArchiveExportRequest
import it.officina.kernel.api.ports.input.ArchiveExportResult
import it.officina.kernel.api.ports.input.ArchiveExportUseCases
import it.officina.kernel.api.ports.output.ArchiveExportTargetPort
import it.officina.kernel.api.ports.output.ClockPort
import it.officina.kernel.api.ports.output.MachineRepositoryPort
import it.officina.kernel.api.ports.output.ProductRepositoryPort
import it.officina.kernel.api.ports.output.SetupRepositoryPort
import it.officina.kernel.api.ports.output.VaultStoragePort
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private data class ExportedManifestEntry(
    val relativePath: String,
    val machineId: String,
    val productCode: String,
    val phaseCode: String,
    val kind: String,
    val sha256: String?,
    val byteSize: Long,
)

class ArchiveExportService(
    private val machineRepo: MachineRepositoryPort,
    private val productRepo: ProductRepositoryPort,
    private val setupRepo: SetupRepositoryPort,
    private val vault: VaultStoragePort,
    private val target: ArchiveExportTargetPort,
    private val clock: ClockPort,
) : ArchiveExportUseCases {

    private val prettyJson = Json { prettyPrint = true }

    override suspend fun exportArchive(
        request: ArchiveExportRequest,
        onProgress: (ArchiveExportProgress) -> Unit,
    ): ArchiveExportResult {
        val baseDir = request.destinationDirectory.trim()
        require(baseDir.isNotEmpty()) { "La cartella di destinazione non può essere vuota." }

        val nowMs = clock.nowEpochMillis()
        val subfolderName = if (request.createTimestampedSubfolder) {
            buildTimestampedSubfolderName(nowMs)
        } else {
            null
        }
        val rootPath = target.prepareRoot(baseDir, subfolderName)

        val warnings = mutableListOf<String>()
        val manifestEntries = mutableListOf<ExportedManifestEntry>()
        var exportedMachines = 0
        var exportedProducts = 0
        var exportedSetups = 0
        var exportedFiles = 0
        var totalBytes = 0L

        val machines = resolveMachines(request.machineIdFilter)
        var estimatedTotal = (machines.sumOf { it.historizedProductCount.coerceAtLeast(1) } * 3).coerceAtLeast(1)

        suspend fun exportVaultObject(
            ref: StoredObjectRef,
            relativePath: String,
            machineId: String,
            productCode: String,
            phaseCode: String,
            kind: String,
        ) {
            if (!vault.exists(ref.physicalObjectKey)) {
                warnings += "Oggetto mancante nel Vault (${ref.physicalObjectKey.value}) per $relativePath"
                return
            }
            val bytes = vault.openStream(ref.physicalObjectKey).use { source ->
                target.writeStream(rootPath, relativePath, source)
            }
            exportedFiles++
            totalBytes += bytes
            estimatedTotal = maxOf(estimatedTotal, exportedFiles)
            manifestEntries += ExportedManifestEntry(
                relativePath = relativePath,
                machineId = machineId,
                productCode = productCode,
                phaseCode = phaseCode,
                kind = kind,
                sha256 = ref.sha256.value,
                byteSize = bytes,
            )
            onProgress(ArchiveExportProgress(exportedFiles, estimatedTotal, relativePath))
        }

        for (machine in machines) {
            exportedMachines++
            val machineSeg = sanitizeSegment(machine.id.value)

            forEachPage(
                fetch = { cursor ->
                    productRepo.listProductsByMachine(machine.id, PageRequest(cursor = cursor, pageSize = PAGE_SIZE))
                },
            ) { product ->
                exportedProducts++
                val productSeg = sanitizeSegment(product.code.value)

                forEachPage(
                    fetch = { cursor ->
                        setupRepo.listSetupsByProduct(product.code, PageRequest(cursor = cursor, pageSize = PAGE_SIZE))
                    },
                ) { setup ->
                    exportedSetups++
                    val setupSeg = sanitizeSegment("${setup.phaseCode}_${setup.axisOrigin}")
                    val setupDir = "macchine/$machineSeg/$productSeg/$setupSeg"

                    // 1. Part-Program corrente (ultima revisione)
                    val latestRev = setupRepo.getLatestRevision(setup.id)
                    if (latestRev != null) {
                        val fileName = sanitizeFileName(latestRev.fileName.ifBlank { setup.partProgramName })
                        exportVaultObject(
                            ref = latestRev.storageRef,
                            relativePath = "$setupDir/$fileName",
                            machineId = machine.id.value,
                            productCode = product.code.value,
                            phaseCode = setup.phaseCode,
                            kind = "PART_PROGRAM",
                        )
                    }

                    // 2. Tutte le revisioni storiche (opzionale)
                    if (request.includeAllProgramRevisions) {
                        forEachPage(
                            fetch = { cursor ->
                                setupRepo.listRevisions(setup.id, PageRequest(cursor = cursor, pageSize = PAGE_SIZE))
                            },
                        ) { rev ->
                            val revPrefix = "REV_${rev.revisionNumber.toString().padStart(3, '0')}"
                            val revName = sanitizeFileName(rev.fileName.ifBlank { setup.partProgramName })
                            exportVaultObject(
                                ref = rev.storageRef,
                                relativePath = "$setupDir/revisioni/${revPrefix}_$revName",
                                machineId = machine.id.value,
                                productCode = product.code.value,
                                phaseCode = setup.phaseCode,
                                kind = "PART_PROGRAM_REVISION",
                            )
                        }
                    }

                    // 3. Istruzioni operatore e foto staffaggio
                    if (request.includePhotosAndInstructions) {
                        if (setup.instructionsMarkdown.isNotBlank()) {
                            val mdName = sanitizeFileName(setup.instructionsFileName.ifBlank { "istruzioni_${setup.phaseCode}.md" })
                            val mdRelPath = "$setupDir/$mdName"
                            val mdBytes = target.writeText(rootPath, mdRelPath, setup.instructionsMarkdown)
                            exportedFiles++
                            totalBytes += mdBytes
                            estimatedTotal = maxOf(estimatedTotal, exportedFiles)
                            manifestEntries += ExportedManifestEntry(
                                relativePath = mdRelPath,
                                machineId = machine.id.value,
                                productCode = product.code.value,
                                phaseCode = setup.phaseCode,
                                kind = "INSTRUCTIONS",
                                sha256 = null,
                                byteSize = mdBytes,
                            )
                            onProgress(ArchiveExportProgress(exportedFiles, estimatedTotal, mdRelPath))
                        }

                        val photos = setupRepo.listPhotos(setup.id)
                        photos.forEachIndexed { idx, photo ->
                            val ext = extractExtension(photo.storageRef.logicalRelativePath.value, fallback = ".jpg")
                            val indexPrefix = (idx + 1).toString().padStart(2, '0')
                            val captionSeg = sanitizeSegment(photo.caption.ifBlank { "foto" }).take(48)
                            val photoRelPath = "$setupDir/foto/${indexPrefix}_$captionSeg$ext"
                            exportVaultObject(
                                ref = photo.storageRef,
                                relativePath = photoRelPath,
                                machineId = machine.id.value,
                                productCode = product.code.value,
                                phaseCode = setup.phaseCode,
                                kind = "SETUP_PHOTO",
                            )
                        }
                    }
                }
            }
        }

        if (request.includeManifestJson) {
            val manifestJson = buildManifestJson(
                exportedAtFormatted = clock.formatDateTime(nowMs),
                outputDirectory = rootPath,
                exportedMachines = exportedMachines,
                exportedProducts = exportedProducts,
                exportedSetups = exportedSetups,
                exportedFiles = exportedFiles,
                totalBytes = totalBytes,
                warnings = warnings,
                entries = manifestEntries,
            )
            val manifestBytes = target.writeText(rootPath, "manifest.json", manifestJson)
            exportedFiles++
            totalBytes += manifestBytes
            onProgress(ArchiveExportProgress(exportedFiles, exportedFiles, "manifest.json"))
        }

        return ArchiveExportResult(
            outputDirectory = rootPath,
            exportedMachines = exportedMachines,
            exportedProducts = exportedProducts,
            exportedSetups = exportedSetups,
            exportedFiles = exportedFiles,
            totalBytes = totalBytes,
            warnings = warnings,
        )
    }

    private suspend fun resolveMachines(filter: MachineId?): List<Machine> {
        if (filter != null) {
            return listOfNotNull(machineRepo.getById(filter))
        }
        val list = mutableListOf<Machine>()
        forEachPage(
            fetch = { cursor -> machineRepo.listMachines(PageRequest(cursor = cursor, pageSize = PAGE_SIZE)) },
        ) { machine ->
            list += machine
        }
        return list
    }

    private suspend fun <T> forEachPage(
        fetch: suspend (SyncCursor?) -> PagedResult<T>,
        action: suspend (T) -> Unit,
    ) {
        var cursor: SyncCursor? = null
        while (true) {
            val page = fetch(cursor)
            for (item in page.items) {
                action(item)
            }
            val next = page.nextCursor ?: break
            if (next == cursor || page.items.isEmpty()) break
            cursor = next
        }
    }

    private fun buildTimestampedSubfolderName(epochMs: Long): String {
        val formatted = clock.formatDateTime(epochMs)
            .replace(Regex("[^0-9]+"), "_")
            .trim('_')
        return "officina_backup_$formatted"
    }

    private fun buildManifestJson(
        exportedAtFormatted: String,
        outputDirectory: String,
        exportedMachines: Int,
        exportedProducts: Int,
        exportedSetups: Int,
        exportedFiles: Int,
        totalBytes: Long,
        warnings: List<String>,
        entries: List<ExportedManifestEntry>,
    ): String {
        val obj = buildJsonObject {
            put("schemaVersion", 1)
            put("exportedAt", exportedAtFormatted)
            put("outputDirectory", outputDirectory)
            put(
                "summary",
                buildJsonObject {
                    put("machines", exportedMachines)
                    put("products", exportedProducts)
                    put("setups", exportedSetups)
                    put("files", exportedFiles)
                    put("totalBytes", totalBytes)
                },
            )
            put(
                "warnings",
                buildJsonArray {
                    warnings.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) }
                },
            )
            put(
                "files",
                buildJsonArray {
                    entries.forEach { entry ->
                        add(
                            buildJsonObject {
                                put("relativePath", entry.relativePath)
                                put("machineId", entry.machineId)
                                put("productCode", entry.productCode)
                                put("phaseCode", entry.phaseCode)
                                put("kind", entry.kind)
                                if (entry.sha256 != null) put("sha256", entry.sha256)
                                put("byteSize", entry.byteSize)
                            },
                        )
                    }
                },
            )
        }
        return prettyJson.encodeToString(JsonObject.serializer(), obj)
    }

    private fun sanitizeSegment(raw: String): String {
        val cleaned = raw.trim()
            .replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_")
            .trim('_')
        return cleaned.ifEmpty { "item" }
    }

    private fun sanitizeFileName(raw: String): String {
        val cleaned = raw.trim()
            .replace(Regex("[\\\\/:*?\"<>|]+"), "_")
            .trim()
        return cleaned.ifEmpty { "file.bin" }
    }

    private fun extractExtension(path: String, fallback: String): String {
        val lastDot = path.lastIndexOf('.')
        val lastSlash = path.lastIndexOf('/')
        return if (lastDot > lastSlash && lastDot < path.length - 1) {
            path.substring(lastDot)
        } else {
            fallback
        }
    }

    private companion object {
        const val PAGE_SIZE = 100
    }
}
