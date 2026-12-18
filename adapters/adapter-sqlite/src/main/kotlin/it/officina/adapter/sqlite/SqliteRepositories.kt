package it.officina.adapter.sqlite

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import it.officina.adapter.sqlite.db.OfficinaDatabase
import it.officina.kernel.api.licensing.*
import it.officina.kernel.api.model.*
import it.officina.kernel.api.ports.output.*
import it.officina.mod.customers.*
import it.officina.mod.spareparts.SparePartItem
import it.officina.mod.spareparts.SparePartsRepositoryPort
import it.officina.mod.tooling.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

data class ManagedSqliteDatabase(
    val database: OfficinaDatabase,
    val driver: java.io.Closeable,
) : java.io.Closeable {

    fun snapshotInto(destinationFilePath: String) {
        val target = File(destinationFilePath)
        target.parentFile?.mkdirs()
        if (target.exists()) target.delete()
        val sqlDriver = driver as? app.cash.sqldelight.db.SqlDriver
        if (sqlDriver != null) {
            val escaped = target.absolutePath.replace("'", "''")
            sqlDriver.execute(null, "VACUUM INTO '$escaped';", 0)
        }
    }

    override fun close() {
        runCatching { driver.close() }
    }
}

object SqliteDatabaseFactory {
    fun createManaged(dbFilePath: String): ManagedSqliteDatabase {
        val file = File(dbFilePath)
        file.parentFile?.mkdirs()
        val existed = file.exists() && file.length() > 0L
        val driver = JdbcSqliteDriver("jdbc:sqlite:${file.absolutePath}")

        // Crash-safe WAL journaling and foreign-key enforcement for industrial reliability
        driver.execute(null, "PRAGMA journal_mode = WAL;", 0)
        driver.execute(null, "PRAGMA synchronous = NORMAL;", 0)
        driver.execute(null, "PRAGMA foreign_keys = ON;", 0)

        val targetVersion = OfficinaDatabase.Schema.version
        if (!existed) {
            OfficinaDatabase.Schema.create(driver)
            driver.execute(null, "PRAGMA user_version = $targetVersion;", 0)
        } else {
            val currentVersion = driver.executeQuery(
                identifier = null,
                sql = "PRAGMA user_version;",
                mapper = { cursor ->
                    app.cash.sqldelight.db.QueryResult.Value(
                        if (cursor.next().value) cursor.getLong(0) ?: 0L else 0L,
                    )
                },
                parameters = 0,
            ).value

            when {
                currentVersion == 0L -> {
                    driver.execute(null, "PRAGMA user_version = $targetVersion;", 0)
                }
                currentVersion < targetVersion -> {
                    // Safety pre-migration backup before applying SQLDelight .sqm migrations
                    runCatching {
                        val preMigBackup = File(file.parentFile, "${file.name}.pre_v${targetVersion}.bak")
                        file.copyTo(preMigBackup, overwrite = true)
                    }
                    OfficinaDatabase.Schema.migrate(driver, currentVersion, targetVersion)
                    driver.execute(null, "PRAGMA user_version = $targetVersion;", 0)
                }
            }
        }
        return ManagedSqliteDatabase(OfficinaDatabase(driver), driver)
    }

    fun create(dbFilePath: String): OfficinaDatabase = createManaged(dbFilePath).database

    fun createInMemory(): OfficinaDatabase {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        OfficinaDatabase.Schema.create(driver)
        return OfficinaDatabase(driver)
    }
}

private fun decodeOffset(cursor: SyncCursor?): Int =
    cursor?.value?.toIntOrNull()?.coerceAtLeast(0) ?: 0

private fun <T> buildPagedResult(items: List<T>, totalCount: Int, offset: Int, pageSize: Int): PagedResult<T> {
    val nextOffset = offset + items.size
    val nextCursor = if (nextOffset < totalCount) SyncCursor(nextOffset.toString()) else null
    val prevCursor = if (offset > 0) SyncCursor((offset - pageSize).coerceAtLeast(0).toString()) else null
    return PagedResult(
        items = items,
        totalCount = totalCount,
        offset = offset,
        pageSize = pageSize,
        nextCursor = nextCursor,
        previousCursor = prevCursor,
    )
}

class SqliteMachineRepository(private val db: OfficinaDatabase) : MachineRepositoryPort {
    private val q = db.officinaQueries

    override suspend fun listMachines(page: PageRequest, filter: MachineFilter): PagedResult<Machine> =
        withContext(Dispatchers.IO) {
            val offset = decodeOffset(page.cursor)
            val statusStr = filter.status?.name ?: ""
            val protocolStr = filter.protocol?.name ?: ""
            val includeErr = if (filter.includeErrorInOffline) 1L else 0L

            val total = q.countMachinesFiltered(filter.query, statusStr, includeErr, protocolStr).executeAsOne().toInt()
            val rows = q.selectMachinesPage(
                query = filter.query,
                status = statusStr,
                includeError = includeErr,
                protocol = protocolStr,
                limit = page.pageSize.toLong(),
                offset = offset.toLong(),
            ).executeAsList()

            val mapped = rows.map { row ->
                Machine(
                    id = MachineId(row.id),
                    manufacturerAndModel = row.manufacturer_and_model,
                    protocol = MachineProtocol.valueOf(row.protocol),
                    hourlyCost = HourlyCost(row.hourly_cost_eur),
                    historizedProductCount = row.actual_product_count.toInt(),
                    workerStatus = MachineWorkerStatus.valueOf(row.worker_status),
                    statusDetail = row.status_detail,
                    queueSummary = row.queue_summary,
                    endpointPath = row.endpoint_path,
                )
            }
            buildPagedResult(mapped, total, offset, page.pageSize)
        }

