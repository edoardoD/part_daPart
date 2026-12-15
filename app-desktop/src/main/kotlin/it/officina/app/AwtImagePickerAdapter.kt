package it.officina.app

import it.officina.kernel.api.ports.input.ImagePickerUseCase
import it.officina.kernel.api.ports.input.PickedAssetStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.io.asSource
import kotlinx.io.buffered
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.io.FilenameFilter

/**
 * Native desktop file picker adapter (`java.awt.FileDialog`) implementing `ImagePickerUseCase`.
 * Streams the selected PNG/JPG file via `kotlinx-io` without exposing `java.io.File` to `desktop-ui`.
 */
class AwtImagePickerAdapter : ImagePickerUseCase {
    override suspend fun pickImage(dialogTitle: String): PickedAssetStream? = withContext(Dispatchers.Main) {
        val dialog = FileDialog(null as Frame?, dialogTitle, FileDialog.LOAD).apply {
            filenameFilter = FilenameFilter { _, name ->
                val lower = name.lowercase()
                lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg")
            }
            isVisible = true
        }
        val dir = dialog.directory ?: return@withContext null
        val fileName = dialog.file ?: return@withContext null
        val selected = File(dir, fileName)
        if (!selected.exists() || !selected.isFile) return@withContext null

        PickedAssetStream(
            fileName = selected.name,
            source = selected.inputStream().asSource().buffered(),
        )
    }
}
