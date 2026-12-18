package it.officina.app

import it.officina.kernel.api.model.*
import kotlinx.coroutines.test.runTest
import kotlinx.io.Buffer
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

class Wave4CrudDiffAndCncSafetyTest {

    @Test
    fun `blocks silent mock CNC fallback in production workspace and succeeds once endpoint is updated to real watchfolder`(
        @TempDir rootDir: Path,
        @TempDir realWatchfolder: Path,
    ) = runTest {
        WorkspaceSessionManager(rootDir.toFile()).use { manager ->
            manager.completeOnboarding("Officina CNC Vera S.r.l.", WorkspaceEnvironmentMode.PRODUCTION_WORKSPACE)
            val ports = manager.activePortsFlow.value

            // 1. Register machine with a wrong/unreachable watchfolder path
            val badPath = rootDir.resolve("missing_cnc_share").toAbsolutePath().toString()
            ports.machineUseCases.registerMachine(
                id = MachineId("CNC-01"),
                manufacturerAndModel = "Haas VF-3",
                protocol = MachineProtocol.ETHERNET_FTP,
                hourlyCost = HourlyCost(90.0),
                endpointPath = badPath,
            )

            val createdProd = ports.productUseCases.createProduct(
                machineId = MachineId("CNC-01"),
                code = ProductCode("COD-900"),
                description = "Supporto Cuscinetto",
                rawMaterial = "C45",
                initialSetupCount = 2,
            )
            val updatedProd = ports.productUseCases.updateProduct(createdProd.code, "Supporto Cuscinetto Rettificato", "42CrMo4", "Ciclo A")
            assertEquals("42CrMo4", updatedProd.rawMaterial)

            val op10 = ports.setupUseCases.listProductSetups(createdProd.code, PageRequest(pageSize = 10)).items.first()
            val updatedOp10 = ports.setupUseCases.updateSetup(op10.id, "OP10", "G54", "Sgrossatura tasca", 32, true)
            assertEquals(32, updatedOp10.estimatedMinutes)
            assertTrue(updatedOp10.instructionsApproved)

            // Add and delete setup photo
            val photoBuf = Buffer().apply { write(byteArrayOf(1, 2, 3, 4)) }
            val addedPhoto = ports.setupUseCases.addPhotoStream(op10.id, "Staffa A", "staffa.jpg", photoBuf)
            assertEquals(1, ports.setupUseCases.listPhotos(op10.id).size)
            ports.setupUseCases.deletePhoto(op10.id, addedPhoto.id)
            assertEquals(0, ports.setupUseCases.listPhotos(op10.id).size)

            // Save 2 revisions and compute G-code line diff
            val rev1 = ports.setupUseCases.saveNewRevision(
                setupId = op10.id,
                fileName = "O900_OP10.nc",
                content = "%\nO900\nN10 G90 G54\nN20 S2000 M03\nN30 M30\n",
                baseRevisionId = null,
                idempotencyKey = IdempotencyKey("rev1"),
            )
            val rev2 = ports.setupUseCases.saveNewRevision(
                setupId = op10.id,
                fileName = "O900_OP10.nc",
                content = "%\nO900\nN10 G90 G54\nN20 S2400 M03\nN25 G01 Z-10.0 F300\nN30 M30\n",
                baseRevisionId = rev1.id,
                idempotencyKey = IdempotencyKey("rev2"),
            )
            val history = ports.setupUseCases.listRevisions(op10.id, PageRequest(pageSize = 10))
            assertEquals(2, history.totalCount)

            val diff = ports.setupUseCases.computeGcodeDiff(rev1.contentPreview, rev2.contentPreview)
            assertTrue(diff.any { it.kind == GcodeDiffKind.REMOVED && "S2000" in it.text })
            assertTrue(diff.any { it.kind == GcodeDiffKind.ADDED && "S2400" in it.text })
            assertTrue(diff.any { it.kind == GcodeDiffKind.ADDED && "Z-10.0" in it.text })

            // 2. Sending to unreachable Watchfolder MUST fail clearly (never fake-succeed via MockDemoCncTransport!)
            val failedSend = ports.setupUseCases.sendToCnc(MachineId("CNC-01"), op10.id, CncTransferMode.OVERWRITE_ACTIVE)
            assertFalse(failedSend.success, "Production mode must NOT fall back to MockDemoCncTransport when Watchfolder is missing")
            assertTrue("non raggiungibile" in failedSend.message.lowercase())

            // 3. Fix machine endpoint via updateMachine -> real Watchfolder transfer succeeds with strict SHA-256!
            ports.machineUseCases.updateMachine(
                id = MachineId("CNC-01"),
                manufacturerAndModel = "Haas VF-3",
                protocol = MachineProtocol.ETHERNET_FTP,
                hourlyCost = HourlyCost(95.0),
                endpointPath = realWatchfolder.toAbsolutePath().toString(),
            )
            val okSend = ports.setupUseCases.sendToCnc(MachineId("CNC-01"), op10.id, CncTransferMode.OVERWRITE_ACTIVE)
            assertTrue(okSend.success, okSend.message)
            assertTrue(okSend.sha256Verified)
            assertTrue(Files.isRegularFile(realWatchfolder.resolve("O900_OP10.nc")))

            // 4. Delete second setup, product, and machine cleanly (releasing seat)
            val allSetups = ports.setupUseCases.listProductSetups(createdProd.code, PageRequest(pageSize = 10)).items
            ports.setupUseCases.deleteSetup(allSetups.last().id)
            assertEquals(1, ports.setupUseCases.listProductSetups(createdProd.code, PageRequest(pageSize = 10)).totalCount)

            ports.productUseCases.deleteProduct(createdProd.code)
            assertEquals(0, ports.productUseCases.listMachineProducts(MachineId("CNC-01"), PageRequest(pageSize = 10)).totalCount)

            ports.machineUseCases.deleteMachine(MachineId("CNC-01"))
            assertEquals(0, ports.machineUseCases.listMachines(PageRequest(pageSize = 10)).totalCount)
            assertEquals(0, ports.licenseUseCases.getCertificate().assignedMachines)
        }
    }
}
