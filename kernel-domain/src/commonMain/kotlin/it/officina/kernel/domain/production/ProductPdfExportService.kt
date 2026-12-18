package it.officina.kernel.domain.production

import it.officina.kernel.api.model.*
import it.officina.kernel.api.ports.input.ProductPdfExportResult
import it.officina.kernel.api.ports.input.ProductPdfExportUseCases
import it.officina.kernel.api.ports.output.*
import kotlinx.io.Buffer

class ProductPdfExportService(
    private val productRepo: ProductRepositoryPort,
    private val setupRepo: SetupRepositoryPort,
    private val vaultStorage: VaultStoragePort,
    private val renderer: ProductPdfRendererPort,
    private val clock: ClockPort,
) : ProductPdfExportUseCases {

    override suspend fun exportProductPdf(
        productCode: ProductCode,
        destinationFilePath: String,
        companyName: String,
        assignedToolsBySetup: Map<SetupId, List<String>>,
    ): ProductPdfExportResult {
        val spec = buildSpec(productCode, companyName, assignedToolsBySetup)
        val pdfBytes = renderer.renderToPdfBytes(spec, vaultStorage)
        val writtenBytes = renderer.writePdfAtomically(pdfBytes, destinationFilePath)

        // Also historize the generated setup sheet inside the CAS Vault via kotlinx-io
        val buffer = Buffer().apply { write(pdfBytes) }
        val cleanCode = spec.product.code.value.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val vaultRef = vaultStorage.putStream(
            source = buffer,
            logicalRelativePath = RelativeVaultPath("products/$cleanCode/sheets/${cleanCode}_Piazzamenti.pdf"),
        )

        return ProductPdfExportResult(
            outputFilePath = destinationFilePath,
            byteSize = writtenBytes,
            pageCount = spec.setups.size.coerceAtLeast(1),
            vaultRef = vaultRef,
        )
    }

    override suspend fun printProductPdf(
        productCode: ProductCode,
        companyName: String,
        assignedToolsBySetup: Map<SetupId, List<String>>,
    ): Boolean {
        val spec = buildSpec(productCode, companyName, assignedToolsBySetup)
        return renderer.printNatively(spec, vaultStorage)
    }

    private suspend fun buildSpec(
        productCode: ProductCode,
        companyName: String,
        assignedToolsBySetup: Map<SetupId, List<String>>,
    ): ProductPdfDocumentSpec {
        val product = productRepo.getByCode(productCode)
            ?: error("Prodotto ${productCode.value} non trovato.")

        val sections = mutableListOf<PdfSetupSection>()
        var cursor: SyncCursor? = null
        do {
            val page = setupRepo.listSetupsByProduct(productCode, PageRequest(cursor = cursor, pageSize = 50))
            for (setup in page.items) {
                val photos = setupRepo.listPhotos(setup.id)
                sections += PdfSetupSection(
                    phaseCode = setup.phaseCode,
                    axisOrigin = setup.axisOrigin,
                    name = setup.name,
                    machineId = setup.machineId.value,
                    partProgramName = setup.partProgramName,
                    estimatedMinutes = setup.estimatedMinutes,
                    approved = setup.instructionsApproved,
                    instructionsMarkdown = setup.instructionsMarkdown,
                    assignedTools = assignedToolsBySetup[setup.id].orEmpty(),
                    photos = photos,
                )
            }
            cursor = page.nextCursor
        } while (cursor != null)

        return ProductPdfDocumentSpec(
            companyName = companyName.trim().ifBlank { "OFFICINA CNC PLATFORM" },
            product = product,
            generatedAtLabel = clock.formatDateTime(clock.nowEpochMillis()),
            setups = sections,
        )
    }
}
