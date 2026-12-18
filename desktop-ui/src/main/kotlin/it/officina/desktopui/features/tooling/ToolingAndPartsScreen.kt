package it.officina.desktopui.features.tooling

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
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
import it.officina.kernel.api.model.PageRequest
import it.officina.kernel.api.model.PagedResult
import it.officina.kernel.api.ports.input.ImagePickerUseCase
import it.officina.kernel.api.ports.input.PickedAssetStream
import it.officina.kernel.api.ports.input.SystemClipboardUseCase
import it.officina.mod.spareparts.SparePartItem
import it.officina.mod.spareparts.SparePartsUseCases
import it.officina.mod.tooling.*
import it.officina.uigrid.*
import kotlinx.coroutines.launch

@Composable
fun ToolingHeader(
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    batchMode: Boolean,
    onToggleBatchMode: (Boolean) -> Unit,
    sparePartsModuleEnabled: Boolean = true,
    onNewToolClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            text = when {
                batchMode -> "Gestione Distinta Massiva Attrezzi"
                sparePartsModuleEnabled -> "Lista Attrezzi, Esploso & Ricambi"
                else -> "Lista Attrezzi"
            },
            fontSize = 15.5.sp,
            fontWeight = FontWeight.Bold,
            color = OfficinaColors.TextPrimary,
        )
        SearchInputBox(
            value = searchQuery,
            onValueChange = onSearchChange,
            placeholder = if (sparePartsModuleEnabled) {
                "Cerca matricola strumento, codice catalogo o ricambio... [Ctrl+K]"
            } else {
                "Cerca matricola strumento o codice catalogo... [Ctrl+K]"
            },
            modifier = Modifier.width(340.dp),
        )
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Mode switcher: Lista / Ricambi & Esploso | Distinta Massiva (BatchSpreadsheetGrid)
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(OfficinaColors.SurfaceContainer)
                .border(1.dp, OfficinaColors.OutlineVariant, RoundedCornerShape(6.dp))
                .padding(2.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            ModeTabPill(if (sparePartsModuleEnabled) "Ricambi & Esploso" else "Lista Attrezzi", !batchMode) { onToggleBatchMode(false) }
            ModeTabPill("Distinta Massiva", batchMode) { onToggleBatchMode(true) }
        }

        PrimaryButton(
            text = "+ Nuovo Strumento",
            icon = Icons.Outlined.Add,
            height = 32.dp,
            onClick = onNewToolClick,
        )
    }
}

@Composable
private fun ModeTabPill(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(if (selected) OfficinaColors.Primary else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        Text(
            text = label,
            fontSize = 11.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) Color.White else OfficinaColors.TextSecondary,
        )
    }
}

