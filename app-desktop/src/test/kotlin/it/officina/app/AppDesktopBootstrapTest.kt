package it.officina.app

import it.officina.adapter.sqlite.DemoDataSeeder
import it.officina.desktopui.OfficinaAppPorts
import it.officina.kernel.api.model.*
import kotlinx.coroutines.test.runTest
import kotlinx.io.readByteArray
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.koin.dsl.koinApplication
import java.nio.file.Path

class AppDesktopBootstrapTest {

    @Test
    fun `composition root seeds SQLite and streams all demo photos and exploded diagram into local CAS vault`(@TempDir tempDir: Path) = runTest {
        val koinApp = koinApplication {
            modules(embryoAppModule(tempDir.toFile()))
        }
        try {
            val seeder: DemoDataSeeder = koinApp.koin.get()
            seeder.seedIfEmpty()

            val ports: OfficinaAppPorts = koinApp.koin.get()
            assertEquals(RuntimeCapabilities.STANDALONE_LOCAL, ports.runtimeCapabilities)

            // Verify CNC-01 products & real JPEG thumbnail in CAS Vault
            val products = ports.productUseCases.listMachineProducts(MachineId("CNC-01"), PageRequest(pageSize = 24))
            assertEquals(6, products.totalCount)
            val cod4410 = products.items.first { it.code == ProductCode("COD-4410") }
            val thumbKey = requireNotNull(cod4410.primaryPhotoRef?.physicalObjectKey)
            val thumbBytes = ports.assetStreamUseCases.openAssetStream(thumbKey).use { it.readByteArray() }
            assertTrue(thumbBytes.size > 10_000, "COD-4410 photo should be a real JPEG streamed from CAS vault")

            // Verify OP10 4 photos & exploded diagram in CAS Vault
            val op10Photos = ports.setupUseCases.listPhotos(SetupId("COD-4410_OP10"))
            assertEquals(4, op10Photos.size)

            val tools = ports.toolingUseCases.listTools(PageRequest(pageSize = 25))
            assertEquals(8, tools.totalCount)
            val distinctExplodedKeys = tools.items.mapNotNull { it.explodedDiagramRef?.physicalObjectKey?.value }.toSet()
            assertEquals(8, distinctExplodedKeys.size, "All 8 tools must have distinct exploded diagrams in CAS vault")

            for (tool in tools.items) {
                val key = requireNotNull(tool.explodedDiagramRef?.physicalObjectKey)
                val bytes = ports.assetStreamUseCases.openAssetStream(key).use { it.readByteArray() }
                assertTrue(bytes.size > 10_000, "Exploded diagram for ${tool.catalogCode} should be streamed from CAS vault")
                val spares = ports.sparePartsUseCases.listSpareParts(tool.id, PageRequest(pageSize = 25))
                assertTrue(spares.totalCount >= 2, "Tool ${tool.catalogCode} should have spare parts seeded")
            }

            // Verify TO_CNC end-to-end through Decorator chain
            val transfer = ports.setupUseCases.sendToCnc(MachineId("CNC-01"), SetupId("COD-4410_OP10"), CncTransferMode.OVERWRITE_ACTIVE)
            assertTrue(transfer.success)
            assertTrue(transfer.sha256Verified)
        } finally {
            koinApp.close()
        }
    }
}
