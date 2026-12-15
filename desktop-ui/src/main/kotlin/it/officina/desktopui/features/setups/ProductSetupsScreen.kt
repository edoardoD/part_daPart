package it.officina.desktopui.features.setups

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.officina.desktopui.features.machines.SearchInputBox
import it.officina.desktopui.theme.*
import it.officina.kernel.api.model.*
import it.officina.kernel.api.ports.input.ImagePickerUseCase
import it.officina.kernel.api.ports.input.SetupUseCases
import it.officina.mod.spareparts.SparePartsUseCases
import it.officina.mod.tooling.ToolingUseCases
import kotlinx.coroutines.launch

@Composable
fun ProductSetupsHeader(
    machine: Machine,
    product: Product,
    canGoBack: Boolean,
    canGoForward: Boolean,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onBackToMachines: () -> Unit,
    onBackToProducts: () -> Unit,
) {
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
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(OfficinaColors.PrimaryFixed)
                    .border(1.dp, OfficinaColors.OutlineVariant, RoundedCornerShape(4.dp))
                    .clickable(onClick = onBackToMachines)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(OfficinaColors.Primary))
                Text(
                    text = machine.id.value,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    color = OfficinaColors.OnPrimaryFixed,
                )
            }
            Text("›", fontSize = 14.sp, color = OfficinaColors.TextMuted)
            Text(
                text = product.code.value,
                fontSize = 13.5.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                color = OfficinaColors.TextPrimary,
                modifier = Modifier.clickable(onClick = onBackToProducts),
            )
            Text(
                text = "(${product.description})",
                fontSize = 13.sp,
                color = OfficinaColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text("›", fontSize = 14.sp, color = OfficinaColors.TextMuted)
            Text(
                text = "Piazzamenti",
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = OfficinaColors.PrimaryDark,
            )
        }
    }

    Spacer(Modifier.width(1.dp))
}

private data class InlineDraftSetupRow(
    val key: Int,
    val phaseCode: String = "",
    val axisOrigin: String = "",
    val name: String = "",
    val partProgramName: String = "",
    val instructionsFileName: String = "",
)

