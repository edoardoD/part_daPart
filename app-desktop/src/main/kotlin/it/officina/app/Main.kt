package it.officina.app

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import it.officina.adapter.licensing.Ed25519LicenseVerifierAdapter
import it.officina.adapter.licensing.SystemClockAdapter
import it.officina.adapter.sqlite.*
import it.officina.adapter.vault.LocalCasVaultAdapter
import it.officina.desktopui.OfficinaApp
import it.officina.desktopui.OfficinaAppPorts
import it.officina.kernel.api.events.KernelEventBus
import it.officina.kernel.api.model.RuntimeCapabilities
import it.officina.kernel.api.ports.input.*
import it.officina.kernel.api.ports.output.*
import it.officina.kernel.cnc.GcodeSanitizerCncDecorator
import it.officina.kernel.cnc.MockDemoCncTransport
import it.officina.kernel.cnc.Sha256GuardCncDecorator
import it.officina.kernel.domain.licensing.LicenseService
import it.officina.kernel.domain.production.AssetStreamService
import it.officina.kernel.domain.production.MachineService
import it.officina.kernel.domain.production.ProductService
import it.officina.kernel.domain.production.SetupService
import it.officina.mod.spareparts.SparePartsRepositoryPort
import it.officina.mod.spareparts.SparePartsService
import it.officina.mod.spareparts.SparePartsUseCases
import it.officina.mod.tooling.ToolingRepositoryPort
import it.officina.mod.tooling.ToolingService
import it.officina.mod.tooling.ToolingUseCases
import kotlinx.coroutines.runBlocking
import org.koin.core.context.startKoin
import org.koin.dsl.module
import java.io.File

/**
 * Phase 1 Standalone Composition Root (`app-desktop`).
 * Connects Hexagonal Core + Lego Modules to Local SQLite, Local CAS Vault, Offline Ed25519,
 * and Mock CNC Transport via Koin DI (`RuntimeCapabilities.STANDALONE_LOCAL`).
 */
internal fun embryoAppModule(dataDir: File) = module {
    single { RuntimeCapabilities.STANDALONE_LOCAL }
    single { KernelEventBus() }
    single<ClockPort> { SystemClockAdapter() }
    single<LicenseVerifierPort> { Ed25519LicenseVerifierAdapter() }

    // Driven Adapters
    single { SqliteDatabaseFactory.create(File(dataDir, "officina_demo.db").absolutePath) }
    single<VaultStoragePort> { LocalCasVaultAdapter(File(dataDir, "vault_cas").absolutePath) }
    single<CncTransportPort> {
        Sha256GuardCncDecorator(
            GcodeSanitizerCncDecorator(
                MockDemoCncTransport(),
            ),
        )
    }

    single<MachineRepositoryPort> { SqliteMachineRepository(get()) }
    single<ProductRepositoryPort> { SqliteProductRepository(get()) }
    single<SetupRepositoryPort> { SqliteSetupRepository(get()) }
    single<LicenseRepositoryPort> { SqliteLicenseRepository(get()) }
    single<ToolingRepositoryPort> { SqliteToolingRepository(get()) }
    single<SparePartsRepositoryPort> { SqliteSparePartsRepository(get()) }

    // Hexagonal Domain Use Cases
    single<MachineUseCases> { MachineService(get()) }
    single<ProductUseCases> { ProductService(get(), get(), get()) }
    single<SetupUseCases> { SetupService(get(), get(), get(), get(), get()) }
    single<LicenseUseCases> { LicenseService(get(), get(), get()) }
    single<AssetStreamUseCases> { AssetStreamService(get()) }
    single<ImagePickerUseCase> { AwtImagePickerAdapter() }

    // Lego Module Use Cases
    single<ToolingUseCases> { ToolingService(get()) }
    single<SparePartsUseCases> { SparePartsService(get(), get(), get()) }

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
            machineUseCases = get(),
            productUseCases = get(),
            setupUseCases = get(),
            licenseUseCases = get(),
            assetStreamUseCases = get(),
            imagePickerUseCase = get(),
            toolingUseCases = get(),
            sparePartsUseCases = get(),
        )
    }
}

fun main() {
    val demoDir = File(System.getProperty("user.home"), ".officina-platform-demo")
    demoDir.mkdirs()

    val koinApp = startKoin {
        modules(embryoAppModule(demoDir))
    }

    val seeder: DemoDataSeeder = koinApp.koin.get()
    runBlocking {
        seeder.seedIfEmpty()
    }

    val ports: OfficinaAppPorts = koinApp.koin.get()

    application {
        val windowState = rememberWindowState(size = DpSize(1440.dp, 900.dp))
        Window(
            onCloseRequest = ::exitApplication,
            title = "Officina CNC Platform — Demo Standalone (SQLite + CAS Locale)",
            state = windowState,
        ) {
            OfficinaApp(ports = ports)
        }
    }
}
