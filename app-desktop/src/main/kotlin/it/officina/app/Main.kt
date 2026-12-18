package it.officina.app

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import it.officina.adapter.licensing.Ed25519LicenseVerifierAdapter
import it.officina.adapter.licensing.HttpLicenseGatewayAdapter
import it.officina.adapter.licensing.OsHardwareFingerprintAdapter
import it.officina.adapter.licensing.SystemClockAdapter
import it.officina.adapter.sqlite.*
import it.officina.adapter.vault.FilesystemArchiveExportTargetAdapter
import it.officina.adapter.vault.LocalCasVaultAdapter
import it.officina.adapter.vault.PdfProductSheetAdapter
import it.officina.desktopui.OfficinaApp
import it.officina.desktopui.OfficinaAppPorts
import it.officina.kernel.api.events.KernelEventBus
import it.officina.kernel.api.model.RuntimeCapabilities
import it.officina.kernel.api.model.WorkspaceEnvironmentMode
import it.officina.kernel.api.ports.input.*
import it.officina.kernel.api.ports.output.*
import it.officina.kernel.cnc.FtpCncTransport
import it.officina.kernel.cnc.GcodeSanitizerCncDecorator
import it.officina.kernel.cnc.LocalCncDiscoveryAdapter
import it.officina.kernel.cnc.MockDemoCncTransport
import it.officina.kernel.cnc.RoutingCncTransport
import it.officina.kernel.cnc.SerialRs232CncTransport
import it.officina.kernel.cnc.Sha256GuardCncDecorator
import it.officina.kernel.cnc.TcpSocketCncTransport
import it.officina.kernel.cnc.TransferTrackingCncDecorator
import it.officina.kernel.cnc.UnreachableEndpointCncTransport
import it.officina.kernel.cnc.WatchfolderCncTransport
import it.officina.kernel.domain.licensing.LicenseService
import it.officina.kernel.domain.production.ArchiveExportService
import it.officina.kernel.domain.production.AssetStreamService
import it.officina.kernel.domain.production.CncDiscoveryService
import it.officina.kernel.domain.production.MachineService
import it.officina.kernel.domain.production.ProductPdfExportService
import it.officina.kernel.domain.production.ProductService
import it.officina.kernel.domain.production.SetupService
import it.officina.mod.customers.CustomerRepositoryPort
import it.officina.mod.customers.CustomerService
import it.officina.mod.customers.CustomerUseCases
import it.officina.mod.spareparts.SparePartsRepositoryPort
import it.officina.mod.spareparts.SparePartsService
import it.officina.mod.spareparts.SparePartsUseCases
import it.officina.mod.tooling.ToolingRepositoryPort
import it.officina.mod.tooling.ToolingService
import it.officina.mod.tooling.ToolingUseCases
import org.koin.dsl.module
import org.koin.dsl.onClose
import java.io.File

/**
 * Phase 1 Standalone Composition Root (`app-desktop`).
 * Connects Hexagonal Core + Lego Modules to Local SQLite, Local CAS Vault, Offline Ed25519,
 * and CNC Transports via Koin DI (`RuntimeCapabilities.STANDALONE_LOCAL`).
 */