@Composable
fun ToolingAndPartsScreen(
    toolingUseCases: ToolingUseCases,
    sparePartsUseCases: SparePartsUseCases,
    imagePickerUseCase: ImagePickerUseCase,
    clipboardUseCase: SystemClipboardUseCase,
    searchQuery: String,
    batchMode: Boolean,
    sparePartsModuleEnabled: Boolean = true,
    showNewToolDialog: Boolean,
    onDismissNewToolDialog: () -> Unit,
    onToast: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var filterChip by remember { mutableStateOf("ALL") } // ALL, CLAMPING, CUTTING, LOW_STOCK
    var refreshTick by remember { mutableStateOf(0) }
    var toolsResult by remember { mutableStateOf(PagedResult<ToolItem>(emptyList(), 0, 0, 25)) }
    var selectedToolIndex by remember { mutableStateOf(0) }
    var focusedCol by remember { mutableStateOf(0) }
    var spareParts by remember { mutableStateOf<List<SparePartItem>>(emptyList()) }
    var draftSpareParts by remember { mutableStateOf<List<SparePartItem>>(emptyList()) }
    var dirtySpareIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    // Batch draft state for `BatchSpreadsheetGrid`
    var draftTools by remember { mutableStateOf<List<ToolItem>>(emptyList()) }
    var dirtyToolIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    // Dialog states
    var showAddSpareDialog by remember { mutableStateOf(false) }
    var showZoomExplodedDialog by remember { mutableStateOf(false) }
    var showReplaceExplodedDialog by remember { mutableStateOf(false) }

    LaunchedEffect(searchQuery, filterChip, refreshTick) {
        val cat = when (filterChip) {
            "CLAMPING" -> ToolCategory.CLAMPING
            "CUTTING" -> ToolCategory.CUTTING
            else -> null
        }
        val res = toolingUseCases.listTools(
            page = PageRequest(pageSize = 25),
            filter = ToolFilter(
                query = searchQuery,
                category = cat,
                onlyLowStock = filterChip == "LOW_STOCK",
            ),
        )
        toolsResult = res
        draftTools = res.items
        dirtyToolIds = emptySet()
        selectedToolIndex = selectedToolIndex.coerceIn(0, (res.items.size - 1).coerceAtLeast(0))
    }

    val selectedTool = toolsResult.items.getOrNull(selectedToolIndex)

    LaunchedEffect(selectedTool?.id, refreshTick, sparePartsModuleEnabled) {
        val loaded = if (sparePartsModuleEnabled && selectedTool != null) {
            sparePartsUseCases.listSpareParts(selectedTool.id, PageRequest(pageSize = 50)).items
        } else {
            emptyList()
        }
        spareParts = loaded
        draftSpareParts = loaded
        dirtySpareIds = emptySet()
    }

    if (batchMode) {
        BatchToolingSpreadsheetView(
            draftTools = draftTools,
            dirtyToolIds = dirtyToolIds,
            toolingUseCases = toolingUseCases,
            onUpdateDraft = { updated ->
                draftTools = draftTools.map { if (it.id == updated.id) updated else it }
                dirtyToolIds = dirtyToolIds + updated.id
            },
            onDiscard = {
                draftTools = toolsResult.items
                dirtyToolIds = emptySet()
                onToast("Modifiche in bozza annullate.")
            },
            onCommit = {
                scope.launch {
                    val result = toolingUseCases.commitBatchDraft(draftTools)
                    if (result.isSuccess) {
                        refreshTick++
                        onToast("Distinta attrezzaggio validata e salvata in SQLite.")
                    } else {
                        onToast("Errore validazione: ${result.exceptionOrNull()?.message}")
                    }
                }
            },
        )
    } else {
        MasterDetailToolingView(
            toolsResult = toolsResult,
            selectedToolIndex = selectedToolIndex,
            focusedCol = focusedCol,
            selectedTool = selectedTool,
            spareParts = draftSpareParts,
            dirtySpareIds = dirtySpareIds,
            sparePartsModuleEnabled = sparePartsModuleEnabled,
            filterChip = filterChip,
            onFilterChange = { filterChip = it },
            onSelectRow = { r, c -> selectedToolIndex = r; focusedCol = c },
            onUpdateSpareDraft = { updated ->
                draftSpareParts = draftSpareParts.map { if (it.id == updated.id) updated else it }
                dirtySpareIds = dirtySpareIds + updated.id
            },
            onDiscardSpareChanges = {
                draftSpareParts = spareParts
                dirtySpareIds = emptySet()
                onToast("Modifiche ricambi annullate.")
            },
            onDeleteSparePart = { part ->
                if (selectedTool != null) {
                    scope.launch {
                        runCatching {
                            sparePartsUseCases.deleteSparePart(part.id, selectedTool.id)
                        }.onSuccess {
                            refreshTick++
                            onToast("Ricambio ${part.partCode} rimosso dalla distinta di ${selectedTool.catalogCode}.")
                        }.onFailure { err ->
                            onToast("Errore eliminazione ricambio: ${err.message}")
                        }
                    }
                }
            },
            onAddSpareClick = { showAddSpareDialog = true },
            onSaveSpareChanges = {
                val tool = selectedTool ?: return@MasterDetailToolingView
                scope.launch {
                    runCatching {
                        sparePartsUseCases.saveSparePartsBatch(tool.id, draftSpareParts)
                    }.onSuccess { saved ->
                        refreshTick++
                        onToast("Salvati ${saved.size} componenti di ricambio in SQLite per ${tool.catalogCode}.")
                    }.onFailure { err ->
                        onToast("Errore salvataggio ricambi: ${err.message}")
                    }
                }
            },
            onZoomExploded = { showZoomExplodedDialog = true },
            onReplaceExploded = { showReplaceExplodedDialog = true },
            onCopySpareCode = { code ->
                clipboardUseCase.copyToClipboard(code)
                onToast("Codice $code copiato negli appunti.")
            },
            onToast = onToast,
        )
    }

    // AlertDialog 1: + Nuovo Strumento
    if (showNewToolDialog) {
        NewToolAlertDialog(
            onDismiss = onDismissNewToolDialog,
            onSave = { serial, catalog, model, category, params, pos ->
                scope.launch {
                    toolingUseCases.createTool(serial, catalog, model, category, params, pos)
                    refreshTick++
                    onDismissNewToolDialog()
                    onToast("Strumento $serial aggiunto al parco attrezzaggio.")
                }
            },
        )
    }

    // AlertDialog 2: + Aggiungi Ricambio
    if (sparePartsModuleEnabled && showAddSpareDialog && selectedTool != null) {
        AddSparePartAlertDialog(
            tool = selectedTool,
            nextPos = (spareParts.maxOfOrNull { it.explodedPosition } ?: 0) + 1,
            onDismiss = { showAddSpareDialog = false },
            onSave = { pos, code, desc, avail, minStock ->
                scope.launch {
                    sparePartsUseCases.addSparePart(selectedTool.id, pos, code, desc, avail, minStock)
                    refreshTick++
                    showAddSpareDialog = false
                    onToast("Ricambio $code (Pos. #$pos) collegato a ${selectedTool.catalogCode}.")
                }
            },
        )
    }

    // AlertDialog 3: Zoom Esploso Tecnico
    if (sparePartsModuleEnabled && showZoomExplodedDialog && selectedTool != null) {
        IndustrialAlertDialog(
            title = "Esploso Tecnico Ingrandito — ${selectedTool.explodedDiagramTitle.ifBlank { selectedTool.catalogCode }} (Pos. 1–${spareParts.size})",
            icon = Icons.Outlined.ZoomIn,
            width = 760.dp,
            onDismiss = { showZoomExplodedDialog = false },
            footer = {
                Spacer(Modifier.weight(1f))
                SecondaryButton("Chiudi", onClick = { showZoomExplodedDialog = false })
            },
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.White)
                    .padding(16.dp),
                contentAlignment = Alignment.Center,
            ) {
                VaultImage(
                    objectKey = selectedTool.explodedDiagramRef?.physicalObjectKey,
                    contentDescription = "Esploso tecnico ingrandito",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth().height(460.dp),
                )
            }
        }
    }

    // AlertDialog 4: Sostituisci Esploso (Upload reale via ImagePickerUseCase -> Vault CAS)
    if (sparePartsModuleEnabled && showReplaceExplodedDialog && selectedTool != null) {
        var pickedAsset by remember { mutableStateOf<PickedAssetStream?>(null) }
        var uploading by remember { mutableStateOf(false) }

        IndustrialAlertDialog(
            title = "Sostituisci Tavola Esploso — ${selectedTool.catalogCode}",
            icon = Icons.Outlined.UploadFile,
            width = 480.dp,
            onDismiss = {
                pickedAsset?.source?.close()
                showReplaceExplodedDialog = false
            },
            footer = {
                Spacer(Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryButton("Annulla", onClick = {
                        pickedAsset?.source?.close()
                        showReplaceExplodedDialog = false
                    })
                    PrimaryButton(
                        text = if (uploading) "Salvataggio..." else "Carica nel Vault",
                        enabled = pickedAsset != null && !uploading,
                        onClick = {
                            val asset = pickedAsset ?: return@PrimaryButton
                            scope.launch {
                                uploading = true
                                sparePartsUseCases.replaceExplodedDiagram(selectedTool.id, asset.fileName, asset.source)
                                uploading = false
                                showReplaceExplodedDialog = false
                                refreshTick++
                                onToast("Tavola ${asset.fileName} salvata nel Vault CAS per ${selectedTool.catalogCode}.")
                            }
                        },
                    )
                }
            },
        ) {
            Column(
                modifier = Modifier
                    .padding(16.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(OfficinaColors.SurfaceLow)
                    .border(1.dp, OfficinaColors.OutlineVariant, RoundedCornerShape(8.dp))
                    .clickable {
                        scope.launch {
                            val chosen = imagePickerUseCase.pickImage("Seleziona Tavola Esploso (${selectedTool.catalogCode})")
                            if (chosen != null) {
                                pickedAsset?.source?.close()
                                pickedAsset = chosen
                            }
                        }
                    }
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(Icons.Outlined.UploadFile, contentDescription = null, tint = OfficinaColors.Primary, modifier = Modifier.size(28.dp))
                Text(
                    text = pickedAsset?.fileName ?: "Clicca per scegliere una tavola PNG o JPG dal computer",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (pickedAsset != null) OfficinaColors.PrimaryDark else OfficinaColors.TextPrimary,
                )
                Text(
                    text = if (pickedAsset != null) "Pronta per il caricamento in streaming nel Vault CAS" else "Risoluzione consigliata ≥ 1200×900 px con richiami numerati",
                    fontSize = 11.sp,
                    color = OfficinaColors.TextSecondary,
                )
            }
        }
    }
}

