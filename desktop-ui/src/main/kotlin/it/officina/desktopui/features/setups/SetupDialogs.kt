package it.officina.desktopui.features.setups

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
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.officina.desktopui.theme.*
import it.officina.kernel.api.model.*
import it.officina.kernel.api.ports.input.FileDialogUseCase
import it.officina.kernel.api.ports.input.ImagePickerUseCase
import it.officina.kernel.api.ports.input.ProductPdfExportUseCases
import it.officina.kernel.api.ports.input.SetupUseCases
import it.officina.kernel.api.ports.input.SystemFolderOpenerUseCase
import it.officina.mod.spareparts.SparePartItem
import it.officina.mod.spareparts.SparePartsUseCases
import it.officina.mod.tooling.SetupToolAssignment
import it.officina.mod.tooling.ToolItem
import it.officina.mod.tooling.ToolingUseCases
import kotlinx.coroutines.launch

@Composable
fun PartProgramEditorDialog(
    setup: Setup,
    setupUseCases: SetupUseCases,
    fileDialogUseCase: FileDialogUseCase,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
    onSendToCnc: () -> Unit,
    onReceiveFromCnc: () -> Unit,
    onToast: (String) -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    var latestRev by remember { mutableStateOf<PartProgramRevision?>(null) }
    var revisions by remember { mutableStateOf<List<PartProgramRevision>>(emptyList()) }
    var selectedCompareRev by remember { mutableStateOf<PartProgramRevision?>(null) }
    var activeFileName by remember { mutableStateOf(setup.partProgramName) }
    var codeText by remember { mutableStateOf("") }
    var viewTab by remember { mutableStateOf("VIEW") } // VIEW, EDIT, HISTORY_DIFF

    LaunchedEffect(setup.id) {
        val rev = setupUseCases.getLatestRevision(setup.id)
        val allRevs = setupUseCases.listRevisions(setup.id, PageRequest(pageSize = 50)).items
        latestRev = rev
        revisions = allRevs
        selectedCompareRev = allRevs.drop(1).firstOrNull() ?: allRevs.firstOrNull()
        activeFileName = rev?.fileName ?: setup.partProgramName
        codeText = rev?.contentPreview ?: "%\n${setup.partProgramName}\nN10 G90 ${setup.axisOrigin}\nN20 M30\n"
    }

    val revLabel = "REV ${(latestRev?.revisionNumber ?: setup.latestRevisionNumber).toString().padStart(3, '0')} (Immutabile)"
    val shaDigest = (latestRev?.storageRef?.sha256 ?: setup.latestRevisionSha256).shortDigest

    IndustrialAlertDialog(
        title = "Editor Part-Program — $activeFileName",
        icon = Icons.Outlined.Code,
        width = 820.dp,
        headerBadge = {
            StatusBadge(revLabel, OfficinaColors.SuccessFg, OfficinaColors.SuccessBg, OfficinaColors.SuccessBorder, monospace = true)
        },
        onDismiss = onDismiss,
        footer = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton("Invia a ${setup.machineId.value} (TO_CNC)", icon = Icons.Outlined.Upload, onClick = onSendToCnc)
                SecondaryButton("Acquisisci da ${setup.machineId.value} (FROM_CNC)", icon = Icons.Outlined.Download, darkFilled = true, onClick = onReceiveFromCnc)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton("Chiudi", onClick = onDismiss)
                PrimaryButton(
                    text = "Salva Revisione",
                    icon = Icons.Outlined.Save,
                    onClick = {
                        scope.launch {
                            setupUseCases.saveNewRevision(
                                setupId = setup.id,
                                fileName = activeFileName,
                                content = codeText,
                                baseRevisionId = latestRev?.id,
                                idempotencyKey = IdempotencyKey("edit-${setup.id.value}-${System.currentTimeMillis()}"),
                            )
                            onSaved()
                            onDismiss()
                        }
                    },
                )
            }
        },
    ) {
        // Metadata & File Import/Export toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(OfficinaColors.SurfaceSubtle)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Ultima mod.: ${latestRev?.updatedAtLabel ?: setup.latestRevisionUpdatedAt} • ${setup.machineId.value} (${setup.axisOrigin})",
                fontSize = 11.2.sp,
                fontFamily = FontFamily.Monospace,
                color = OfficinaColors.TextSecondary,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                StatusBadge("SHA-256 ✓ $shaDigest", OfficinaColors.SuccessFg, OfficinaColors.SuccessBg.copy(alpha = 0.6f), OfficinaColors.SuccessBorder, monospace = true)
                SecondaryButton(
                    text = "Importa .nc da PC",
                    icon = Icons.Outlined.FolderOpen,
                    height = 26.dp,
                    onClick = {
                        scope.launch {
                            val picked = fileDialogUseCase.pickTextFile(
                                dialogTitle = "Importa Part-Program CNC (.nc, .tap, .iso, .gcode)",
                                allowedExtensions = listOf("nc", "tap", "iso", "gcode", "cnc", "mpf", "spf", "txt"),
                            )
                            if (picked != null) {
                                activeFileName = picked.fileName
                                codeText = picked.content
                                viewTab = "EDIT"
                                onToast("Caricato '${picked.fileName}' (${picked.content.lines().size} righe). Premi 'Salva Revisione' per storicizzarlo.")
                            }
                        }
                    },
                )
                SecondaryButton(
                    text = "Esporta .nc",
                    icon = Icons.Outlined.SaveAlt,
                    height = 26.dp,
                    onClick = {
                        scope.launch {
                            val savedPath = fileDialogUseCase.saveTextFile(
                                dialogTitle = "Esporta Part-Program su PC o Chiavetta USB",
                                suggestedFileName = activeFileName,
                                content = codeText,
                            )
                            if (savedPath != null) {
                                onToast("Part-Program esportato in: $savedPath")
                            }
                        }
                    },
                )
                SecondaryButton(
                    text = "Storico & Diff (${revisions.size})",
                    icon = Icons.Outlined.History,
                    height = 26.dp,
                    onClick = { viewTab = if (viewTab == "HISTORY_DIFF") "VIEW" else "HISTORY_DIFF" },
                )
                SecondaryButton(
                    text = if (viewTab == "EDIT") "Vista Righe" else "Modifica G-Code",
                    height = 26.dp,
                    onClick = { viewTab = if (viewTab == "EDIT") "VIEW" else "EDIT" },
                )
            }
        }
        HorizontalDivider(thickness = 1.dp, color = OfficinaColors.OutlineVariant)

        when (viewTab) {
            "VIEW" -> {
                val lines = codeText.trimEnd('\n').split('\n')
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 280.dp, max = 400.dp)
                        .verticalScroll(rememberScrollState())
                        .background(Color.White),
                ) {
                    lines.forEachIndexed { idx, line ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(44.dp)
                                    .background(OfficinaColors.SurfaceLow)
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                contentAlignment = Alignment.CenterEnd,
                            ) {
                                Text(
                                    text = "${idx + 1}",
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = OfficinaColors.TextMuted,
                                )
                            }
                            Text(
                                text = line,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = if (line.startsWith("O")) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (line.startsWith("O")) OfficinaColors.PrimaryDark else OfficinaColors.TextPrimary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                            )
                        }
                        HorizontalDivider(thickness = 0.5.dp, color = OfficinaColors.SurfaceContainer)
                    }
                }
            }

            "EDIT" -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(340.dp)
                        .padding(14.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .border(1.dp, OfficinaColors.Primary, RoundedCornerShape(6.dp))
                        .padding(10.dp),
                ) {
                    BasicTextField(
                        value = codeText,
                        onValueChange = { codeText = it },
                        textStyle = TextStyle(
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            lineHeight = 20.sp,
                            color = OfficinaColors.TextPrimary,
                        ),
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            else -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(380.dp),
                ) {
                    // Left Revision List (34%)
                    Column(
                        modifier = Modifier
                            .weight(0.34f)
                            .fillMaxHeight()
                            .background(OfficinaColors.SurfaceLow)
                            .verticalScroll(rememberScrollState())
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "REVISIONI STORICIZZATE",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = OfficinaColors.TextSecondary,
                        )
                        if (revisions.isEmpty()) {
                            Text("Nessuna revisione salvata.", fontSize = 11.5.sp, color = OfficinaColors.TextMuted)
                        }
                        revisions.forEach { rev ->
                            val isSelected = selectedCompareRev?.id == rev.id
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (isSelected) Color.White else Color.Transparent)
                                    .border(
                                        1.dp,
                                        if (isSelected) OfficinaColors.Primary else OfficinaColors.OutlineVariant,
                                        RoundedCornerShape(6.dp),
                                    )
                                    .clickable { selectedCompareRev = rev }
                                    .padding(8.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = rev.revisionLabel,
                                        fontSize = 11.5.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        color = OfficinaColors.Primary,
                                    )
                                    if (rev.hasConflict) {
                                        StatusBadge("Conflitto", OfficinaColors.WarningFg, OfficinaColors.WarningBg, OfficinaColors.WarningBorder)
                                    }
                                }
                                Text(rev.updatedAtLabel, fontSize = 10.5.sp, color = OfficinaColors.TextSecondary)
                                Text(
                                    text = "SHA ${rev.storageRef.sha256.shortDigest} • ${rev.fileName}",
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = OfficinaColors.TextMuted,
                                )
                                if (isSelected && rev.id != latestRev?.id) {
                                    Text(
                                        text = "↺ Carica nell'editor per ripristino",
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = OfficinaColors.PrimaryDark,
                                        modifier = Modifier
                                            .padding(top = 2.dp)
                                            .clickable {
                                                codeText = rev.contentPreview
                                                activeFileName = rev.fileName
                                                viewTab = "EDIT"
                                                onToast("${rev.revisionLabel} caricata nell'editor: premi 'Salva Revisione' per confermare il ripristino.")
                                            },
                                    )
                                }
                            }
                        }
                    }

                    // Right Line-by-Line G-Code Diff (66%)
                    val baseContent = selectedCompareRev?.contentPreview.orEmpty()
                    val diffLines = remember(baseContent, codeText) {
                        setupUseCases.computeGcodeDiff(olderContent = baseContent, newerContent = codeText)
                    }
                    val addedCount = diffLines.count { it.kind == GcodeDiffKind.ADDED }
                    val removedCount = diffLines.count { it.kind == GcodeDiffKind.REMOVED }

                    Column(
                        modifier = Modifier
                            .weight(0.66f)
                            .fillMaxHeight()
                            .background(Color.White),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(OfficinaColors.SurfaceHeader)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Confronto: ${selectedCompareRev?.revisionLabel ?: "Base"}  →  Buffer Corrente",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = OfficinaColors.TextPrimary,
                            )
                            Text(
                                text = "+$addedCount aggiunte  /  -$removedCount rimosse",
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold,
                                color = if (addedCount == 0 && removedCount == 0) OfficinaColors.TextSecondary else OfficinaColors.Primary,
                            )
                        }
                        HorizontalDivider(thickness = 1.dp, color = OfficinaColors.OutlineVariant)
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState()),
                        ) {
                            diffLines.forEach { dl ->
                                val (rowBg, prefix, textColor) = when (dl.kind) {
                                    GcodeDiffKind.ADDED -> Triple(OfficinaColors.SuccessBg.copy(alpha = 0.65f), "+", OfficinaColors.SuccessFg)
                                    GcodeDiffKind.REMOVED -> Triple(OfficinaColors.DangerBg.copy(alpha = 0.65f), "-", OfficinaColors.DangerFg)
                                    GcodeDiffKind.UNCHANGED -> Triple(Color.White, " ", OfficinaColors.TextPrimary)
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(rowBg)
                                        .padding(horizontal = 8.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "${dl.leftLineNumber?.toString()?.padStart(3, ' ') ?: "   "} ${dl.rightLineNumber?.toString()?.padStart(3, ' ') ?: "   "} $prefix ",
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = OfficinaColors.TextMuted,
                                    )
                                    Text(
                                        text = dl.text,
                                        fontSize = 11.5.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = if (dl.kind != GcodeDiffKind.UNCHANGED) FontWeight.SemiBold else FontWeight.Normal,
                                        color = textColor,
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
fun InstructionsEditorDialog(
    allSetups: List<Setup>,
    initialSetup: Setup,
    setupUseCases: SetupUseCases,
    onDismiss: () -> Unit,
    onSaved: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var selectedSetup by remember { mutableStateOf(initialSetup) }
    var textValue by remember(selectedSetup.id) { mutableStateOf(selectedSetup.instructionsMarkdown) }

    IndustrialAlertDialog(
        title = "Istruzioni Operatore — ${selectedSetup.instructionsFileName}",
        icon = Icons.Outlined.Description,
        width = 660.dp,
        headerBadge = {
            StatusBadge("Approvato ✓", OfficinaColors.SuccessFg, OfficinaColors.SuccessBg, OfficinaColors.SuccessBorder)
        },
        onDismiss = onDismiss,
        footer = {
            PrimaryButton(
                text = "Salva Descrizione",
                icon = Icons.Outlined.Save,
                onClick = {
                    scope.launch {
                        setupUseCases.updateInstructions(
                            setupId = selectedSetup.id,
                            fileName = selectedSetup.instructionsFileName,
                            markdown = textValue,
                        )
                        onSaved(selectedSetup.phaseCode)
                        onDismiss()
                    }
                },
            )
            SecondaryButton("Chiudi", onClick = onDismiss)
        },
    ) {
        // Metadata & Setup Switcher Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(OfficinaColors.SurfaceSubtle)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(OfficinaColors.SurfaceContainer)
                    .border(1.dp, OfficinaColors.OutlineVariant, RoundedCornerShape(6.dp))
                    .padding(2.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                allSetups.forEach { s ->
                    val active = s.id == selectedSetup.id
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (active) Color.White else Color.Transparent)
                            .clickable { selectedSetup = s }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                    ) {
                        Text(
                            text = "${s.phaseCode} • ${s.axisOrigin}",
                            fontSize = 11.5.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (active) OfficinaColors.PrimaryDark else OfficinaColors.TextSecondary,
                        )
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusBadge(
                    text = "Origine Assi: ${selectedSetup.axisOrigin}",
                    fg = OfficinaColors.OnPrimaryFixed,
                    bg = OfficinaColors.PrimaryFixed,
                    border = OfficinaColors.Primary.copy(alpha = 0.25f),
                    monospace = true,
                )
                StatusBadge(
                    text = "Tempo Setup Stimato: ${selectedSetup.estimatedMinutes} min",
                    fg = OfficinaColors.TextPrimary,
                    bg = OfficinaColors.SurfaceContainer,
                    border = OfficinaColors.OutlineVariant,
                    monospace = true,
                )
            }
        }
        HorizontalDivider(thickness = 1.dp, color = OfficinaColors.OutlineVariant)

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .height(250.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Color.White)
                .border(1.dp, OfficinaColors.OutlineVariant, RoundedCornerShape(6.dp))
                .padding(12.dp),
        ) {
            BasicTextField(
                value = textValue,
                onValueChange = { textValue = it },
                textStyle = TextStyle(
                    fontSize = 12.5.sp,
                    lineHeight = 20.sp,
                    color = OfficinaColors.TextPrimary,
                ),
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
fun PhotoGalleryDialog(
    product: Product,
    setup: Setup,
    setupUseCases: SetupUseCases,
    imagePickerUseCase: ImagePickerUseCase,
    onDismiss: () -> Unit,
    onPhotosChanged: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var photos by remember { mutableStateOf<List<SetupPhoto>>(emptyList()) }
    var selectedIdx by remember { mutableStateOf(0) }
    var newCaption by remember { mutableStateOf("") }
    var reloadTick by remember { mutableStateOf(0) }

    LaunchedEffect(setup.id, reloadTick) {
        photos = setupUseCases.listPhotos(setup.id)
        selectedIdx = selectedIdx.coerceIn(0, (photos.size - 1).coerceAtLeast(0))
    }

    val activePhoto = photos.getOrNull(selectedIdx)

    IndustrialAlertDialog(
        title = "Foto Staffaggio — ${product.code.value} (${setup.phaseCode})",
        icon = Icons.Outlined.PhotoCamera,
        width = 680.dp,
        headerBadge = {
            StatusBadge("${photos.size} foto", OfficinaColors.OnPrimaryFixed, OfficinaColors.PrimaryFixed, OfficinaColors.OutlineVariant)
        },
        onDismiss = onDismiss,
        footer = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                PrimaryButton(
                    text = "Carica Foto da PC...",
                    icon = Icons.Outlined.AddAPhoto,
                    onClick = {
                        scope.launch {
                            val picked = imagePickerUseCase.pickImage("Seleziona Fotografia Staffaggio (${setup.phaseCode})")
                            if (picked != null) {
                                val caption = newCaption.trim().ifBlank {
                                    picked.fileName.substringBeforeLast('.')
                                }
                                picked.source.use { stream ->
                                    setupUseCases.addPhotoStream(
                                        setupId = setup.id,
                                        caption = caption,
                                        fileName = picked.fileName,
                                        source = stream,
                                    )
                                }
                                newCaption = ""
                                reloadTick++
                                onPhotosChanged("Foto '${picked.fileName}' salvata nel Vault CAS (SHA-256 verificato).")
                            }
                        }
                    },
                )
                if (activePhoto != null) {
                    DangerButton(
                        text = "Rimuovi Foto",
                        onClick = {
                            scope.launch {
                                setupUseCases.deletePhoto(setup.id, activePhoto.id)
                                reloadTick++
                                onPhotosChanged("Foto '${activePhoto.caption}' rimossa dal piazzamento ${setup.phaseCode}.")
                            }
                        },
                    )
                }
            }
            SecondaryButton("Chiudi", onClick = onDismiss)
        },
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            it.officina.desktopui.features.machines.FormField(
                label = "Didascalia per la prossima foto (opzionale, es. 'Battuta X- e coppia 45 Nm')",
                value = newCaption,
                onValueChange = { newCaption = it },
                modifier = Modifier.fillMaxWidth(),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(320.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .border(1.dp, OfficinaColors.OutlineVariant, RoundedCornerShape(6.dp)),
            ) {
                VaultImage(
                    objectKey = activePhoto?.storageRef?.physicalObjectKey,
                    contentDescription = activePhoto?.caption ?: "Staffaggio",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                if (activePhoto != null) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(10.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color(0xDD191C1E))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = activePhoto.caption,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            color = Color.White,
                        )
                    }
                }
            }

            if (photos.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    photos.take(4).forEachIndexed { idx, ph ->
                        val active = idx == selectedIdx
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(68.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .border(
                                    width = if (active) 2.dp else 1.dp,
                                    color = if (active) OfficinaColors.Primary else OfficinaColors.OutlineVariant,
                                    shape = RoundedCornerShape(6.dp),
                                )
                                .clickable { selectedIdx = idx },
                        ) {
                            VaultImage(
                                objectKey = ph.storageRef.physicalObjectKey,
                                contentDescription = ph.caption,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ProductPdfSheetDialog(
    product: Product,
    companyName: String,
    setups: List<Setup>,
    setupUseCases: SetupUseCases,
    toolingUseCases: ToolingUseCases,
    pdfExportUseCases: ProductPdfExportUseCases,
    fileDialogUseCase: FileDialogUseCase,
    systemFolderOpenerUseCase: SystemFolderOpenerUseCase,
    onDismiss: () -> Unit,
    onToast: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var reloadTick by remember { mutableStateOf(0) }
    var currentSetups by remember(setups) { mutableStateOf(setups) }
    var photosBySetup by remember { mutableStateOf<Map<SetupId, List<SetupPhoto>>>(emptyMap()) }
    var toolsBySetup by remember { mutableStateOf<Map<SetupId, List<String>>>(emptyMap()) }
    var lastExportedSizeLabel by remember { mutableStateOf<String?>(null) }
    var exporting by remember { mutableStateOf(false) }

    LaunchedEffect(product.code, reloadTick) {
        val freshSetups = if (reloadTick > 0) {
            setupUseCases.listProductSetups(product.code, PageRequest(pageSize = 50)).items
        } else {
            setups
        }
        currentSetups = freshSetups
        val photoMap = mutableMapOf<SetupId, List<SetupPhoto>>()
        val toolMap = mutableMapOf<SetupId, List<String>>()
        freshSetups.forEach { s ->
            photoMap[s.id] = setupUseCases.listPhotos(s.id)
            toolMap[s.id] = toolingUseCases.listSetupAssignments(s.id)
                .filter { it.assigned }
                .map { "${it.companySerial} • ${it.modelAndBrand} (${it.mountingPosition})" }
        }
        photosBySetup = photoMap
        toolsBySetup = toolMap
    }

    val totalMinutes = currentSetups.sumOf { it.estimatedMinutes }
    val totalPhotos = photosBySetup.values.sumOf { it.size }
    val headerCompany = companyName.ifBlank { "OFFICINA CNC PLATFORM" }

    IndustrialAlertDialog(
        title = "Scheda Completa Prodotto — ${product.code.value}_Piazzamenti.pdf",
        icon = Icons.Outlined.PictureAsPdf,
        iconTint = OfficinaColors.DangerFg,
        width = 780.dp,
        headerBadge = {
            val sizeTag = lastExportedSizeLabel?.let { "$it • " }.orEmpty()
            Text(
                text = "(${sizeTag}${currentSetups.size.coerceAtLeast(1)} pagine A4 • $totalPhotos foto)",
                fontSize = 11.sp,
                color = OfficinaColors.TextSecondary,
            )
        },
        onDismiss = onDismiss,
        footer = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton(
                    text = if (exporting) "Generazione PDF..." else "Salva PDF su Disco",
                    icon = Icons.Outlined.SaveAlt,
                    enabled = !exporting,
                    onClick = {
                        scope.launch {
                            val savePath = fileDialogUseCase.pickSavePath(
                                dialogTitle = "Salva Scheda Tecnica di Piazzamento PDF",
                                suggestedFileName = "${product.code.value}_Piazzamenti.pdf",
                                extension = "pdf",
                            ) ?: return@launch
                            exporting = true
                            runCatching {
                                pdfExportUseCases.exportProductPdf(
                                    productCode = product.code,
                                    destinationFilePath = savePath,
                                    companyName = headerCompany,
                                    assignedToolsBySetup = toolsBySetup,
                                )
                            }.onSuccess { res ->
                                exporting = false
                                val kb = (res.byteSize / 1024L).coerceAtLeast(1L)
                                lastExportedSizeLabel = "$kb KB"
                                systemFolderOpenerUseCase.openFile(res.outputFilePath)
                                onToast("PDF generato ($kb KB, ${res.pageCount} pagine) e salvato in: ${res.outputFilePath}")
                            }.onFailure { err ->
                                exporting = false
                                onToast("Errore generazione PDF: ${err.message}")
                            }
                        }
                    },
                )
                SecondaryButton(
                    text = "Stampa...",
                    icon = Icons.Outlined.Print,
                    enabled = !exporting,
                    onClick = {
                        scope.launch {
                            val ok = pdfExportUseCases.printProductPdf(
                                productCode = product.code,
                                companyName = headerCompany,
                                assignedToolsBySetup = toolsBySetup,
                            )
                            if (ok) {
                                onToast("Scheda ${product.code.value} inviata alla coda di stampa.")
                            }
                        }
                    },
                )
                SecondaryButton(
                    text = "Aggiorna Dati",
                    icon = Icons.Outlined.Refresh,
                    enabled = !exporting,
                    onClick = {
                        reloadTick++
                        onToast("Anteprima PDF aggiornata dai dati SQLite e Vault CAS correnti.")
                    },
                )
            }
            SecondaryButton("Chiudi", onClick = onDismiss)
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(490.dp)
                .background(OfficinaColors.SurfaceContainer)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            currentSetups.forEachIndexed { idx, setup ->
                Column(
                    modifier = Modifier
                        .widthIn(max = 650.dp)
                        .fillMaxWidth()
                        .background(Color.White)
                        .border(1.dp, OfficinaColors.OutlineVariant)
                        .padding(horizontal = 32.dp, vertical = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (idx == 0) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = "${headerCompany.uppercase()} — SCHEDA DI LAVORAZIONE",
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Serif,
                                letterSpacing = 1.5.sp,
                                color = OfficinaColors.TextSecondary,
                            )
                            Text(
                                text = "Scheda Tecnica di Piazzamento: ${product.code.value}",
                                fontSize = 20.sp,
                                fontFamily = FontFamily.Serif,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFF111111),
                            )
                            Text(
                                text = "${product.description} — ${currentSetups.size} Piazzamenti",
                                fontSize = 14.sp,
                                fontFamily = FontFamily.Serif,
                                fontStyle = FontStyle.Italic,
                                color = Color(0xFF2A2E33),
                            )
                            Text(
                                text = "Grezzo ${product.rawMaterial.ifBlank { "N/D" }} · Tempo stimato $totalMinutes min",
                                fontSize = 11.5.sp,
                                fontFamily = FontFamily.Serif,
                                color = OfficinaColors.TextSecondary,
                                textAlign = TextAlign.Center,
                            )
                        }
                        HorizontalDivider(thickness = 1.dp, color = Color(0x33111111))
                    }

                    Text(
                        text = "${idx + 1}   Piazzamento ${setup.phaseCode} — ${setup.name}",
                        fontSize = 15.sp,
                        fontFamily = FontFamily.Serif,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF111111),
                    )
                    Text(
                        text = "Macchina ${setup.machineId.value} • Origine ${setup.axisOrigin} • Part-Program ${setup.partProgramName} (Tempo stimato: ${setup.estimatedMinutes} min)",
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        color = OfficinaColors.TextSecondary,
                    )
                    val assignedList = toolsBySetup[setup.id].orEmpty()
                    if (assignedList.isNotEmpty()) {
                        Text(
                            text = "Attrezzaggio: " + assignedList.joinToString("  |  "),
                            fontSize = 11.2.sp,
                            fontFamily = FontFamily.Monospace,
                            color = OfficinaColors.PrimaryDark,
                        )
                    }
                    Text(
                        text = setup.instructionsMarkdown,
                        fontSize = 13.sp,
                        fontFamily = FontFamily.Serif,
                        lineHeight = 20.sp,
                        color = Color(0xFF191C1E),
                    )

                    val setupPhotos = photosBySetup[setup.id].orEmpty().take(2)
                    if (setupPhotos.isNotEmpty()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            setupPhotos.forEachIndexed { pIdx, ph ->
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    VaultImage(
                                        objectKey = ph.storageRef.physicalObjectKey,
                                        contentDescription = ph.caption,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(125.dp)
                                            .border(1.dp, Color(0x33111111)),
                                    )
                                    Text(
                                        text = "Figura ${idx + 1}.${pIdx + 1}: ${ph.caption}",
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Serif,
                                        fontStyle = FontStyle.Italic,
                                        color = OfficinaColors.TextSecondary,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(thickness = 0.5.dp, color = Color(0x22111111))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("${product.code.value}_Piazzamenti.pdf", fontSize = 11.sp, fontFamily = FontFamily.Serif, color = OfficinaColors.TextSecondary)
                        Text("— ${idx + 1} / ${currentSetups.size} —", fontSize = 11.sp, fontFamily = FontFamily.Serif, color = OfficinaColors.TextSecondary)
                        Text(if (idx == currentSetups.lastIndex) "Fine documento" else "Interruzione di pagina ↵", fontSize = 11.sp, fontFamily = FontFamily.Serif, color = OfficinaColors.TextSecondary)
                    }
                }
            }
        }
    }
}

@Composable
fun SendToCncDialog(
    machine: Machine,
    setup: Setup,
    setupUseCases: SetupUseCases,
    onDismiss: () -> Unit,
    onTransferComplete: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var mode by remember { mutableStateOf(CncTransferMode.OVERWRITE_ACTIVE) }
    var sending by remember { mutableStateOf(false) }

    IndustrialAlertDialog(
        title = "Invia Part-Program a CNC (TO_CNC)",
        icon = Icons.Outlined.Upload,
        width = 560.dp,
        onDismiss = onDismiss,
        footer = {
            PrimaryButton(
                text = if (sending) "Trasmissione in corso..." else "Conferma Invio TO_CNC",
                icon = Icons.Outlined.Upload,
                enabled = !sending,
                onClick = {
                    scope.launch {
                        sending = true
                        val result = setupUseCases.sendToCnc(machine.id, setup.id, mode)
                        sending = false
                        onTransferComplete(result.message)
                    }
                },
            )
            SecondaryButton("Annulla", onClick = onDismiss)
        },
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(6.dp))
                        .background(OfficinaColors.SurfaceLow)
                        .border(1.dp, OfficinaColors.OutlineVariant, RoundedCornerShape(6.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text("FILE DA TRASMETTERE", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = OfficinaColors.TextSecondary)
                    Text(setup.partProgramName, fontSize = 13.5.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = OfficinaColors.PrimaryDark)
                    Text(
                        text = "REV ${setup.latestRevisionNumber.toString().padStart(3, '0')} • SHA-256 ✓ ${setup.latestRevisionSha256.shortDigest}",
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = OfficinaColors.SuccessFg,
                    )
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(6.dp))
                        .background(OfficinaColors.SurfaceLow)
                        .border(1.dp, OfficinaColors.OutlineVariant, RoundedCornerShape(6.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text("MACCHINA DESTINATARIA", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = OfficinaColors.TextSecondary)
                    Text("${machine.id.value} (${setup.axisOrigin})", fontSize = 13.5.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = OfficinaColors.TextPrimary)
                    Text("${machine.manufacturerAndModel} • ${machine.workerStatus.label}", fontSize = 11.sp, color = OfficinaColors.SuccessFg, fontWeight = FontWeight.Medium)
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Modalità di Trasferimento in Memoria CNC", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = OfficinaColors.TextSecondary)
                TransferModeOption(
                    title = "Sovrascrivi programma attivo in macchina",
                    subtitle = "Sostituisce il file sulla memoria ${machine.id.value} con la revisione verificata",
                    badge = "Consigliato",
                    selected = mode == CncTransferMode.OVERWRITE_ACTIVE,
                    onClick = { mode = CncTransferMode.OVERWRITE_ACTIVE },
                )
                TransferModeOption(
                    title = "Accoda in Coda DNC (Invio differito)",
                    subtitle = "Invia automaticamente appena il ciclo in corso su ${machine.id.value} termina",
                    badge = null,
                    selected = mode == CncTransferMode.QUEUE_DEFERRED,
                    onClick = { mode = CncTransferMode.QUEUE_DEFERRED },
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(OfficinaColors.SurfaceLow)
                    .border(1.dp, OfficinaColors.OutlineVariant, RoundedCornerShape(6.dp))
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Outlined.Verified, contentDescription = null, tint = OfficinaColors.Primary, modifier = Modifier.size(16.dp))
                Text(
                    text = "Controllo integrità attivo: il worker DNC verifica il checksum SHA-256 prima di confermare il caricamento a bordo macchina.",
                    fontSize = 11.sp,
                    color = OfficinaColors.TextSecondary,
                )
            }
        }
    }
}

@Composable
private fun TransferModeOption(
    title: String,
    subtitle: String,
    badge: String?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(if (selected) OfficinaColors.PrimaryFixed.copy(alpha = 0.3f) else Color.White)
            .border(1.dp, if (selected) OfficinaColors.Primary else OfficinaColors.OutlineVariant, RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RadioButton(selected = selected, onClick = onClick)
            Column {
                Text(title, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = OfficinaColors.TextPrimary)
                Text(subtitle, fontSize = 11.sp, color = OfficinaColors.TextSecondary)
            }
        }
        if (badge != null) {
            StatusBadge(badge, OfficinaColors.OnPrimaryFixed, OfficinaColors.PrimaryFixed, OfficinaColors.Primary.copy(alpha = 0.25f))
        }
    }
}

@Composable
fun AcquireFromCncDialog(
    machine: Machine,
    product: Product,
    setups: List<Setup>,
    initialTargetSetup: Setup?,
    setupUseCases: SetupUseCases,
    onDismiss: () -> Unit,
    onAcquired: (PartProgramRevision) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var memoryFiles by remember { mutableStateOf<List<CncMemoryFile>>(emptyList()) }
    var selectedFileName by remember { mutableStateOf("") }
    var targetSetupId by remember { mutableStateOf(initialTargetSetup?.id) }
    var saving by remember { mutableStateOf(false) }

    LaunchedEffect(machine.id) {
        memoryFiles = setupUseCases.listCncMemoryFiles(machine.id)
        selectedFileName = memoryFiles.firstOrNull()?.fileName.orEmpty()
    }

    IndustrialAlertDialog(
        title = "Acquisisci & Storicizza da CNC (FROM_CNC)",
        icon = Icons.Outlined.Download,
        width = 620.dp,
        onDismiss = onDismiss,
        footer = {
            PrimaryButton(
                text = if (saving) "Acquisizione..." else "Storicizza su PC (Nuova REV)",
                icon = Icons.Outlined.Save,
                enabled = !saving && selectedFileName.isNotBlank(),
                onClick = {
                    scope.launch {
                        saving = true
                        val rev = setupUseCases.acquireFromCnc(
                            machineId = machine.id,
                            targetSetupId = targetSetupId,
                            productCode = product.code,
                            cncFileName = selectedFileName,
                            idempotencyKey = IdempotencyKey("from-cnc-${product.code.value}-${System.currentTimeMillis()}"),
                        )
                        saving = false
                        onAcquired(rev)
                    }
                },
            )
            SecondaryButton("Chiudi", onClick = onDismiss)
        },
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Macchina di Origine", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = OfficinaColors.TextSecondary)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(OfficinaColors.SurfaceLow)
                            .border(1.dp, OfficinaColors.OutlineVariant, RoundedCornerShape(6.dp))
                            .padding(horizontal = 10.dp, vertical = 9.dp),
                    ) {
                        Text("${machine.id.value} — ${machine.manufacturerAndModel} (${machine.protocol.displayName})", fontSize = 12.sp, color = OfficinaColors.TextPrimary)
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Piazzamento di Destinazione", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = OfficinaColors.TextSecondary)
                    val targetLabel = setups.firstOrNull { it.id == targetSetupId }?.let { "${it.phaseCode} — ${it.name} (${it.axisOrigin})" }
                        ?: "Nuovo Piazzamento (OP40)"
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(OfficinaColors.SurfaceLow)
                            .border(1.dp, OfficinaColors.OutlineVariant, RoundedCornerShape(6.dp))
                            .padding(horizontal = 10.dp, vertical = 9.dp),
                    ) {
                        Text(targetLabel, fontSize = 12.sp, color = OfficinaColors.TextPrimary)
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Programmi rilevati sulla memoria della macchina (${machine.id.value})", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = OfficinaColors.TextSecondary)
                    Text("Connesso • ${memoryFiles.size} file recenti", fontSize = 11.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium, color = OfficinaColors.SuccessFg)
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .border(1.dp, OfficinaColors.OutlineVariant, RoundedCornerShape(6.dp)),
                ) {
                    memoryFiles.forEachIndexed { idx, file ->
                        val active = file.fileName == selectedFileName
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(if (active) OfficinaColors.PrimaryFixed.copy(alpha = 0.3f) else Color.White)
                                .clickable { selectedFileName = file.fileName }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                RadioButton(selected = active, onClick = { selectedFileName = file.fileName })
                                Column {
                                    Text(file.fileName, fontSize = 12.5.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = OfficinaColors.TextPrimary)
                                    Text("${file.modifiedLabel} • ${file.lineCount} righe G-Code", fontSize = 11.sp, color = OfficinaColors.TextSecondary)
                                }
                            }
                            StatusBadge(file.badgeLabel, OfficinaColors.OnPrimaryFixed, OfficinaColors.PrimaryFixed, OfficinaColors.OutlineVariant, monospace = true)
                        }
                        if (idx < memoryFiles.lastIndex) {
                            HorizontalDivider(thickness = 1.dp, color = OfficinaColors.OutlineVariant)
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(OfficinaColors.SurfaceLow)
                    .border(1.dp, OfficinaColors.OutlineVariant, RoundedCornerShape(6.dp))
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Outlined.Info, contentDescription = null, tint = OfficinaColors.Primary, modifier = Modifier.size(16.dp))
                Text(
                    text = "Il file verrà scaricato dalla macchina e storicizzato nel Vault CAS locale come revisione immutabile con SHA-256.",
                    fontSize = 11.sp,
                    color = OfficinaColors.TextSecondary,
                )
            }
        }
    }
}

@Composable
fun AssignToolingDialog(
    product: Product,
    setup: Setup,
    toolingUseCases: ToolingUseCases,
    sparePartsModuleEnabled: Boolean = true,
    onDismiss: () -> Unit,
    onOpenExplodedForTool: (String) -> Unit,
    onSaved: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var assignments by remember { mutableStateOf<List<SetupToolAssignment>>(emptyList()) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    LaunchedEffect(setup.id) {
        val loaded = toolingUseCases.listSetupAssignments(setup.id)
        assignments = loaded
        selectedIds = loaded.filter { it.assigned }.map { it.toolId }.toSet()
    }

    IndustrialAlertDialog(
        title = "Attrezzaggio Richiesto — ${product.code.value} (${setup.phaseCode})",
        icon = Icons.Outlined.Build,
        width = 600.dp,
        onDismiss = onDismiss,
        footer = {
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton("Chiudi", onClick = onDismiss)
                PrimaryButton(
                    text = "Salva Distinta",
                    onClick = {
                        scope.launch {
                            toolingUseCases.saveSetupAssignments(setup.id, selectedIds)
                            onSaved()
                        }
                    },
                )
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 400.dp)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Seleziona gli strumenti necessari per eseguire questo piazzamento (storicizzazione distinta: non imposta lo stato fisico \"In uso\").",
                fontSize = 11.5.sp,
                color = OfficinaColors.TextSecondary,
                modifier = Modifier.padding(bottom = 4.dp),
            )
            assignments.forEach { item ->
                val checked = item.toolId in selectedIds
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (checked) OfficinaColors.PrimaryFixed.copy(alpha = 0.25f) else Color.White)
                        .border(1.dp, OfficinaColors.OutlineVariant, RoundedCornerShape(6.dp))
                        .clickable {
                            selectedIds = if (checked) selectedIds - item.toolId else selectedIds + item.toolId
                        }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = {
                                selectedIds = if (checked) selectedIds - item.toolId else selectedIds + item.toolId
                            },
                        )
                        Column {
                            Text(item.modelAndBrand, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = OfficinaColors.TextPrimary)
                            Text(
                                text = "${item.companySerial} • ${item.category.label} • ${item.mountingPosition}",
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = OfficinaColors.TextSecondary,
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (sparePartsModuleEnabled) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(OfficinaColors.PrimaryContainer)
                                    .border(1.dp, OfficinaColors.Primary.copy(alpha = 0.3f), RoundedCornerShape(4.dp))
                                    .clickable { onOpenExplodedForTool(item.toolId) }
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(Icons.Outlined.ZoomIn, contentDescription = null, tint = OfficinaColors.Primary, modifier = Modifier.size(13.dp))
                                Text("Vedi Esploso", fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, color = OfficinaColors.Primary)
                            }
                        }
                        if (checked) {
                            StatusBadge("Richiesto", OfficinaColors.SuccessFg, OfficinaColors.SuccessBg, OfficinaColors.SuccessBorder)
                        } else {
                            StatusBadge("Non richiesto", OfficinaColors.TextSecondary, OfficinaColors.SurfaceContainer, OfficinaColors.OutlineVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SetupExplodedViewDialog(
    product: Product,
    setup: Setup,
    initialToolId: String?,
    toolingUseCases: ToolingUseCases,
    sparePartsUseCases: SparePartsUseCases,
    imagePickerUseCase: ImagePickerUseCase,
    dismissLabel: String = "Chiudi",
    onDismiss: () -> Unit,
    onToast: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var tools by remember { mutableStateOf<List<ToolItem>>(emptyList()) }
    var selectedTool by remember { mutableStateOf<ToolItem?>(null) }
    var spareParts by remember { mutableStateOf<List<SparePartItem>>(emptyList()) }
    var refreshTick by remember { mutableStateOf(0) }

    LaunchedEffect(setup.id, initialToolId) {
        val assignments = toolingUseCases.listSetupAssignments(setup.id)
        val assignedIds = assignments.filter { it.assigned }.map { it.toolId }.toSet()
        val allTools = toolingUseCases.listTools(PageRequest(pageSize = 50)).items
        val prioritized = allTools.filter { it.id in assignedIds }.ifEmpty { allTools.take(4) }
        tools = prioritized
        selectedTool = initialToolId?.let { id -> allTools.firstOrNull { it.id == id } }
            ?: prioritized.firstOrNull { it.companySerial == "MAT-UT-0408" }
            ?: prioritized.firstOrNull()
    }

    LaunchedEffect(selectedTool?.id, refreshTick) {
        val t = selectedTool
        spareParts = if (t != null) {
            sparePartsUseCases.listSpareParts(t.id, PageRequest(pageSize = 50)).items
        } else {
            emptyList()
        }
    }

    IndustrialAlertDialog(
        title = "Esploso Tecnico & Ricambi — ${product.code.value} (${setup.phaseCode})",
        icon = Icons.Outlined.ZoomIn,
        width = 960.dp,
        headerBadge = {
            selectedTool?.let { t ->
                StatusBadge(t.catalogCode, OfficinaColors.OnPrimaryFixed, OfficinaColors.PrimaryFixed, OfficinaColors.OutlineVariant, monospace = true)
            }
        },
        onDismiss = onDismiss,
        footer = {
            Text(
                text = "Strumento attivo: ${selectedTool?.modelAndBrand ?: "—"} (${selectedTool?.mountingPosition ?: "—"})",
                fontSize = 11.5.sp,
                color = OfficinaColors.TextSecondary,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton(
                    text = "Sostituisci Esploso",
                    icon = Icons.Outlined.UploadFile,
                    onClick = {
                        val t = selectedTool ?: return@SecondaryButton
                        scope.launch {
                            val picked = imagePickerUseCase.pickImage("Seleziona Tavola Esploso (${t.catalogCode})")
                            if (picked != null) {
                                sparePartsUseCases.replaceExplodedDiagram(t.id, picked.fileName, picked.source)
                                refreshTick++
                                val refreshed = toolingUseCases.listTools(PageRequest(pageSize = 50)).items
                                selectedTool = refreshed.firstOrNull { it.id == t.id } ?: t
                                onToast("Tavola ${picked.fileName} salvata nel Vault CAS per ${t.catalogCode}.")
                            }
                        }
                    },
                )
                SecondaryButton(dismissLabel, onClick = onDismiss)
            }
        },
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Tool switcher dropdown (all tools assigned to this setup)
            if (tools.isNotEmpty()) {
                var toolDropdownOpen by remember { mutableStateOf(false) }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(OfficinaColors.SurfaceSubtle)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Strumento piazzamento:",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = OfficinaColors.TextSecondary,
                    )
                    Box {
                        Row(
                            modifier = Modifier
                                .height(34.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color.White)
                                .border(1.dp, OfficinaColors.OutlineVariant, RoundedCornerShape(6.dp))
                                .clickable { toolDropdownOpen = true }
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = selectedTool?.let { "${it.companySerial} • ${it.catalogCode} — ${it.modelAndBrand}" } ?: "Seleziona strumento...",
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold,
                                color = OfficinaColors.PrimaryDark,
                                maxLines = 1,
                            )
                            Icon(
                                imageVector = Icons.Outlined.ExpandMore,
                                contentDescription = "Cambia strumento",
                                tint = OfficinaColors.TextSecondary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        DropdownMenu(
                            expanded = toolDropdownOpen,
                            onDismissRequest = { toolDropdownOpen = false },
                        ) {
                            tools.forEach { tool ->
                                val active = tool.id == selectedTool?.id
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(
                                                text = "${tool.companySerial} • ${tool.catalogCode}",
                                                fontSize = 12.sp,
                                                fontFamily = FontFamily.Monospace,
                                                fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                                                color = if (active) OfficinaColors.Primary else OfficinaColors.TextPrimary,
                                            )
                                            Text(
                                                text = tool.modelAndBrand,
                                                fontSize = 11.sp,
                                                color = OfficinaColors.TextSecondary,
                                            )
                                        }
                                    },
                                    onClick = {
                                        selectedTool = tool
                                        toolDropdownOpen = false
                                    },
                                )
                            }
                        }
                    }
                }
                HorizontalDivider(thickness = 1.dp, color = OfficinaColors.OutlineVariant)
            }

            // Split view: Left Exploded Diagram (48%) | Right Spare Parts (52%)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(440.dp)
                    .padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // Left: Exploded Diagram + Legend
                Column(
                    modifier = Modifier
                        .weight(0.48f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color.White)
                            .border(1.dp, OfficinaColors.Border, RoundedCornerShape(6.dp))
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

                    if (spareParts.isNotEmpty()) {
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
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    pair.forEach { p ->
                                        Row(modifier = Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Text("${p.explodedPosition}:", fontSize = 11.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = OfficinaColors.Primary)
                                            Text(p.description, fontSize = 11.sp, color = OfficinaColors.TextPrimary, maxLines = 1)
                                        }
                                    }
                                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }

                // Right: Spare Parts Table
                Column(
                    modifier = Modifier
                        .weight(0.52f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.White)
                        .border(1.dp, OfficinaColors.Border, RoundedCornerShape(6.dp)),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(34.dp)
                            .background(OfficinaColors.SurfaceHeader)
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Pos.", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(42.dp))
                        Text("Codice", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(168.dp))
                        Text("Descrizione", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        Text("Q.tà", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(48.dp))
                    }
                    HorizontalDivider(thickness = 1.dp, color = OfficinaColors.Border)

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                    ) {
                        if (spareParts.isEmpty()) {
                            Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                                Text("Nessun componente di ricambio associato a questo strumento.", fontSize = 12.sp, color = OfficinaColors.TextMuted)
                            }
                        } else {
                            spareParts.forEachIndexed { idx, part ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(38.dp)
                                        .background(if (idx % 2 == 1) OfficinaColors.SurfaceSubtle else Color.White)
                                        .padding(horizontal = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(part.explodedPosition.toString(), fontSize = 12.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = OfficinaColors.Primary, modifier = Modifier.width(42.dp))
                                    CopyCodeCell(
                                        code = part.partCode,
                                        onCopied = { onToast("Codice $it copiato negli appunti.") },
                                        modifier = Modifier.width(168.dp).padding(end = 6.dp),
                                    )
                                    Text(part.description, fontSize = 11.5.sp, color = OfficinaColors.TextPrimary, modifier = Modifier.weight(1f), maxLines = 1)
                                    Text(
                                        text = part.requiredPerTool.toString(),
                                        fontSize = 12.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.SemiBold,
                                        color = OfficinaColors.TextPrimary,
                                        modifier = Modifier.width(48.dp),
                                    )
                                }
                                HorizontalDivider(thickness = 1.dp, color = OfficinaColors.Border.copy(alpha = 0.7f))
                            }
                        }
                    }
                }
            }
        }
    }
}
