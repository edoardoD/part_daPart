package it.officina.desktopui.features.machines

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
            text = "+ Nuova Macchina",
            icon = Icons.Outlined.Add,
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
    searchQuery: String,
    showNewMachineDialog: Boolean,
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
                title = "Azione",
                fixedWidth = 155.dp,
                alignment = GridAlignment.END,
            ) { row, isSelected, _ ->
                if (isSelected) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(OfficinaColors.Primary)
                            .clickable { onOpenMachine(row) }
                            .padding(horizontal = 12.dp, vertical = 5.dp),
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
                            .padding(horizontal = 12.dp, vertical = 5.dp),
                    ) {
                        Text(
                            text = "Apri Prodotti →",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = OfficinaColors.Primary,
                        )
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

    // AlertDialog: + Nuova Macchina
    if (showNewMachineDialog) {
        NewMachineAlertDialog(
            onDismiss = onDismissNewMachineDialog,
            onSave = { matricola, modello, protocollo, costoStr, path ->
                scope.launch {
                    val parsedCost = costoStr.replace(",", ".").toDoubleOrNull() ?: 92.0
                    machineUseCases.registerMachine(
                        id = MachineId(matricola.trim().uppercase()),
                        manufacturerAndModel = modello,
                        protocol = protocollo,
                        hourlyCost = HourlyCost(parsedCost),
                        endpointPath = path,
                    )
                    refreshTick++
                    onDismissNewMachineDialog()
                    onToast("Macchina ${matricola.trim().uppercase()} registrata in SQLite locale.")
                }
            },
        )
    }
}

@Composable
private fun NewMachineAlertDialog(
    onDismiss: () -> Unit,
    onSave: (String, String, MachineProtocol, String, String) -> Unit,
) {
    var matricola by remember { mutableStateOf("CNC-13") }
    var costo by remember { mutableStateOf("92,00") }
    var modello by remember { mutableStateOf("DMG MORI DMU 50 5-Assi") }
    var protocollo by remember { mutableStateOf(MachineProtocol.ETHERNET_FTP) }
    var endpointPath by remember { mutableStateOf("\\\\192.168.10.33\\dnc") }
    var protoDropdown by remember { mutableStateOf(false) }

    IndustrialAlertDialog(
        title = "Registra Nuova Macchina Utensile",
        icon = Icons.Outlined.PrecisionManufacturing,
        width = 520.dp,
        onDismiss = onDismiss,
        footer = {
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton("Annulla", onClick = onDismiss)
                PrimaryButton(
                    text = "Registra Macchina",
                    icon = Icons.Outlined.Save,
                    enabled = matricola.isNotBlank() && modello.isNotBlank(),
                    onClick = { onSave(matricola, modello, protocollo, costo, endpointPath) },
                )
            }
        },
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FormField("Matricola Macchina", matricola, { matricola = it }, Modifier.weight(1f), monospace = true)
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
                            listOf(MachineProtocol.ETHERNET_FTP, MachineProtocol.RS_232, MachineProtocol.PROFIBUS).forEach { p ->
                                DropdownMenuItem(
                                    text = { Text(p.displayName, fontSize = 12.sp) },
                                    onClick = { protocollo = p; protoDropdown = false },
                                )
                            }
                        }
                    }
                }
                FormField("Cartella Condivisa / Porta", endpointPath, { endpointPath = it }, Modifier.weight(1f), monospace = true)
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
