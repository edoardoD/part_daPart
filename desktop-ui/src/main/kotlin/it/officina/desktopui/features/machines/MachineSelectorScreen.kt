package it.officina.desktopui.features.machines

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.officina.desktopui.theme.*
import it.officina.kernel.api.model.*
import it.officina.kernel.api.ports.input.CncDiscoveryUseCase
import it.officina.kernel.api.ports.input.MachineUseCases
import it.officina.uigrid.GridAlignment
import it.officina.uigrid.GridColumn
import it.officina.uigrid.PagedDataGrid
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun MachineSelectorHeader(
    searchQuery: String,
    canGoBack: Boolean,
    canGoForward: Boolean,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onSearchChange: (String) -> Unit,
    onNewMachineClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PageHistoryButtons(
            canGoBack = canGoBack,
            canGoForward = canGoForward,
            onBack = onBack,
            onForward = onForward,
        )
        Text(
            text = "Parco Macchine Utensili",
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = OfficinaColors.TextPrimary,
        )
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SearchInputBox(
            value = searchQuery,
            onValueChange = onSearchChange,
            placeholder = "Cerca matricola, costruttore o modello...",
            modifier = Modifier.width(340.dp),
        )
        PrimaryButton(
            text = "Rileva Macchina",
            icon = Icons.Outlined.Search,
            onClick = onNewMachineClick,
        )
    }
}

