package it.officina.adapter.vault

import it.officina.kernel.api.ports.output.PdfSetupSection
import it.officina.kernel.api.ports.output.ProductPdfDocumentSpec
import it.officina.kernel.api.ports.output.ProductPdfRendererPort
import it.officina.kernel.api.ports.output.VaultStoragePort
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.io.readByteArray
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Desktop
import java.awt.Font
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.awt.print.PageFormat
import java.awt.print.Printable
import java.awt.print.PrinterJob
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.Locale
import javax.imageio.ImageIO

/**
 * Pure-JDK ISO-32000 PDF 1.4 Renderer & Native OS Printer Adapter.
 *
 * - Generates genuine multi-page A4 vector PDFs (`595 x 842 pt`) with WinAnsi Italian character support,
 *   industrial tables, word-wrapped setup instructions, and embedded RGB JPEG (`/DCTDecode`) photos
 *   streamed from `VaultStoragePort`.
 * - Writes atomically via `.tmp` + `ATOMIC_MOVE`.
 * - Zero external third-party PDF dependencies (lightweight `.msi` footprint).
 */
class PdfProductSheetAdapter : ProductPdfRendererPort {

    private data class PreparedPhoto(
        val caption: String,
        val jpegBytes: ByteArray,
        val pixelWidth: Int,
        val pixelHeight: Int,
        val image: BufferedImage,
    )

    private data class PreparedPage(
        val section: PdfSetupSection,
        val photos: List<PreparedPhoto>,
    )

    override suspend fun renderToPdfBytes(
        spec: ProductPdfDocumentSpec,
        vault: VaultStoragePort,
    ): ByteArray = withContext(Dispatchers.IO) {
        val pages = preparePages(spec, vault)
        buildPdf14Document(spec, pages)
    }