    override suspend fun getById(id: MachineId): Machine? = withContext(Dispatchers.IO) {
        q.selectMachineById(id.value).executeAsOneOrNull()?.let { row ->
            Machine(
                id = MachineId(row.id),
                manufacturerAndModel = row.manufacturer_and_model,
                protocol = MachineProtocol.valueOf(row.protocol),
                hourlyCost = HourlyCost(row.hourly_cost_eur),
                historizedProductCount = row.actual_product_count.toInt(),
                workerStatus = MachineWorkerStatus.valueOf(row.worker_status),
                statusDetail = row.status_detail,
                queueSummary = row.queue_summary,
                endpointPath = row.endpoint_path,
            )
        }
    }

    override suspend fun save(machine: Machine): Machine = withContext(Dispatchers.IO) {
        q.upsertMachine(
            id = machine.id.value,
            manufacturer_and_model = machine.manufacturerAndModel,
            protocol = machine.protocol.name,
            hourly_cost_eur = machine.hourlyCost.eurPerHour,
            historized_product_count = machine.historizedProductCount.toLong(),
            worker_status = machine.workerStatus.name,
            status_detail = machine.statusDetail,
            queue_summary = machine.queueSummary,
            endpoint_path = machine.endpointPath,
        )
        machine
    }

    override suspend fun delete(id: MachineId) = withContext(Dispatchers.IO) {
        db.transaction {
            val productCodes = q.selectProductCodesByMachine(id.value).executeAsList()
            for (code in productCodes) {
                val setupIds = q.selectSetupIdsByProduct(code).executeAsList()
                for (setupId in setupIds) {
                    q.deletePhotosBySetup(setupId)
                    q.deleteRevisionsBySetup(setupId)
                    q.deleteSetupToolAssignments(setupId)
                    q.deleteSetupById(setupId)
                }
                q.deleteCustomerRequestsByProduct(code)
                q.deleteProductByCode(code)
            }
            q.deleteMachineById(id.value)
        }
    }

    override suspend fun countByStatus(): Map<MachineWorkerStatus, Int> = withContext(Dispatchers.IO) {
        q.countMachinesByStatus().executeAsList().associate {
            MachineWorkerStatus.valueOf(it.worker_status) to it.cnt.toInt()
        }
    }
}

class SqliteProductRepository(private val db: OfficinaDatabase) : ProductRepositoryPort {
    private val q = db.officinaQueries

    override suspend fun listProductsByMachine(
        machineId: MachineId,
        page: PageRequest,
        filter: ProductFilter,
    ): PagedResult<Product> = withContext(Dispatchers.IO) {
        val offset = decodeOffset(page.cursor)
        val withPhotos = if (filter.onlyWithPhotos) 1L else 0L
        val onlyMod = if (filter.onlyModifiedOnCnc) 1L else 0L

        val total = q.countProductsByMachine(machineId.value, filter.query, withPhotos, onlyMod).executeAsOne().toInt()
        val rows = q.selectProductsByMachinePage(
            machineId = machineId.value,
            query = filter.query,
            onlyWithPhotos = withPhotos,
            onlyModified = onlyMod,
            limit = page.pageSize.toLong(),
            offset = offset.toLong(),
        ).executeAsList()

        val mapped = rows.map { row ->
            val photoRef = if (
                row.primary_photo_root_id != null &&
                row.primary_photo_logical_path != null &&
                row.primary_photo_object_key != null &&
                row.primary_photo_sha256 != null
            ) {
                StoredObjectRef(
                    storageRootId = StorageRootId(row.primary_photo_root_id),
                    logicalRelativePath = RelativeVaultPath(row.primary_photo_logical_path),
                    physicalObjectKey = PhysicalObjectKey(row.primary_photo_object_key),
                    sha256 = Sha256Hash(row.primary_photo_sha256),
                    byteSize = row.primary_photo_byte_size ?: 0L,
                )
            } else null

            Product(
                code = ProductCode(row.code),
                machineId = MachineId(row.machine_id),
                description = row.description,
                rawMaterial = row.raw_material,
                agreedPriceEur = row.agreed_price_eur,
                cycleName = row.cycle_name,
                setupCount = row.setup_count.toInt(),
                setupRangeLabel = row.setup_range_label,
                primaryProgramName = row.primary_program_name,
                lastSavedLabel = row.last_saved_label,
                badgeStatus = ProductBadgeStatus.valueOf(row.badge_status),
                primaryPhotoRef = photoRef,
                modifiedOnCncTimestamp = row.modified_on_cnc_timestamp,
            )
        }
        buildPagedResult(mapped, total, offset, page.pageSize)
    }

    override suspend fun getByCode(code: ProductCode): Product? = withContext(Dispatchers.IO) {
        q.selectProductByCode(code.value).executeAsOneOrNull()?.let { row ->
            val photoRef = if (
                row.primary_photo_root_id != null &&
                row.primary_photo_logical_path != null &&
                row.primary_photo_object_key != null &&
                row.primary_photo_sha256 != null
            ) {
                StoredObjectRef(
                    storageRootId = StorageRootId(row.primary_photo_root_id),
                    logicalRelativePath = RelativeVaultPath(row.primary_photo_logical_path),
                    physicalObjectKey = PhysicalObjectKey(row.primary_photo_object_key),
                    sha256 = Sha256Hash(row.primary_photo_sha256),
                    byteSize = row.primary_photo_byte_size ?: 0L,
                )
            } else null

            Product(
                code = ProductCode(row.code),
                machineId = MachineId(row.machine_id),
                description = row.description,
                rawMaterial = row.raw_material,
                agreedPriceEur = row.agreed_price_eur,
                cycleName = row.cycle_name,
                setupCount = row.setup_count.toInt(),
                setupRangeLabel = row.setup_range_label,
                primaryProgramName = row.primary_program_name,
                lastSavedLabel = row.last_saved_label,
                badgeStatus = ProductBadgeStatus.valueOf(row.badge_status),
                primaryPhotoRef = photoRef,
                modifiedOnCncTimestamp = row.modified_on_cnc_timestamp,
            )
        }
    }