@Composable
fun SearchInputBox(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .height(34.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(OfficinaColors.Surface)
            .border(1.dp, OfficinaColors.OutlineVariant, RoundedCornerShape(6.dp))
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = Icons.Outlined.Search,
            contentDescription = null,
            tint = OfficinaColors.TextSecondary,
            modifier = Modifier.size(16.dp),
        )
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    fontSize = 12.sp,
                    color = OfficinaColors.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(fontSize = 12.sp, color = OfficinaColors.TextPrimary),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
fun MachineSelectorScreen(
    machineUseCases: MachineUseCases,
    cncDiscoveryUseCase: CncDiscoveryUseCase,
    searchQuery: String,
    showNewMachineDialog: Boolean,
    onRequestNewMachineDialog: () -> Unit = {},
    onDismissNewMachineDialog: () -> Unit,
    onOpenMachine: (Machine) -> Unit,
    onToast: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var pageSize by remember { mutableStateOf(25) }
    var cursor by remember { mutableStateOf<SyncCursor?>(null) }
    var selectedRowIndex by remember { mutableStateOf(0) }
    var focusedColIndex by remember { mutableStateOf(0) }
    var refreshTick by remember { mutableStateOf(0) }

    var pagedResult by remember {
        mutableStateOf(PagedResult<Machine>(emptyList(), 0, 0, pageSize))
    }
    var editingMachine by remember { mutableStateOf<Machine?>(null) }
    var deletingMachine by remember { mutableStateOf<Machine?>(null) }

    LaunchedEffect(searchQuery, pageSize, cursor, refreshTick) {
        pagedResult = machineUseCases.listMachines(
            page = PageRequest(cursor = cursor, pageSize = pageSize),
            filter = MachineFilter(query = searchQuery),
        )
        selectedRowIndex = selectedRowIndex.coerceIn(0, (pagedResult.items.size - 1).coerceAtLeast(0))
    }

    val columns = remember(onOpenMachine) {
        listOf(
            GridColumn<Machine>(
                id = "id",
                title = "Matricola",
                fixedWidth = 120.dp,
                sortable = true,
                sortKey = { it.id.value },
            ) { row, _, _ ->
                Text(
                    text = row.id.value,
                    fontSize = 12.5.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = OfficinaColors.Primary,
                )
            },
            GridColumn<Machine>(
                id = "model",
                title = "Costruttore & Modello",
                weight = 2.2f,
                sortable = true,
                sortKey = { it.manufacturerAndModel },
            ) { row, _, _ ->
                Text(
                    text = row.manufacturerAndModel,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = OfficinaColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            GridColumn<Machine>(
                id = "protocol",
                title = "Protocollo",
                fixedWidth = 145.dp,
                sortable = true,
                sortKey = { it.protocol.displayName },
            ) { row, _, _ ->
                StatusBadge(
                    text = row.protocol.displayName,
                    fg = OfficinaColors.TextSecondary,
                    bg = OfficinaColors.SurfaceLow,
                    border = OfficinaColors.Border,
                )
            },
            GridColumn<Machine>(
                id = "hourlyCost",
                title = "Costo Orario",
                fixedWidth = 135.dp,
                alignment = GridAlignment.END,
                sortable = true,
                sortKey = { it.hourlyCost.eurPerHour },
            ) { row, _, _ ->
                val formatted = String.format(Locale.ITALY, "€ %.2f/h", row.hourlyCost.eurPerHour)
                Text(
                    text = formatted,
                    fontSize = 12.5.sp,
                    fontFamily = FontFamily.Monospace,
                    color = OfficinaColors.TextPrimary,
                )
            },
            GridColumn<Machine>(
                id = "products",
                title = "Prodotti",
                fixedWidth = 120.dp,
                alignment = GridAlignment.END,
                sortable = true,
                sortKey = { it.historizedProductCount },
            ) { row, _, _ ->
                Text(
                    text = row.historizedProductCount.toString(),
                    fontSize = 12.5.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    color = OfficinaColors.TextPrimary,
                )
            },
            GridColumn<Machine>(
                id = "action",
                title = "Azioni",
                fixedWidth = 205.dp,
                alignment = GridAlignment.END,
            ) { row, isSelected, _ ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Edit,
                        contentDescription = "Modifica macchina",
                        tint = OfficinaColors.TextSecondary,
                        modifier = Modifier
                            .size(17.dp)
                            .clickable { editingMachine = row },
                    )
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = "Elimina macchina",
                        tint = OfficinaColors.DangerFg,
                        modifier = Modifier
                            .size(17.dp)
                            .clickable { deletingMachine = row },
                    )
                    if (isSelected) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(OfficinaColors.Primary)
                                .clickable { onOpenMachine(row) }
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        ) {
                            Text(
                                text = "Apri Prodotti →",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color.White)
                                .border(1.dp, OfficinaColors.Border, RoundedCornerShape(4.dp))
                                .clickable { onOpenMachine(row) }
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        ) {
                            Text(
                                text = "Apri Prodotti →",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = OfficinaColors.Primary,
                            )
                        }
                    }
                }
            },
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
    ) {
        if (pagedResult.totalCount == 0 && searchQuery.isBlank()) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .widthIn(max = 520.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.White)
                    .border(1.dp, OfficinaColors.OutlineVariant, RoundedCornerShape(10.dp))
                    .padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.PrecisionManufacturing,
                    contentDescription = null,
                    tint = OfficinaColors.Primary,
                    modifier = Modifier.size(38.dp),
                )
                Text(
                    text = "La tua Officina è pronta: aggiungi la prima Macchina CNC",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = OfficinaColors.TextPrimary,
                )
                Text(
                    text = "Puoi rilevare automaticamente le macchine in rete LAN / porte seriali USB oppure selezionare una cartella condivisa Watchfolder / FTP.",
                    fontSize = 12.sp,
                    color = OfficinaColors.TextSecondary,
                    lineHeight = 18.sp,
                )
                PrimaryButton(
                    text = "+ Registra Prima Macchina CNC",
                    icon = Icons.Outlined.Add,
                    onClick = onRequestNewMachineDialog,
                )
            }
        } else {
            PagedDataGrid(
                result = pagedResult,
                columns = columns,
                entityPluralLabel = "macchine",
                rowKey = { it.id.value },
                rowHeight = 44.dp,
                modifier = Modifier.fillMaxSize(),
                selectedRowIndex = selectedRowIndex,
                focusedColIndex = focusedColIndex,
                pageSizeOptions = listOf(10, 25, 50),
                onSelectionChange = { r, c ->
                    selectedRowIndex = r
                    focusedColIndex = c
                },
                onRowActivate = onOpenMachine,
                onNextPage = { cursor = pagedResult.nextCursor },
                onPreviousPage = { cursor = pagedResult.previousCursor },
                onPageSizeChange = { newSize -> pageSize = newSize; cursor = null },
            )
        }
    }

    // AlertDialog: + Nuova Macchina
    if (showNewMachineDialog) {
        NewMachineAlertDialog(
            cncDiscoveryUseCase = cncDiscoveryUseCase,
            onDismiss = onDismissNewMachineDialog,
            onSave = { matricola, modello, protocollo, costoStr, path ->
                scope.launch {
                    val parsedCost = costoStr.replace(",", ".").toDoubleOrNull() ?: 92.0
                    runCatching {
                        machineUseCases.registerMachine(
                            id = MachineId(matricola.trim().uppercase()),
                            manufacturerAndModel = modello,
                            protocol = protocollo,
                            hourlyCost = HourlyCost(parsedCost),
                            endpointPath = path,
                        )
                    }.onSuccess {
                        refreshTick++
                        onDismissNewMachineDialog()
                        onToast("Macchina ${matricola.trim().uppercase()} registrata in SQLite locale.")
                    }.onFailure { err ->
                        onToast(err.message ?: "Impossibile registrare la macchina.")
                    }
                }
            },
        )
    }
    // AlertDialog: Modifica Macchina Esistente
    editingMachine?.let { target ->
        NewMachineAlertDialog(
            cncDiscoveryUseCase = cncDiscoveryUseCase,
            existingMachine = target,
            onDismiss = { editingMachine = null },
            onSave = { matricola, modello, protocollo, costoStr, path ->
                scope.launch {
                    val parsedCost = costoStr.replace(",", ".").toDoubleOrNull() ?: target.hourlyCost.eurPerHour
                    runCatching {
                        machineUseCases.updateMachine(
                            id = target.id,
                            manufacturerAndModel = modello,
                            protocol = protocollo,
                            hourlyCost = HourlyCost(parsedCost),
                            endpointPath = path,
                        )
                    }.onSuccess {
                        refreshTick++
                        editingMachine = null
                        onToast("Configurazione ${matricola.trim().uppercase()} aggiornata.")
                    }.onFailure { err ->
                        onToast(err.message ?: "Errore aggiornamento macchina.")
                    }
                }
            },
        )
    }

    // AlertDialog: Conferma Eliminazione Macchina
    deletingMachine?.let { target ->
        IndustrialAlertDialog(
            title = "Elimina Macchina ${target.id.value}",
            icon = Icons.Outlined.WarningAmber,
            iconTint = OfficinaColors.DangerFg,
            width = 450.dp,
            onDismiss = { deletingMachine = null },
            footer = {
                Spacer(Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryButton("Annulla", onClick = { deletingMachine = null })
                    DangerButton(
                        text = "Elimina Definitivamente",
                        onClick = {
                            scope.launch {
                                machineUseCases.deleteMachine(target.id)
                                refreshTick++
                                deletingMachine = null
                                onToast("Macchina ${target.id.value} rimossa dall'archivio (seat licenza liberato).")
                            }
                        },
                    )
                }
            },
        ) {
            Text(
                text = "Confermi la rimozione di ${target.id.value} (${target.manufacturerAndModel})? " +
                    if (target.historizedProductCount > 0) {
                        "Verranno rimossi anche i ${target.historizedProductCount} prodotti associati a questa macchina."
                    } else {
                        "Non ci sono prodotti associati a questa macchina."
                    },
                fontSize = 12.5.sp,
                color = OfficinaColors.TextSecondary,
                lineHeight = 19.sp,
                modifier = Modifier.padding(16.dp),
            )
        }
    }
}

