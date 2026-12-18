package it.officina.app

import it.officina.adapter.sqlite.DemoDataSeeder
import it.officina.desktopui.OfficinaAppPorts
import it.officina.kernel.api.model.PageRequest
import it.officina.kernel.api.model.ProductCode
import it.officina.kernel.api.model.SetupId
import kotlinx.coroutines.test.runTest
import kotlinx.io.readByteArray
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.koin.dsl.koinApplication
import java.nio.file.Files
import java.nio.file.Path

class PdfAndSparePartsIntegrationTest {

    @Test
    fun `generates genuine multi-page PDF 1_4 with embedded CAS JPEG photos and historizes sheet in vault`(
        @TempDir dataDir: Path,
        @TempDir outDir: Path,
    ) = runTest {
        val koinApp = koinApplication {
            modules(embryoAppModule(dataDir.toFile()))
        }
        try {
            val seeder: DemoDataSeeder = koinApp.koin.get()
            seeder.seedIfEmpty()
            val ports: OfficinaAppPorts = koinApp.koin.get()

            val pdfPath = outDir.resolve("COD-4410_Piazzamenti.pdf")
            val result = ports.pdfExportUseCases.exportProductPdf(
                productCode = ProductCode("COD-4410"),
                destinationFilePath = pdfPath.toAbsolutePath().toString(),
                companyName = "Officina Meccanica Romagna S.r.l.",
                assignedToolsBySetup = mapOf(
                    SetupId("COD-4410_OP10") to listOf("ATT-104 • Kurt DX6 (Morsa Tavola)"),
                ),
            )

            assertEquals(3, result.pageCount)
            assertTrue(Files.isRegularFile(pdfPath))
            assertTrue(result.byteSize > 15_000L, "PDF with embedded setup JPEG photos should exceed 15 KB, got ${result.byteSize}")

            val rawPdf = Files.readAllBytes(pdfPath)
            val ascii = String(rawPdf, Charsets.ISO_8859_1)
            assertTrue(ascii.startsWith("%PDF-1.4"), "Must start with valid PDF 1.4 header")
            assertTrue(ascii.trimEnd().endsWith("%%EOF"), "Must end with valid PDF %%EOF marker")
            assertTrue(ascii.contains("/Count 3"), "Must contain 3 A4 setup pages (OP10, OP20, OP30)")
            assertTrue(ascii.contains("/Subtype /Image") && ascii.contains("/Filter /DCTDecode"), "Must embed real JPEG images")
            assertTrue(ascii.contains("OFFICINA MECCANICA ROMAGNA"), "Must render workshop company name in header")

            // Verify PDF copy is also archived in CAS Vault
            val vaultBytes = ports.assetStreamUseCases.openAssetStream(result.vaultRef.physicalObjectKey).use { it.readByteArray() }
            assertArrayEquals(rawPdf, vaultBytes)
        } finally {
            koinApp.close()
        }
    }

    @Test
    fun `persists batch spare parts edits and deletes in SQLite and updates parent tool low-stock counter`(
        @TempDir dataDir: Path,
    ) = runTest {
        val koinApp = koinApplication {
            modules(embryoAppModule(dataDir.toFile()))
        }
        try {
            val seeder: DemoDataSeeder = koinApp.koin.get()
            seeder.seedIfEmpty()
            val ports: OfficinaAppPorts = koinApp.koin.get()

            val firstTool = ports.toolingUseCases.listTools(PageRequest(pageSize = 10)).items.first()
            val parts = ports.sparePartsUseCases.listSpareParts(firstTool.id, PageRequest(pageSize = 25)).items
            assertTrue(parts.size >= 2)

            // Force all parts to healthy stock -> lowStockSpareCount must become 0
            val healthyDraft = parts.map { it.copy(availableQuantity = 20, minStock = 5, description = "${it.description} (Verificato)") }
            ports.sparePartsUseCases.saveSparePartsBatch(firstTool.id, healthyDraft)

            val updatedToolHealthy = ports.toolingUseCases.listTools(PageRequest(pageSize = 10)).items.first { it.id == firstTool.id }
            assertEquals(0, updatedToolHealthy.lowStockSpareCount)

            val reloadedParts = ports.sparePartsUseCases.listSpareParts(firstTool.id, PageRequest(pageSize = 25)).items
            assertTrue(reloadedParts.all { it.availableQuantity == 20 && it.description.endsWith("(Verificato)") })

            // Force 1 part below minStock -> lowStockSpareCount must become 1
            val lowDraft = reloadedParts.mapIndexed { idx, p -> if (idx == 0) p.copy(availableQuantity = 1, minStock = 5) else p }
            ports.sparePartsUseCases.saveSparePartsBatch(firstTool.id, lowDraft)
            val updatedToolLow = ports.toolingUseCases.listTools(PageRequest(pageSize = 10)).items.first { it.id == firstTool.id }
            assertEquals(1, updatedToolLow.lowStockSpareCount)

            // Delete that low-stock part -> lowStockSpareCount returns to 0
            ports.sparePartsUseCases.deleteSparePart(reloadedParts.first().id, firstTool.id)
            val afterDeleteParts = ports.sparePartsUseCases.listSpareParts(firstTool.id, PageRequest(pageSize = 25)).items
            assertEquals(parts.size - 1, afterDeleteParts.size)
            val updatedToolAfterDel = ports.toolingUseCases.listTools(PageRequest(pageSize = 10)).items.first { it.id == firstTool.id }
            assertEquals(0, updatedToolAfterDel.lowStockSpareCount)
        } finally {
            koinApp.close()
        }
    }
}
