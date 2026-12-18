package it.officina.app

import it.officina.kernel.api.ports.input.DirectoryPickerUseCase
import it.officina.kernel.api.ports.input.FileDialogUseCase
import it.officina.kernel.api.ports.input.PickedTextFile
import it.officina.kernel.api.ports.input.SystemClipboardUseCase
import it.officina.kernel.api.ports.input.SystemFolderOpenerUseCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.awt.Desktop
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import javax.swing.JFileChooser
import javax.swing.filechooser.FileNameExtensionFilter

/**
 * Desktop Swing directory picker (`JFileChooser.DIRECTORIES_ONLY`) for selecting
 * local folders or mounted NAS shares.
 */
class AwtDirectoryPickerAdapter : DirectoryPickerUseCase {
    override suspend fun pickDirectory(dialogTitle: String): String? = withContext(Dispatchers.Main) {
        val chooser = JFileChooser().apply {
            this.dialogTitle = dialogTitle
            fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
            isAcceptAllFileFilterUsed = false
        }
        val result = chooser.showOpenDialog(null)
        if (result == JFileChooser.APPROVE_OPTION) {
            chooser.selectedFile?.absolutePath
        } else {
            null
        }
    }
}

/**
 * Native file open/save dialog adapter for `.lic`, `.nc`/`.gcode`/`.tap`/`.iso`, and `.pdf` exports.
 */
class AwtFileDialogAdapter : FileDialogUseCase {

    override suspend fun pickTextFile(
        dialogTitle: String,
        allowedExtensions: List<String>,
    ): PickedTextFile? = withContext(Dispatchers.Main) {
        val chooser = JFileChooser().apply {
            this.dialogTitle = dialogTitle
            fileSelectionMode = JFileChooser.FILES_ONLY
            if (allowedExtensions.isNotEmpty()) {
                val label = allowedExtensions.joinToString(", ") { "*.$it" }
                fileFilter = FileNameExtensionFilter(label, *allowedExtensions.toTypedArray())
            }
        }
        if (chooser.showOpenDialog(null) != JFileChooser.APPROVE_OPTION) return@withContext null
        val selected = chooser.selectedFile ?: return@withContext null
        withContext(Dispatchers.IO) {
            if (!selected.isFile) return@withContext null
            val bytes = selected.readBytes()
            val text = runCatching {
                val utf8 = String(bytes, Charsets.UTF_8)
                if ('\uFFFD' in utf8) String(bytes, Charsets.ISO_8859_1) else utf8
            }.getOrDefault(String(bytes, Charsets.ISO_8859_1))
            PickedTextFile(
                fileName = selected.name,
                fullPath = selected.absolutePath,
                content = text,
            )
        }
    }

    override suspend fun saveTextFile(
        dialogTitle: String,
        suggestedFileName: String,
        content: String,
    ): String? {
        val ext = suggestedFileName.substringAfterLast('.', "txt")
        val targetPath = pickSavePath(dialogTitle, suggestedFileName, ext) ?: return null
        return withContext(Dispatchers.IO) {
            val target = File(targetPath)
            target.parentFile?.mkdirs()
            val tmp = File(target.parentFile, ".${target.name}.tmp")
            tmp.writeText(content, Charsets.UTF_8)
            runCatching {
                Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            }.getOrElse {
                Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
            target.absolutePath
        }
    }

    override suspend fun pickSavePath(
        dialogTitle: String,
        suggestedFileName: String,
        extension: String,
    ): String? = withContext(Dispatchers.Main) {
        val cleanExt = extension.trim().trimStart('.').lowercase()
        val chooser = JFileChooser().apply {
            this.dialogTitle = dialogTitle
            selectedFile = File(suggestedFileName)
            if (cleanExt.isNotEmpty()) {
                fileFilter = FileNameExtensionFilter("*.$cleanExt", cleanExt)
            }
        }
        if (chooser.showSaveDialog(null) != JFileChooser.APPROVE_OPTION) return@withContext null
        val chosen = chooser.selectedFile ?: return@withContext null
        if (cleanExt.isNotEmpty() && !chosen.name.lowercase().endsWith(".$cleanExt")) {
            File(chosen.parentFile, "${chosen.name}.$cleanExt").absolutePath
        } else {
            chosen.absolutePath
        }
    }
}

/**
 * Copies text (e.g. Hardware Request Code or Spare Part Code) directly to the OS clipboard.
 */
class AwtClipboardAdapter : SystemClipboardUseCase {
    override fun copyToClipboard(text: String): Boolean = runCatching {
        Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
        true
    }.getOrDefault(false)
}

/**
 * Opens an exported folder or file (e.g. generated `.pdf` sheet) in the host OS viewer (Finder / Explorer / Preview / Acrobat).
 */
class DesktopFolderOpenerAdapter : SystemFolderOpenerUseCase {
    override suspend fun openFolder(path: String): Boolean = openPath(path)
    override suspend fun openFile(path: String): Boolean = openPath(path)

    private suspend fun openPath(path: String): Boolean = withContext(Dispatchers.IO) {
        val target = File(path)
        if (!target.exists() || !Desktop.isDesktopSupported()) return@withContext false
        val desktop = Desktop.getDesktop()
        if (!desktop.isSupported(Desktop.Action.OPEN)) return@withContext false
        runCatching {
            desktop.open(target)
            true
        }.getOrDefault(false)
    }
}