private data class SerialPreset(
    val label: String,
    val queryParams: String,
)

private val serialPresets = listOf(
    SerialPreset("Fanuc / Haas Standard (9600 • 7E2 • XON/XOFF)", "baud=9600&mode=7E2&flow=XONXOFF"),
    SerialPreset("Fanuc Legacy 0M/0T (4800 • 7E2 • XON/XOFF)", "baud=4800&mode=7E2&flow=XONXOFF"),
    SerialPreset("Siemens Sinumerik (9600 • 8N1 • RTS/CTS)", "baud=9600&mode=8N1&flow=RTSCTS"),
    SerialPreset("Heidenhain TNC (19200 • 8E1 • XON/XOFF)", "baud=19200&mode=8E1&flow=XONXOFF"),
    SerialPreset("Heidenhain Fast (38400 • 8N1 • RTS/CTS)", "baud=38400&mode=8N1&flow=RTSCTS"),
    SerialPreset("Mazak / Mori Seiki (19200 • 7E2 • XON/XOFF)", "baud=19200&mode=7E2&flow=XONXOFF"),
    SerialPreset("USB-Serial Alta Velocità (115200 • 8N1 • RTS/CTS)", "baud=115200&mode=8N1&flow=RTSCTS"),
)

private enum class MachineDialogStep {
    DISCOVERY,
    CONFIGURE,
}

