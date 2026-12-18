package it.officina.app

import it.officina.adapter.sqlite.DemoDataSeeder
import it.officina.desktopui.OfficinaAppPorts
import it.officina.kernel.api.model.MachineId
import it.officina.kernel.api.ports.input.ArchiveExportRequest
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.koin.dsl.koinApplication
import java.nio.file.Files
import java.nio.file.Path

class ArchiveExportIntegrationTest {

    @Test
    fun `exports readable machine product setup tree and manifest from SQLite and CAS vault`(
        @TempDir dataDir: Path,
        @TempDir backupDir: Path,
    ) = runTest {
        val koinApp = koinApplication {
            modules(embryoAppModule(dataDir.toFile()))
        }
        try {
            val seeder: DemoDataSeeder = koinApp.koin.get()
            seeder.seedIfEmpty()
            val ports: OfficinaAppPorts = koinApp.koin.get()

            val result = ports.archiveExportUseCases.exportArchive(
                ArchiveExportRequest(
                    destinationDirectory = backupDir.toAbsolutePath().toString(),
                    machineIdFilter = MachineId("CNC-01"),
                    includeAllProgramRevisions = true,
                    includePhotosAndInstructions = true,
                    includeManifestJson = true,
                    createTimestampedSubfolder = true,
                ),
            )

            assertEquals(1, result.exportedMachines)
            assertEquals(6, result.exportedProducts)
            assertTrue(result.exportedSetups >= 3)
            assertTrue(result.exportedFiles >= 10)
            assertTrue(result.totalBytes > 0)
            assertTrue(result.warnings.isEmpty(), "Expected no warnings, got: ${result.warnings}")

            val outRoot = Path.of(result.outputDirectory)
            assertTrue(outRoot.fileName.toString().startsWith("officina_backup_"))
            assertTrue(Files.exists(outRoot.resolve("manifest.json")))
            val manifestText = Files.readString(outRoot.resolve("manifest.json"))
            assertTrue(manifestText.contains("CNC-01"))
            assertTrue(manifestText.contains("COD-4410"))

            val op10Dir = outRoot.resolve("macchine/CNC-01/COD-4410/OP10_G54")
            assertTrue(Files.exists(op10Dir.resolve("O4410_OP10.nc")))
            assertTrue(Files.exists(op10Dir.resolve("Istruzioni_OP10_AL7075.md")))
            assertTrue(Files.exists(op10Dir.resolve("foto")))
            assertTrue(Files.list(op10Dir.resolve("foto")).use { it.count() } == 4L)
            assertTrue(Files.exists(op10Dir.resolve("revisioni")))

            // Machine filter must not export CNC-02
            assertFalse(Files.exists(outRoot.resolve("macchine/CNC-02")))
        } finally {
            koinApp.close()
        }
    }
}
