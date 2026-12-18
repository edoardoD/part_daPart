package it.officina.desktopui.features.customers

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.officina.desktopui.features.machines.SearchInputBox
import it.officina.desktopui.theme.*
import it.officina.kernel.api.model.PageRequest
import it.officina.kernel.api.model.PagedResult
import it.officina.kernel.api.model.SyncCursor
import it.officina.mod.customers.*
import it.officina.uigrid.GridAlignment
import it.officina.uigrid.GridColumn
import it.officina.uigrid.PagedDataGrid
import kotlinx.coroutines.launch

@Composable
fun RowScope.CustomersHeader(
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    showDirectoryTab: Boolean,
    onToggleTab: (Boolean) -> Unit,
    onNewCustomerClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Clienti & Analisi Domanda", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = OfficinaColors.TextPrimary)
        StatusBadge(
            text = "Modulo Licenza",
            fg = OfficinaColors.PrimaryDark,
            bg = OfficinaColors.PrimaryContainer,
            border = OfficinaColors.Primary.copy(alpha = 0.25f),
        )
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(OfficinaColors.SurfaceLow)
                .border(1.dp, OfficinaColors.OutlineVariant, RoundedCornerShape(6.dp))
                .padding(2.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            HeaderTabPill("Analisi Pezzi", selected = !showDirectoryTab) { onToggleTab(false) }
            HeaderTabPill("Anagrafica Clienti", selected = showDirectoryTab) { onToggleTab(true) }
        }
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        SearchInputBox(
            value = searchQuery,
            onValueChange = onSearchChange,
            placeholder = if (showDirectoryTab) "Cerca cliente, sede o P.IVA..." else "Cerca codice pezzo, descrizione o cliente...",
            modifier = Modifier.width(280.dp),
        )
        PrimaryButton(
            text = "Nuovo Cliente",
            icon = Icons.Outlined.Add,
            onClick = onNewCustomerClick,
        )
    }
}

@Composable
private fun HeaderTabPill(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .height(26.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(if (selected) OfficinaColors.Primary else OfficinaColors.SurfaceLow)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) OfficinaColors.OnPrimary else OfficinaColors.TextSecondary,
        )
    }
}