@Composable
private fun MasterDetailToolingView(
    toolsResult: PagedResult<ToolItem>,
    selectedToolIndex: Int,
    focusedCol: Int,
    selectedTool: ToolItem?,
    spareParts: List<SparePartItem>,
    dirtySpareIds: Set<String>,
    sparePartsModuleEnabled: Boolean,
    filterChip: String,
    onFilterChange: (String) -> Unit,
    onSelectRow: (Int, Int) -> Unit,
    onUpdateSpareDraft: (SparePartItem) -> Unit,
    onDiscardSpareChanges: () -> Unit,
    onDeleteSparePart: (SparePartItem) -> Unit,
    onAddSpareClick: () -> Unit,
    onSaveSpareChanges: () -> Unit,
    onZoomExploded: () -> Unit,
    onReplaceExploded: () -> Unit,
    onCopySpareCode: (String) -> Unit,
    onToast: (String) -> Unit,
) {
    val toolColumns = remember {
        listOf(
            GridColumn<ToolItem>("serial", "Matricola", fixedWidth = 118.dp, sortable = true, sortKey = { it.companySerial }) { row, _, _ ->
                Text(row.companySerial, fontSize = 12.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold, color = OfficinaColors.Primary)
            },
            GridColumn<ToolItem>("catalog", "Cod. Catalogo", fixedWidth = 152.dp, sortable = true, sortKey = { it.catalogCode }) { row, _, _ ->
                Text(row.catalogCode, fontSize = 11.5.sp, fontFamily = FontFamily.Monospace, color = OfficinaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            },
            GridColumn<ToolItem>("model", "Modello & Marca", weight = 1.8f, sortable = true, sortKey = { it.modelAndBrand }) { row, _, _ ->
                Text(row.modelAndBrand, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = OfficinaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            },
            GridColumn<ToolItem>("category", "Categoria", fixedWidth = 98.dp) { row, _, _ ->
                if (row.category == ToolCategory.CLAMPING) {
                    StatusBadge("Bloccaggio", OfficinaColors.PrimaryDark, OfficinaColors.PrimaryFixed, OfficinaColors.Primary.copy(alpha = 0.25f))
                } else {
                    StatusBadge("Taglio", OfficinaColors.TextSecondary, OfficinaColors.SurfaceContainer, OfficinaColors.OutlineVariant)
                }
            },
            GridColumn<ToolItem>("params", "Parametri", fixedWidth = 132.dp) { row, _, _ ->
                Text(row.technicalParams, fontSize = 11.5.sp, fontFamily = FontFamily.Monospace, color = OfficinaColors.TextPrimary)
            },
            GridColumn<ToolItem>("status", "Stato Uso", fixedWidth = 108.dp) { row, _, _ ->
                when (row.usageStatus) {
                    ToolUsageStatus.IN_USE -> StatusBadge("In uso", OfficinaColors.OnSecondaryFixed, OfficinaColors.SecondaryContainer, OfficinaColors.OutlineVariant)
                    ToolUsageStatus.AVAILABLE -> StatusBadge("Disponibile", OfficinaColors.TextPrimary, OfficinaColors.SurfaceContainer, OfficinaColors.OutlineVariant)
                    ToolUsageStatus.MAINTENANCE -> StatusBadge("Manutenzione", OfficinaColors.DangerFg, OfficinaColors.DangerBg, OfficinaColors.DangerBorder)
                }
            },
            GridColumn<ToolItem>("pos", "Posizione", fixedWidth = 136.dp) { row, _, _ ->
                Text(row.mountingPosition, fontSize = 11.5.sp, fontFamily = FontFamily.Monospace, color = OfficinaColors.TextPrimary)
            },
        )
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Top Half: Strumenti Presenti in Azienda (Funzionalità Kernel)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (sparePartsModuleEnabled) Modifier.height(255.dp) else Modifier.weight(1f))
                .clip(RoundedCornerShape(8.dp))
                .background(Color.White)
                .border(1.dp, OfficinaColors.Border, RoundedCornerShape(8.dp)),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("STRUMENTI PRESENTI IN AZIENDA", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = OfficinaColors.TextSecondary, letterSpacing = 0.5.sp)
                    FilterChipButton("Tutti (${toolsResult.totalCount})", filterChip == "ALL", { onFilterChange("ALL") })
                    FilterChipButton("Bloccaggio", filterChip == "CLAMPING", { onFilterChange("CLAMPING") })
                    FilterChipButton("Taglio", filterChip == "CUTTING", { onFilterChange("CUTTING") })
                }
                Text(
                    text = "Righe 1–${toolsResult.items.size} di ${toolsResult.totalCount}",
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    color = OfficinaColors.TextSecondary,
                )
            }
            HorizontalDivider(thickness = 1.dp, color = OfficinaColors.Border)

            PagedDataGrid(
                result = toolsResult,
                columns = toolColumns,
                entityPluralLabel = "strumenti",
                rowKey = { it.id },
                modifier = Modifier.weight(1f).fillMaxWidth(),
                selectedRowIndex = selectedToolIndex,
                focusedColIndex = focusedCol,
                showPaginationFooter = false,
                onSelectionChange = onSelectRow,
            )
        }

        // Bottom Half: 58% Left Spare Parts Grid / 42% Right Exploded Diagram (Modulo licenziabile mod-spare-parts)
        if (!sparePartsModuleEnabled) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(OfficinaColors.SurfaceLow)
                    .border(1.dp, OfficinaColors.OutlineVariant, RoundedCornerShape(8.dp))
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Lock,
                    contentDescription = null,
                    tint = OfficinaColors.TextSecondary,
                    modifier = Modifier.size(20.dp),
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Esploso Tecnico & Componenti di Ricambio (mod-spare-parts)",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = OfficinaColors.TextPrimary,
                    )
                    Text(
                        text = "Modulo opzionale non attivo nella licenza corrente. La lista attrezzi e le distinte di piazzamento restano disponibili nel Kernel; attiva il modulo dalla sezione Licenza per sbloccare tavole esplose e ricambi.",
                        fontSize = 11.5.sp,
                        color = OfficinaColors.TextSecondary,
                    )
                }
                StatusBadge(
                    text = "Modulo su Licenza",
                    fg = OfficinaColors.TextSecondary,
                    bg = OfficinaColors.SurfaceContainer,
                    border = OfficinaColors.OutlineVariant,
                )
            }
        } else {
            Row(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
            // Bottom-Left (58%): Parti di Ricambio (Griglia unificata :ui-grid editabile one-click)
            var selectedSpareRow by remember(selectedTool?.id) { mutableStateOf(0) }
            var focusedSpareCol by remember(selectedTool?.id) { mutableStateOf(0) }
            val sparePagedResult = remember(spareParts) {
                PagedResult(
                    items = spareParts,
                    totalCount = spareParts.size,
                    offset = 0,
                    pageSize = spareParts.size.coerceAtLeast(25),
                )
            }
            val spareColumns = remember(dirtySpareIds) {
                listOf(
                    GridColumn<SparePartItem>("pos", "Pos. (#)", fixedWidth = 58.dp, sortable = true, sortKey = { it.explodedPosition }) { part, _, _ ->
                        OneClickEditableTextCell(
                            value = part.explodedPosition.toString(),
                            isDirty = part.id in dirtySpareIds,
                            errorMessage = if (part.explodedPosition < 1) "Pos >= 1" else null,
                            onValueChange = { txt ->
                                val parsed = txt.filter { it.isDigit() }.toIntOrNull() ?: 1
                                onUpdateSpareDraft(part.copy(explodedPosition = parsed))
                            },
                            monospace = true,
                        )
                    },
                    GridColumn<SparePartItem>("code", "Codice Ricambio", fixedWidth = 152.dp, sortable = true, sortKey = { it.partCode }) { part, _, _ ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxSize()) {
                            OneClickEditableTextCell(
                                value = part.partCode,
                                isDirty = part.id in dirtySpareIds,
                                errorMessage = if (part.partCode.isBlank()) "Obbligatorio" else null,
                                onValueChange = { onUpdateSpareDraft(part.copy(partCode = it)) },
                                monospace = true,
                                modifier = Modifier.weight(1f),
                            )
                            Icon(
                                imageVector = Icons.Outlined.ContentCopy,
                                contentDescription = "Copia codice",
                                tint = OfficinaColors.TextMuted,
                                modifier = Modifier
                                    .size(14.dp)
                                    .clickable { onCopySpareCode(part.partCode) },
                            )
                        }
                    },
                    GridColumn<SparePartItem>("desc", "Descrizione Parte", weight = 1.5f) { part, _, _ ->
                        OneClickEditableTextCell(
                            value = part.description,
                            isDirty = part.id in dirtySpareIds,
                            errorMessage = null,
                            onValueChange = { onUpdateSpareDraft(part.copy(description = it)) },
                            monospace = false,
                        )
                    },
                    GridColumn<SparePartItem>("req", "Q.tà/Str.", fixedWidth = 68.dp, alignment = GridAlignment.CENTER) { part, _, _ ->
                        OneClickEditableTextCell(
                            value = part.requiredPerTool.toString(),
                            isDirty = part.id in dirtySpareIds,
                            errorMessage = null,
                            onValueChange = { txt ->
                                val parsed = txt.filter { it.isDigit() }.toIntOrNull() ?: 1
                                onUpdateSpareDraft(part.copy(requiredPerTool = parsed.coerceAtLeast(1)))
                            },
                            monospace = true,
                        )
                    },
                    GridColumn<SparePartItem>("avail", "Giacenza", fixedWidth = 74.dp, alignment = GridAlignment.CENTER) { part, _, _ ->
                        OneClickEditableTextCell(
                            value = part.availableQuantity.toString(),
                            isDirty = part.id in dirtySpareIds,
                            errorMessage = if (part.isLowStock) "Sottoscorta" else null,
                            onValueChange = { txt ->
                                val parsed = txt.filter { it.isDigit() }.toIntOrNull() ?: 0
                                onUpdateSpareDraft(part.copy(availableQuantity = parsed))
                            },
                            monospace = true,
                        )
                    },
                    GridColumn<SparePartItem>("min", "Min.", fixedWidth = 58.dp, alignment = GridAlignment.CENTER) { part, _, _ ->
                        OneClickEditableTextCell(
                            value = part.minStock.toString(),
                            isDirty = part.id in dirtySpareIds,
                            errorMessage = null,
                            onValueChange = { txt ->
                                val parsed = txt.filter { it.isDigit() }.toIntOrNull() ?: 0
                                onUpdateSpareDraft(part.copy(minStock = parsed))
                            },
                            monospace = true,
                        )
                    },
                    GridColumn<SparePartItem>("del", "", fixedWidth = 38.dp, alignment = GridAlignment.CENTER) { part, _, _ ->
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = "Rimuovi ricambio",
                            tint = OfficinaColors.DangerFg,
                            modifier = Modifier
                                .size(16.dp)
                                .clickable { onDeleteSparePart(part) },
                        )
                    },
                )
            }

            Column(
                modifier = Modifier
                    .weight(0.58f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.White)
                    .border(1.dp, OfficinaColors.Border, RoundedCornerShape(8.dp)),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(OfficinaColors.Primary))
                        Text(
                            text = "Parti di Ricambio & Giacenze — ${selectedTool?.catalogCode ?: "—"}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = OfficinaColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        SecondaryButton("+ Aggiungi", icon = Icons.Outlined.Add, height = 28.dp, onClick = onAddSpareClick)
                        if (dirtySpareIds.isNotEmpty()) {
                            SecondaryButton("Annulla", height = 28.dp, onClick = onDiscardSpareChanges)
                        }
                        PrimaryButton(
                            text = if (dirtySpareIds.isEmpty()) "Salva Modifiche" else "Salva (${dirtySpareIds.size})",
                            icon = Icons.Outlined.Save,
                            height = 28.dp,
                            enabled = dirtySpareIds.isNotEmpty(),
                            onClick = onSaveSpareChanges,
                        )
                    }
                }
                HorizontalDivider(thickness = 1.dp, color = OfficinaColors.Border)

                PagedDataGrid(
                    result = sparePagedResult,
                    columns = spareColumns,
                    entityPluralLabel = "ricambi",
                    rowKey = { it.id },
                    rowHeight = 36.dp,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    selectedRowIndex = selectedSpareRow.coerceIn(0, (spareParts.size - 1).coerceAtLeast(0)),
                    focusedColIndex = focusedSpareCol,
                    pageSizeOptions = listOf(25, 50),
                    onSelectionChange = { r, c -> selectedSpareRow = r; focusedSpareCol = c },
                    onNextPage = {},
                    onPreviousPage = {},
                    onPageSizeChange = {},
                )
            }

            // Bottom-Right (42%): Esploso Tecnico
            Column(
                modifier = Modifier
                    .weight(0.42f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.White)
                    .border(1.dp, OfficinaColors.Border, RoundedCornerShape(8.dp)),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Esploso Tecnico — ${selectedTool?.explodedDiagramTitle?.ifBlank { selectedTool.catalogCode } ?: "SYSTEM \"D\""}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = OfficinaColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        SecondaryButton("Zoom", icon = Icons.Outlined.ZoomIn, height = 28.dp, onClick = onZoomExploded)
                        SecondaryButton("Sostituisci Esploso", icon = Icons.Outlined.UploadFile, height = 28.dp, onClick = onReplaceExploded)
                    }
                }
                HorizontalDivider(thickness = 1.dp, color = OfficinaColors.Border)

                Column(
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color.White)
                            .border(1.dp, OfficinaColors.Border, RoundedCornerShape(6.dp))
                            .clickable(onClick = onZoomExploded)
                            .padding(8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        VaultImage(
                            objectKey = selectedTool?.explodedDiagramRef?.physicalObjectKey,
                            contentDescription = "Esploso tecnico",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }

                    // Numbered Legend 1..7
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(OfficinaColors.SurfaceSubtle)
                            .border(1.dp, OfficinaColors.Border, RoundedCornerShape(6.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        spareParts.chunked(2).forEach { pair ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                pair.forEach { p ->
                                    Row(modifier = Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                        Text("${p.explodedPosition}:", fontSize = 11.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = OfficinaColors.Primary)
                                        Text(p.description, fontSize = 11.sp, color = OfficinaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun BatchToolingSpreadsheetView(
    draftTools: List<ToolItem>,
    dirtyToolIds: Set<String>,
    toolingUseCases: ToolingUseCases,
    onUpdateDraft: (ToolItem) -> Unit,
    onDiscard: () -> Unit,
    onCommit: () -> Unit,
) {
    val validationErrors = remember(draftTools) { toolingUseCases.validateBatchDraft(draftTools) }
    val errorByToolId = remember(validationErrors) { validationErrors.associateBy { it.toolId } }

    Column(
        modifier = Modifier.fillMaxSize().padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Summary Strip: 2 Compact Cards (exact Stitch `gestione_attrezzaggio_strumenti_mod_tooling`)
        val clamping = draftTools.filter { it.category == ToolCategory.CLAMPING }
        val cutting = draftTools.filter { it.category == ToolCategory.CUTTING }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SummaryMetricCard(
                title = "Attrezzature di Bloccaggio",
                subtitle = "Forza max serraggio: 45 kN",
                countLabel = "${clamping.size} esemplari",
                detailLabel = "${clamping.count { it.usageStatus == ToolUsageStatus.AVAILABLE }} disponibili, ${clamping.count { it.usageStatus == ToolUsageStatus.IN_USE }} in uso",
                modifier = Modifier.weight(1f),
            )
            SummaryMetricCard(
                title = "Utensili da Taglio",
                subtitle = "Parametri consigliati: 3.200 RPM • 0,18 mm/giro",
                countLabel = "${cutting.size} esemplari",
                detailLabel = "${cutting.count { it.usageStatus == ToolUsageStatus.AVAILABLE }} disponibili, ${cutting.count { it.usageStatus == ToolUsageStatus.IN_USE }} in uso",
                modifier = Modifier.weight(1f),
            )
        }

        // BatchSpreadsheetGrid
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(Color.White)
                .border(1.dp, OfficinaColors.OutlineVariant, RoundedCornerShape(8.dp)),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(38.dp)
                    .background(OfficinaColors.SurfaceContainer)
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Matricola Aziendale", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(135.dp))
                Text("Modello & Marca", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1.5f))
                Text("Categoria", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(105.dp))
                Text("Parametri Tecnici", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(150.dp))
                Text("Stato Uso", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(135.dp))
                Text("Piazzamento Riferimento", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(150.dp))
                Text("Posizione Montaggio", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(160.dp))
            }
            HorizontalDivider(thickness = 1.dp, color = OfficinaColors.OutlineVariant)

            LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
                itemsIndexed(draftTools, key = { _, t -> t.id }) { idx, tool ->
                    val isDirty = tool.id in dirtyToolIds
                    val error = errorByToolId[tool.id]
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(38.dp)
                            .background(if (idx % 2 == 1) OfficinaColors.SurfaceSubtle else Color.White)
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(tool.companySerial, fontSize = 12.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium, color = OfficinaColors.PrimaryDark, modifier = Modifier.width(135.dp))
                        Text(tool.modelAndBrand, fontSize = 12.sp, color = OfficinaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1.5f))
                        Box(modifier = Modifier.width(105.dp)) {
                            StatusBadge(tool.category.label, if (tool.category == ToolCategory.CLAMPING) OfficinaColors.PrimaryDark else OfficinaColors.TextSecondary, if (tool.category == ToolCategory.CLAMPING) OfficinaColors.PrimaryFixed else OfficinaColors.SurfaceContainer, OfficinaColors.OutlineVariant)
                        }
                        Box(modifier = Modifier.width(150.dp).fillMaxHeight()) {
                            OneClickEditableTextCell(
                                value = tool.technicalParams,
                                isDirty = isDirty,
                                errorMessage = null,
                                onValueChange = { onUpdateDraft(tool.copy(technicalParams = it)) },
                            )
                        }
                        Box(modifier = Modifier.width(135.dp).fillMaxHeight().padding(horizontal = 4.dp)) {
                            OneClickDropdownCell(
                                selectedLabel = tool.usageStatus.label,
                                options = ToolUsageStatus.entries.map { it to it.label },
                                isDirty = isDirty,
                                badgeBg = when (tool.usageStatus) {
                                    ToolUsageStatus.IN_USE -> OfficinaColors.SecondaryContainer
                                    ToolUsageStatus.AVAILABLE -> OfficinaColors.SurfaceContainer
                                    ToolUsageStatus.MAINTENANCE -> OfficinaColors.DangerBg
                                },
                                badgeTextColor = when (tool.usageStatus) {
                                    ToolUsageStatus.MAINTENANCE -> OfficinaColors.DangerFg
                                    else -> OfficinaColors.TextPrimary
                                },
                                onSelect = { onUpdateDraft(tool.copy(usageStatus = it)) },
                            )
                        }
                        Box(modifier = Modifier.width(150.dp).fillMaxHeight()) {
                            OneClickEditableTextCell(
                                value = tool.assignedSetupLabel,
                                isDirty = isDirty,
                                errorMessage = null,
                                onValueChange = { onUpdateDraft(tool.copy(assignedSetupLabel = it)) },
                            )
                        }
                        Box(modifier = Modifier.width(160.dp).fillMaxHeight()) {
                            OneClickEditableTextCell(
                                value = tool.mountingPosition,
                                isDirty = isDirty,
                                errorMessage = error?.message,
                                onValueChange = { onUpdateDraft(tool.copy(mountingPosition = it)) },
                            )
                        }
                    }
                    HorizontalDivider(thickness = 1.dp, color = OfficinaColors.OutlineVariant.copy(alpha = 0.7f))
                }
            }
        }

        // Sticky Draft Action Bar
        if (dirtyToolIds.isNotEmpty() || validationErrors.isNotEmpty()) {
            BatchDraftActionBar(
                dirtyCount = dirtyToolIds.size,
                errorCount = validationErrors.size,
                firstErrorSummary = validationErrors.firstOrNull()?.message,
                onDiscard = onDiscard,
                onValidateAndSave = onCommit,
            )
        }
    }
}

