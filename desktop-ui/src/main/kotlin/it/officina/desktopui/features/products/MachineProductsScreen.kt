package it.officina.desktopui.features.products

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.officina.desktopui.features.machines.FormField
import it.officina.desktopui.features.machines.SearchInputBox
import it.officina.desktopui.theme.*
import it.officina.kernel.api.model.*
import it.officina.kernel.api.ports.input.MachineUseCases
import it.officina.kernel.api.ports.input.ProductUseCases
import it.officina.uigrid.GridAlignment
import it.officina.uigrid.GridColumn
import it.officina.uigrid.PagedDataGrid
import kotlinx.coroutines.launch

@Composable
fun MachineProductsHeader(
    machine: Machine,
    machineUseCases: MachineUseCases,
    searchQuery: String,
    canGoBack: Boolean,
    canGoForward: Boolean,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onSearchChange: (String) -> Unit,
    onBackToMachines: () -> Unit,
    onMachineSelected: (Machine) -> Unit,
    onNewProductClick: () -> Unit,
) {
    var machineDropdownOpen by remember { mutableStateOf(false) }
    var availableMachines by remember { mutableStateOf<List<Machine>>(emptyList()) }

    LaunchedEffect(machineDropdownOpen) {
        if (machineDropdownOpen && availableMachines.isEmpty()) {
            availableMachines = machineUseCases.listMachines(PageRequest(pageSize = 50)).items
        }
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        PageHistoryButtons(
            canGoBack = canGoBack,
            canGoForward = canGoForward,
            onBack = onBack,
            onForward = onForward,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "Macchine",
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium,
                color = OfficinaColors.TextSecondary,
                modifier = Modifier.clickable(onClick = onBackToMachines),
            )
            Text("›", fontSize = 14.sp, color = OfficinaColors.TextMuted)
            Box {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(OfficinaColors.PrimaryContainer)
                        .border(1.dp, OfficinaColors.Primary.copy(alpha = 0.35f), RoundedCornerShape(6.dp))
                        .clickable { machineDropdownOpen = true }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = machine.id.value,
                        fontSize = 13.5.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = OfficinaColors.PrimaryDark,
                    )
                    Text(
                        text = "• ${machine.manufacturerAndModel}",
                        fontSize = 12.sp,
                        color = OfficinaColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Icon(
                        imageVector = Icons.Outlined.ExpandMore,
                        contentDescription = "Cambia Macchina",
                        tint = OfficinaColors.PrimaryDark,
                        modifier = Modifier.size(16.dp),
                    )
                }

                DropdownMenu(
                    expanded = machineDropdownOpen,
                    onDismissRequest = { machineDropdownOpen = false },
                ) {
                    availableMachines.forEach { m ->
                        val isCurrent = m.id == machine.id
                        DropdownMenuItem(
                            text = {
                                Row(
                                    modifier = Modifier.width(320.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${m.id.value} • ${m.manufacturerAndModel}",
                                            fontSize = 12.5.sp,
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                            color = if (isCurrent) OfficinaColors.Primary else OfficinaColors.TextPrimary,
                                        )
                                        Text(
                                            text = "${m.historizedProductCount} prodotti • ${m.protocol.displayName}",
                                            fontSize = 11.sp,
                                            color = OfficinaColors.TextSecondary,
                                        )
                                    }
                                    if (isCurrent) {
                                        StatusBadge("Attiva", OfficinaColors.SuccessFg, OfficinaColors.SuccessBg, OfficinaColors.SuccessBorder)
                                    }
                                }
                            },
                            onClick = {
                                machineDropdownOpen = false
                                if (!isCurrent) onMachineSelected(m)
                            },
                        )
                    }
                }
            }
        }
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SearchInputBox(
            value = searchQuery,
            onValueChange = onSearchChange,
            placeholder = "Cerca codice prodotto, descrizione o O-program su ${machine.id.value}...",
            modifier = Modifier.width(340.dp),
        )
        PrimaryButton(
            text = "Nuovo Prodotto",
            icon = Icons.Outlined.Add,
            height = 32.dp,
            onClick = onNewProductClick,
        )
    }
}