@Composable
fun CustomersAnalyticsScreen(
    customerUseCases: CustomerUseCases,
    searchQuery: String,
    showDirectoryTab: Boolean,
    showNewCustomerDialog: Boolean,
    onDismissNewCustomerDialog: () -> Unit,
    onToast: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var refreshTick by remember { mutableStateOf(0) }
    var demandFilterMode by remember { mutableStateOf("ALL") } // ALL, MULTI, INTERNAL
    var demandPageSize by remember { mutableStateOf(25) }
    var demandCursor by remember { mutableStateOf<SyncCursor?>(null) }
    var demandSelectedRow by remember { mutableStateOf(0) }
    var demandResult by remember { mutableStateOf(PagedResult<ProductDemandSummary>(emptyList(), 0, 0, demandPageSize)) }

    var customerPageSize by remember { mutableStateOf(25) }
    var customerCursor by remember { mutableStateOf<SyncCursor?>(null) }
    var customerSelectedRow by remember { mutableStateOf(0) }
    var customerResult by remember { mutableStateOf(PagedResult<Customer>(emptyList(), 0, 0, customerPageSize)) }

    var detailDemandProduct by remember { mutableStateOf<ProductDemandSummary?>(null) }

    LaunchedEffect(searchQuery, demandFilterMode, demandPageSize, demandCursor, refreshTick, showDirectoryTab) {
        if (!showDirectoryTab) {
            demandResult = customerUseCases.listProductDemandSummary(
                page = PageRequest(cursor = demandCursor, pageSize = demandPageSize),
                filter = DemandFilter(
                    query = searchQuery,
                    onlyMultiCustomer = demandFilterMode == "MULTI",
                    onlyInternal = demandFilterMode == "INTERNAL",
                ),
            )
            demandSelectedRow = demandSelectedRow.coerceIn(0, (demandResult.items.size - 1).coerceAtLeast(0))
        } else {
            customerResult = customerUseCases.listCustomers(
                page = PageRequest(cursor = customerCursor, pageSize = customerPageSize),
                filter = CustomerFilter(query = searchQuery),
            )
            customerSelectedRow = customerSelectedRow.coerceIn(0, (customerResult.items.size - 1).coerceAtLeast(0))
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (!showDirectoryTab) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Domanda Pezzi per Cliente & Produzione Interna (${demandResult.totalCount})",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = OfficinaColors.TextPrimary,
                    )
                }

                var filterOpen by remember { mutableStateOf(false) }
                val filterLabel = when (demandFilterMode) {
                    "MULTI" -> "Condivisi (≥ 2 clienti)"
                    "INTERNAL" -> "Produzione Interna"
                    else -> "Tutti i pezzi"
                }
                Box {
                    Row(
                        modifier = Modifier
                            .height(30.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(OfficinaColors.Surface)
                            .border(1.dp, OfficinaColors.OutlineVariant, RoundedCornerShape(6.dp))
                            .clickable { filterOpen = true }
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text("Filtro: $filterLabel", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = OfficinaColors.TextPrimary)
                        Icon(Icons.Outlined.ExpandMore, contentDescription = null, modifier = Modifier.size(16.dp), tint = OfficinaColors.TextSecondary)
                    }
                    DropdownMenu(expanded = filterOpen, onDismissRequest = { filterOpen = false }) {
                        DropdownMenuItem(text = { Text("Tutti i pezzi", fontSize = 12.sp) }, onClick = { demandFilterMode = "ALL"; demandCursor = null; filterOpen = false })
                        DropdownMenuItem(text = { Text("Condivisi (≥ 2 clienti)", fontSize = 12.sp) }, onClick = { demandFilterMode = "MULTI"; demandCursor = null; filterOpen = false })
                        DropdownMenuItem(text = { Text("Produzione Interna", fontSize = 12.sp) }, onClick = { demandFilterMode = "INTERNAL"; demandCursor = null; filterOpen = false })
                    }
                }
            }

            val demandColumns = remember {
                listOf(
                    GridColumn<ProductDemandSummary>("code", "CODICE PEZZO", fixedWidth = 115.dp, sortable = true, sortKey = { it.productCode.value }) { row, _, _ ->
                        Text(row.productCode.value, fontSize = 13.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = OfficinaColors.PrimaryDark)
                    },
                    GridColumn<ProductDemandSummary>("machine", "MACCHINA", fixedWidth = 95.dp, sortable = true, sortKey = { it.machineId.value }) { row, _, _ ->
                        Text(row.machineId.value, fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = OfficinaColors.TextSecondary)
                    },
                    GridColumn<ProductDemandSummary>("desc", "DESCRIZIONE PEZZO", weight = 1.6f, sortable = true, sortKey = { it.productDescription }) { row, _, _ ->
                        Text(row.productDescription, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = OfficinaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    GridColumn<ProductDemandSummary>("count", "RICHIESTE", fixedWidth = 96.dp, alignment = GridAlignment.CENTER, sortable = true, sortKey = { it.customerCount }) { row, _, _ ->
                        StatusBadge(
                            text = "${row.customerCount} ${if (row.customerCount == 1) "ente" else "enti"}",
                            fg = if (row.customerCount >= 2) OfficinaColors.PrimaryDark else OfficinaColors.TextSecondary,
                            bg = if (row.customerCount >= 2) OfficinaColors.PrimaryFixed else OfficinaColors.SurfaceContainer,
                            border = OfficinaColors.OutlineVariant,
                        )
                    },
                    GridColumn<ProductDemandSummary>("origin", "ORIGINE", fixedWidth = 165.dp) { row, _, _ ->
                        val label = buildString {
                            if (row.hasInternalProduction) append("Interno")
                            if (row.hasInternalProduction && row.externalCustomerCount > 0) append(" + ")
                            if (row.externalCustomerCount > 0) {
                                append("${row.externalCustomerCount} ${if (row.externalCustomerCount == 1) "esterno" else "esterni"}")
                            }
                            if (isEmpty()) append("Nessun cliente")
                        }
                        StatusBadge(
                            text = label,
                            fg = if (row.hasInternalProduction) OfficinaColors.InfoFg else OfficinaColors.TextPrimary,
                            bg = if (row.hasInternalProduction) OfficinaColors.InfoBg else OfficinaColors.SurfaceLow,
                            border = if (row.hasInternalProduction) OfficinaColors.InfoBorder else OfficinaColors.OutlineVariant,
                        )
                    },
                    GridColumn<ProductDemandSummary>("names", "CLIENTI / SEDI", weight = 1.8f) { row, _, _ ->
                        Text(
                            text = row.customerNamesSummary.ifBlank { "—" },
                            fontSize = 12.sp,
                            color = OfficinaColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    GridColumn<ProductDemandSummary>("actions", "AZIONI", fixedWidth = 132.dp, alignment = GridAlignment.END) { row, isSelected, _ ->
                        if (isSelected) {
                            PrimaryButton("Clienti (${row.customerCount})", height = 30.dp, onClick = { detailDemandProduct = row })
                        } else {
                            SecondaryButton("Clienti (${row.customerCount})", height = 30.dp, onClick = { detailDemandProduct = row })
                        }
                    },
                )
            }

            PagedDataGrid(
                result = demandResult,
                columns = demandColumns,
                entityPluralLabel = "prodotti",
                rowKey = { it.productCode.value },
                modifier = Modifier.weight(1f).fillMaxWidth(),
                selectedRowIndex = demandSelectedRow,
                onSelectionChange = { idx, _ -> demandSelectedRow = idx },
                onRowActivate = { row -> detailDemandProduct = row },
                onPageSizeChange = { demandPageSize = it; demandCursor = null },
                onPreviousPage = { demandResult.previousCursor?.let { demandCursor = it } },
                onNextPage = { demandResult.nextCursor?.let { demandCursor = it } },
            )
        } else {
            val customerColumns = remember {
                listOf(
                    GridColumn<Customer>("name", "RAGIONE SOCIALE / SEDE", weight = 1.8f, sortable = true, sortKey = { it.name }) { row, _, _ ->
                        Column {
                            Text(row.name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = OfficinaColors.TextPrimary)
                            if (row.location.isNotBlank()) {
                                Text(row.location, fontSize = 11.5.sp, color = OfficinaColors.TextSecondary)
                            }
                        }
                    },
                    GridColumn<Customer>("type", "TIPOLOGIA", fixedWidth = 170.dp, sortable = true, sortKey = { it.type.name }) { row, _, _ ->
                        StatusBadge(
                            text = row.type.label,
                            fg = if (row.type == CustomerType.INTERNAL) OfficinaColors.InfoFg else OfficinaColors.PrimaryDark,
                            bg = if (row.type == CustomerType.INTERNAL) OfficinaColors.InfoBg else OfficinaColors.PrimaryContainer,
                            border = if (row.type == CustomerType.INTERNAL) OfficinaColors.InfoBorder else OfficinaColors.Primary.copy(alpha = 0.25f),
                        )
                    },
                    GridColumn<Customer>("vat", "P.IVA / CODICE", fixedWidth = 150.dp) { row, _, _ ->
                        Text(row.vatNumber.ifBlank { "—" }, fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = OfficinaColors.TextSecondary)
                    },
                    GridColumn<Customer>("count", "PEZZI RICHIESTI", fixedWidth = 130.dp, alignment = GridAlignment.END, sortable = true, sortKey = { it.requestedProductCount }) { row, _, _ ->
                        Text(row.requestedProductCount.toString(), fontSize = 13.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = OfficinaColors.TextPrimary)
                    },
                )
            }

            PagedDataGrid(
                result = customerResult,
                columns = customerColumns,
                entityPluralLabel = "clienti",
                rowKey = { it.id },
                modifier = Modifier.weight(1f).fillMaxWidth(),
                selectedRowIndex = customerSelectedRow,
                onSelectionChange = { idx, _ -> customerSelectedRow = idx },
                onPageSizeChange = { customerPageSize = it; customerCursor = null },
                onPreviousPage = { customerResult.previousCursor?.let { customerCursor = it } },
                onNextPage = { customerResult.nextCursor?.let { customerCursor = it } },
            )
        }
    }

    // Dialog dettaglio richieste per prodotto + associazione N:M
    detailDemandProduct?.let { summary ->
        ProductCustomersDetailDialog(
            summary = summary,
            customerUseCases = customerUseCases,
            onDismiss = { detailDemandProduct = null },
            onChanged = {
                refreshTick++
                onToast(it)
            },
        )
    }

    // Dialog nuovo cliente / sede interna
    if (showNewCustomerDialog) {
        CreateCustomerDialog(
            onDismiss = onDismissNewCustomerDialog,
            onCreate = { name, location, vat, type ->
                scope.launch {
                    customerUseCases.createCustomer(name, location, vat, type)
                    refreshTick++
                    onDismissNewCustomerDialog()
                    onToast("Cliente \"$name\" registrato.")
                }
            },
        )
    }
}

@Composable
private fun ProductCustomersDetailDialog(
    summary: ProductDemandSummary,
    customerUseCases: CustomerUseCases,
    onDismiss: () -> Unit,
    onChanged: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var requests by remember { mutableStateOf<List<ProductCustomerRequest>>(emptyList()) }
    var allCustomers by remember { mutableStateOf<List<Customer>>(emptyList()) }
    var selectedCustomer by remember { mutableStateOf<Customer?>(null) }
    var dropdownOpen by remember { mutableStateOf(false) }
    var priceText by remember { mutableStateOf("0.00") }
    var customerCodeText by remember { mutableStateOf("") }
    var notesText by remember { mutableStateOf("") }
    var reloadTick by remember { mutableStateOf(0) }

    LaunchedEffect(summary.productCode, reloadTick) {
        requests = customerUseCases.listRequestsForProduct(summary.productCode, PageRequest(pageSize = 50)).items
        allCustomers = customerUseCases.listCustomers(PageRequest(pageSize = 100)).items
        if (selectedCustomer == null) {
            selectedCustomer = allCustomers.firstOrNull()
        }
    }

    IndustrialAlertDialog(
        title = "Clienti & Produzione Interna — ${summary.productCode.value}",
        icon = Icons.Outlined.Groups,
        width = 680.dp,
        onDismiss = onDismiss,
        footer = {
            Spacer(Modifier.weight(1f))
            PrimaryButton("Chiudi", onClick = onDismiss)
        },
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(summary.productDescription, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = OfficinaColors.TextPrimary)

            // Elenco richieste esistenti
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .border(1.dp, OfficinaColors.OutlineVariant, RoundedCornerShape(6.dp))
                    .background(OfficinaColors.Surface),
            ) {
                if (requests.isEmpty()) {
                    Text(
                        "Nessun cliente o produzione interna associata a questo pezzo.",
                        fontSize = 12.sp,
                        color = OfficinaColors.TextMuted,
                        modifier = Modifier.padding(12.dp),
                    )
                } else {
                    requests.forEach { req ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(req.customerName, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = OfficinaColors.TextPrimary)
                                    StatusBadge(
                                        text = req.customerType.label,
                                        fg = if (req.customerType == CustomerType.INTERNAL) OfficinaColors.InfoFg else OfficinaColors.PrimaryDark,
                                        bg = if (req.customerType == CustomerType.INTERNAL) OfficinaColors.InfoBg else OfficinaColors.PrimaryContainer,
                                        border = OfficinaColors.OutlineVariant,
                                    )
                                }
                                val meta = listOfNotNull(
                                    req.customerLocation.takeIf { it.isNotBlank() },
                                    req.customerPartCode.takeIf { it.isNotBlank() }?.let { "Cod. cliente: $it" },
                                    "Prezzo: € ${String.format("%.2f", req.agreedPriceEur)}",
                                ).joinToString(" • ")
                                Text(meta, fontSize = 11.5.sp, color = OfficinaColors.TextSecondary)
                            }
                            SecondaryButton(
                                text = "Rimuovi",
                                height = 28.dp,
                                onClick = {
                                    scope.launch {
                                        customerUseCases.removeCustomerFromProduct(req.customerId, summary.productCode)
                                        reloadTick++
                                        onChanged("Associazione rimossa per ${req.customerName}.")
                                    }
                                },
                            )
                        }
                    }
                }
            }

            // Form aggiunta associazione
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(OfficinaColors.SurfaceLow)
                    .border(1.dp, OfficinaColors.OutlineVariant, RoundedCornerShape(6.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Associa Cliente o Produzione Interna", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = OfficinaColors.TextPrimary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(modifier = Modifier.weight(1.4f)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(38.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(OfficinaColors.Surface)
                                .border(1.dp, OfficinaColors.OutlineVariant, RoundedCornerShape(6.dp))
                                .clickable { dropdownOpen = true }
                                .padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(selectedCustomer?.name ?: "Seleziona cliente...", fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Icon(Icons.Outlined.ExpandMore, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                        DropdownMenu(expanded = dropdownOpen, onDismissRequest = { dropdownOpen = false }) {
                            allCustomers.forEach { c ->
                                DropdownMenuItem(
                                    text = { Text("${c.name} (${c.location})", fontSize = 12.sp) },
                                    onClick = { selectedCustomer = c; dropdownOpen = false },
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = priceText,
                        onValueChange = { priceText = it },
                        label = { Text("Prezzo €", fontSize = 11.sp) },
                        singleLine = true,
                        modifier = Modifier.weight(0.7f),
                    )
                    OutlinedTextField(
                        value = customerCodeText,
                        onValueChange = { customerCodeText = it },
                        label = { Text("Cod. Cliente", fontSize = 11.sp) },
                        singleLine = true,
                        modifier = Modifier.weight(0.9f),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = notesText,
                        onValueChange = { notesText = it },
                        label = { Text("Note richiesta", fontSize = 11.sp) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    PrimaryButton(
                        text = "Associa",
                        icon = Icons.Outlined.Add,
                        enabled = selectedCustomer != null,
                        onClick = {
                            val cust = selectedCustomer ?: return@PrimaryButton
                            val parsedPrice = priceText.replace(",", ".").toDoubleOrNull() ?: 0.0
                            scope.launch {
                                customerUseCases.assignCustomerToProduct(
                                    customerId = cust.id,
                                    productCode = summary.productCode,
                                    agreedPriceEur = parsedPrice,
                                    customerPartCode = customerCodeText,
                                    notes = notesText,
                                )
                                reloadTick++
                                notesText = ""
                                customerCodeText = ""
                                onChanged("${cust.name} associato a ${summary.productCode.value}.")
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun CreateCustomerDialog(
    onDismiss: () -> Unit,
    onCreate: (name: String, location: String, vat: String, type: CustomerType) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var location by remember { mutableStateOf("") }
    var vat by remember { mutableStateOf("") }
    var type by remember { mutableStateOf(CustomerType.EXTERNAL) }

    IndustrialAlertDialog(
        title = "Nuovo Cliente o Sede Interna",
        icon = Icons.Outlined.Business,
        width = 480.dp,
        onDismiss = onDismiss,
        footer = {
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton("Annulla", onClick = onDismiss)
                PrimaryButton(
                    text = "Salva",
                    enabled = name.isNotBlank(),
                    onClick = { onCreate(name, location, vat, type) },
                )
            }
        },
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CustomerType.entries.forEach { option ->
                    val selected = type == option
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(34.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (selected) OfficinaColors.PrimaryContainer else OfficinaColors.Surface)
                            .border(1.dp, if (selected) OfficinaColors.Primary else OfficinaColors.OutlineVariant, RoundedCornerShape(6.dp))
                            .clickable { type = option }
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Text(option.label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = if (selected) OfficinaColors.PrimaryDark else OfficinaColors.TextSecondary)
                    }
                }
            }
            OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Ragione Sociale / Stabilimento") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = location, onValueChange = { location = it }, label = { Text("Sede / Città (es. Cesena)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = vat, onValueChange = { vat = it }, label = { Text("Partita IVA (opzionale)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        }
    }
}
