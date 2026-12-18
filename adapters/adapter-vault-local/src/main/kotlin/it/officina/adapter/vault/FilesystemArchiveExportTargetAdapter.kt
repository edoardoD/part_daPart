package it.officina.adapter.vault

import it.officina.kernel.api.ports.output.ArchiveExportTargetPort
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.io.Buffer
import kotlinx.io.Source
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.writeString
import java.util.UUID

/**
 * Local/NAS filesystem implementation of `ArchiveExportTargetPort` using `kotlinx-io`
 * 16KB chunked streaming and atomic temp-file move (safe for SMB/NAS mounts).
 */
class FilesystemArchiveExportTargetAdapter : ArchiveExportTargetPort {

    override suspend fun prepareRoot(baseDirectory: String, subfolderName: String?): String =
        withContext(Dispatchers.IO) {
            val base = Path(baseDirectory)
            if (!SystemFileSystem.exists(base)) {
                SystemFileSystem.createDirectories(base)
            }
            val root = if (subfolderName.isNullOrBlank()) base else Path(base, subfolderName)
            if (!SystemFileSystem.exists(root)) {
                SystemFileSystem.createDirectories(root)
            }
            root.toString()
        }

    override suspend fun writeStream(rootPath: String, relativePath: String, source: Source): Long =
        withContext(Dispatchers.IO) {
            val segments = relativePath.split('/').filter { it.isNotBlank() }
            require(segments.isNotEmpty()) { "Percorso relativo export non valido: '$relativePath'" }

            var current = Path(rootPath)
            for (i in 0 until segments.lastIndex) {
                current = Path(current, segments[i])
            }
            if (!SystemFileSystem.exists(current)) {
                SystemFileSystem.createDirectories(current)
            }

            val targetFile = Path(current, segments.last())
            val tmpFile = Path(current, ".${segments.last()}.${UUID.randomUUID()}.tmp")

            var totalBytes = 0L
            val scratch = ByteArray(16 * 1024)
            SystemFileSystem.sink(tmpFile).buffered().use { sink ->
                source.use { input ->
                    while (true) {
                        val read = input.readAtMostTo(scratch, 0, scratch.size)
                        if (read == -1) break
                        sink.write(scratch, 0, read)
                        totalBytes += read
                    }
                    sink.flush()
                }
            }
            SystemFileSystem.atomicMove(tmpFile, targetFile)
            totalBytes
        }

    override suspend fun writeText(rootPath: String, relativePath: String, content: String): Long {
        val buffer = Buffer()
        buffer.writeString(content)
        return writeStream(rootPath, relativePath, buffer)
    }
}