@Composable
fun ProductSetupsScreen(
    machine: Machine,
    product: Product,
    setupUseCases: SetupUseCases,
    toolingUseCases: ToolingUseCases,
    sparePartsUseCases: SparePartsUseCases,
    imagePickerUseCase: ImagePickerUseCase,
    externalOpenToCncTick: Int,
    externalOpenFromCncTick: Int,
    onToast: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var filterQuery by remember { mutableStateOf("") }
    var refreshTick by remember { mutableStateOf(0) }
    var setups by remember { mutableStateOf<List<Setup>>(emptyList()) }
    var draftRows by remember { mutableStateOf(listOf(InlineDraftSetupRow(key = 1))) }

    // Active dialog states
    var activePartProgramSetup by remember { mutableStateOf<Setup?>(null) }
    var activeInstructionsSetup by remember { mutableStateOf<Setup?>(null) }
    var activePhotosSetup by remember { mutableStateOf<Setup?>(null) }
    var activeToCncSetup by remember { mutableStateOf<Setup?>(null) }
    var activeFromCncTargetSetup by remember { mutableStateOf<Setup?>(null) }
    var showFromCncDialog by remember { mutableStateOf(false) }
    var showPdfDialog by remember { mutableStateOf(false) }
    var activeToolingSetup by remember { mutableStateOf<Setup?>(null) }
    var activeExplodedSetup by remember { mutableStateOf<Setup?>(null) }
    var activeExplodedInitialToolId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(product.code, filterQuery, refreshTick) {
        setups = setupUseCases.listProductSetups(
            productCode = product.code,
            page = PageRequest(pageSize = 50),
            query = filterQuery,
        ).items
    }

    LaunchedEffect(externalOpenToCncTick) {
        if (externalOpenToCncTick > 0) {
            activeToCncSetup = setups.firstOrNull()
        }
    }
    LaunchedEffect(externalOpenFromCncTick) {
        if (externalOpenFromCncTick > 0) {
            activeFromCncTargetSetup = setups.firstOrNull()
            showFromCncDialog = true
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Table Toolbar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Piazzamenti & Documentazione Pezzo",
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = OfficinaColors.TextPrimary,
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(OfficinaColors.SurfaceHigh)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = "${setups.size} piazzamenti",
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        color = OfficinaColors.TextSecondary,
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SearchInputBox(
                    value = filterQuery,
                    onValueChange = { filterQuery = it },
                    placeholder = "Filtra fase, origine o file...",
                    modifier = Modifier.width(230.dp),
                )
                SecondaryButton(
                    text = "Scheda PDF Prodotto",
                    icon = Icons.Outlined.PictureAsPdf,
                    height = 32.dp,
                    onClick = { showPdfDialog = true },
                )
                PrimaryButton(
                    text = "Nuovo Piazzamento",
                    icon = Icons.Outlined.Add,
                    height = 32.dp,
                    onClick = {
                        val nextKey = (draftRows.maxOfOrNull { it.key } ?: 0) + 1
                        draftRows = draftRows + InlineDraftSetupRow(key = nextKey)
                    },
                )
            }
        }

        // Unified Setups Table (1 row per setup)
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(OfficinaColors.Surface)
                .border(1.dp, OfficinaColors.OutlineVariant, RoundedCornerShape(8.dp)),
        ) {
            // Sticky Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(OfficinaColors.SurfaceContainer)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TableHeaderLabel("PIAZZAMENTO", Modifier.weight(1.5f))
                TableHeaderLabel("FOTO", Modifier.width(105.dp))
                TableHeaderLabel("PART-PROGRAM", Modifier.width(145.dp))
                TableHeaderLabel("ISTRUZIONI OPERATORE", Modifier.width(160.dp))
                TableHeaderLabel("ATTREZZAGGIO", Modifier.width(165.dp))
                TableHeaderLabel("AZIONI DNC", Modifier.width(230.dp), alignEnd = true)
            }
            HorizontalDivider(thickness = 1.dp, color = OfficinaColors.OutlineVariant)

            LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
                items(setups, key = { it.id.value }) { setup ->
                    SetupRowView(
                        setup = setup,
                        onOpenPhotos = { activePhotosSetup = setup },
                        onOpenPartProgram = { activePartProgramSetup = setup },
                        onOpenInstructions = { activeInstructionsSetup = setup },
                        onOpenTooling = { activeToolingSetup = setup },
                        onOpenExploded = {
                            activeExplodedInitialToolId = null
                            activeExplodedSetup = setup
                        },
                        onSendToCnc = { activeToCncSetup = setup },
                        onReceiveFromCnc = {
                            activeFromCncTargetSetup = setup
                            showFromCncDialog = true
                        },
                    )
                    HorizontalDivider(thickness = 1.dp, color = OfficinaColors.OutlineVariant.copy(alpha = 0.7f))
                }

                // Inline editable "+ Nuovo Piazzamento" rows
                items(draftRows, key = { "draft_${it.key}" }) { draft ->
                    InlineNewSetupRow(
                        draft = draft,
                        onChange = { updated ->
                            draftRows = draftRows.map { if (it.key == updated.key) updated else it }
                        },
                        onSaveInline = {
                            scope.launch {
                                val saved = setupUseCases.createSetup(
                                    productCode = product.code,
                                    machineId = machine.id,
                                    phaseCode = draft.phaseCode,
                                    axisOrigin = draft.axisOrigin,
                                    name = draft.name,
                                    partProgramName = draft.partProgramName,
                                    instructionsFileName = draft.instructionsFileName,
                                )
                                draftRows = draftRows.filterNot { it.key == draft.key }.ifEmpty {
                                    listOf(InlineDraftSetupRow(key = draft.key + 1))
                                }
                                refreshTick++
                                onToast("Piazzamento ${saved.phaseCode} (${saved.axisOrigin}) creato.")
                            }
                        },
                        onOpenFromCnc = {
                            activeFromCncTargetSetup = null
                            showFromCncDialog = true
                        },
                    )
                    HorizontalDivider(thickness = 1.dp, color = OfficinaColors.OutlineVariant.copy(alpha = 0.5f))
                }
            }
        }
    }

    // 1. AlertDialog: Editor Part-Program
    activePartProgramSetup?.let { setup ->
        PartProgramEditorDialog(
            setup = setup,
            setupUseCases = setupUseCases,
            onDismiss = { activePartProgramSetup = null },
            onSaved = {
                refreshTick++
                onToast("Nuova revisione immutabile salvata nel Vault CAS.")
            },
            onSendToCnc = {
                activePartProgramSetup = null
                activeToCncSetup = setup
            },
            onReceiveFromCnc = {
                activePartProgramSetup = null
                activeFromCncTargetSetup = setup
                showFromCncDialog = true
            },
        )
    }

    // 2. AlertDialog: Editor Descrizione & Istruzioni Operatore
    activeInstructionsSetup?.let { setup ->
        InstructionsEditorDialog(
            allSetups = setups,
            initialSetup = setup,
            setupUseCases = setupUseCases,
            onDismiss = { activeInstructionsSetup = null },
            onSaved = { phase ->
                refreshTick++
                onToast("Istruzioni operatore $phase salvate in SQLite.")
            },
        )
    }

    // 3. AlertDialog: Galleria Foto Staffaggio
    activePhotosSetup?.let { setup ->
        PhotoGalleryDialog(
            product = product,
            setup = setup,
            setupUseCases = setupUseCases,
            onDismiss = { activePhotosSetup = null },
            onPhotoAdded = {
                refreshTick++
                onToast("Nuova foto staffaggio aggiunta al Vault CAS (SHA-256 verificato).")
            },
        )
    }

    // 4. AlertDialog: Scheda PDF Globale Prodotto (Multi-page LaTeX style)
    if (showPdfDialog) {
        ProductPdfSheetDialog(
            product = product,
            setups = setups,
            setupUseCases = setupUseCases,
            onDismiss = { showPdfDialog = false },
            onToast = onToast,
        )
    }

    // 5. AlertDialog: Invia Part-Program a CNC (TO_CNC)
    activeToCncSetup?.let { setup ->
        SendToCncDialog(
            machine = machine,
            setup = setup,
            setupUseCases = setupUseCases,
            onDismiss = { activeToCncSetup = null },
            onTransferComplete = { msg ->
                activeToCncSetup = null
                onToast(msg)
            },
        )
    }

    // 6. AlertDialog: Acquisisci & Storicizza da CNC (FROM_CNC)
    if (showFromCncDialog) {
        AcquireFromCncDialog(
            machine = machine,
            product = product,
            setups = setups,
            initialTargetSetup = activeFromCncTargetSetup,
            setupUseCases = setupUseCases,
            onDismiss = { showFromCncDialog = false },
            onAcquired = { rev ->
                showFromCncDialog = false
                refreshTick++
                onToast("Acquisito ${rev.fileName} (${rev.revisionLabel}) da ${machine.id.value} e storicizzato.")
            },
        )
    }

    // 7. AlertDialog: Attrezzaggio Piazzamento
    activeToolingSetup?.let { setup ->
        AssignToolingDialog(
            product = product,
            setup = setup,
            toolingUseCases = toolingUseCases,
            onDismiss = { activeToolingSetup = null },
            onOpenExplodedForTool = { toolId ->
                activeToolingSetup = null
                activeExplodedInitialToolId = toolId
                activeExplodedSetup = setup
            },
            onSaved = {
                activeToolingSetup = null
                refreshTick++
                onToast("Distinta attrezzaggio aggiornata per ${setup.phaseCode}.")
            },
        )
    }

    // 8. AlertDialog: Esploso Tecnico & Parti di Ricambio direttamente dal Piazzamento
    activeExplodedSetup?.let { setup ->
        SetupExplodedViewDialog(
            product = product,
            setup = setup,
            initialToolId = activeExplodedInitialToolId,
            toolingUseCases = toolingUseCases,
            sparePartsUseCases = sparePartsUseCases,
            imagePickerUseCase = imagePickerUseCase,
            onDismiss = {
                activeExplodedSetup = null
                activeExplodedInitialToolId = null
            },
            onToast = onToast,
        )
    }
}