@Composable
private fun SummaryMetricCard(
    title: String,
    subtitle: String,
    countLabel: String,
    detailLabel: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color.White)
            .border(1.dp, OfficinaColors.OutlineVariant, RoundedCornerShape(8.dp))
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column {
            Text(title, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = OfficinaColors.TextPrimary)
            Text(subtitle, fontSize = 11.5.sp, fontFamily = FontFamily.Monospace, color = OfficinaColors.TextSecondary)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(countLabel, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = OfficinaColors.TextPrimary)
            Text(detailLabel, fontSize = 11.sp, color = OfficinaColors.TextSecondary)
        }
    }
}

@Composable
private fun NewToolAlertDialog(
    onDismiss: () -> Unit,
    onSave: (String, String, String, ToolCategory, String, String) -> Unit,
) {
    var serial by remember { mutableStateOf("MAT-UT-0532") }
    var catalog by remember { mutableStateOf("PAFANA-SYS-D-3232") }
    var model by remember { mutableStateOf("Stelo tornitura esterna System D 32x32 — Pafana") }
    var category by remember { mutableStateOf(ToolCategory.CUTTING) }
    var params by remember { mutableStateOf("2600 RPM / 0.20") }
    var pos by remember { mutableStateOf("Magazzino T18") }

    IndustrialAlertDialog(
        title = "Nuovo Strumento in Azienda",
        icon = Icons.Outlined.Build,
        width = 500.dp,
        onDismiss = onDismiss,
        footer = {
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton("Annulla", onClick = onDismiss)
                PrimaryButton(
                    text = "Salva Strumento",
                    enabled = serial.isNotBlank() && model.isNotBlank(),
                    onClick = { onSave(serial, catalog, model, category, params, pos) },
                )
            }
        },
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FormField("Matricola", serial, { serial = it }, Modifier.weight(1f), monospace = true)
                FormField("Cod. Catalogo", catalog, { catalog = it }, Modifier.weight(1f), monospace = true)
            }
            FormField("Modello & Marca", model, { model = it }, Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FormField("Parametri Tecnici", params, { params = it }, Modifier.weight(1f), monospace = true)
                FormField("Posizione Montaggio", pos, { pos = it }, Modifier.weight(1f), monospace = true)
            }
        }
    }
}