    override suspend fun save(product: Product): Product = withContext(Dispatchers.IO) {
        q.upsertProduct(
            code = product.code.value,
            machine_id = product.machineId.value,
            description = product.description,
            raw_material = product.rawMaterial,
            agreed_price_eur = product.agreedPriceEur,
            cycle_name = product.cycleName,
            setup_count = product.setupCount.toLong(),
            setup_range_label = product.setupRangeLabel,
            primary_program_name = product.primaryProgramName,
            last_saved_label = product.lastSavedLabel,
            badge_status = product.badgeStatus.name,
            primary_photo_root_id = product.primaryPhotoRef?.storageRootId?.value,
            primary_photo_logical_path = product.primaryPhotoRef?.logicalRelativePath?.value,
            primary_photo_object_key = product.primaryPhotoRef?.physicalObjectKey?.value,
            primary_photo_sha256 = product.primaryPhotoRef?.sha256?.value,
            primary_photo_byte_size = product.primaryPhotoRef?.byteSize,
            modified_on_cnc_timestamp = product.modifiedOnCncTimestamp,
        )
        product
    }

    override suspend fun delete(code: ProductCode) = withContext(Dispatchers.IO) {
        db.transaction {
            val setupIds = q.selectSetupIdsByProduct(code.value).executeAsList()
            for (setupId in setupIds) {
                q.deletePhotosBySetup(setupId)
                q.deleteRevisionsBySetup(setupId)
                q.deleteSetupToolAssignments(setupId)
                q.deleteSetupById(setupId)
            }
            q.deleteCustomerRequestsByProduct(code.value)
            q.deleteProductByCode(code.value)
        }
    }

    override suspend fun clearModifiedOnCncFlag(code: ProductCode, savedDateLabel: String) =
        withContext(Dispatchers.IO) {
            q.clearProductModifiedFlag(savedDateLabel, code.value)
        }
}

class SqliteSetupRepository(private val db: OfficinaDatabase) : SetupRepositoryPort {
    private val q = db.officinaQueries

    override suspend fun listSetupsByProduct(
        productCode: ProductCode,
        page: PageRequest,
        query: String,
    ): PagedResult<Setup> = withContext(Dispatchers.IO) {
        val offset = decodeOffset(page.cursor)
        val total = q.countSetupsByProduct(productCode.value, query).executeAsOne().toInt()
        val rows = q.selectSetupsByProductPage(
            productCode = productCode.value,
            query = query,
            limit = page.pageSize.toLong(),
            offset = offset.toLong(),
        ).executeAsList()

        val mapped = rows.map { row ->
            Setup(
                id = SetupId(row.id),
                productCode = ProductCode(row.product_code),
                machineId = MachineId(row.machine_id),
                cycleName = row.cycle_name,
                phaseCode = row.phase_code,
                axisOrigin = row.axis_origin,
                name = row.name,
                estimatedMinutes = row.estimated_minutes.toInt(),
                instructionsFileName = row.instructions_file_name,
                instructionsMarkdown = row.instructions_markdown,
                instructionsApproved = row.instructions_approved != 0L,
                partProgramName = row.part_program_name,
                latestRevisionNumber = row.latest_revision_number.toInt(),
                latestRevisionSha256 = Sha256Hash(row.latest_revision_sha256),
                latestRevisionUpdatedAt = row.latest_revision_updated_at,
                photoCount = row.photo_count.toInt(),
                assignedToolCount = row.assigned_tool_count.toInt(),
                sortOrder = row.sort_order.toInt(),
            )
        }
        buildPagedResult(mapped, total, offset, page.pageSize)
    }

    override suspend fun getSetup(id: SetupId): Setup? = withContext(Dispatchers.IO) {
        q.selectSetupById(id.value).executeAsOneOrNull()?.let { row ->
            Setup(
                id = SetupId(row.id),
                productCode = ProductCode(row.product_code),
                machineId = MachineId(row.machine_id),
                cycleName = row.cycle_name,
                phaseCode = row.phase_code,
                axisOrigin = row.axis_origin,
                name = row.name,
                estimatedMinutes = row.estimated_minutes.toInt(),
                instructionsFileName = row.instructions_file_name,
                instructionsMarkdown = row.instructions_markdown,
                instructionsApproved = row.instructions_approved != 0L,
                partProgramName = row.part_program_name,
                latestRevisionNumber = row.latest_revision_number.toInt(),
                latestRevisionSha256 = Sha256Hash(row.latest_revision_sha256),
                latestRevisionUpdatedAt = row.latest_revision_updated_at,
                photoCount = row.photo_count.toInt(),
                assignedToolCount = row.assigned_tool_count.toInt(),
                sortOrder = row.sort_order.toInt(),
            )
        }
    }

    override suspend fun saveSetup(setup: Setup): Setup = withContext(Dispatchers.IO) {
        q.upsertSetup(
            id = setup.id.value,
            product_code = setup.productCode.value,
            machine_id = setup.machineId.value,
            cycle_name = setup.cycleName,
            phase_code = setup.phaseCode,
            axis_origin = setup.axisOrigin,
            name = setup.name,
            estimated_minutes = setup.estimatedMinutes.toLong(),
            instructions_file_name = setup.instructionsFileName,
            instructions_markdown = setup.instructionsMarkdown,
            instructions_approved = if (setup.instructionsApproved) 1L else 0L,
            part_program_name = setup.partProgramName,
            latest_revision_number = setup.latestRevisionNumber.toLong(),
            latest_revision_sha256 = setup.latestRevisionSha256.value,
            latest_revision_updated_at = setup.latestRevisionUpdatedAt,
            photo_count = setup.photoCount.toLong(),
            assigned_tool_count = setup.assignedToolCount.toLong(),
            sort_order = setup.sortOrder.toLong(),
        )
        setup
    }

