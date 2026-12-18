package it.officina.mod.customers

import it.officina.kernel.api.model.MachineId
import it.officina.kernel.api.model.PageRequest
import it.officina.kernel.api.model.PagedResult
import it.officina.kernel.api.model.ProductCode
import kotlinx.serialization.Serializable

@Serializable
enum class CustomerType(val label: String) {
    EXTERNAL("Cliente Esterno"),
    INTERNAL("Produzione Interna"),
}

@Serializable
data class Customer(
    val id: String,
    val name: String,
    val location: String,
    val vatNumber: String = "",
    val type: CustomerType = CustomerType.EXTERNAL,
    val requestedProductCount: Int = 0,
)

@Serializable
data class ProductCustomerRequest(
    val customerId: String,
    val customerName: String,
    val customerLocation: String,
    val customerType: CustomerType,
    val productCode: ProductCode,
    val agreedPriceEur: Double,
    val customerPartCode: String = "",
    val notes: String = "",
)

@Serializable
data class ProductDemandSummary(
    val productCode: ProductCode,
    val machineId: MachineId,
    val productDescription: String,
    val customerCount: Int,
    val externalCustomerCount: Int,
    val hasInternalProduction: Boolean,
    val customerNamesSummary: String,
)

@Serializable
data class CustomerFilter(
    val query: String = "",
    val type: CustomerType? = null,
)

@Serializable
data class DemandFilter(
    val query: String = "",
    val onlyMultiCustomer: Boolean = false,
    val onlyInternal: Boolean = false,
)

interface CustomerRepositoryPort {
    suspend fun listCustomers(page: PageRequest, filter: CustomerFilter = CustomerFilter()): PagedResult<Customer>
    suspend fun saveCustomer(customer: Customer): Customer
    suspend fun listRequestsForProduct(productCode: ProductCode, page: PageRequest): PagedResult<ProductCustomerRequest>
    suspend fun listProductDemandSummary(page: PageRequest, filter: DemandFilter = DemandFilter()): PagedResult<ProductDemandSummary>
    suspend fun saveProductRequest(
        customerId: String,
        productCode: ProductCode,
        agreedPriceEur: Double,
        customerPartCode: String,
        notes: String,
    )

    suspend fun removeProductRequest(customerId: String, productCode: ProductCode)
}

interface CustomerUseCases {
    suspend fun listCustomers(page: PageRequest, filter: CustomerFilter = CustomerFilter()): PagedResult<Customer>
    suspend fun createCustomer(
        name: String,
        location: String,
        vatNumber: String,
        type: CustomerType,
    ): Customer

    suspend fun listRequestsForProduct(productCode: ProductCode, page: PageRequest): PagedResult<ProductCustomerRequest>
    suspend fun listProductDemandSummary(page: PageRequest, filter: DemandFilter = DemandFilter()): PagedResult<ProductDemandSummary>
    suspend fun assignCustomerToProduct(
        customerId: String,
        productCode: ProductCode,
        agreedPriceEur: Double,
        customerPartCode: String,
        notes: String,
    )

    suspend fun removeCustomerFromProduct(customerId: String, productCode: ProductCode)
}

class CustomerService(
    private val repository: CustomerRepositoryPort,
    private val isModuleEntitled: suspend () -> Boolean = { true },
) : CustomerUseCases {

    private suspend fun requireEntitled() {
        check(isModuleEntitled()) {
            "Modulo 'mod-customers' non attivo nella licenza corrente. L'anagrafica clienti e lo storico domanda restano al sicuro in SQLite."
        }
    }

    override suspend fun listCustomers(page: PageRequest, filter: CustomerFilter): PagedResult<Customer> =
        repository.listCustomers(page, filter)

    override suspend fun createCustomer(
        name: String,
        location: String,
        vatNumber: String,
        type: CustomerType,
    ): Customer {
        requireEntitled()
        val cleanName = name.trim()
        require(cleanName.isNotEmpty()) { "La ragione sociale del cliente è obbligatoria." }
        val slug = cleanName.uppercase()
            .replace(Regex("[^A-Z0-9]+"), "-")
            .trim('-')
            .take(16)
            .ifEmpty { "CUST" }
        val id = "CLI-$slug-${kotlin.random.Random.nextInt(100, 999)}"
        return repository.saveCustomer(
            Customer(
                id = id,
                name = cleanName,
                location = location.trim(),
                vatNumber = vatNumber.trim(),
                type = type,
            ),
        )
    }

    override suspend fun listRequestsForProduct(
        productCode: ProductCode,
        page: PageRequest,
    ): PagedResult<ProductCustomerRequest> =
        repository.listRequestsForProduct(productCode, page)

    override suspend fun listProductDemandSummary(
        page: PageRequest,
        filter: DemandFilter,
    ): PagedResult<ProductDemandSummary> =
        repository.listProductDemandSummary(page, filter)

    override suspend fun assignCustomerToProduct(
        customerId: String,
        productCode: ProductCode,
        agreedPriceEur: Double,
        customerPartCode: String,
        notes: String,
    ) {
        requireEntitled()
        require(agreedPriceEur >= 0.0) { "Il prezzo concordato non può essere negativo." }
        repository.saveProductRequest(
            customerId = customerId,
            productCode = productCode,
            agreedPriceEur = agreedPriceEur,
            customerPartCode = customerPartCode.trim(),
            notes = notes.trim(),
        )
    }

    override suspend fun removeCustomerFromProduct(customerId: String, productCode: ProductCode) {
        requireEntitled()
        repository.removeProductRequest(customerId, productCode)
    }
}