@Composable
fun MachineProductsScreen(
    machine: Machine,
    productUseCases: ProductUseCases,
    searchQuery: String,
    showNewProductDialog: Boolean,
    onDismissNewProduct: () -> Unit,
    onOpenProduct: (Product) -> Unit,
    onToast: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var filterMode by remember { mutableStateOf("ALL") } // ALL, PHOTOS, MODIFIED
    var isCardView by remember { mutableStateOf(false) }
    var pageSize by remember { mutableStateOf(24) }
    var cursor by remember { mutableStateOf<SyncCursor?>(null) }
    var selectedRow by remember { mutableStateOf(0) }
    var focusedCol by remember { mutableStateOf(1) }
    var refreshTick by remember { mutableStateOf(0) }

    var previewPhotoProduct by remember { mutableStateOf<Product?>(null) }
    var saveFromCncProduct by remember { mutableStateOf<Product?>(null) }

    var pagedResult by remember {
        mutableStateOf(PagedResult<Product>(emptyList(), 0, 0, pageSize))
    }

    LaunchedEffect(machine.id, searchQuery, filterMode, pageSize, cursor, refreshTick) {
        pagedResult = productUseCases.listMachineProducts(
            machineId = machine.id,
            page = PageRequest(cursor = cursor, pageSize = pageSize),
            filter = ProductFilter(
                query = searchQuery,
                onlyWithPhotos = filterMode == "PHOTOS",
                onlyModifiedOnCnc = filterMode == "MODIFIED",
            ),
        )
        selectedRow = selectedRow.coerceIn(0, (pagedResult.items.size - 1).coerceAtLeast(0))
    }

    val modifiedCount = pagedResult.items.count { it.badgeStatus == ProductBadgeStatus.MODIFIED_ON_CNC }

    val columns = remember(onOpenProduct) {
        listOf(
            GridColumn<Product>(
                id = "photo",
                title = "FOTO",
                fixedWidth = 88.dp,
            ) { row, _, _ ->
                Box(
                    modifier = Modifier
                        .size(width = 64.dp, height = 42.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .border(1.dp, OfficinaColors.OutlineVariant, RoundedCornerShape(4.dp))
                        .clickable(enabled = row.primaryPhotoRef != null) { previewPhotoProduct = row },
                ) {
                    VaultImage(
                        objectKey = row.primaryPhotoRef?.physicalObjectKey,
                        contentDescription = row.description,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            },
            GridColumn<Product>(
                id = "code",
                title = "CODICE",
                fixedWidth = 112.dp,
                sortable = true,
                sortKey = { it.code.value },
            ) { row, _, _ ->
                Text(
                    text = row.code.value,
                    fontSize = 13.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = OfficinaColors.PrimaryDark,
                )
            },
            GridColumn<Product>(
                id = "description",
                title = "DESCRIZIONE PRODOTTO",
                weight = 2.1f,
                sortable = true,
                sortKey = { it.description },
            ) { row, _, _ ->
                Text(
                    text = row.description,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = OfficinaColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            GridColumn<Product>(
                id = "setups",
                title = "PIAZZAMENTI",
                fixedWidth = 210.dp,
            ) { row, _, _ ->
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "${row.setupCount} ${if (row.setupCount == 1) "piazzamento" else "piazzamenti"}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = OfficinaColors.TextPrimary,
                        maxLines = 1,
                    )
                    if (row.setupRangeLabel.isNotBlank()) {
                        Text(
                            text = row.setupRangeLabel,
                            fontSize = 11.5.sp,
                            fontFamily = FontFamily.Monospace,
                            color = OfficinaColors.TextSecondary,
                            maxLines = 1,
                        )
                    }
                }
            },
            GridColumn<Product>(
                id = "program",
                title = "PART-PROGRAM",
                fixedWidth = 165.dp,
            ) { row, _, _ ->
                Column {
                    Text(
                        text = row.primaryProgramName,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        color = OfficinaColors.TextPrimary,
                    )
                    if (row.lastSavedLabel.isNotBlank()) {
                        Text(
                            text = row.lastSavedLabel,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            color = OfficinaColors.TextSecondary,
                        )
                    }
                }
            },
            GridColumn<Product>(
                id = "status",
                title = "STATO",
                fixedWidth = 155.dp,
            ) { row, _, _ ->
                when (row.badgeStatus) {
                    ProductBadgeStatus.EQUIPPED -> StatusBadge(
                        text = "Attrezzato",
                        fg = OfficinaColors.OnPrimaryFixed,
                        bg = OfficinaColors.PrimaryFixed,
                        border = OfficinaColors.Primary.copy(alpha = 0.25f),
                    )
                    ProductBadgeStatus.MODIFIED_ON_CNC -> StatusBadge(
                        text = "↓ Modificato su CNC",
                        fg = OfficinaColors.InfoFg,
                        bg = OfficinaColors.InfoBg,
                        border = OfficinaColors.InfoBorder,
                        onClick = { saveFromCncProduct = row },
                    )
                    ProductBadgeStatus.NONE -> Text("—", fontSize = 12.sp, color = OfficinaColors.TextMuted)
                }
            },
            GridColumn<Product>(
                id = "actions",
                title = "AZIONI",
                fixedWidth = 104.dp,
                alignment = GridAlignment.END,
            ) { row, isSelected, _ ->
                if (isSelected) {
                    PrimaryButton("Apri →", height = 30.dp, onClick = { onOpenProduct(row) })
                } else {
                    SecondaryButton("Apri →", height = 30.dp, onClick = { onOpenProduct(row) })
                }
            },
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Sub-toolbar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "Prodotti Storicizzati su ${machine.id.value}",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = OfficinaColors.TextPrimary,
                    )
                    Text(
                        text = "(${pagedResult.totalCount})",
                        fontSize = 16.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        color = OfficinaColors.TextSecondary,
                    )
                }

                var filterDropdownOpen by remember { mutableStateOf(false) }
                val activeFilterLabel = when (filterMode) {
                    "PHOTOS" -> "Con foto staffaggio"
                    "MODIFIED" -> "Da salvare da CNC ($modifiedCount)"
                    else -> "Tutti i prodotti"
                }
                Box {
                    Row(
                        modifier = Modifier
                            .height(30.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(OfficinaColors.Surface)
                            .border(1.dp, OfficinaColors.OutlineVariant, RoundedCornerShape(6.dp))
                            .clickable { filterDropdownOpen = true }
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "Filtro: $activeFilterLabel",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = OfficinaColors.TextPrimary,
                        )
                        Icon(Icons.Outlined.ExpandMore, contentDescription = null, modifier = Modifier.size(16.dp), tint = OfficinaColors.TextSecondary)
                    }
                    DropdownMenu(expanded = filterDropdownOpen, onDismissRequest = { filterDropdownOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("Tutti i prodotti", fontSize = 12.sp) },
                            onClick = { filterMode = "ALL"; cursor = null; filterDropdownOpen = false },
                        )
                        DropdownMenuItem(
                            text = { Text("Con foto staffaggio", fontSize = 12.sp) },
                            onClick = { filterMode = "PHOTOS"; cursor = null; filterDropdownOpen = false },
                        )
                        DropdownMenuItem(
                            text = { Text("Da salvare da CNC ($modifiedCount)", fontSize = 12.sp, color = OfficinaColors.InfoFg, fontWeight = FontWeight.SemiBold) },
                            onClick = { filterMode = "MODIFIED"; cursor = null; filterDropdownOpen = false },
                        )
                    }
                }
            }

            // Segmented View Toggle (Vista Card | Vista Tabella Griglia)
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(OfficinaColors.Surface)
                    .border(1.dp, OfficinaColors.OutlineVariant, RoundedCornerShape(6.dp))
                    .padding(2.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                ViewToggleItem(
                    label = "Vista Card",
                    icon = Icons.Outlined.GridView,
                    selected = isCardView,
                    onClick = { isCardView = true },
                )
                ViewToggleItem(
                    label = "Vista Tabella Griglia",
                    icon = Icons.Outlined.TableRows,
                    selected = !isCardView,
                    onClick = { isCardView = false },
                )
            }
        }

        if (!isCardView) {
            PagedDataGrid(
                result = pagedResult,
                columns = columns,
                entityPluralLabel = "prodotti",
                rowKey = { it.code.value },
                rowHeight = 56.dp,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                selectedRowIndex = selectedRow,
                focusedColIndex = focusedCol,
                pageSizeOptions = listOf(24, 48, 96),
                onSelectionChange = { r, c -> selectedRow = r; focusedCol = c },
                onRowActivate = onOpenProduct,
                onNextPage = { cursor = pagedResult.nextCursor },
                onPreviousPage = { cursor = pagedResult.previousCursor },
                onPageSizeChange = { pageSize = it; cursor = null },
            )
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 270.dp),
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(pagedResult.items, key = { it.code.value }) { product ->
                    ProductPreviewCard(
                        product = product,
                        onOpen = { onOpenProduct(product) },
                        onPhotoZoom = { if (product.primaryPhotoRef != null) previewPhotoProduct = product },
                    )
                }
            }
        }
    }

    // AlertDialog: Anteprima Foto Ingrandita
    previewPhotoProduct?.let { prod ->
        IndustrialAlertDialog(
            title = "${prod.code.value} • ${prod.description}",
            icon = Icons.Outlined.PhotoCamera,
            width = 680.dp,
            onDismiss = { previewPhotoProduct = null },
            footer = {
                Spacer(Modifier.weight(1f))
                SecondaryButton("Chiudi", onClick = { previewPhotoProduct = null })
            },
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(OfficinaColors.SurfaceContainer)
                    .padding(16.dp),
                contentAlignment = Alignment.Center,
            ) {
                VaultImage(
                    objectKey = prod.primaryPhotoRef?.physicalObjectKey,
                    contentDescription = prod.description,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(420.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.White)
                        .border(1.dp, OfficinaColors.OutlineVariant, RoundedCornerShape(6.dp)),
                )
            }
        }
    }

    // AlertDialog: Nuovo Prodotto
    if (showNewProductDialog) {
        NewProductAlertDialog(
            machineId = machine.id,
            onDismiss = onDismissNewProduct,
            onCreate = { code, material, desc, setupCount ->
                scope.launch {
                    val created = productUseCases.createProduct(
                        machineId = machine.id,
                        code = ProductCode(code),
                        description = desc,
                        rawMaterial = material,
                        initialSetupCount = setupCount,
                    )
                    refreshTick++
                    onDismissNewProduct()
                    onToast("Prodotto ${created.code.value} creato con $setupCount piazzamenti.")
                    onOpenProduct(created)
                }
            },
        )
    }

    // AlertDialog: Salva Part-Program da CNC (FROM_CNC)
    saveFromCncProduct?.let { prod ->
        IndustrialAlertDialog(
            title = "Salva Part-Program da ${machine.id.value} — ${prod.code.value}",
            icon = Icons.Outlined.Download,
            width = 520.dp,
            onDismiss = { saveFromCncProduct = null },
            footer = {
                Spacer(Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryButton("Annulla", onClick = { saveFromCncProduct = null })
                    PrimaryButton(
                        text = "Salva da ${machine.id.value} (FROM_CNC)",
                        icon = Icons.Outlined.Download,
                        onClick = {
                            scope.launch {
                                productUseCases.saveModifiedFromCnc(prod.code)
                                refreshTick++
                                saveFromCncProduct = null
                                onToast("${prod.primaryProgramName} storicizzato da ${machine.id.value} come nuova revisione.")
                            }
                        },
                    )
                }
            },
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Su ${machine.id.value} è presente una versione modificata di ${prod.primaryProgramName} (salvata in macchina ${prod.modifiedOnCncTimestamp ?: "oggi alle 08:14"}).",
                    fontSize = 12.5.sp,
                    color = OfficinaColors.TextPrimary,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(OfficinaColors.SurfaceLow)
                        .border(1.dp, OfficinaColors.OutlineVariant, RoundedCornerShape(6.dp))
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column {
                        Text("Ultimo salvataggio su PC", fontSize = 11.sp, color = OfficinaColors.TextSecondary)
                        Text("${prod.lastSavedLabel} • ${prod.primaryProgramName}", fontSize = 12.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold)
                    }
                    Icon(Icons.AutoMirrored.Outlined.ArrowForward, contentDescription = null, tint = OfficinaColors.TextMuted)
                    Column(horizontalAlignment = Alignment.End) {
                        Text("Da salvare da ${machine.id.value}", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = OfficinaColors.InfoFg)
                        Text("${prod.modifiedOnCncTimestamp ?: "Oggi 08:14"} • ${prod.primaryProgramName}", fontSize = 12.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold)
                    }
                }
                Text(
                    text = "Storicizzando il file dal controllo numerico, la copia sul PC verrà aggiornata con quella provata in macchina come revisione immutabile.",
                    fontSize = 11.5.sp,
                    color = OfficinaColors.TextSecondary,
                )
            }
        }
    }
}