    override suspend fun deleteSetup(id: SetupId) = withContext(Dispatchers.IO) {
        val existing = q.selectSetupById(id.value).executeAsOneOrNull()
        db.transaction {
            q.deletePhotosBySetup(id.value)
            q.deleteRevisionsBySetup(id.value)
            q.deleteSetupToolAssignments(id.value)
            q.deleteSetupById(id.value)
            if (existing != null) {
                refreshProductSetupSummary(existing.product_code)
            }
        }
    }

    private fun refreshProductSetupSummary(productCode: String) {
        val remaining = q.selectSetupsByProductPage(productCode, "", 100L, 0L).executeAsList()
        val count = remaining.size.toLong()
        val range = when {
            remaining.isEmpty() -> ""
            remaining.size == 1 -> "(${remaining.first().phase_code})"
            else -> "(${remaining.first().phase_code}–${remaining.last().phase_code})"
        }
        q.updateProductSetupSummary(count, range, productCode)
    }

    override suspend fun updateInstructions(
        setupId: SetupId,
        instructionsFileName: String,
        instructionsMarkdown: String,
    ) = withContext(Dispatchers.IO) {
        q.updateSetupInstructions(instructionsFileName, instructionsMarkdown, setupId.value)
    }

    override suspend fun listPhotos(setupId: SetupId): List<SetupPhoto> = withContext(Dispatchers.IO) {
        q.selectPhotosBySetup(setupId.value).executeAsList().map { row ->
            SetupPhoto(
                id = row.id,
                setupId = SetupId(row.setup_id),
                caption = row.caption,
                storageRef = StoredObjectRef(
                    storageRootId = StorageRootId(row.storage_root_id),
                    logicalRelativePath = RelativeVaultPath(row.logical_relative_path),
                    physicalObjectKey = PhysicalObjectKey(row.physical_object_key),
                    sha256 = Sha256Hash(row.sha256),
                    byteSize = row.byte_size,
                ),
                sortOrder = row.sort_order.toInt(),
            )
        }
    }

    override suspend fun addPhoto(photo: SetupPhoto): SetupPhoto = withContext(Dispatchers.IO) {
        q.insertPhoto(
            id = photo.id,
            setup_id = photo.setupId.value,
            caption = photo.caption,
            storage_root_id = photo.storageRef.storageRootId.value,
            logical_relative_path = photo.storageRef.logicalRelativePath.value,
            physical_object_key = photo.storageRef.physicalObjectKey.value,
            sha256 = photo.storageRef.sha256.value,
            byte_size = photo.storageRef.byteSize,
            sort_order = photo.sortOrder.toLong(),
        )
        val count = q.selectPhotosBySetup(photo.setupId.value).executeAsList().size
        q.updateSetupPhotoCount(count.toLong(), photo.setupId.value)
        photo
    }

    override suspend fun deletePhoto(setupId: SetupId, photoId: String) = withContext(Dispatchers.IO) {
        q.deletePhotoById(photoId)
        val count = q.selectPhotosBySetup(setupId.value).executeAsList().size
        q.updateSetupPhotoCount(count.toLong(), setupId.value)
    }

    override suspend fun getLatestRevision(setupId: SetupId): PartProgramRevision? =
        withContext(Dispatchers.IO) {
            q.selectLatestRevisionBySetup(setupId.value).executeAsOneOrNull()?.let { row ->
                PartProgramRevision(
                    id = RevisionId(row.id),
                    setupId = SetupId(row.setup_id),
                    fileName = row.file_name,
                    revisionNumber = row.revision_number.toInt(),
                    baseRevisionId = row.base_revision_id?.let(::RevisionId),
                    idempotencyKey = IdempotencyKey(row.idempotency_key),
                    storageRef = StoredObjectRef(
                        storageRootId = StorageRootId(row.storage_root_id),
                        logicalRelativePath = RelativeVaultPath(row.logical_relative_path),
                        physicalObjectKey = PhysicalObjectKey(row.physical_object_key),
                        sha256 = Sha256Hash(row.sha256),
                        byteSize = row.byte_size,
                    ),
                    contentPreview = row.content_preview,
                    updatedAtLabel = row.updated_at_label,
                    hasConflict = row.has_conflict != 0L,
                )
            }
        }

    override suspend fun listRevisions(setupId: SetupId, page: PageRequest): PagedResult<PartProgramRevision> =
        withContext(Dispatchers.IO) {
            val offset = decodeOffset(page.cursor)
            val total = q.countRevisionsBySetup(setupId.value).executeAsOne().toInt()
            val rows = q.selectRevisionsBySetupPage(setupId.value, page.pageSize.toLong(), offset.toLong()).executeAsList()
            val mapped = rows.map { row ->
                PartProgramRevision(
                    id = RevisionId(row.id),
                    setupId = SetupId(row.setup_id),
                    fileName = row.file_name,
                    revisionNumber = row.revision_number.toInt(),
                    baseRevisionId = row.base_revision_id?.let(::RevisionId),
                    idempotencyKey = IdempotencyKey(row.idempotency_key),
                    storageRef = StoredObjectRef(
                        storageRootId = StorageRootId(row.storage_root_id),
                        logicalRelativePath = RelativeVaultPath(row.logical_relative_path),
                        physicalObjectKey = PhysicalObjectKey(row.physical_object_key),
                        sha256 = Sha256Hash(row.sha256),
                        byteSize = row.byte_size,
                    ),
                    contentPreview = row.content_preview,
                    updatedAtLabel = row.updated_at_label,
                    hasConflict = row.has_conflict != 0L,
                )
            }
            buildPagedResult(mapped, total, offset, page.pageSize)
        }