@Composable
private fun TableHeaderLabel(text: String, modifier: Modifier, alignEnd: Boolean = false) {
    Box(
        modifier = modifier,
        contentAlignment = if (alignEnd) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Text(
            text = text,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = OfficinaColors.TextSecondary,
            letterSpacing = 0.5.sp,
        )
    }
}

@Composable
private fun SetupRowView(
    setup: Setup,
    onOpenPhotos: () -> Unit,
    onOpenPartProgram: () -> Unit,
    onOpenInstructions: () -> Unit,
    onOpenTooling: () -> Unit,
    onOpenExploded: () -> Unit,
    onSendToCnc: () -> Unit,
    onReceiveFromCnc: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(OfficinaColors.Surface)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Col 1: Piazzamento
        Column(modifier = Modifier.weight(1.5f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = setup.phaseCode,
                    fontSize = 12.5.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = if (setup.sortOrder == 1) OfficinaColors.PrimaryDark else OfficinaColors.TextPrimary,
                )
                StatusBadge(
                    text = setup.axisOrigin,
                    fg = if (setup.sortOrder == 1) OfficinaColors.OnPrimaryFixed else OfficinaColors.TextSecondary,
                    bg = if (setup.sortOrder == 1) OfficinaColors.PrimaryFixed else OfficinaColors.SurfaceContainer,
                    border = OfficinaColors.OutlineVariant,
                    monospace = true,
                )
            }
            Text(
                text = setup.name,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = OfficinaColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${setup.estimatedMinutes} min • ${setup.machineId.value}",
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                color = OfficinaColors.TextSecondary,
            )
        }

        // Col 2: Foto
        Box(modifier = Modifier.width(105.dp)) {
            SecondaryButton(
                text = "Foto (${setup.photoCount})",
                icon = Icons.Outlined.PhotoLibrary,
                height = 30.dp,
                onClick = onOpenPhotos,
            )
        }

        // Col 3: Part-Program (senza nome file)
        Column(modifier = Modifier.width(145.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            StatusBadge(
                text = "REV ${setup.latestRevisionNumber.toString().padStart(3, '0')}",
                fg = OfficinaColors.SuccessFg,
                bg = OfficinaColors.SuccessBg,
                border = OfficinaColors.SuccessBorder,
                monospace = true,
            )
            PrimaryButton(
                text = "Apri Editor",
                icon = Icons.Outlined.Code,
                height = 28.dp,
                onClick = onOpenPartProgram,
            )
        }

        // Col 4: Istruzioni Operatore (senza nome file)
        Column(modifier = Modifier.width(160.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            if (setup.instructionsApproved) {
                StatusBadge(
                    text = "Approvato ✓",
                    fg = OfficinaColors.SuccessFg,
                    bg = OfficinaColors.SuccessBg.copy(alpha = 0.6f),
                    border = OfficinaColors.SuccessBorder,
                )
            }
            SecondaryButton(
                text = "Apri Editor",
                icon = Icons.Outlined.EditNote,
                height = 28.dp,
                onClick = onOpenInstructions,
            )
        }

        // Col 5: Attrezzaggio richiesto + Esploso diretto
        Column(modifier = Modifier.width(165.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(
                text = "${setup.assignedToolCount} richiesti",
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                color = OfficinaColors.TextSecondary,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(OfficinaColors.Surface)
                        .border(1.dp, OfficinaColors.OutlineVariant, RoundedCornerShape(4.dp))
                        .clickable(onClick = onOpenTooling)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = "Distinta",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = OfficinaColors.TextPrimary,
                    )
                }
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(OfficinaColors.PrimaryContainer)
                        .border(1.dp, OfficinaColors.Primary.copy(alpha = 0.35f), RoundedCornerShape(4.dp))
                        .clickable(onClick = onOpenExploded)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ZoomIn,
                        contentDescription = "Esploso",
                        tint = OfficinaColors.Primary,
                        modifier = Modifier.size(13.dp),
                    )
                    Text(
                        text = "Esploso",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = OfficinaColors.Primary,
                    )
                }
            }
        }

        // Col 6: Azioni DNC
        Row(
            modifier = Modifier.width(230.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
        ) {
            PrimaryButton(
                text = "TO_CNC",
                icon = Icons.Outlined.Upload,
                height = 30.dp,
                onClick = onSendToCnc,
            )
            SecondaryButton(
                text = "FROM_CNC",
                icon = Icons.Outlined.Download,
                height = 30.dp,
                onClick = onReceiveFromCnc,
            )
        }
    }
}

