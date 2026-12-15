package it.officina.adapter.vault

import it.officina.kernel.api.model.PhysicalObjectKey
import it.officina.kernel.api.model.RelativeVaultPath
import it.officina.kernel.api.model.Sha256Hash
import it.officina.kernel.api.model.StorageRootId
import it.officina.kernel.api.model.StoredObjectRef
import it.officina.kernel.api.ports.output.VaultStoragePort
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.io.Buffer
import kotlinx.io.Source
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import java.security.MessageDigest
import java.util.UUID

/**
 * Local Content-Addressable Storage (CAS) Sharded Vault (`aa/bb/<sha256>`).
 * Uses pure `kotlinx-io` streaming in 16KB chunks + atomic temp-file move.
 */
class LocalCasVaultAdapter(
    private val rootDirPath: String,
    private val storageRootId: StorageRootId = StorageRootId("local-cas-v1"),
) : VaultStoragePort {

    private val rootPath: Path = Path(rootDirPath)

    init {
        if (!SystemFileSystem.exists(rootPath)) {
            SystemFileSystem.createDirectories(rootPath)
        }
    }

    override suspend fun putStream(
        source: Source,
        logicalRelativePath: RelativeVaultPath,
    ): StoredObjectRef = withContext(Dispatchers.IO) {
        val tmpDir = Path(rootPath, "_tmp")
        if (!SystemFileSystem.exists(tmpDir)) {
            SystemFileSystem.createDirectories(tmpDir)
        }
        val tmpPath = Path(tmpDir, "${UUID.randomUUID()}.tmp")

        val digest = MessageDigest.getInstance("SHA-256")
        var totalBytes = 0L
        val scratch = ByteArray(16 * 1024)

        SystemFileSystem.sink(tmpPath).buffered().use { sink ->
            source.use { input ->
                while (true) {
                    val read = input.readAtMostTo(scratch, 0, scratch.size)
                    if (read == -1) break
                    digest.update(scratch, 0, read)
                    sink.write(scratch, 0, read)
                    totalBytes += read
                }
                sink.flush()
            }
        }

        val shaHex = digest.digest().joinToString("") { "%02x".format(it) }
        val shard1 = shaHex.substring(0, 2)
        val shard2 = shaHex.substring(2, 4)
        val shardDir = Path(rootPath, shard1, shard2)
        if (!SystemFileSystem.exists(shardDir)) {
            SystemFileSystem.createDirectories(shardDir)
        }

        val targetPath = Path(shardDir, shaHex)
        if (!SystemFileSystem.exists(targetPath)) {
            SystemFileSystem.atomicMove(tmpPath, targetPath)
        } else {
            SystemFileSystem.delete(tmpPath, mustExist = false)
        }

        StoredObjectRef(
            storageRootId = storageRootId,
            logicalRelativePath = logicalRelativePath,
            physicalObjectKey = PhysicalObjectKey("$shard1/$shard2/$shaHex"),
            sha256 = Sha256Hash(shaHex),
            byteSize = totalBytes,
        )
    }

    override suspend fun openStream(physicalObjectKey: PhysicalObjectKey): Source =
        withContext(Dispatchers.IO) {
            val targetPath = Path(rootPath, physicalObjectKey.value)
            SystemFileSystem.source(targetPath).buffered()
        }

    override suspend fun exists(physicalObjectKey: PhysicalObjectKey): Boolean =
        withContext(Dispatchers.IO) {
            SystemFileSystem.exists(Path(rootPath, physicalObjectKey.value))
        }
}