@Composable
private fun AddSparePartAlertDialog(
    tool: ToolItem,
    nextPos: Int,
    onDismiss: () -> Unit,
    onSave: (Int, String, String, Int, Int) -> Unit,
) {
    var pos by remember { mutableStateOf(nextPos.toString()) }
    var code by remember { mutableStateOf("PAF-KEY-T15") }
    var desc by remember { mutableStateOf("Chiave Torx T15 dinamometrica") }
    var avail by remember { mutableStateOf("5") }
    var minStock by remember { mutableStateOf("2") }

    IndustrialAlertDialog(
        title = "Aggiungi Ricambio — ${tool.catalogCode}",
        icon = Icons.Outlined.AddCircleOutline,
        width = 460.dp,
        onDismiss = onDismiss,
        footer = {
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton("Annulla", onClick = onDismiss)
                PrimaryButton(
                    text = "Aggiungi Ricambio",
                    enabled = code.isNotBlank() && desc.isNotBlank(),
                    onClick = { onSave(pos.toIntOrNull() ?: nextPos, code, desc, avail.toIntOrNull() ?: 5, minStock.toIntOrNull() ?: 2) },
                )
            }
        },
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FormField("Pos. (#)", pos, { pos = it }, Modifier.width(90.dp), monospace = true)
                FormField("Codice Ricambio", code, { code = it }, Modifier.weight(1f), monospace = true)
            }
            FormField("Descrizione Parte", desc, { desc = it }, Modifier.fillMaxWidth())
        }
    }
}
