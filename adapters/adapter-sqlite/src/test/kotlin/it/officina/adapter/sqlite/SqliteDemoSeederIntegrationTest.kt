package it.officina.adapter.sqlite

import it.officina.kernel.api.model.*
import it.officina.kernel.api.ports.output.VaultStoragePort
import kotlinx.coroutines.test.runTest
import kotlinx.io.Buffer
import kotlinx.io.Source
import kotlinx.io.readByteArray
import kotlinx.io.writeString
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class SqliteDemoSeederIntegrationTest {

    private class InMemoryVault : VaultStoragePort {
        private val store = mutableMapOf<String, ByteArray>()
        override suspend fun putStream(source: Source, logicalRelativePath: RelativeVaultPath): StoredObjectRef {
            val bytes = source.readByteArray()
            val hash = bytes.contentHashCode().toUInt().toString(16).padStart(64, '0')
            val key = "${hash.take(2)}/${hash.drop(2).take(2)}/$hash"
            store[key] = bytes
            return StoredObjectRef(
                storageRootId = StorageRootId("test"),
                logicalRelativePath = logicalRelativePath,
                physicalObjectKey = PhysicalObjectKey(key),
                sha256 = Sha256Hash(hash),
                byteSize = bytes.size.toLong(),
            )
        }

        override suspend fun openStream(physicalObjectKey: PhysicalObjectKey): Source =
            Buffer().apply { write(store.getValue(physicalObjectKey.value)) }

        override suspend fun exists(physicalObjectKey: PhysicalObjectKey): Boolean =
            store.containsKey(physicalObjectKey.value)
    }

    @Test
    fun `demo seeder populates machines, products, setups, tooling, spare parts, and license with pagination`() = runTest {
        val db = SqliteDatabaseFactory.createInMemory()
        val vault = InMemoryVault()
        val seeder = DemoDataSeeder(db, vault) { null }
        seeder.seedIfEmpty()

        val machineRepo = SqliteMachineRepository(db)
        val page1 = machineRepo.listMachines(PageRequest(pageSize = 8))
        assertEquals(8, page1.items.size)
        assertEquals(12, page1.totalCount)
        assertTrue(page1.hasNext)
        assertFalse(page1.hasPrevious)

        val page2 = machineRepo.listMachines(PageRequest(cursor = page1.nextCursor, pageSize = 8))
        assertEquals(4, page2.items.size)
        assertFalse(page2.hasNext)
        assertTrue(page2.hasPrevious)

        val productRepo = SqliteProductRepository(db)
        val products = productRepo.listProductsByMachine(MachineId("CNC-01"), PageRequest(pageSize = 24))
        assertEquals(6, products.totalCount)

        val setupRepo = SqliteSetupRepository(db)
        val setups = setupRepo.listSetupsByProduct(ProductCode("COD-4410"), PageRequest(pageSize = 25))
        assertEquals(3, setups.totalCount)
        assertEquals("OP10", setups.items.first().phaseCode)

        val spareRepo = SqliteSparePartsRepository(db)
        val spares = spareRepo.listByTool("tool_mat_ut_0408", PageRequest(pageSize = 25))
        assertEquals(7, spares.totalCount)
        assertEquals(2, spares.items.count { it.isLowStock })

        val licenseRepo = SqliteLicenseRepository(db)
        val cert = licenseRepo.getCertificate()
        assertEquals("PART-8K4M-9X2P-44LQ", cert.productKey)
        assertEquals(8, licenseRepo.listDeviceLeases(PageRequest(pageSize = 10)).totalCount)
    }
}