    override suspend fun writePdfAtomically(
        pdfBytes: ByteArray,
        destinationFilePath: String,
    ): Long = withContext(Dispatchers.IO) {
        val target = Path.of(destinationFilePath).toAbsolutePath().normalize()
        target.parent?.let { Files.createDirectories(it) }
        val tmp = target.resolveSibling(".${target.fileName}.tmp")
        Files.write(tmp, pdfBytes)
        runCatching {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        }.getOrElse {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING)
        }
        Files.size(target)
    }

    override suspend fun printNatively(
        spec: ProductPdfDocumentSpec,
        vault: VaultStoragePort,
    ): Boolean = withContext(Dispatchers.IO) {
        val pages = preparePages(spec, vault)
        runCatching {
            val job = PrinterJob.getPrinterJob()
            job.jobName = "Scheda_${spec.product.code.value}_Piazzamenti"
            job.setPrintable(
                Printable { graphics, pageFormat, pageIndex ->
                    if (pageIndex >= pages.size) return@Printable Printable.NO_SUCH_PAGE
                    renderAwtPrintablePage(graphics as Graphics2D, pageFormat, spec, pages[pageIndex], pageIndex, pages.size)
                    Printable.PAGE_EXISTS
                },
            )
            val confirmed = withContext(Dispatchers.Main) { job.printDialog() }
            if (confirmed) {
                job.print()
                true
            } else {
                false
            }
        }.getOrElse {
            // Fallback: write temp PDF and ask OS Desktop PRINT action if supported
            runCatching {
                if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.PRINT)) {
                    val tmpPdf = Files.createTempFile("officina_${spec.product.code.value}_", ".pdf")
                    Files.write(tmpPdf, buildPdf14Document(spec, pages))
                    Desktop.getDesktop().print(tmpPdf.toFile())
                    true
                } else {
                    false
                }
            }.getOrDefault(false)
        }
    }

    private suspend fun preparePages(
        spec: ProductPdfDocumentSpec,
        vault: VaultStoragePort,
    ): List<PreparedPage> {
        if (spec.setups.isEmpty()) {
            return listOf(
                PreparedPage(
                    section = PdfSetupSection(
                        phaseCode = "OP10",
                        axisOrigin = "G54",
                        name = "Nessun piazzamento configurato",
                        machineId = spec.product.machineId.value,
                        partProgramName = spec.product.primaryProgramName,
                        estimatedMinutes = 0,
                        approved = false,
                        instructionsMarkdown = "Nessuna istruzione registrata.",
                        assignedTools = emptyList(),
                        photos = emptyList(),
                    ),
                    photos = emptyList(),
                ),
            )
        }

        return spec.setups.map { setup ->
            val loadedPhotos = setup.photos.take(2).mapNotNull { photo ->
                runCatching {
                    if (!vault.exists(photo.storageRef.physicalObjectKey)) return@runCatching null
                    val rawBytes = vault.openStream(photo.storageRef.physicalObjectKey).use { it.readByteArray() }
                    val decoded = ImageIO.read(ByteArrayInputStream(rawBytes)) ?: return@runCatching null
                    val rgbImage = normalizeToRgbBufferedImage(decoded, maxWidth = 840)
                    val baos = ByteArrayOutputStream()
                    ImageIO.write(rgbImage, "jpg", baos)
                    PreparedPhoto(
                        caption = photo.caption,
                        jpegBytes = baos.toByteArray(),
                        pixelWidth = rgbImage.width,
                        pixelHeight = rgbImage.height,
                        image = rgbImage,
                    )
                }.getOrNull()
            }
            PreparedPage(section = setup, photos = loadedPhotos)
        }
    }

    private fun normalizeToRgbBufferedImage(src: BufferedImage, maxWidth: Int): BufferedImage {
        val targetW = if (src.width > maxWidth) maxWidth else src.width.coerceAtLeast(1)
        val targetH = ((src.height.toDouble() * targetW / src.width.coerceAtLeast(1)).toInt()).coerceAtLeast(1)
        val rgb = BufferedImage(targetW, targetH, BufferedImage.TYPE_INT_RGB)
        val g = rgb.createGraphics()
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            g.color = Color.WHITE
            g.fillRect(0, 0, targetW, targetH)
            g.drawImage(src, 0, 0, targetW, targetH, null)
        } finally {
            g.dispose()
        }
        return rgb
    }

    private fun buildPdf14Document(
        spec: ProductPdfDocumentSpec,
        pages: List<PreparedPage>,
    ): ByteArray {
        // Object IDs:
        // 1 = Catalog, 2 = Pages, 3 = Font Regular (/F1), 4 = Font Bold (/F2), 5 = Font Mono (/F3)
        val objects = mutableMapOf<Int, ByteArray>()
        var nextObjId = 6

        objects[3] = "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>".toByteArray(Charsets.US_ASCII)
        objects[4] = "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold /Encoding /WinAnsiEncoding >>".toByteArray(Charsets.US_ASCII)
        objects[5] = "<< /Type /Font /Subtype /Type1 /BaseFont /Courier /Encoding /WinAnsiEncoding >>".toByteArray(Charsets.US_ASCII)

        val pageObjectIds = mutableListOf<Int>()
        val totalMinutes = pages.sumOf { it.section.estimatedMinutes }

        pages.forEachIndexed { pageIdx, page ->
            val imageXObjectRefs = mutableListOf<Pair<String, Int>>()
            page.photos.forEachIndexed { imgIdx, photo ->
                val imgObjId = nextObjId++
                val imgHeader = "<< /Type /XObject /Subtype /Image /Width ${photo.pixelWidth} /Height ${photo.pixelHeight} " +
                    "/ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length ${photo.jpegBytes.size} >>\nstream\n"
                val imgFooter = "\nendstream"
                val imgBuf = ByteArrayOutputStream(imgHeader.length + photo.jpegBytes.size + imgFooter.length)
                imgBuf.write(imgHeader.toByteArray(Charsets.US_ASCII))
                imgBuf.write(photo.jpegBytes)
                imgBuf.write(imgFooter.toByteArray(Charsets.US_ASCII))
                objects[imgObjId] = imgBuf.toByteArray()
                imageXObjectRefs += "Im${imgIdx + 1}" to imgObjId
            }

            val streamBytes = buildPageContentStream(
                spec = spec,
                page = page,
                pageIndex = pageIdx,
                totalPages = pages.size,
                totalMinutes = totalMinutes,
                imageNames = imageXObjectRefs.map { it.first },
            )
            val contentObjId = nextObjId++
            val contentOut = ByteArrayOutputStream()
            contentOut.write("<< /Length ${streamBytes.size} >>\nstream\n".toByteArray(Charsets.US_ASCII))
            contentOut.write(streamBytes)
            contentOut.write("\nendstream".toByteArray(Charsets.US_ASCII))
            objects[contentObjId] = contentOut.toByteArray()

            val xObjDict = if (imageXObjectRefs.isEmpty()) {
                ""
            } else {
                "/XObject << " + imageXObjectRefs.joinToString(" ") { "/${it.first} ${it.second} 0 R" } + " >>"
            }

            val pageObjId = nextObjId++
            pageObjectIds += pageObjId
            val pageDict = "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] " +
                "/Resources << /Font << /F1 3 0 R /F2 4 0 R /F3 5 0 R >> $xObjDict >> " +
                "/Contents $contentObjId 0 R >>"
            objects[pageObjId] = pageDict.toByteArray(Charsets.US_ASCII)
        }

        val kidsRefs = pageObjectIds.joinToString(" ") { "$it 0 R" }
        objects[2] = "<< /Type /Pages /Kids [ $kidsRefs ] /Count ${pageObjectIds.size} >>".toByteArray(Charsets.US_ASCII)
        objects[1] = "<< /Type /Catalog /Pages 2 0 R >>".toByteArray(Charsets.US_ASCII)

        val maxId = nextObjId - 1
        val out = ByteArrayOutputStream(32_768)
        out.write("%PDF-1.4\n%\u00E2\u00E3\u00CF\u00D3\n".toByteArray(Charsets.ISO_8859_1))

        val offsets = IntArray(maxId + 1)
        for (id in 1..maxId) {
            offsets[id] = out.size()
            out.write("$id 0 obj\n".toByteArray(Charsets.US_ASCII))
            out.write(objects.getValue(id))
            out.write("\nendobj\n".toByteArray(Charsets.US_ASCII))
        }

        val xrefOffset = out.size()
        out.write("xref\n0 ${maxId + 1}\n".toByteArray(Charsets.US_ASCII))
        out.write("0000000000 65535 f \n".toByteArray(Charsets.US_ASCII))
        for (id in 1..maxId) {
            val formatted = String.format(Locale.US, "%010d 00000 n \n", offsets[id])
            out.write(formatted.toByteArray(Charsets.US_ASCII))
        }

        val trailer = "trailer\n<< /Size ${maxId + 1} /Root 1 0 R >>\nstartxref\n$xrefOffset\n%%EOF\n"
        out.write(trailer.toByteArray(Charsets.US_ASCII))
        return out.toByteArray()
    }

    private fun buildPageContentStream(
        spec: ProductPdfDocumentSpec,
        page: PreparedPage,
        pageIndex: Int,
        totalPages: Int,
        totalMinutes: Int,
        imageNames: List<String>,
    ): ByteArray {
        val sb = StringBuilder(4096)
        val s = page.section

        // 1. Industrial Navy Header Bar (A4 width 595, top 842)
        sb.appendLine("0.059 0.298 0.506 rg") // #0F4C81
        sb.appendLine("36 774 523 40 re f")

        sb.appendLine("1 1 1 rg")
        drawPdfText(sb, "F2", 12f, 48f, 798f, "${spec.companyName.uppercase()} — SCHEDA TECNICA DI PIAZZAMENTO CNC")
        drawPdfText(
            sb,
            "F1",
            9.5f,
            48f,
            783f,
            "Prodotto: ${spec.product.code.value} - ${spec.product.description}  |  Grezzo: ${spec.product.rawMaterial.ifBlank { "N/D" }}  |  Totale ciclo: $totalMinutes min",
        )

        // 2. Setup Title & Approval Box
        sb.appendLine("0.941 0.961 0.980 rg") // light slate box
        sb.appendLine("36 710 523 54 re f")
        sb.appendLine("0.796 0.835 0.882 RG 0.8 w")
        sb.appendLine("36 710 523 54 re S")

        sb.appendLine("0.059 0.090 0.165 rg")
        drawPdfText(
            sb,
            "F2",
            14f,
            48f,
            744f,
            "Fase ${pageIndex + 1} di $totalPages: ${s.phaseCode} — ${s.name}",
        )
        sb.appendLine("0.278 0.333 0.412 rg")
        val statusTxt = if (s.approved) "APPROVATA" else "IN REVISIONE"
        drawPdfText(
            sb,
            "F3",
            9.5f,
            48f,
            724f,
            "Macchina: ${s.machineId}  |  Origine: ${s.axisOrigin}  |  Programma: ${s.partProgramName}  |  Setup: ${s.estimatedMinutes} min  |  $statusTxt",
        )

        var cursorY = 688f

        // 3. Assigned Tooling Block (if any)
        if (s.assignedTools.isNotEmpty()) {
            sb.appendLine("0.059 0.298 0.506 rg")
            drawPdfText(sb, "F2", 10.5f, 40f, cursorY, "DISTINTA ATTREZZAGGIO & UTENSILI ASSEGNATI:")
            cursorY -= 15f
            sb.appendLine("0.10 0.12 0.15 rg")
            s.assignedTools.take(6).forEach { toolLine ->
                drawPdfText(sb, "F3", 9.2f, 48f, cursorY, "- $toolLine")
                cursorY -= 13f
            }
            cursorY -= 6f
        }

        // 4. Operator Instructions Section
        sb.appendLine("0.059 0.298 0.506 rg")
        drawPdfText(sb, "F2", 11f, 40f, cursorY, "ISTRUZIONI OPERATIVE DI STAFFAGGIO E AZZERAMENTO:")
        cursorY -= 8f
        sb.appendLine("0.796 0.835 0.882 RG 0.6 w")
        sb.appendLine("40 $cursorY 515 0 re S")
        cursorY -= 16f

        sb.appendLine("0.09 0.11 0.13 rg")
        val minTextY = if (page.photos.isNotEmpty()) 275f else 75f
        val wrappedLines = wrapLines(s.instructionsMarkdown, maxChars = 86)
        for (line in wrappedLines) {
            if (cursorY < minTextY) break
            drawPdfText(sb, "F1", 10.2f, 42f, cursorY, line)
            cursorY -= 14.5f
        }

        // 5. Embedded Setup Photos (up to 2 side-by-side)
        if (page.photos.isNotEmpty()) {
            val photoTopY = (cursorY - 14f).coerceAtMost(255f)
            val boxW = 248f
            val boxH = 165f
            val imgBottomY = (photoTopY - boxH).coerceAtLeast(68f)

            page.photos.forEachIndexed { idx, photo ->
                val boxX = if (idx == 0) 40f else 307f
                val imgName = imageNames[idx]

                // Fit preserving aspect ratio
                val scale = minOf(boxW / photo.pixelWidth.coerceAtLeast(1), boxH / photo.pixelHeight.coerceAtLeast(1))
                val drawW = photo.pixelWidth * scale
                val drawH = photo.pixelHeight * scale
                val drawX = boxX + (boxW - drawW) / 2f
                val drawY = imgBottomY + (boxH - drawH) / 2f

                sb.appendLine("q")
                sb.appendLine(
                    String.format(
                        Locale.US,
                        "%.2f 0 0 %.2f %.2f %.2f cm /%s Do",
                        drawW,
                        drawH,
                        drawX,
                        drawY,
                        imgName,
                    ),
                )
                sb.appendLine("Q")

                sb.appendLine("0.75 0.79 0.84 RG 0.7 w")
                sb.appendLine(String.format(Locale.US, "%.2f %.2f %.2f %.2f re S", boxX, imgBottomY, boxW, boxH))

                sb.appendLine("0.28 0.33 0.41 rg")
                val caption = "Fig. ${pageIndex + 1}.${idx + 1}: ${photo.caption}".take(46)
                drawPdfText(sb, "F1", 8.8f, boxX + 4f, imgBottomY - 12f, caption)
            }
        }

        // 6. Footer
        sb.appendLine("0.796 0.835 0.882 RG 0.6 w")
        sb.appendLine("36 44 523 0 re S")
        sb.appendLine("0.39 0.45 0.54 rg")
        drawPdfText(
            sb,
            "F1",
            8.5f,
            36f,
            30f,
            "${spec.product.code.value}_Piazzamenti.pdf  •  Generato il ${spec.generatedAtLabel}  •  ${spec.companyName}",
        )
        drawPdfText(sb, "F2", 8.5f, 495f, 30f, "Pagina ${pageIndex + 1} / $totalPages")

        return sb.toString().toByteArray(Charsets.ISO_8859_1)
    }

    private fun drawPdfText(
        sb: StringBuilder,
        fontKey: String,
        fontSize: Float,
        x: Float,
        y: Float,
        rawText: String,
    ) {
        val escaped = sanitizeWinAnsiPdfLiteral(rawText)
        sb.append("BT /")
            .append(fontKey)
            .append(' ')
            .append(String.format(Locale.US, "%.1f Tf %.2f %.2f Td (", fontSize, x, y))
            .append(escaped)
            .appendLine(") Tj ET")
    }

    private fun sanitizeWinAnsiPdfLiteral(input: String): String {
        val sb = StringBuilder(input.length + 16)
        for (ch in input) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '(' -> sb.append("\\(")
                ')' -> sb.append("\\)")
                '—', '–' -> sb.append('-')
                '•', '·' -> sb.append('*')
                '“', '”' -> sb.append('"')
                '’', '‘' -> sb.append('\'')
                '€' -> sb.append("EUR ")
                '\r', '\n', '\t' -> sb.append(' ')
                else -> {
                    if (ch.code in 32..255) {
                        sb.append(ch)
                    } else {
                        sb.append('?')
                    }
                }
            }
        }
        return sb.toString()
    }

    private fun wrapLines(text: String, maxChars: Int): List<String> {
        val result = mutableListOf<String>()
        for (paragraph in text.replace("\r\n", "\n").split('\n')) {
            val trimmed = paragraph.trimEnd()
            if (trimmed.isEmpty()) {
                result += ""
                continue
            }
            val words = trimmed.split(Regex("\\s+"))
            var current = StringBuilder()
            for (word in words) {
                if (current.isEmpty()) {
                    current.append(word)
                } else if (current.length + 1 + word.length <= maxChars) {
                    current.append(' ').append(word)
                } else {
                    result += current.toString()
                    current = StringBuilder(word)
                }
            }
            if (current.isNotEmpty()) result += current.toString()
        }
        return result
    }

    private fun renderAwtPrintablePage(
        g2: Graphics2D,
        pf: PageFormat,
        spec: ProductPdfDocumentSpec,
        page: PreparedPage,
        pageIndex: Int,
        totalPages: Int,
    ) {
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)

        val x0 = pf.imageableX.toInt() + 14
        val y0 = pf.imageableY.toInt() + 14
        val w = pf.imageableWidth.toInt() - 28
        val h = pf.imageableHeight.toInt() - 28

        g2.color = Color(0x0F, 0x4C, 0x81)
        g2.fillRect(x0, y0, w, 36)
        g2.color = Color.WHITE
        g2.font = Font("SansSerif", Font.BOLD, 11)
        g2.drawString("${spec.companyName.uppercase()} — SCHEDA PIAZZAMENTO ${spec.product.code.value}", x0 + 10, y0 + 15)
        g2.font = Font("SansSerif", Font.PLAIN, 9)
        g2.drawString("${spec.product.description} | Grezzo: ${spec.product.rawMaterial.ifBlank { "N/D" }}", x0 + 10, y0 + 29)

        val s = page.section
        g2.color = Color(0xF1, 0xF5, 0xF9)
        g2.fillRect(x0, y0 + 44, w, 42)
        g2.color = Color(0xCB, 0xD5, 0xE1)
        g2.stroke = BasicStroke(0.8f)
        g2.drawRect(x0, y0 + 44, w, 42)

        g2.color = Color(0x0F, 0x17, 0x2A)
        g2.font = Font("SansSerif", Font.BOLD, 12)
        g2.drawString("Fase ${s.phaseCode} — ${s.name}", x0 + 10, y0 + 61)
        g2.font = Font("Monospaced", Font.PLAIN, 9)
        g2.color = Color(0x47, 0x55, 0x69)
        g2.drawString("Macchina: ${s.machineId} | Origine: ${s.axisOrigin} | Programma: ${s.partProgramName} | ${s.estimatedMinutes} min", x0 + 10, y0 + 77)

        var cy = y0 + 105
        if (s.assignedTools.isNotEmpty()) {
            g2.color = Color(0x0F, 0x4C, 0x81)
            g2.font = Font("SansSerif", Font.BOLD, 10)
            g2.drawString("Attrezzaggio assegnato:", x0 + 4, cy)
            cy += 14
            g2.color = Color(0x1E, 0x29, 0x3B)
            g2.font = Font("Monospaced", Font.PLAIN, 9)
            s.assignedTools.take(5).forEach { t ->
                g2.drawString("- $t", x0 + 10, cy)
                cy += 12
            }
            cy += 6
        }

        g2.color = Color(0x0F, 0x4C, 0x81)
        g2.font = Font("SansSerif", Font.BOLD, 10)
        g2.drawString("Istruzioni Operative:", x0 + 4, cy)
        cy += 16

        g2.color = Color(0x0F, 0x17, 0x2A)
        g2.font = Font("SansSerif", Font.PLAIN, 10)
        for (line in wrapLines(s.instructionsMarkdown, 82)) {
            if (cy > y0 + h - 190) break
            g2.drawString(line, x0 + 6, cy)
            cy += 14
        }

        if (page.photos.isNotEmpty()) {
            val imgY = maxOf(cy + 10, y0 + h - 175)
            val boxW = (w - 16) / 2
            val boxH = 140
            page.photos.forEachIndexed { idx, ph ->
                val bx = x0 + idx * (boxW + 16)
                val scale = minOf(boxW.toDouble() / ph.pixelWidth, boxH.toDouble() / ph.pixelHeight)
                val dw = (ph.pixelWidth * scale).toInt()
                val dh = (ph.pixelHeight * scale).toInt()
                g2.drawImage(ph.image, bx + (boxW - dw) / 2, imgY + (boxH - dh) / 2, dw, dh, null)
                g2.color = Color(0xCB, 0xD5, 0xE1)
                g2.drawRect(bx, imgY, boxW, boxH)
                g2.color = Color(0x47, 0x55, 0x69)
                g2.font = Font("SansSerif", Font.ITALIC, 8)
                g2.drawString("Fig. ${pageIndex + 1}.${idx + 1}: ${ph.caption}".take(42), bx + 4, imgY + boxH + 11)
            }
        }

        g2.color = Color(0x64, 0x74, 0x8B)
        g2.font = Font("SansSerif", Font.PLAIN, 8)
        g2.drawString("Pagina ${pageIndex + 1} / $totalPages — ${spec.generatedAtLabel}", x0, y0 + h - 4)
    }
}