@Composable
private fun NewMachineAlertDialog(
    cncDiscoveryUseCase: CncDiscoveryUseCase,
    existingMachine: Machine? = null,
    onDismiss: () -> Unit,
    onSave: (String, String, MachineProtocol, String, String) -> Unit,
) {
    var step by remember(existingMachine) {
        mutableStateOf(if (existingMachine != null) MachineDialogStep.CONFIGURE else MachineDialogStep.DISCOVERY)
    }
    var scanRunId by remember { mutableStateOf(0) }
    var isScanning by remember { mutableStateOf(existingMachine == null) }
    var scanError by remember { mutableStateOf<String?>(null) }
    var discoveryResult by remember { mutableStateOf<CncDiscoveryResult?>(null) }
    var selectedDeviceLabel by remember { mutableStateOf<String?>(null) }

    var matricola by remember(existingMachine) { mutableStateOf(existingMachine?.id?.value ?: "CNC-01") }
    var costo by remember(existingMachine) {
        mutableStateOf(
            existingMachine?.let { String.format(Locale.ITALY, "%.2f", it.hourlyCost.eurPerHour) } ?: "92,00",
        )
    }
    var modello by remember(existingMachine) { mutableStateOf(existingMachine?.manufacturerAndModel ?: "DMG MORI DMU 50 5-Assi") }
    var protocollo by remember(existingMachine) { mutableStateOf(existingMachine?.protocol ?: MachineProtocol.ETHERNET_FTP) }
    var endpointPath by remember(existingMachine) { mutableStateOf(existingMachine?.endpointPath ?: "") }
    var protoDropdown by remember { mutableStateOf(false) }
    var presetDropdown by remember { mutableStateOf(false) }
    var selectedPresetLabel by remember { mutableStateOf(serialPresets.first().label) }
    var connectionTest by remember { mutableStateOf<CncConnectionTestResult?>(null) }
    var testingConnection by remember { mutableStateOf(false) }
    val dialogScope = rememberCoroutineScope()

    LaunchedEffect(scanRunId) {
        if (step != MachineDialogStep.DISCOVERY) return@LaunchedEffect
        isScanning = true
        scanError = null
        val outcome = runCatching { cncDiscoveryUseCase.scanAvailableDevices() }
        discoveryResult = outcome.getOrNull()
        scanError = outcome.exceptionOrNull()?.message
        isScanning = false
    }

    IndustrialAlertDialog(
        title = when {
            existingMachine != null -> "Modifica Macchina — ${existingMachine.id.value}"
            step == MachineDialogStep.DISCOVERY -> "Rileva Macchina Utensile"
            else -> "Configura e Registra Macchina"
        },
        icon = if (step == MachineDialogStep.DISCOVERY) Icons.Outlined.Search else Icons.Outlined.PrecisionManufacturing,
        width = 580.dp,
        onDismiss = onDismiss,
        footer = {
            if (step == MachineDialogStep.CONFIGURE) {
                SecondaryButton(
                    text = "← Rileva di nuovo",
                    onClick = {
                        step = MachineDialogStep.DISCOVERY
                        scanRunId++
                    },
                )
            }
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton("Annulla", onClick = onDismiss)
                when (step) {
                    MachineDialogStep.DISCOVERY -> {
                        val hasDevices = !isScanning && !discoveryResult?.devices.isNullOrEmpty()
                        if (!isScanning && !hasDevices) {
                            PrimaryButton(
                                text = "Inserimento manuale",
                                icon = Icons.Outlined.Edit,
                                onClick = {
                                    selectedDeviceLabel = null
                                    step = MachineDialogStep.CONFIGURE
                                },
                            )
                        } else {
                            SecondaryButton(
                                text = "Inserimento manuale",
                                onClick = {
                                    selectedDeviceLabel = null
                                    step = MachineDialogStep.CONFIGURE
                                },
                            )
                        }
                    }
                    MachineDialogStep.CONFIGURE -> {
                        PrimaryButton(
                            text = if (existingMachine != null) "Salva Modifiche" else "Registra Macchina",
                            icon = Icons.Outlined.Save,
                            enabled = matricola.isNotBlank() && modello.isNotBlank(),
                            onClick = { onSave(matricola, modello, protocollo, costo, endpointPath) },
                        )
                    }
                }
            }
        },
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (step == MachineDialogStep.DISCOVERY) {
                DiscoveryStepContent(
                    isScanning = isScanning,
                    scanError = scanError,
                    discoveryResult = discoveryResult,
                    onRescan = { scanRunId++ },
                    onSelectDevice = { dev ->
                        protocollo = dev.suggestedProtocol
                        endpointPath = dev.suggestedEndpointPath
                        selectedDeviceLabel = "${dev.displayName} (${dev.suggestedProtocol.displayName})"
                        step = MachineDialogStep.CONFIGURE
                    },
                    onManualEntry = {
                        selectedDeviceLabel = null
                        step = MachineDialogStep.CONFIGURE
                    },
                )
            } else {
                selectedDeviceLabel?.let { label ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(OfficinaColors.Primary.copy(alpha = 0.08f))
                            .border(1.dp, OfficinaColors.Primary.copy(alpha = 0.25f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = OfficinaColors.Primary, modifier = Modifier.size(16.dp))
                        Text("Collegamento selezionato: $label", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = OfficinaColors.PrimaryDark)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FormField(
                        label = "Matricola Macchina",
                        value = matricola,
                        onValueChange = { if (existingMachine == null) matricola = it },
                        modifier = Modifier.weight(1f),
                        monospace = true,
                    )
                    FormField("Costo Orario (€/h)", costo, { costo = it }, Modifier.weight(1f), monospace = true)
                }
                FormField("Costruttore & Modello", modello, { modello = it }, Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Protocollo DNC", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = OfficinaColors.TextSecondary)
                        Box {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(36.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(OfficinaColors.Surface)
                                    .border(1.dp, OfficinaColors.OutlineVariant, RoundedCornerShape(6.dp))
                                    .clickable { protoDropdown = true }
                                    .padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(protocollo.displayName, fontSize = 12.sp, color = OfficinaColors.TextPrimary)
                                Icon(Icons.Outlined.ExpandMore, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                            DropdownMenu(expanded = protoDropdown, onDismissRequest = { protoDropdown = false }) {
                                MachineProtocol.entries.forEach { p ->
                                    DropdownMenuItem(
                                        text = { Text(p.displayName, fontSize = 12.sp) },
                                        onClick = { protocollo = p; protoDropdown = false },
                                    )
                                }
                            }
                        }
                    }
                    FormField("Cartella Condivisa / Porta / IP", endpointPath, { endpointPath = it; connectionTest = null }, Modifier.weight(1f), monospace = true)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SecondaryButton(
                        text = if (testingConnection) "Verifica in corso..." else "Testa Connessione CNC",
                        icon = Icons.Outlined.Cable,
                        height = 30.dp,
                        enabled = !testingConnection && endpointPath.isNotBlank(),
                        onClick = {
                            testingConnection = true
                            dialogScope.launch {
                                connectionTest = cncDiscoveryUseCase.testConnection(protocollo, endpointPath)
                                testingConnection = false
                            }
                        },
                    )
                    connectionTest?.let { res ->
                        Text(
                            text = res.diagnosticMessage,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (res.reachable) OfficinaColors.SuccessFg else OfficinaColors.WarningFg,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 10.dp).weight(1f),
                        )
                    }
                }

                if (protocollo == MachineProtocol.RS_232) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Preset Parametri Seriali per Controllo CNC", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = OfficinaColors.TextSecondary)
                        Box {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(34.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(OfficinaColors.Surface)
                                    .border(1.dp, OfficinaColors.OutlineVariant, RoundedCornerShape(6.dp))
                                    .clickable { presetDropdown = true }
                                    .padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(selectedPresetLabel, fontSize = 12.sp, color = OfficinaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Icon(Icons.Outlined.ExpandMore, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                            DropdownMenu(expanded = presetDropdown, onDismissRequest = { presetDropdown = false }) {
                                serialPresets.forEach { preset ->
                                    DropdownMenuItem(
                                        text = { Text(preset.label, fontSize = 12.sp) },
                                        onClick = {
                                            selectedPresetLabel = preset.label
                                            val basePort = endpointPath.substringBefore("?").substringBefore(":").ifBlank { "COM3" }
                                            endpointPath = "$basePort?${preset.queryParams}"
                                            presetDropdown = false
                                        },
                                    )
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
private fun DiscoveryStepContent(
    isScanning: Boolean,
    scanError: String?,
    discoveryResult: CncDiscoveryResult?,
    onRescan: () -> Unit,
    onSelectDevice: (DiscoveredCncDevice) -> Unit,
    onManualEntry: () -> Unit,
) {
    if (isScanning) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(6.dp))
                .background(OfficinaColors.Background)
                .border(1.dp, OfficinaColors.OutlineVariant, RoundedCornerShape(6.dp))
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = OfficinaColors.Primary)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Scansione USB / Seriale e rete LAN in corso...", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = OfficinaColors.TextPrimary)
                Text("Verifica porte fisiche e porte industriali (FTP, SMB, OPC-UA, FOCAS).", fontSize = 11.sp, color = OfficinaColors.TextMuted)
            }
        }
        return
    }

    val devices = discoveryResult?.devices.orEmpty()
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = if (devices.isNotEmpty()) {
                "Trovati ${devices.size} dispositivi — clicca per configurare:"
            } else {
                "Nessuna macchina rilevata automaticamente"
            },
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = OfficinaColors.TextPrimary,
        )
        SecondaryButton(text = "Riprova scansione", icon = Icons.Outlined.Refresh, onClick = onRescan)
    }

    discoveryResult?.scannedSubnet?.let { subnet ->
        Text("Subnet LAN scansionata: $subnet", fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = OfficinaColors.TextMuted)
    }

    if (scanError != null || devices.isEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(6.dp))
                .background(OfficinaColors.Background)
                .border(1.dp, OfficinaColors.OutlineVariant, RoundedCornerShape(6.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = scanError
                    ?: "Verifica che il cavo USB-Seriale/RS-232 sia collegato o che la macchina sia raggiungibile in LAN, oppure procedi con l'inserimento manuale.",
                fontSize = 12.sp,
                color = OfficinaColors.TextSecondary,
            )
            discoveryResult?.warnings?.forEach { warn ->
                Text("• $warn", fontSize = 11.sp, color = OfficinaColors.TextMuted)
            }
            SecondaryButton(
                text = "Inserisci manualmente indirizzo o porta",
                icon = Icons.Outlined.Edit,
                onClick = onManualEntry,
            )
        }
    } else {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 220.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(OfficinaColors.Background)
                .border(1.dp, OfficinaColors.OutlineVariant, RoundedCornerShape(6.dp))
                .padding(8.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            devices.forEach { dev ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(4.dp))
                        .background(OfficinaColors.Surface)
                        .border(1.dp, OfficinaColors.OutlineVariant, RoundedCornerShape(4.dp))
                        .clickable { onSelectDevice(dev) }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(dev.displayName, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = OfficinaColors.TextPrimary)
                        Text(dev.detail, fontSize = 11.sp, color = OfficinaColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(
                        dev.suggestedProtocol.displayName,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = OfficinaColors.Primary,
                    )
                }
            }
        }
    }
}

@Composable
fun FormField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    monospace: Boolean = false,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = OfficinaColors.TextSecondary,
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(36.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(OfficinaColors.Surface)
                .border(1.dp, OfficinaColors.OutlineVariant, RoundedCornerShape(6.dp))
                .padding(horizontal = 10.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(
                    fontSize = 12.sp,
                    fontFamily = if (monospace) FontFamily.Monospace else FontFamily.SansSerif,
                    fontWeight = if (monospace) FontWeight.SemiBold else FontWeight.Normal,
                    color = OfficinaColors.TextPrimary,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