    override suspend fun saveRevision(revision: PartProgramRevision): PartProgramRevision =
        withContext(Dispatchers.IO) {
            q.insertRevision(
                id = revision.id.value,
                setup_id = revision.setupId.value,
                file_name = revision.fileName,
                revision_number = revision.revisionNumber.toLong(),
                base_revision_id = revision.baseRevisionId?.value,
                idempotency_key = revision.idempotencyKey.value,
                storage_root_id = revision.storageRef.storageRootId.value,
                logical_relative_path = revision.storageRef.logicalRelativePath.value,
                physical_object_key = revision.storageRef.physicalObjectKey.value,
                sha256 = revision.storageRef.sha256.value,
                byte_size = revision.storageRef.byteSize,
                content_preview = revision.contentPreview,
                updated_at_label = revision.updatedAtLabel,
                has_conflict = if (revision.hasConflict) 1L else 0L,
            )
            q.updateSetupLatestRevision(
                fileName = revision.fileName,
                revNumber = revision.revisionNumber.toLong(),
                sha256 = revision.storageRef.sha256.value,
                updatedAt = revision.updatedAtLabel,
                setupId = revision.setupId.value,
            )
            revision
        }
}

class SqliteToolingRepository(private val db: OfficinaDatabase) : ToolingRepositoryPort {
    private val q = db.officinaQueries

    override suspend fun listTools(page: PageRequest, filter: ToolFilter): PagedResult<ToolItem> =
        withContext(Dispatchers.IO) {
            val offset = decodeOffset(page.cursor)
            val catStr = filter.category?.name ?: ""
            val lowOnly = if (filter.onlyLowStock) 1L else 0L
            val total = q.countToolsFiltered(filter.query, catStr, lowOnly).executeAsOne().toInt()
            val rows = q.selectToolsPage(filter.query, catStr, lowOnly, page.pageSize.toLong(), offset.toLong()).executeAsList()
            val mapped = rows.map { row ->
                val explodedRef = if (
                    row.exploded_root_id != null &&
                    row.exploded_logical_path != null &&
                    row.exploded_object_key != null &&
                    row.exploded_sha256 != null
                ) {
                    StoredObjectRef(
                        storageRootId = StorageRootId(row.exploded_root_id),
                        logicalRelativePath = RelativeVaultPath(row.exploded_logical_path),
                        physicalObjectKey = PhysicalObjectKey(row.exploded_object_key),
                        sha256 = Sha256Hash(row.exploded_sha256),
                        byteSize = row.exploded_byte_size ?: 0L,
                    )
                } else null

                ToolItem(
                    id = row.id,
                    companySerial = row.company_serial,
                    catalogCode = row.catalog_code,
                    modelAndBrand = row.model_and_brand,
                    category = ToolCategory.valueOf(row.category),
                    technicalParams = row.technical_params,
                    usageStatus = ToolUsageStatus.valueOf(row.usage_status),
                    assignedSetupLabel = row.assigned_setup_label,
                    mountingPosition = row.mounting_position,
                    lowStockSpareCount = row.low_stock_spare_count.toInt(),
                    explodedDiagramRef = explodedRef,
                    explodedDiagramTitle = row.exploded_title,
                )
            }
            buildPagedResult(mapped, total, offset, page.pageSize)
        }

    override suspend fun getById(toolId: String): ToolItem? = withContext(Dispatchers.IO) {
        q.selectToolById(toolId).executeAsOneOrNull()?.let { row ->
            ToolItem(
                id = row.id,
                companySerial = row.company_serial,
                catalogCode = row.catalog_code,
                modelAndBrand = row.model_and_brand,
                category = ToolCategory.valueOf(row.category),
                technicalParams = row.technical_params,
                usageStatus = ToolUsageStatus.valueOf(row.usage_status),
                assignedSetupLabel = row.assigned_setup_label,
                mountingPosition = row.mounting_position,
                lowStockSpareCount = row.low_stock_spare_count.toInt(),
                explodedDiagramRef = null,
                explodedDiagramTitle = row.exploded_title,
            )
        }
    }

    override suspend fun saveTool(tool: ToolItem): ToolItem = withContext(Dispatchers.IO) {
        q.upsertTool(
            id = tool.id,
            company_serial = tool.companySerial,
            catalog_code = tool.catalogCode,
            model_and_brand = tool.modelAndBrand,
            category = tool.category.name,
            technical_params = tool.technicalParams,
            usage_status = tool.usageStatus.name,
            assigned_setup_label = tool.assignedSetupLabel,
            mounting_position = tool.mountingPosition,
            low_stock_spare_count = tool.lowStockSpareCount.toLong(),
            exploded_root_id = tool.explodedDiagramRef?.storageRootId?.value,
            exploded_logical_path = tool.explodedDiagramRef?.logicalRelativePath?.value,
            exploded_object_key = tool.explodedDiagramRef?.physicalObjectKey?.value,
            exploded_sha256 = tool.explodedDiagramRef?.sha256?.value,
            exploded_byte_size = tool.explodedDiagramRef?.byteSize,
            exploded_title = tool.explodedDiagramTitle,
        )
        tool
    }

