package it.officina.kernel.domain.production

import it.officina.kernel.api.events.KernelEventBus
import it.officina.kernel.api.events.PartProgramReceivedFromCncEvent
import it.officina.kernel.api.events.PartProgramSentToCncEvent
import it.officina.kernel.api.events.SetupUpdatedEvent
import it.officina.kernel.api.extensions.ProgramHookRegistry
import it.officina.kernel.api.licensing.LicenseStatus
import it.officina.kernel.api.model.*
import it.officina.kernel.api.ports.input.AssetStreamUseCases
import it.officina.kernel.api.ports.input.CncDiscoveryUseCase
import it.officina.kernel.api.ports.input.LicenseUseCases
import it.officina.kernel.api.ports.input.MachineUseCases
import it.officina.kernel.api.ports.input.ProductUseCases
import it.officina.kernel.api.ports.input.SetupUseCases
import it.officina.kernel.api.ports.output.*
import kotlinx.io.Buffer
import kotlinx.io.Source
import kotlinx.io.writeString

class MachineService(
    private val machineRepository: MachineRepositoryPort,
    private val licenseUseCases: LicenseUseCases? = null,
    private val licenseRepository: LicenseRepositoryPort? = null,
) : MachineUseCases {

    override suspend fun listMachines(page: PageRequest, filter: MachineFilter): PagedResult<Machine> =
        machineRepository.listMachines(page, filter)

    override suspend fun getMachine(id: MachineId): Machine? =
        machineRepository.getById(id)

    override suspend fun registerMachine(
        id: MachineId,
        manufacturerAndModel: String,
        protocol: MachineProtocol,
        hourlyCost: HourlyCost,
        endpointPath: String,
    ): Machine {
        require(manufacturerAndModel.isNotBlank()) { "Costruttore e modello obbligatori" }
        val existing = machineRepository.getById(id)
        if (existing == null && licenseUseCases != null) {
            val cert = licenseUseCases.getCertificate()
            check(cert.status != LicenseStatus.EXPIRED && cert.status != LicenseStatus.TAMPERED && cert.status != LicenseStatus.UNLICENSED) {
                "Registrazione bloccata: licenza in stato ${cert.status.name}. Rinnova o attiva la licenza nella sezione Licenza."
            }
            val currentCount = machineRepository.listMachines(PageRequest(pageSize = 1)).totalCount
            check(currentCount < cert.maxMachines) {
                "Limite licenza raggiunto: ${cert.maxMachines} macchine consentite nel '${cert.planName}'. Attiva un upgrade per registrare altre macchine."
            }
        }
        val machine = Machine(
            id = id,
            manufacturerAndModel = manufacturerAndModel.trim(),
            protocol = protocol,
            hourlyCost = hourlyCost,
            historizedProductCount = existing?.historizedProductCount ?: 0,
            workerStatus = existing?.workerStatus ?: MachineWorkerStatus.IDLE,
            statusDetail = existing?.statusDetail ?: "",
            queueSummary = existing?.queueSummary ?: "Pronto • ora",
            endpointPath = endpointPath.trim(),
        )
        val saved = machineRepository.save(machine)
        if (existing == null && licenseRepository != null) {
            val totalAfter = machineRepository.listMachines(PageRequest(pageSize = 1)).totalCount
            val currentCert = licenseRepository.getCertificate()
            licenseRepository.saveCertificate(currentCert.copy(assignedMachines = totalAfter))
        }
        return saved
    }

    override suspend fun updateMachine(
        id: MachineId,
        manufacturerAndModel: String,
        protocol: MachineProtocol,
        hourlyCost: HourlyCost,
        endpointPath: String,
    ): Machine {
        require(manufacturerAndModel.isNotBlank()) { "Costruttore e modello obbligatori" }
        val existing = machineRepository.getById(id) ?: error("Macchina ${id.value} non trovata.")
        val updated = existing.copy(
            manufacturerAndModel = manufacturerAndModel.trim(),
            protocol = protocol,
            hourlyCost = hourlyCost,
            endpointPath = endpointPath.trim(),
        )
        return machineRepository.save(updated)
    }

    override suspend fun deleteMachine(id: MachineId) {
        machineRepository.delete(id)
        if (licenseRepository != null) {
            val totalAfter = machineRepository.listMachines(PageRequest(pageSize = 1)).totalCount
            val currentCert = licenseRepository.getCertificate()
            licenseRepository.saveCertificate(currentCert.copy(assignedMachines = totalAfter))
        }
    }

    override suspend fun getStatusCounts(): Map<MachineWorkerStatus, Int> =
        machineRepository.countByStatus()
}