@Composable
private fun ViewToggleItem(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(if (selected) OfficinaColors.Primary else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) Color.White else OfficinaColors.TextSecondary,
            modifier = Modifier.size(15.dp),
        )
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) Color.White else OfficinaColors.TextSecondary,
        )
    }
}

@Composable
private fun ProductPreviewCard(
    product: Product,
    onOpen: () -> Unit,
    onPhotoZoom: () -> Unit,
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(OfficinaColors.Surface)
            .border(1.dp, OfficinaColors.Border, RoundedCornerShape(8.dp))
            .clickable(onClick = onOpen),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp)
                .clickable(onClick = onPhotoZoom),
        ) {
            VaultImage(
                objectKey = product.primaryPhotoRef?.physicalObjectKey,
                contentDescription = product.description,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = product.code.value,
                    fontSize = 13.5.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = OfficinaColors.PrimaryDark,
                )
                Text(
                    text = "${product.setupCount} piazz. ${product.setupRangeLabel}",
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    color = OfficinaColors.TextSecondary,
                )
            }
            Text(
                text = product.description,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = OfficinaColors.TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            HorizontalDivider(thickness = 1.dp, color = OfficinaColors.Border.copy(alpha = 0.6f))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = product.primaryProgramName,
                    fontSize = 11.5.sp,
                    fontFamily = FontFamily.Monospace,
                    color = OfficinaColors.TextSecondary,
                )
                Text(
                    text = "Apri →",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = OfficinaColors.Primary,
                )
            }
        }
    }
}