    override suspend fun updateToolsBatch(tools: List<ToolItem>): List<ToolItem> = withContext(Dispatchers.IO) {
        db.transaction {
            tools.forEach { tool ->
                q.upsertTool(
                    id = tool.id,
                    company_serial = tool.companySerial,
                    catalog_code = tool.catalogCode,
                    model_and_brand = tool.modelAndBrand,
                    category = tool.category.name,
                    technical_params = tool.technicalParams,
                    usage_status = tool.usageStatus.name,
                    assigned_setup_label = tool.assignedSetupLabel,
                    mounting_position = tool.mountingPosition,
                    low_stock_spare_count = tool.lowStockSpareCount.toLong(),
                    exploded_root_id = tool.explodedDiagramRef?.storageRootId?.value,
                    exploded_logical_path = tool.explodedDiagramRef?.logicalRelativePath?.value,
                    exploded_object_key = tool.explodedDiagramRef?.physicalObjectKey?.value,
                    exploded_sha256 = tool.explodedDiagramRef?.sha256?.value,
                    exploded_byte_size = tool.explodedDiagramRef?.byteSize,
                    exploded_title = tool.explodedDiagramTitle,
                )
            }
        }
        tools
    }

    override suspend fun listAssignmentsForSetup(setupId: SetupId): List<SetupToolAssignment> =
        withContext(Dispatchers.IO) {
            val assignedIds = q.selectAssignedToolIdsForSetup(setupId.value).executeAsList().toSet()
            val page = q.selectToolsPage("", "", 0L, 50L, 0L).executeAsList()
            page.map { row ->
                SetupToolAssignment(
                    toolId = row.id,
                    companySerial = row.company_serial,
                    modelAndBrand = row.model_and_brand,
                    category = ToolCategory.valueOf(row.category),
                    mountingPosition = row.mounting_position,
                    usageStatus = ToolUsageStatus.valueOf(row.usage_status),
                    assigned = row.id in assignedIds,
                )
            }
        }

    override suspend fun saveSetupAssignments(setupId: SetupId, assignedToolIds: Set<String>) =
        withContext(Dispatchers.IO) {
            db.transaction {
                q.deleteSetupToolAssignments(setupId.value)
                assignedToolIds.forEach { toolId ->
                    q.insertSetupToolAssignment(setupId.value, toolId)
                }
                q.updateSetupAssignedToolCount(assignedToolIds.size.toLong(), setupId.value)
            }
        }

    override suspend fun updateExplodedDiagram(toolId: String, ref: StoredObjectRef) =
        withContext(Dispatchers.IO) {
            q.updateToolExplodedDiagram(
                rootId = ref.storageRootId.value,
                logicalPath = ref.logicalRelativePath.value,
                objectKey = ref.physicalObjectKey.value,
                sha256 = ref.sha256.value,
                byteSize = ref.byteSize,
                toolId = toolId,
            )
        }
}

class SqliteSparePartsRepository(private val db: OfficinaDatabase) : SparePartsRepositoryPort {
    private val q = db.officinaQueries

    override suspend fun listByTool(toolId: String, page: PageRequest): PagedResult<SparePartItem> =
        withContext(Dispatchers.IO) {
            val offset = decodeOffset(page.cursor)
            val total = q.countSparePartsByTool(toolId).executeAsOne().toInt()
            val rows = q.selectSparePartsByToolPage(toolId, page.pageSize.toLong(), offset.toLong()).executeAsList()
            val mapped = rows.map { row ->
                SparePartItem(
                    id = row.id,
                    toolId = row.tool_id,
                    explodedPosition = row.exploded_position.toInt(),
                    partCode = row.part_code,
                    description = row.description,
                    category = row.category,
                    unitCostEur = row.unit_cost_eur,
                    requiredPerTool = row.required_per_tool.toInt(),
                    availableQuantity = row.available_quantity.toInt(),
                    minStock = row.min_stock.toInt(),
                )
            }
            buildPagedResult(mapped, total, offset, page.pageSize)
        }

    override suspend fun saveSparePart(part: SparePartItem): SparePartItem = withContext(Dispatchers.IO) {
        q.upsertSparePart(
            id = part.id,
            tool_id = part.toolId,
            exploded_position = part.explodedPosition.toLong(),
            part_code = part.partCode,
            description = part.description,
            category = part.category,
            unit_cost_eur = part.unitCostEur,
            required_per_tool = part.requiredPerTool.toLong(),
            available_quantity = part.availableQuantity.toLong(),
            min_stock = part.minStock.toLong(),
        )
        q.updateToolLowStockCount(part.toolId)
        part
    }

    override suspend fun deleteSparePart(partId: String, toolId: String) = withContext(Dispatchers.IO) {
        q.deleteSparePartById(partId)
        q.updateToolLowStockCount(toolId)
    }

    override suspend fun updateQuantity(partId: String, newAvailableQuantity: Int): SparePartItem? =
        withContext(Dispatchers.IO) {
            q.updateSparePartQty(newAvailableQuantity.toLong(), partId)
            val row = q.selectSparePartById(partId).executeAsOneOrNull() ?: return@withContext null
            q.updateToolLowStockCount(row.tool_id)
            SparePartItem(
                id = row.id,
                toolId = row.tool_id,
                explodedPosition = row.exploded_position.toInt(),
                partCode = row.part_code,
                description = row.description,
                category = row.category,
                unitCostEur = row.unit_cost_eur,
                requiredPerTool = row.required_per_tool.toInt(),
                availableQuantity = row.available_quantity.toInt(),
                minStock = row.min_stock.toInt(),
            )
        }
}

