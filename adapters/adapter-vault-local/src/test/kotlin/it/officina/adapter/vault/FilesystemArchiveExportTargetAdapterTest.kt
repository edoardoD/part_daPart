package it.officina.adapter.vault

import kotlinx.coroutines.test.runTest
import kotlinx.io.Buffer
import kotlinx.io.writeString
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

class FilesystemArchiveExportTargetAdapterTest {

    @Test
    fun `prepares timestamped root and writes streams and text atomically`(@TempDir tempDir: Path) = runTest {
        val adapter = FilesystemArchiveExportTargetAdapter()
        val rootPath = adapter.prepareRoot(
            baseDirectory = tempDir.toAbsolutePath().toString(),
            subfolderName = "officina_backup_test",
        )

        val ncBytes = adapter.writeStream(
            rootPath = rootPath,
            relativePath = "macchine/CNC-01/COD-4410/OP10_G54/O4410_OP10.nc",
            source = Buffer().apply { writeString("%\nO4410\nM30\n") },
        )
        val mdBytes = adapter.writeText(
            rootPath = rootPath,
            relativePath = "macchine/CNC-01/COD-4410/OP10_G54/istruzioni.md",
            content = "# Setup OP10\nSerrare morsa.",
        )

        val ncFile = Path.of(rootPath, "macchine/CNC-01/COD-4410/OP10_G54/O4410_OP10.nc")
        val mdFile = Path.of(rootPath, "macchine/CNC-01/COD-4410/OP10_G54/istruzioni.md")
        assertTrue(Files.exists(ncFile))
        assertTrue(Files.exists(mdFile))
        assertEquals("%\nO4410\nM30\n", Files.readString(ncFile))
        assertEquals("# Setup OP10\nSerrare morsa.", Files.readString(mdFile))
        assertTrue(ncBytes > 0 && mdBytes > 0)
    }
}