@Composable
private fun NewProductAlertDialog(
    machineId: MachineId,
    onDismiss: () -> Unit,
    onCreate: (String, String, String, Int) -> Unit,
) {
    var code by remember { mutableStateOf("COD-9104") }
    var material by remember { mutableStateOf("AL6082 T6 (120×80×35)") }
    var desc by remember { mutableStateOf("Supporto sensore asse Z fresato") }
    var setupsStr by remember { mutableStateOf("2") }

    IndustrialAlertDialog(
        title = "Nuovo Prodotto su ${machineId.value}",
        icon = Icons.Outlined.Inventory2,
        width = 500.dp,
        onDismiss = onDismiss,
        footer = {
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton("Annulla", onClick = onDismiss)
                PrimaryButton(
                    text = "Crea & Apri Piazzamenti",
                    enabled = code.isNotBlank() && desc.isNotBlank(),
                    onClick = { onCreate(code, material, desc, setupsStr.toIntOrNull() ?: 2) },
                )
            }
        },
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FormField("Codice Prodotto", code, { code = it }, Modifier.weight(1f), monospace = true)
                FormField("Materiale Grezzo", material, { material = it }, Modifier.weight(1f))
            }
            FormField("Descrizione Prodotto", desc, { desc = it }, Modifier.fillMaxWidth())
            FormField("Numero Piazzamenti", setupsStr, { setupsStr = it }, Modifier.width(180.dp), monospace = true)
        }
    }
}