class SqliteLicenseRepository(private val db: OfficinaDatabase) : LicenseRepositoryPort {
    private val q = db.officinaQueries
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun getCertificate(): LicenseCertificate = withContext(Dispatchers.IO) {
        val row = q.selectCertificate().executeAsOneOrNull()
        if (row == null) {
            val defaultTrial = createDefaultTrialCertificate()
            saveCertificateInternal(defaultTrial, System.currentTimeMillis())
            return@withContext defaultTrial
        }
        val actualMachines = q.countMachinesFiltered("", "", 1L, "").executeAsOne().toInt()
        LicenseCertificate(
            productKey = row.product_key,
            status = LicenseStatus.valueOf(row.status),
            planName = row.plan_name,
            signatureAlgorithm = row.signature_algorithm,
            signatureVerified = row.signature_verified != 0L,
            antiRollbackClockOk = row.anti_rollback_clock_ok != 0L,
            expiresAtLabel = row.expires_at_label,
            assignedMachines = if (row.status == LicenseStatus.TRIAL.name) actualMachines else row.assigned_machines.toInt(),
            maxMachines = row.max_machines.toInt(),
            requestCode = row.request_code,
            fullRequestCode = row.full_request_code,
            modules = json.decodeFromString(row.modules_json),
            lastSyncedLabel = row.last_synced_label,
        )
    }

    override suspend fun saveCertificate(certificate: LicenseCertificate) = withContext(Dispatchers.IO) {
        val existingLast = q.selectCertificate().executeAsOneOrNull()?.last_verified_epoch_ms ?: System.currentTimeMillis()
        saveCertificateInternal(certificate, existingLast)
    }

    private fun saveCertificateInternal(certificate: LicenseCertificate, lastVerifiedEpochMs: Long) {
        q.upsertCertificate(
            product_key = certificate.productKey,
            status = certificate.status.name,
            plan_name = certificate.planName,
            signature_algorithm = certificate.signatureAlgorithm,
            signature_verified = if (certificate.signatureVerified) 1L else 0L,
            anti_rollback_clock_ok = if (certificate.antiRollbackClockOk) 1L else 0L,
            expires_at_label = certificate.expiresAtLabel,
            assigned_machines = certificate.assignedMachines.toLong(),
            max_machines = certificate.maxMachines.toLong(),
            request_code = certificate.requestCode,
            full_request_code = certificate.fullRequestCode,
            modules_json = json.encodeToString(certificate.modules),
            last_synced_label = certificate.lastSyncedLabel,
            last_verified_epoch_ms = lastVerifiedEpochMs,
        )
    }

    private fun createDefaultTrialCertificate(): LicenseCertificate {
        val now = java.time.Instant.now()
        val expires = now.plusSeconds(30L * 24 * 3600)
        val dateFmt = java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy").withZone(java.time.ZoneId.systemDefault())
        val dateTimeFmt = java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(java.time.ZoneId.systemDefault())
        val actualMachines = q.countMachinesFiltered("", "", 1L, "").executeAsOne().toInt()
        return LicenseCertificate(
            productKey = "TRIAL-30GG-AVVIO",
            status = LicenseStatus.TRIAL,
            planName = "Trial Valutazione Officina (30 Giorni)",
            signatureAlgorithm = "Ed25519 • Trial Locale",
            signatureVerified = true,
            antiRollbackClockOk = true,
            expiresAtLabel = dateFmt.format(expires),
            assignedMachines = actualMachines,
            maxMachines = 3,
            requestCode = "REQ-LOCAL",
            fullRequestCode = "REQ-LOCAL-INIT",
            modules = listOf(
                ModuleEntitlement("kernel-dnc", "Kernel DNC, Piazzamenti & Attrezzi", true),
                ModuleEntitlement("mod-spare-parts", "mod-spare-parts (Esploso & Ricambi)", true),
                ModuleEntitlement("mod-customers", "mod-customers (Clienti & Analisi Domanda)", true),
                ModuleEntitlement("mod-gcode-diff", "mod-gcode-diff (Storico & Diff G-Code)", true),
                ModuleEntitlement("mod-barcode", "mod-barcode", false),
                ModuleEntitlement("mod-erp-bridge", "mod-erp-bridge (Non incluso nel piano)", false),
            ),
            lastSyncedLabel = "Attivazione Trial ${dateTimeFmt.format(now)}",
        )
    }

    override suspend fun listDeviceLeases(page: PageRequest): PagedResult<ConnectedDeviceLease> =
        withContext(Dispatchers.IO) {
            val offset = decodeOffset(page.cursor)
            val total = q.countDeviceLeases().executeAsOne().toInt()
            val rows = q.selectDeviceLeasesPage(page.pageSize.toLong(), offset.toLong()).executeAsList()
            val mapped = rows.map { row ->
                ConnectedDeviceLease(
                    stationId = row.station_id,
                    machineId = MachineId(row.machine_id),
                    machineLabel = row.machine_label,
                    lanIp = row.lan_ip,
                    syncStatus = DeviceSyncStatus.valueOf(row.sync_status),
                    leaseExpiresLabel = row.lease_expires_label,
                    remainingDays = row.remaining_days.toInt(),
                )
            }
            buildPagedResult(mapped, total, offset, page.pageSize)
        }

    override suspend fun renewLease(stationId: String, additionalDays: Int): ConnectedDeviceLease? =
        withContext(Dispatchers.IO) {
            val row = q.selectDeviceLeaseById(stationId).executeAsOneOrNull() ?: return@withContext null
            val nextDays = (row.remaining_days.toInt() + additionalDays).coerceAtMost(30)
            val updated = ConnectedDeviceLease(
                stationId = row.station_id,
                machineId = MachineId(row.machine_id),
                machineLabel = row.machine_label,
                lanIp = row.lan_ip,
                syncStatus = DeviceSyncStatus.ONLINE_LAN,
                leaseExpiresLabel = "08/01/2027 — ${nextDays}g rimanenti",
                remainingDays = nextDays,
            )
            q.upsertDeviceLease(
                updated.stationId,
                updated.machineId.value,
                updated.machineLabel,
                updated.lanIp,
                updated.syncStatus.name,
                updated.leaseExpiresLabel,
                updated.remainingDays.toLong(),
            )
            updated
        }