class ProductService(
    private val productRepository: ProductRepositoryPort,
    private val setupRepository: SetupRepositoryPort,
    private val clock: ClockPort,
) : ProductUseCases {

    override suspend fun listMachineProducts(
        machineId: MachineId,
        page: PageRequest,
        filter: ProductFilter,
    ): PagedResult<Product> = productRepository.listProductsByMachine(machineId, page, filter)

    override suspend fun getProduct(code: ProductCode): Product? =
        productRepository.getByCode(code)

    override suspend fun createProduct(
        machineId: MachineId,
        code: ProductCode,
        description: String,
        rawMaterial: String,
        initialSetupCount: Int,
    ): Product {
        require(description.isNotBlank()) { "Descrizione prodotto obbligatoria" }
        val safeCount = initialSetupCount.coerceIn(1, 10)
        val rangeLabel = if (safeCount == 1) "(OP10)" else "(OP10–OP${safeCount * 10})"
        val cleanCode = code.value.trim().uppercase()
        val numericPart = cleanCode.filter { it.isDigit() }.ifEmpty { "9000" }
        val firstProgram = "O${numericPart}_OP10.nc"
        val nowDate = clock.formatDate(clock.nowEpochMillis())

        val product = Product(
            code = ProductCode(cleanCode),
            machineId = machineId,
            description = description.trim(),
            rawMaterial = rawMaterial.trim(),
            cycleName = "Ciclo Principale",
            setupCount = safeCount,
            setupRangeLabel = rangeLabel,
            primaryProgramName = firstProgram,
            lastSavedLabel = "Salvato $nowDate",
            badgeStatus = ProductBadgeStatus.NONE,
        )
        val saved = productRepository.save(product)

        for (i in 1..safeCount) {
            val phase = "OP${i * 10}"
            val origin = "G${53 + i}"
            val setupId = SetupId("${cleanCode}_$phase")
            setupRepository.saveSetup(
                Setup(
                    id = setupId,
                    productCode = saved.code,
                    machineId = machineId,
                    phaseCode = phase,
                    axisOrigin = origin,
                    name = if (i == 1) "Prima fase lavorazione" else "Fase lavorazione $phase",
                    estimatedMinutes = 20,
                    instructionsFileName = "Istruzioni_${phase}_${cleanCode}.md",
                    instructionsMarkdown = "1. Verificare pulizia morsa e battute di riferimento.\n2. Azzerare origine $origin sul pezzo.",
                    instructionsApproved = false,
                    partProgramName = "O${numericPart}_$phase.nc",
                    latestRevisionNumber = 1,
                    latestRevisionUpdatedAt = clock.formatDateTime(clock.nowEpochMillis()),
                    photoCount = 0,
                    assignedToolCount = 0,
                    sortOrder = i,
                ),
            )
        }
        return saved
    }

    override suspend fun saveModifiedFromCnc(productCode: ProductCode): Product? {
        val dateLabel = clock.formatDate(clock.nowEpochMillis())
        productRepository.clearModifiedOnCncFlag(productCode, "Salvato $dateLabel")
        return productRepository.getByCode(productCode)
    }

    override suspend fun updateProduct(
        code: ProductCode,
        description: String,
        rawMaterial: String,
        cycleName: String,
    ): Product {
        require(description.isNotBlank()) { "Descrizione prodotto obbligatoria" }
        val existing = productRepository.getByCode(code) ?: error("Prodotto ${code.value} non trovato.")
        val nowDate = clock.formatDate(clock.nowEpochMillis())
        val updated = existing.copy(
            description = description.trim(),
            rawMaterial = rawMaterial.trim(),
            cycleName = cycleName.trim().ifEmpty { "Ciclo Principale" },
            lastSavedLabel = "Salvato $nowDate",
        )
        return productRepository.save(updated)
    }

    override suspend fun deleteProduct(code: ProductCode) {
        productRepository.delete(code)
    }
}

