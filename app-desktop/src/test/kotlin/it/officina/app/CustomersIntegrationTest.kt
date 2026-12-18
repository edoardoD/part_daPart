package it.officina.app

import it.officina.adapter.sqlite.DemoDataSeeder
import it.officina.desktopui.OfficinaAppPorts
import it.officina.kernel.api.model.PageRequest
import it.officina.kernel.api.model.ProductCode
import it.officina.mod.customers.CustomerType
import it.officina.mod.customers.DemandFilter
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.koin.dsl.koinApplication
import java.nio.file.Path

class CustomersIntegrationTest {

    @Test
    fun `mod-customers tracks N-to-M customers, internal production, and demand analytics`(
        @TempDir tempDir: Path,
    ) = runTest {
        val koinApp = koinApplication {
            modules(embryoAppModule(tempDir.toFile()))
        }
        try {
            val seeder: DemoDataSeeder = koinApp.koin.get()
            seeder.seedIfEmpty()
            val ports: OfficinaAppPorts = koinApp.koin.get()

            // Entitlement active in seeded license
            val cert = ports.licenseUseCases.getCertificate()
            assertTrue(cert.modules.any { it.moduleId == "mod-customers" && it.enabled })

            // COD-4410 has 2 external customers + Grillo internal production = 3 total
            val multiDemand = ports.customerUseCases.listProductDemandSummary(
                page = PageRequest(pageSize = 25),
                filter = DemandFilter(onlyMultiCustomer = true),
            )
            val cod4410 = multiDemand.items.first { it.productCode == ProductCode("COD-4410") }
            assertEquals(3, cod4410.customerCount)
            assertEquals(2, cod4410.externalCustomerCount)
            assertTrue(cod4410.hasInternalProduction)

            // Create new customer and associate to COD-8025
            val created = ports.customerUseCases.createCustomer(
                name = "Officina Romagna S.r.l.",
                location = "Forlì (FC)",
                vatNumber = "04129850401",
                type = CustomerType.EXTERNAL,
            )
            ports.customerUseCases.assignCustomerToProduct(
                customerId = created.id,
                productCode = ProductCode("COD-8025"),
                agreedPriceEur = 118.0,
                customerPartCode = "ROM-8025",
                notes = "Nuovo ordine",
            )
            val reqs = ports.customerUseCases.listRequestsForProduct(ProductCode("COD-8025"), PageRequest(pageSize = 10))
            assertEquals(1, reqs.totalCount)
            assertEquals("Officina Romagna S.r.l.", reqs.items.first().customerName)
        } finally {
            koinApp.close()
        }
    }
}