    override suspend fun revokeSeat(stationId: String): ConnectedDeviceLease? =
        withContext(Dispatchers.IO) {
            val row = q.selectDeviceLeaseById(stationId).executeAsOneOrNull() ?: return@withContext null
            val updated = ConnectedDeviceLease(
                stationId = row.station_id,
                machineId = MachineId(row.machine_id),
                machineLabel = row.machine_label,
                lanIp = row.lan_ip,
                syncStatus = DeviceSyncStatus.REVOKED,
                leaseExpiresLabel = "Revocato",
                remainingDays = 0,
            )
            q.upsertDeviceLease(
                updated.stationId,
                updated.machineId.value,
                updated.machineLabel,
                updated.lanIp,
                updated.syncStatus.name,
                updated.leaseExpiresLabel,
                0L,
            )
            updated
        }

    override suspend fun getLastVerifiedEpochMs(): Long = withContext(Dispatchers.IO) {
        q.selectCertificate().executeAsOneOrNull()?.last_verified_epoch_ms ?: 0L
    }

    override suspend fun updateLastVerifiedEpochMs(epochMs: Long) = withContext(Dispatchers.IO) {
        q.updateLastVerifiedEpoch(epochMs)
    }
}

class SqliteCustomerRepository(private val db: OfficinaDatabase) : CustomerRepositoryPort {
    private val q = db.officinaQueries

    override suspend fun listCustomers(page: PageRequest, filter: CustomerFilter): PagedResult<Customer> =
        withContext(Dispatchers.IO) {
            val offset = decodeOffset(page.cursor)
            val typeStr = filter.type?.name ?: ""
            val total = q.countCustomersFiltered(filter.query, typeStr).executeAsOne().toInt()
            val rows = q.selectCustomersPage(
                query = filter.query,
                type = typeStr,
                limit = page.pageSize.toLong(),
                offset = offset.toLong(),
            ).executeAsList()
            val items = rows.map { row ->
                Customer(
                    id = row.id,
                    name = row.name,
                    location = row.location,
                    vatNumber = row.vat_number,
                    type = CustomerType.valueOf(row.type),
                    requestedProductCount = row.requested_product_count.toInt(),
                )
            }
            buildPagedResult(items, total, offset, page.pageSize)
        }

    override suspend fun saveCustomer(customer: Customer): Customer = withContext(Dispatchers.IO) {
        q.upsertCustomer(
            id = customer.id,
            name = customer.name,
            location = customer.location,
            vat_number = customer.vatNumber,
            type = customer.type.name,
        )
        customer
    }

    override suspend fun listRequestsForProduct(
        productCode: ProductCode,
        page: PageRequest,
    ): PagedResult<ProductCustomerRequest> = withContext(Dispatchers.IO) {
        val offset = decodeOffset(page.cursor)
        val total = q.countRequestsByProduct(productCode.value).executeAsOne().toInt()
        val rows = q.selectRequestsByProductPage(
            productCode = productCode.value,
            limit = page.pageSize.toLong(),
            offset = offset.toLong(),
        ).executeAsList()
        val items = rows.map { row ->
            ProductCustomerRequest(
                customerId = row.customer_id,
                customerName = row.customer_name,
                customerLocation = row.customer_location,
                customerType = CustomerType.valueOf(row.customer_type),
                productCode = ProductCode(row.product_code),
                agreedPriceEur = row.agreed_price_eur,
                customerPartCode = row.customer_part_code,
                notes = row.notes,
            )
        }
        buildPagedResult(items, total, offset, page.pageSize)
    }

    override suspend fun listProductDemandSummary(
        page: PageRequest,
        filter: DemandFilter,
    ): PagedResult<ProductDemandSummary> = withContext(Dispatchers.IO) {
        val offset = decodeOffset(page.cursor)
        val multi = if (filter.onlyMultiCustomer) 1L else 0L
        val internal = if (filter.onlyInternal) 1L else 0L
        val total = q.countProductDemandSummary(filter.query, multi, internal).executeAsOne().toInt()
        val rows = q.selectProductDemandSummaryPage(
            query = filter.query,
            onlyMultiCustomer = multi,
            onlyInternal = internal,
            limit = page.pageSize.toLong(),
            offset = offset.toLong(),
        ).executeAsList()
        val items = rows.map { row ->
            ProductDemandSummary(
                productCode = ProductCode(row.product_code),
                machineId = MachineId(row.machine_id),
                productDescription = row.product_description,
                customerCount = row.customer_count.toInt(),
                externalCustomerCount = row.external_customer_count.toInt(),
                hasInternalProduction = row.has_internal_production == 1L,
                customerNamesSummary = row.customer_names_summary,
            )
        }
        buildPagedResult(items, total, offset, page.pageSize)
    }

    override suspend fun saveProductRequest(
        customerId: String,
        productCode: ProductCode,
        agreedPriceEur: Double,
        customerPartCode: String,
        notes: String,
    ) = withContext(Dispatchers.IO) {
        q.upsertProductCustomerRequest(
            customer_id = customerId,
            product_code = productCode.value,
            agreed_price_eur = agreedPriceEur,
            customer_part_code = customerPartCode,
            notes = notes,
        )
    }

    override suspend fun removeProductRequest(customerId: String, productCode: ProductCode) =
        withContext(Dispatchers.IO) {
            q.deleteProductCustomerRequest(customerId, productCode.value)
        }
}
