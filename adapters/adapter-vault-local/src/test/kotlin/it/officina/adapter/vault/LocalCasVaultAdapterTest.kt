package it.officina.adapter.vault

import it.officina.kernel.api.model.RelativeVaultPath
import kotlinx.coroutines.test.runTest
import kotlinx.io.Buffer
import kotlinx.io.readString
import kotlinx.io.writeString
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path

class LocalCasVaultAdapterTest {

    @Test
    fun `stores and streams objects with sharded sha256 key and deduplication`(@TempDir tempDir: Path) = runTest {
        val vault = LocalCasVaultAdapter(tempDir.toAbsolutePath().toString())
        val payload = "%\nO4410 (TEST CAS)\nN10 G90 G54\nM30\n"

        val ref1 = vault.putStream(
            source = Buffer().apply { writeString(payload) },
            logicalRelativePath = RelativeVaultPath("products/COD-4410/OP10/O4410.nc"),
        )
        val ref2 = vault.putStream(
            source = Buffer().apply { writeString(payload) },
            logicalRelativePath = RelativeVaultPath("products/COD-4410/OP10/O4410_copy.nc"),
        )

        assertEquals(ref1.sha256, ref2.sha256)
        assertEquals(ref1.physicalObjectKey, ref2.physicalObjectKey)
        assertTrue(ref1.physicalObjectKey.value.matches(Regex("^[0-9a-f]{2}/[0-9a-f]{2}/[0-9a-f]{64}$")))
        assertTrue(vault.exists(ref1.physicalObjectKey))

        val readBack = vault.openStream(ref1.physicalObjectKey).use { it.readString() }
        assertEquals(payload, readBack)
    }
}
