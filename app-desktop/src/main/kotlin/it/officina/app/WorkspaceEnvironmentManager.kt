package it.officina.app

import it.officina.adapter.sqlite.DemoDataSeeder
import it.officina.adapter.sqlite.ManagedSqliteDatabase
import it.officina.desktopui.OfficinaAppPorts
import it.officina.kernel.api.model.DatabaseSnapshotInfo
import it.officina.kernel.api.model.WorkspaceEnvironmentMode
import it.officina.kernel.api.model.WorkshopProfile
import it.officina.kernel.api.ports.input.WorkspaceEnvironmentUseCases
import it.officina.kernel.cnc.TransferTrackingCncDecorator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import org.koin.core.KoinApplication
import org.koin.dsl.koinApplication
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

object AppDataDirectoryResolver {
    fun resolveDefaultRoot(): File {
        val overrideProp = System.getProperty("officina.data.dir")?.trim().orEmpty()
        if (overrideProp.isNotEmpty()) return File(overrideProp)

        val os = System.getProperty("os.name").orEmpty().lowercase()
        val userHome = System.getProperty("user.home").orEmpty()
        return when {
            os.contains("win") -> {
                val localAppData = System.getenv("LOCALAPPDATA")?.takeIf { it.isNotBlank() }
                if (localAppData != null) {
                    File(localAppData, "OfficinaPlatform")
                } else {
                    File(userHome, "AppData/Local/OfficinaPlatform")
                }
            }
            os.contains("mac") -> File(userHome, "Library/Application Support/OfficinaPlatform")
            else -> {
                val xdg = System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotBlank() }
                if (xdg != null) File(xdg, "officina-platform") else File(userHome, ".local/share/officina-platform")
            }
        }
    }
}

/**
 * Lightweight stub used when `embryoAppModule(dataDir)` is invoked directly in unit/integration tests.
 */
class StandaloneWorkspaceEnvironmentStub(
    dataDir: File,
    initialMode: WorkspaceEnvironmentMode = WorkspaceEnvironmentMode.DEMO_SHOWROOM,
    private val trackerProvider: () -> TransferTrackingCncDecorator? = { null },
) : WorkspaceEnvironmentUseCases {

    private val _profile = MutableStateFlow(
        WorkshopProfile(
            companyName = if (initialMode == WorkspaceEnvironmentMode.DEMO_SHOWROOM) {
                "Officina Meccanica Demo"
            } else {
                "Officina CNC"
            },
            onboardingCompleted = true,
            activeMode = initialMode,
            workspacePathLabel = dataDir.absolutePath,
        ),
    )
    override val profileFlow: StateFlow<WorkshopProfile> = _profile.asStateFlow()

    override val activeCncTransfersFlow: StateFlow<Int>
        get() = trackerProvider()?.activeTransfers ?: MutableStateFlow(0)

    override suspend fun completeOnboarding(
        companyName: String,
        targetMode: WorkspaceEnvironmentMode,
    ): WorkshopProfile {
        val next = _profile.value.copy(
            companyName = companyName.trim().ifBlank { "Officina CNC" },
            onboardingCompleted = true,
            activeMode = targetMode,
        )
        _profile.value = next
        return next
    }

    override suspend fun updateCompanyName(companyName: String): WorkshopProfile {
        val next = _profile.value.copy(companyName = companyName.trim().ifBlank { _profile.value.companyName })
        _profile.value = next
        return next
    }

    override suspend fun switchMode(targetMode: WorkspaceEnvironmentMode): WorkshopProfile {
        val next = _profile.value.copy(activeMode = targetMode)
        _profile.value = next
        return next
    }

    override suspend fun resetDemoShowroom(): WorkshopProfile = _profile.value
}

/**
 * Production Phase 1 Workspace Manager:
 * - Isolates the customer's real workshop archive (`workspace/officina_workspace.db` + `workspace/vault_cas`)
 *   from the pre-seeded Showroom Demo (`demo/officina_demo.db` + `demo/vault_cas`).
 * - Persists `workspace_settings.json` atomically via `.tmp` + `ATOMIC_MOVE`.
 * - Hot-swaps the active Koin container without restarting the desktop application.
 */