class SetupService(
    private val setupRepository: SetupRepositoryPort,
    private val vaultStorage: VaultStoragePort,
    private val cncTransport: CncTransportPort,
    private val eventBus: KernelEventBus,
    private val clock: ClockPort,
    private val hookRegistry: ProgramHookRegistry = ProgramHookRegistry(),
    private val licenseUseCases: LicenseUseCases? = null,
) : SetupUseCases {

    override suspend fun listProductSetups(
        productCode: ProductCode,
        page: PageRequest,
        query: String,
    ): PagedResult<Setup> = setupRepository.listSetupsByProduct(productCode, page, query)

    override suspend fun createSetup(
        productCode: ProductCode,
        machineId: MachineId,
        phaseCode: String,
        axisOrigin: String,
        name: String,
        partProgramName: String,
        instructionsFileName: String,
    ): Setup {
        val cleanPhase = phaseCode.trim().uppercase().ifEmpty { "OP40" }
        val cleanOrigin = axisOrigin.trim().uppercase().ifEmpty { "G57" }
        val cleanName = name.trim().ifEmpty { "Nuovo piazzamento $cleanPhase" }
        val cleanProgram = partProgramName.trim().ifEmpty { "O_${productCode.value}_$cleanPhase.nc" }
        val cleanInstr = instructionsFileName.trim().ifEmpty { "Istruzioni_$cleanPhase.md" }
        val setupId = SetupId("${productCode.value}_${cleanPhase}_${clock.nowEpochMillis()}")

        val existing = setupRepository.listSetupsByProduct(productCode, PageRequest(pageSize = 100))
        val setup = Setup(
            id = setupId,
            productCode = productCode,
            machineId = machineId,
            phaseCode = cleanPhase,
            axisOrigin = cleanOrigin,
            name = cleanName,
            estimatedMinutes = 20,
            instructionsFileName = cleanInstr,
            instructionsMarkdown = "1. Inserire istruzioni operative per $cleanPhase ($cleanOrigin).",
            instructionsApproved = false,
            partProgramName = cleanProgram,
            latestRevisionNumber = 1,
            latestRevisionUpdatedAt = clock.formatDateTime(clock.nowEpochMillis()),
            photoCount = 0,
            assignedToolCount = 0,
            sortOrder = existing.totalCount + 1,
        )
        val saved = setupRepository.saveSetup(setup)
        eventBus.publish(
            SetupUpdatedEvent(
                productCode = productCode,
                setupId = saved.id,
                idempotencyKey = IdempotencyKey("setup-create-${saved.id.value}"),
                occurredAtEpochMs = clock.nowEpochMillis(),
            ),
        )
        return saved
    }

    override suspend fun updateInstructions(setupId: SetupId, fileName: String, markdown: String) {
        setupRepository.updateInstructions(setupId, fileName, markdown)
    }

    override suspend fun updateSetup(
        setupId: SetupId,
        phaseCode: String,
        axisOrigin: String,
        name: String,
        estimatedMinutes: Int,
        instructionsApproved: Boolean,
    ): Setup {
        val existing = setupRepository.getSetup(setupId) ?: error("Piazzamento ${setupId.value} non trovato.")
        val updated = existing.copy(
            phaseCode = phaseCode.trim().uppercase().ifEmpty { existing.phaseCode },
            axisOrigin = axisOrigin.trim().uppercase().ifEmpty { existing.axisOrigin },
            name = name.trim().ifEmpty { existing.name },
            estimatedMinutes = estimatedMinutes.coerceAtLeast(1),
            instructionsApproved = instructionsApproved,
        )
        return setupRepository.saveSetup(updated)
    }

    override suspend fun deleteSetup(setupId: SetupId) {
        setupRepository.deleteSetup(setupId)
    }

    override suspend fun listPhotos(setupId: SetupId): List<SetupPhoto> =
        setupRepository.listPhotos(setupId)

    override suspend fun addPhotoStream(
        setupId: SetupId,
        caption: String,
        fileName: String,
        source: Source,
    ): SetupPhoto {
        val safeFileName = fileName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val logicalPath = RelativeVaultPath("setups/${setupId.value}/photos/$safeFileName")
        val storedRef = vaultStorage.putStream(source, logicalPath)
        val existing = setupRepository.listPhotos(setupId)
        val photo = SetupPhoto(
            id = "photo_${setupId.value}_${clock.nowEpochMillis()}",
            setupId = setupId,
            caption = caption.ifBlank { "Foto staffaggio #${existing.size + 1}" },
            storageRef = storedRef,
            sortOrder = existing.size + 1,
        )
        return setupRepository.addPhoto(photo)
    }

    override suspend fun getLatestRevision(setupId: SetupId): PartProgramRevision? =
        setupRepository.getLatestRevision(setupId)

    override suspend fun deletePhoto(setupId: SetupId, photoId: String) {
        setupRepository.deletePhoto(setupId, photoId)
    }

    override suspend fun listRevisions(
        setupId: SetupId,
        page: PageRequest,
    ): PagedResult<PartProgramRevision> = setupRepository.listRevisions(setupId, page)

    override fun computeGcodeDiff(
        olderContent: String,
        newerContent: String,
    ): List<GcodeDiffLine> = GcodeDiffCalculator.diff(olderContent, newerContent)

    override suspend fun saveNewRevision(
        setupId: SetupId,
        fileName: String,
        content: String,
        baseRevisionId: RevisionId?,
        idempotencyKey: IdempotencyKey,
    ): PartProgramRevision {
        val current = setupRepository.getLatestRevision(setupId)
        val hasConflict = baseRevisionId != null && current != null && current.id != baseRevisionId
        val nextRev = (current?.revisionNumber ?: 0) + 1
        val normalized = normalizeGCode(content)
        val buffer = Buffer().apply { writeString(normalized) }
        val logicalPath = RelativeVaultPath("setups/${setupId.value}/programs/rev${nextRev}_$fileName")
        val storedRef = vaultStorage.putStream(buffer, logicalPath)

        val revision = PartProgramRevision(
            id = RevisionId("${setupId.value}_rev_${nextRev}_${clock.nowEpochMillis()}"),
            setupId = setupId,
            fileName = fileName,
            revisionNumber = nextRev,
            baseRevisionId = baseRevisionId ?: current?.id,
            idempotencyKey = idempotencyKey,
            storageRef = storedRef,
            contentPreview = normalized,
            updatedAtLabel = clock.formatDateTime(clock.nowEpochMillis()),
            hasConflict = hasConflict,
        )
        return setupRepository.saveRevision(revision)
    }

    override suspend fun sendToCnc(
        machineId: MachineId,
        setupId: SetupId,
        mode: CncTransferMode,
    ): CncTransferResult {
        if (licenseUseCases != null) {
            val cert = licenseUseCases.getCertificate()
            if (cert.status == LicenseStatus.EXPIRED || cert.status == LicenseStatus.TAMPERED || cert.status == LicenseStatus.UNLICENSED) {
                return CncTransferResult(
                    success = false,
                    machineId = machineId,
                    fileName = "",
                    sha256Verified = false,
                    message = "Invio TO_CNC non avviato: licenza in stato ${cert.status.name}. I dati restano tutti consultabili ed esportabili.",
                )
            }
        }
        val revision = setupRepository.getLatestRevision(setupId)
            ?: return CncTransferResult(
                success = false,
                machineId = machineId,
                fileName = "",
                sha256Verified = false,
                message = "Nessuna revisione Part-Program storicizzata per questo piazzamento.",
            )
        val processed = hookRegistry.applyBeforeSend(machineId, revision.fileName, revision.contentPreview)
        val result = cncTransport.sendProgram(
            machineId = machineId,
            fileName = revision.fileName,
            content = processed,
            expectedSha256 = revision.storageRef.sha256,
            mode = mode,
        )
        if (result.success) {
            eventBus.publish(
                PartProgramSentToCncEvent(
                    machineId = machineId,
                    setupId = setupId,
                    fileName = revision.fileName,
                    idempotencyKey = IdempotencyKey("to-cnc-${setupId.value}-${clock.nowEpochMillis()}"),
                    occurredAtEpochMs = clock.nowEpochMillis(),
                ),
            )
        }
        return result
    }

    override suspend fun listCncMemoryFiles(machineId: MachineId): List<CncMemoryFile> =
        cncTransport.listMachineMemoryFiles(machineId)

    override suspend fun acquireFromCnc(
        machineId: MachineId,
        targetSetupId: SetupId?,
        productCode: ProductCode,
        cncFileName: String,
        idempotencyKey: IdempotencyKey,
    ): PartProgramRevision {
        val memoryFile = cncTransport.receiveProgram(machineId, cncFileName)
        val processed = hookRegistry.applyAfterReceive(machineId, memoryFile.fileName, memoryFile.content)

        val setupId = targetSetupId ?: createSetup(
            productCode = productCode,
            machineId = machineId,
            phaseCode = "OP40",
            axisOrigin = "G57",
            name = "Acquisito da ${machineId.value}",
            partProgramName = memoryFile.fileName,
            instructionsFileName = "Istruzioni_OP40.md",
        ).id

        val latest = setupRepository.getLatestRevision(setupId)
        val saved = saveNewRevision(
            setupId = setupId,
            fileName = memoryFile.fileName,
            content = processed,
            baseRevisionId = latest?.id,
            idempotencyKey = idempotencyKey,
        )
        eventBus.publish(
            PartProgramReceivedFromCncEvent(
                machineId = machineId,
                setupId = setupId,
                fileName = saved.fileName,
                revisionNumber = saved.revisionNumber,
                idempotencyKey = idempotencyKey,
                occurredAtEpochMs = clock.nowEpochMillis(),
            ),
        )
        return saved
    }

    private fun normalizeGCode(raw: String): String =
        raw.replace("\r\n", "\n")
            .replace("\r", "\n")
            .removePrefix("\uFEFF")
            .trimEnd() + "\n"
}

class AssetStreamService(
    private val vaultStorage: VaultStoragePort,
) : AssetStreamUseCases {
    override suspend fun openAssetStream(physicalObjectKey: PhysicalObjectKey): Source =
        vaultStorage.openStream(physicalObjectKey)
}

class CncDiscoveryService(
    private val discoveryPort: CncDiscoveryPort,
) : CncDiscoveryUseCase {
    override suspend fun scanAvailableDevices(customTcpPort: Int?): CncDiscoveryResult =
        discoveryPort.scanDevices(customTcpPort)

    override suspend fun testConnection(
        protocol: MachineProtocol,
        endpointPath: String,
    ): CncConnectionTestResult = discoveryPort.testConnection(protocol, endpointPath)
}