@Composable
private fun InlineNewSetupRow(
    draft: InlineDraftSetupRow,
    onChange: (InlineDraftSetupRow) -> Unit,
    onSaveInline: () -> Unit,
    onOpenFromCnc: () -> Unit,
) {
    val canSave = draft.phaseCode.isNotBlank() || draft.name.isNotBlank()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(OfficinaColors.PrimaryFixed.copy(alpha = 0.16f))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Col 1: inline OP / G / Name inputs
        Column(modifier = Modifier.weight(1.5f).padding(end = 10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                CompactInlineInput(draft.phaseCode, { onChange(draft.copy(phaseCode = it)) }, "OP...", Modifier.width(66.dp), monospace = true)
                CompactInlineInput(draft.axisOrigin, { onChange(draft.copy(axisOrigin = it)) }, "G...", Modifier.width(58.dp), monospace = true)
            }
            CompactInlineInput(draft.name, { onChange(draft.copy(name = it)) }, "Nome piazzamento...", Modifier.fillMaxWidth())
        }

        // Col 2: dashed + photo
        Box(modifier = Modifier.width(105.dp)) {
            DashedPlusButton(onClick = onSaveInline)
        }

        // Col 3: dashed + Part-Program
        Box(modifier = Modifier.width(145.dp)) {
            DashedPlusButton(onClick = onSaveInline)
        }

        // Col 4: dashed + Istruzioni
        Box(modifier = Modifier.width(160.dp)) {
            DashedPlusButton(onClick = onSaveInline)
        }

        // Col 5: dashed + tooling
        Box(modifier = Modifier.width(165.dp)) {
            DashedPlusButton(onClick = onSaveInline)
        }

        // Col 6: Save inline OR disabled TO_CNC + active FROM_CNC
        Row(
            modifier = Modifier.width(230.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
        ) {
            if (canSave) {
                PrimaryButton("Salva", icon = Icons.Outlined.Save, height = 30.dp, onClick = onSaveInline)
            } else {
                SecondaryButton("TO_CNC", icon = Icons.Outlined.Upload, height = 30.dp, enabled = false, onClick = {})
            }
            SecondaryButton(
                text = "FROM_CNC",
                icon = Icons.Outlined.Download,
                height = 30.dp,
                darkFilled = true,
                onClick = onOpenFromCnc,
            )
        }
    }
}

@Composable
private fun CompactInlineInput(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    monospace: Boolean = false,
) {
    Box(
        modifier = modifier
            .height(28.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(Color.White)
            .border(1.dp, OfficinaColors.OutlineVariant, RoundedCornerShape(4.dp))
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.isEmpty()) {
            Text(
                text = placeholder,
                fontSize = 11.5.sp,
                fontFamily = if (monospace) FontFamily.Monospace else FontFamily.SansSerif,
                color = OfficinaColors.TextMuted,
                maxLines = 1,
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(
                fontSize = 11.5.sp,
                fontFamily = if (monospace) FontFamily.Monospace else FontFamily.SansSerif,
                fontWeight = if (monospace) FontWeight.SemiBold else FontWeight.Normal,
                color = OfficinaColors.TextPrimary,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun DashedPlusButton(onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(Color.White)
            .border(1.dp, OfficinaColors.OutlineVariant, RoundedCornerShape(6.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Outlined.Add,
            contentDescription = "Aggiungi",
            tint = OfficinaColors.Primary,
            modifier = Modifier.size(16.dp),
        )
    }
}