class WorkspaceSessionManager(
    private val rootDir: File,
) : WorkspaceEnvironmentUseCases, AutoCloseable {

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
    }
    private val settingsFile = File(rootDir, "workspace_settings.json")
    private val mutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val workspaceDir: File = File(rootDir, "workspace")
    val demoDir: File = File(rootDir, "demo")
    private val snapshotsDir: File = File(workspaceDir, "snapshots")
    private val snapshotDateFmt = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss").withZone(ZoneId.systemDefault())
    private val snapshotFileFmt = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss_SSS").withZone(ZoneId.systemDefault())

    private val _profileFlow: MutableStateFlow<WorkshopProfile>
    override val profileFlow: StateFlow<WorkshopProfile>

    private val _activeTransfers = MutableStateFlow(0)
    override val activeCncTransfersFlow: StateFlow<Int> = _activeTransfers.asStateFlow()

    private val _sessionGeneration = MutableStateFlow(0)
    val sessionGenerationFlow: StateFlow<Int> = _sessionGeneration.asStateFlow()

    private var activeKoin: KoinApplication? = null
    private var transferForwardJob: Job? = null

    private val _activePortsFlow: MutableStateFlow<OfficinaAppPorts>
    val activePortsFlow: StateFlow<OfficinaAppPorts>

    init {
        rootDir.mkdirs()
        workspaceDir.mkdirs()
        snapshotsDir.mkdirs()
        demoDir.mkdirs()

        val prodDbFile = File(workspaceDir, "officina_workspace.db")
        if (prodDbFile.isFile && prodDbFile.length() > 0L) {
            runCatching { createStartupSnapshotIfHealthy(prodDbFile) }
        }

        val loaded = loadProfileOrNull() ?: WorkshopProfile(
            companyName = "",
            onboardingCompleted = false,
            activeMode = WorkspaceEnvironmentMode.PRODUCTION_WORKSPACE,
            workspacePathLabel = workspaceDir.absolutePath,
        )
        val normalized = loaded.copy(workspacePathLabel = dirFor(loaded.activeMode).absolutePath)
        _profileFlow = MutableStateFlow(normalized)
        profileFlow = _profileFlow.asStateFlow()

        val initialPorts = bootEnvironmentSync(normalized.activeMode)
        _activePortsFlow = MutableStateFlow(initialPorts)
        activePortsFlow = _activePortsFlow.asStateFlow()
    }

    private fun dirFor(mode: WorkspaceEnvironmentMode): File = when (mode) {
        WorkspaceEnvironmentMode.PRODUCTION_WORKSPACE -> workspaceDir
        WorkspaceEnvironmentMode.DEMO_SHOWROOM -> demoDir
    }

    private fun bootEnvironmentSync(mode: WorkspaceEnvironmentMode): OfficinaAppPorts {
        val targetDir = dirFor(mode).apply { mkdirs() }
        val nextKoin = koinApplication {
            modules(
                embryoAppModule(
                    dataDir = targetDir,
                    mode = mode,
                    workspaceController = this@WorkspaceSessionManager,
                ),
            )
        }
        if (mode == WorkspaceEnvironmentMode.DEMO_SHOWROOM) {
            val seeder: DemoDataSeeder = nextKoin.koin.get()
            kotlinx.coroutines.runBlocking {
                seeder.seedIfEmpty()
            }
        }

        val tracker: TransferTrackingCncDecorator = nextKoin.koin.get()
        transferForwardJob?.cancel()
        transferForwardJob = scope.launch {
            tracker.activeTransfers.collect { count ->
                _activeTransfers.value = count
            }
        }

        val previous = activeKoin
        activeKoin = nextKoin
        previous?.close()

        return nextKoin.koin.get()
    }

    override suspend fun completeOnboarding(
        companyName: String,
        targetMode: WorkspaceEnvironmentMode,
    ): WorkshopProfile = mutex.withLock {
        val resolvedName = companyName.trim().ifBlank {
            if (targetMode == WorkspaceEnvironmentMode.DEMO_SHOWROOM) "Officina Demo Showroom" else "La Mia Officina CNC"
        }
        val previousMode = _profileFlow.value.activeMode
        val updated = WorkshopProfile(
            companyName = resolvedName,
            onboardingCompleted = true,
            activeMode = targetMode,
            workspacePathLabel = dirFor(targetMode).absolutePath,
        )
        persistProfileAtomically(updated)
        _profileFlow.value = updated
        if (previousMode != targetMode) {
            val ports = withContext(Dispatchers.IO) { bootEnvironmentSync(targetMode) }
            _activePortsFlow.value = ports
            _sessionGeneration.value += 1
        }
        updated
    }

    override suspend fun updateCompanyName(companyName: String): WorkshopProfile = mutex.withLock {
        val clean = companyName.trim().ifBlank { _profileFlow.value.companyName.ifBlank { "La Mia Officina CNC" } }
        val updated = _profileFlow.value.copy(companyName = clean)
        persistProfileAtomically(updated)
        _profileFlow.value = updated
        updated
    }

    override suspend fun switchMode(targetMode: WorkspaceEnvironmentMode): WorkshopProfile = mutex.withLock {
        val current = _profileFlow.value
        val updated = current.copy(
            activeMode = targetMode,
            workspacePathLabel = dirFor(targetMode).absolutePath,
        )
        persistProfileAtomically(updated)
        _profileFlow.value = updated
        if (current.activeMode != targetMode) {
            val ports = withContext(Dispatchers.IO) { bootEnvironmentSync(targetMode) }
            _activePortsFlow.value = ports
            _sessionGeneration.value += 1
        }
        updated
    }

    override suspend fun resetDemoShowroom(): WorkshopProfile = mutex.withLock {
        withContext(Dispatchers.IO) {
            if (_profileFlow.value.activeMode == WorkspaceEnvironmentMode.DEMO_SHOWROOM) {
                activeKoin?.close()
                activeKoin = null
            }
            demoDir.deleteRecursively()
            demoDir.mkdirs()

            val updated = _profileFlow.value.copy(
                activeMode = WorkspaceEnvironmentMode.DEMO_SHOWROOM,
                workspacePathLabel = demoDir.absolutePath,
            )
            persistProfileAtomically(updated)
            _profileFlow.value = updated

            val ports = bootEnvironmentSync(WorkspaceEnvironmentMode.DEMO_SHOWROOM)
            _activePortsFlow.value = ports
            _sessionGeneration.value += 1
            updated
        }
    }

    override suspend fun createDatabaseSnapshot(reasonLabel: String): DatabaseSnapshotInfo? = mutex.withLock {
        withContext(Dispatchers.IO) {
            snapshotsDir.mkdirs()
            val safeReason = reasonLabel.trim()
                .replace(Regex("[^A-Za-z0-9_-]+"), "_")
                .trim('_')
                .ifEmpty { "Manuale" }
            val nowMs = System.currentTimeMillis()
            val fileName = "snapshot_${snapshotFileFmt.format(Instant.ofEpochMilli(nowMs))}__$safeReason.db"
            val outFile = File(snapshotsDir, fileName)

            if (_profileFlow.value.activeMode == WorkspaceEnvironmentMode.PRODUCTION_WORKSPACE && activeKoin != null) {
                val managed: ManagedSqliteDatabase = activeKoin!!.koin.get()
                managed.snapshotInto(outFile.absolutePath)
            } else {
                val prodDb = File(workspaceDir, "officina_workspace.db")
                if (!prodDb.isFile || prodDb.length() == 0L) return@withContext null
                val tempDb = SqliteSnapshotExporter.vacuumCopy(prodDb, outFile)
                if (!tempDb) return@withContext null
            }

            pruneSnapshotsRetention(maxKeep = 10)
            if (!outFile.isFile) null else toSnapshotInfo(outFile)
        }
    }

    override suspend fun listDatabaseSnapshots(): List<DatabaseSnapshotInfo> = withContext(Dispatchers.IO) {
        if (!snapshotsDir.isDirectory) return@withContext emptyList()
        snapshotsDir.listFiles { f -> f.isFile && f.name.startsWith("snapshot_") && f.name.endsWith(".db") }
            ?.sortedByDescending { it.lastModified() }
            ?.map { toSnapshotInfo(it) }
            .orEmpty()
    }

    override suspend fun restoreDatabaseSnapshot(snapshotId: String): Boolean = mutex.withLock {
        withContext(Dispatchers.IO) {
            val targetSnap = File(snapshotsDir, snapshotId)
            if (!targetSnap.isFile || targetSnap.parentFile?.canonicalPath != snapshotsDir.canonicalPath) {
                return@withContext false
            }

            // 1. Safety pre-restore snapshot if current production DB is active
            if (_profileFlow.value.activeMode == WorkspaceEnvironmentMode.PRODUCTION_WORKSPACE && activeKoin != null) {
                runCatching {
                    val preFile = File(
                        snapshotsDir,
                        "snapshot_${snapshotFileFmt.format(Instant.now())}__Pre_Ripristino.db",
                    )
                    activeKoin!!.koin.get<ManagedSqliteDatabase>().snapshotInto(preFile.absolutePath)
                }
                activeKoin?.close()
                activeKoin = null
            }

            // 2. Replace officina_workspace.db atomically and clear stale WAL/SHM sidecars
            val prodDb = File(workspaceDir, "officina_workspace.db")
            File(workspaceDir, "officina_workspace.db-wal").delete()
            File(workspaceDir, "officina_workspace.db-shm").delete()

            val tmp = File(workspaceDir, "officina_workspace.db.restore.tmp")
            Files.copy(targetSnap.toPath(), tmp.toPath(), StandardCopyOption.REPLACE_EXISTING)
            runCatching {
                Files.move(tmp.toPath(), prodDb.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            }.getOrElse {
                Files.move(tmp.toPath(), prodDb.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }

            // 3. Ensure active environment is PRODUCTION_WORKSPACE and reboot Koin
            val updated = _profileFlow.value.copy(
                activeMode = WorkspaceEnvironmentMode.PRODUCTION_WORKSPACE,
                workspacePathLabel = workspaceDir.absolutePath,
            )
            persistProfileAtomically(updated)
            _profileFlow.value = updated

            val ports = bootEnvironmentSync(WorkspaceEnvironmentMode.PRODUCTION_WORKSPACE)
            _activePortsFlow.value = ports
            _sessionGeneration.value += 1
            pruneSnapshotsRetention(maxKeep = 10)
            true
        }
    }

    private fun createStartupSnapshotIfHealthy(prodDbFile: File) {
        snapshotsDir.mkdirs()
        val outFile = File(
            snapshotsDir,
            "snapshot_${snapshotFileFmt.format(Instant.now())}__Avvio_Automatico.db",
        )
        if (SqliteSnapshotExporter.vacuumCopy(prodDbFile, outFile)) {
            pruneSnapshotsRetention(maxKeep = 10)
        }
    }

    private fun pruneSnapshotsRetention(maxKeep: Int) {
        val all = snapshotsDir.listFiles { f -> f.isFile && f.name.startsWith("snapshot_") && f.name.endsWith(".db") }
            ?.sortedByDescending { it.lastModified() }
            .orEmpty()
        all.drop(maxKeep).forEach { runCatching { it.delete() } }
    }

    private fun toSnapshotInfo(file: File): DatabaseSnapshotInfo {
        val reason = file.name.removeSuffix(".db").substringAfter("__", "Automatico").replace('_', ' ')
        return DatabaseSnapshotInfo(
            snapshotId = file.name,
            label = reason,
            createdAtLabel = snapshotDateFmt.format(Instant.ofEpochMilli(file.lastModified())),
            byteSize = file.length(),
            filePath = file.absolutePath,
        )
    }

    private fun loadProfileOrNull(): WorkshopProfile? = runCatching {
        if (!settingsFile.isFile) return null
        json.decodeFromString(WorkshopProfile.serializer(), settingsFile.readText(Charsets.UTF_8))
    }.getOrNull()

    private fun persistProfileAtomically(profile: WorkshopProfile) {
        rootDir.mkdirs()
        val tmp = File(rootDir, "workspace_settings.json.tmp")
        tmp.writeText(json.encodeToString(WorkshopProfile.serializer(), profile), Charsets.UTF_8)
        runCatching {
            Files.move(tmp.toPath(), settingsFile.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        }.getOrElse {
            Files.move(tmp.toPath(), settingsFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    override fun close() {
        transferForwardJob?.cancel()
        scope.cancel()
        activeKoin?.close()
        activeKoin = null
    }
}

private object SqliteSnapshotExporter {
    fun vacuumCopy(sourceDbFile: File, targetFile: File): Boolean = runCatching {
        if (!sourceDbFile.isFile || sourceDbFile.length() == 0L) return false
        it.officina.adapter.sqlite.SqliteDatabaseFactory.createManaged(sourceDbFile.absolutePath).use { managed ->
            managed.snapshotInto(targetFile.absolutePath)
        }
        targetFile.isFile && targetFile.length() > 0L
    }.getOrDefault(false)
}