internal fun embryoAppModule(
    dataDir: File,
    mode: WorkspaceEnvironmentMode = WorkspaceEnvironmentMode.DEMO_SHOWROOM,
    workspaceController: WorkspaceEnvironmentUseCases? = null,
) = module {
    single { RuntimeCapabilities.STANDALONE_LOCAL }
    single { KernelEventBus() }
    single<ClockPort> { SystemClockAdapter() }
    single<LicenseVerifierPort> { Ed25519LicenseVerifierAdapter() }
    single<HardwareFingerprintPort> { OsHardwareFingerprintAdapter() }
    single<LicenseGatewayPort> { HttpLicenseGatewayAdapter() }

    val dbFileName = if (mode == WorkspaceEnvironmentMode.DEMO_SHOWROOM) {
        "officina_demo.db"
    } else {
        "officina_workspace.db"
    }

    // Driven Adapters
    single { SqliteDatabaseFactory.createManaged(File(dataDir, dbFileName).absolutePath) } onClose { it?.close() }
    single { get<ManagedSqliteDatabase>().database }
    single<VaultStoragePort> { LocalCasVaultAdapter(File(dataDir, "vault_cas").absolutePath) }
    single<ArchiveExportTargetPort> { FilesystemArchiveExportTargetAdapter() }
    single<ProductPdfRendererPort> { PdfProductSheetAdapter() }
    single<CncDiscoveryPort> { LocalCncDiscoveryAdapter() }
    single {
        val machineRepo: MachineRepositoryPort = get()
        val resolver: suspend (it.officina.kernel.api.model.MachineId) -> it.officina.kernel.api.model.Machine? = { id ->
            machineRepo.getById(id)
        }
        TransferTrackingCncDecorator(
            Sha256GuardCncDecorator(
                GcodeSanitizerCncDecorator(
                    RoutingCncTransport(
                        resolveMachine = resolver,
                        transports = listOf(
                            WatchfolderCncTransport(resolver),
                            FtpCncTransport(resolver),
                            TcpSocketCncTransport(resolver),
                            SerialRs232CncTransport(resolver),
                        ),
                        fallback = if (mode == WorkspaceEnvironmentMode.DEMO_SHOWROOM) {
                            MockDemoCncTransport()
                        } else {
                            UnreachableEndpointCncTransport(resolver)
                        },
                    ),
                ),
            ),
        )
    }
    single<CncTransportPort> { get<TransferTrackingCncDecorator>() }

    single<MachineRepositoryPort> { SqliteMachineRepository(get()) }
    single<ProductRepositoryPort> { SqliteProductRepository(get()) }
    single<SetupRepositoryPort> { SqliteSetupRepository(get()) }
    single<LicenseRepositoryPort> { SqliteLicenseRepository(get()) }
    single<ToolingRepositoryPort> { SqliteToolingRepository(get()) }
    single<SparePartsRepositoryPort> { SqliteSparePartsRepository(get()) }
    single<CustomerRepositoryPort> { SqliteCustomerRepository(get()) }

    // Hexagonal Domain Use Cases
    single<LicenseUseCases> {
        LicenseService(
            licenseRepository = get(),
            verifier = get(),
            clock = get(),
            fingerprint = get(),
            gateway = get(),
            allowDemoPresets = mode == WorkspaceEnvironmentMode.DEMO_SHOWROOM,
        )
    }
    single<MachineUseCases> { MachineService(get(), get(), get()) }
    single<ProductUseCases> { ProductService(get(), get(), get()) }
    single<SetupUseCases> { SetupService(get(), get(), get(), get(), get(), licenseUseCases = get()) }
    single<AssetStreamUseCases> { AssetStreamService(get()) }
    single<ArchiveExportUseCases> { ArchiveExportService(get(), get(), get(), get(), get(), get()) }
    single<ProductPdfExportUseCases> { ProductPdfExportService(get(), get(), get(), get(), get()) }
    single<ImagePickerUseCase> { AwtImagePickerAdapter() }
    single<DirectoryPickerUseCase> { AwtDirectoryPickerAdapter() }
    single<FileDialogUseCase> { AwtFileDialogAdapter() }
    single<SystemClipboardUseCase> { AwtClipboardAdapter() }
    single<SystemFolderOpenerUseCase> { DesktopFolderOpenerAdapter() }
    single<CncDiscoveryUseCase> { CncDiscoveryService(get()) }
    single<WorkspaceEnvironmentUseCases> {
        workspaceController ?: StandaloneWorkspaceEnvironmentStub(
            dataDir = dataDir,
            initialMode = mode,
            trackerProvider = { runCatching { get<TransferTrackingCncDecorator>() }.getOrNull() },
        )
    }

    // Lego Module Use Cases (enforcing active license entitlements without deleting SQLite data)
    single<ToolingUseCases> { ToolingService(get()) }
    single<SparePartsUseCases> {
        val license: LicenseUseCases = get()
        SparePartsService(get(), get(), get()) {
            license.getCertificate().modules.any { it.moduleId == "mod-spare-parts" && it.enabled }
        }
    }
    single<CustomerUseCases> {
        val license: LicenseUseCases = get()
        CustomerService(get()) {
            license.getCertificate().modules.any { it.moduleId == "mod-customers" && it.enabled }
        }
    }

    single {
        DemoDataSeeder(
            db = get(),
            vault = get(),
            resourceLoader = { path -> Thread.currentThread().contextClassLoader.getResourceAsStream(path) },
        )
    }

    single {
        OfficinaAppPorts(
            runtimeCapabilities = get(),
            workspaceUseCases = get(),
            machineUseCases = get(),
            productUseCases = get(),
            setupUseCases = get(),
            licenseUseCases = get(),
            assetStreamUseCases = get(),
            imagePickerUseCase = get(),
            pdfExportUseCases = get(),
            archiveExportUseCases = get(),
            directoryPickerUseCase = get(),
            fileDialogUseCase = get(),
            clipboardUseCase = get(),
            systemFolderOpenerUseCase = get(),
            cncDiscoveryUseCase = get(),
            toolingUseCases = get(),
            sparePartsUseCases = get(),
            customerUseCases = get(),
        )
    }
}

fun main() {
    val rootDataDir = AppDataDirectoryResolver.resolveDefaultRoot()
    val sessionManager = WorkspaceSessionManager(rootDataDir)

    application {
        val profile by sessionManager.profileFlow.collectAsState()
        val activePorts by sessionManager.activePortsFlow.collectAsState()
        val sessionGeneration by sessionManager.sessionGenerationFlow.collectAsState()

        val windowTitle = when (profile.activeMode) {
            WorkspaceEnvironmentMode.DEMO_SHOWROOM ->
                "Officina CNC Platform — Showroom Demo (Archivio Dimostrativo Isolato)"
            WorkspaceEnvironmentMode.PRODUCTION_WORKSPACE -> {
                val company = profile.companyName.ifBlank { "Archivio Officina" }
                "Officina CNC Platform — $company"
            }
        }

        val windowState = rememberWindowState(size = DpSize(1440.dp, 900.dp))
        Window(
            onCloseRequest = {
                sessionManager.close()
                exitApplication()
            },
            state = windowState,
            title = windowTitle,
        ) {
            key(sessionGeneration) {
                OfficinaApp(ports = activePorts)
            }
        }
    }
}
