package it.officina.desktopui.features.export

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.officina.desktopui.theme.DangerButton
import it.officina.desktopui.theme.IndustrialAlertDialog
import it.officina.desktopui.theme.OfficinaColors
import it.officina.desktopui.theme.PrimaryButton
import it.officina.desktopui.theme.SecondaryButton
import it.officina.kernel.api.model.DatabaseSnapshotInfo
import it.officina.kernel.api.model.Machine
import it.officina.kernel.api.model.MachineId
import it.officina.kernel.api.model.PageRequest
import it.officina.kernel.api.ports.input.ArchiveExportProgress
import it.officina.kernel.api.ports.input.ArchiveExportRequest
import it.officina.kernel.api.ports.input.ArchiveExportResult
import it.officina.kernel.api.ports.input.ArchiveExportUseCases
import it.officina.kernel.api.ports.input.DirectoryPickerUseCase
import it.officina.kernel.api.ports.input.MachineUseCases
import it.officina.kernel.api.ports.input.SystemFolderOpenerUseCase
import it.officina.kernel.api.ports.input.WorkspaceEnvironmentUseCases
import kotlinx.coroutines.launch

@Composable
fun ArchiveExportDialog(
    machineUseCases: MachineUseCases,
    archiveExportUseCases: ArchiveExportUseCases,
    workspaceUseCases: WorkspaceEnvironmentUseCases,
    directoryPickerUseCase: DirectoryPickerUseCase,
    systemFolderOpenerUseCase: SystemFolderOpenerUseCase,
    onDismiss: () -> Unit,
    onToast: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var activeTab by remember { mutableStateOf("EXPORT") } // EXPORT, SNAPSHOTS
    var machines by remember { mutableStateOf<List<Machine>>(emptyList()) }
    var selectedMachineId by remember { mutableStateOf<MachineId?>(null) }
    var machineDropdownOpen by remember { mutableStateOf(false) }

    var destinationDir by remember { mutableStateOf("") }
    var includePhotosAndInstructions by remember { mutableStateOf(true) }
    var includeAllRevisions by remember { mutableStateOf(false) }
    var includeManifest by remember { mutableStateOf(true) }
    var createTimestampedSubfolder by remember { mutableStateOf(true) }

    var isExporting by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<ArchiveExportProgress?>(null) }
    var result by remember { mutableStateOf<ArchiveExportResult?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    var snapshots by remember { mutableStateOf<List<DatabaseSnapshotInfo>>(emptyList()) }
    var snapshotReloadTick by remember { mutableStateOf(0) }
    var confirmRestoreTarget by remember { mutableStateOf<DatabaseSnapshotInfo?>(null) }
    var snapshotBusy by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        machines = machineUseCases.listMachines(PageRequest(pageSize = 100)).items
    }

    LaunchedEffect(activeTab, snapshotReloadTick) {
        snapshots = workspaceUseCases.listDatabaseSnapshots()
    }

    val selectedMachineLabel = selectedMachineId?.let { id ->
        val m = machines.firstOrNull { it.id == id }
        if (m != null) "${m.id.value} • ${m.manufacturerAndModel}" else id.value
    } ?: "Tutta l'officina (${machines.size} macchine)"

    IndustrialAlertDialog(
        title = "Backup Sicurezza, Esportazione NAS & Punti di Ripristino",
        icon = Icons.Outlined.Backup,
        width = 650.dp,
        onDismiss = { if (!isExporting && !snapshotBusy) onDismiss() },
        footer = {
            if (activeTab == "SNAPSHOTS") {
                PrimaryButton(
                    text = "+ Crea Punto di Ripristino Ora",
                    icon = Icons.Outlined.Save,
                    enabled = !snapshotBusy,
                    onClick = {
                        snapshotBusy = true
                        scope.launch {
                            val created = workspaceUseCases.createDatabaseSnapshot("Manuale")
                            snapshotBusy = false
                            snapshotReloadTick++
                            if (created != null) {
                                onToast("Punto di ripristino creato (${formatBytes(created.byteSize)}).")
                            } else {
                                onToast("Passa all'Archivio Officina Reale per creare uno snapshot locale.")
                            }
                        }
                    },
                )
                Spacer(Modifier.weight(1f))
                SecondaryButton("Chiudi", enabled = !snapshotBusy, onClick = onDismiss)
            } else {
                Spacer(Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (result != null) {
                        val exportDir = result!!.outputDirectory
                        SecondaryButton(
                            text = "Apri cartella",
                            icon = Icons.Outlined.FolderOpen,
                            onClick = {
                                scope.launch {
                                    val opened = systemFolderOpenerUseCase.openFolder(exportDir)
                                    if (!opened) {
                                        onToast("Cartella salvata in: $exportDir")
                                    }
                                }
                            },
                        )
                        PrimaryButton("Chiudi", onClick = onDismiss)
                    } else {
                        SecondaryButton("Annulla", enabled = !isExporting, onClick = onDismiss)
                        PrimaryButton(
                            text = if (isExporting) "Esportazione in corso..." else "Avvia Esportazione",
                            icon = Icons.Outlined.Backup,
                            enabled = !isExporting && destinationDir.isNotBlank(),
                            onClick = {
                                isExporting = true
                                errorMessage = null
                                progress = ArchiveExportProgress(0, 1, "Preparazione cartella...")
                                scope.launch {
                                    runCatching {
                                        archiveExportUseCases.exportArchive(
                                            request = ArchiveExportRequest(
                                                destinationDirectory = destinationDir.trim(),
                                                machineIdFilter = selectedMachineId,
                                                includeAllProgramRevisions = includeAllRevisions,
                                                includePhotosAndInstructions = includePhotosAndInstructions,
                                                includeManifestJson = includeManifest,
                                                createTimestampedSubfolder = createTimestampedSubfolder,
                                            ),
                                            onProgress = { progress = it },
                                        )
                                    }.onSuccess { res ->
                                        result = res
                                        isExporting = false
                                        onToast("Backup completato: ${res.exportedFiles} file esportati.")
                                    }.onFailure { err ->
                                        errorMessage = err.message ?: "Errore durante l'esportazione dell'archivio."
                                        isExporting = false
                                    }
                                }
                            },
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
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BackupTabPill(
                    label = "Esporta Cartelle su PC / NAS",
                    selected = activeTab == "EXPORT",
                    onClick = { activeTab = "EXPORT" },
                )
                BackupTabPill(
                    label = "Punti di Ripristino SQLite (${snapshots.size})",
                    selected = activeTab == "SNAPSHOTS",
                    onClick = { activeTab = "SNAPSHOTS" },
                )
            }
            HorizontalDivider(thickness = 1.dp, color = OfficinaColors.OutlineVariant)

            if (activeTab == "EXPORT") {
                Text(
                    text = "Ricostruisce la struttura cartelle leggibile (Macchina / Prodotto / Piazzamento) dal database e dal Vault su una cartella locale, chiavetta USB o NAS montato.",
                    fontSize = 12.sp,
                    color = OfficinaColors.TextSecondary,
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Cartella destinazione (Locale, USB o NAS)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = OfficinaColors.TextPrimary)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = destinationDir,
                            onValueChange = { destinationDir = it },
                            enabled = !isExporting && result == null,
                            singleLine = true,
                            placeholder = {
                                Text(
                                    "Es. \\\\NAS-OFFICINA\\Backup_CNC oppure /Volumes/NAS/Backup",
                                    fontSize = 12.sp,
                                    color = OfficinaColors.TextMuted,
                                )
                            },
                            modifier = Modifier.weight(1f),
                        )
                        SecondaryButton(
                            text = "Sfoglia...",
                            icon = Icons.Outlined.FolderOpen,
                            enabled = !isExporting && result == null,
                            height = 48.dp,
                            onClick = {
                                scope.launch {
                                    directoryPickerUseCase.pickDirectory("Seleziona cartella di backup (Locale o NAS)")?.let {
                                        destinationDir = it
                                    }
                                }
                            },
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Ambito esportazione", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = OfficinaColors.TextPrimary)
                    Box {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(38.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(OfficinaColors.Surface)
                                .border(1.dp, OfficinaColors.OutlineVariant, RoundedCornerShape(6.dp))
                                .clickable(enabled = !isExporting && result == null) { machineDropdownOpen = true }
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(selectedMachineLabel, fontSize = 12.5.sp, color = OfficinaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Icon(Icons.Outlined.ExpandMore, contentDescription = null, modifier = Modifier.size(16.dp), tint = OfficinaColors.TextSecondary)
                        }
                        DropdownMenu(expanded = machineDropdownOpen, onDismissRequest = { machineDropdownOpen = false }) {
                            DropdownMenuItem(
                                text = { Text("Tutta l'officina (${machines.size} macchine)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                                onClick = { selectedMachineId = null; machineDropdownOpen = false },
                            )
                            machines.forEach { m ->
                                DropdownMenuItem(
                                    text = { Text("${m.id.value} • ${m.manufacturerAndModel} (${m.historizedProductCount} prodotti)", fontSize = 12.sp) },
                                    onClick = { selectedMachineId = m.id; machineDropdownOpen = false },
                                )
                            }
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(OfficinaColors.SurfaceLow)
                        .border(1.dp, OfficinaColors.OutlineVariant, RoundedCornerShape(6.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    OptionCheckRow(
                        checked = includePhotosAndInstructions,
                        enabled = !isExporting && result == null,
                        label = "Includi foto staffaggio e istruzioni operatore (.md)",
                        onCheckedChange = { includePhotosAndInstructions = it },
                    )
                    OptionCheckRow(
                        checked = includeAllRevisions,
                        enabled = !isExporting && result == null,
                        label = "Includi tutte le revisioni storiche dei Part-Program",
                        onCheckedChange = { includeAllRevisions = it },
                    )
                    OptionCheckRow(
                        checked = includeManifest,
                        enabled = !isExporting && result == null,
                        label = "Genera indice di integrità (manifest.json con SHA-256)",
                        onCheckedChange = { includeManifest = it },
                    )
                    OptionCheckRow(
                        checked = createTimestampedSubfolder,
                        enabled = !isExporting && result == null,
                        label = "Crea sottocartella datata (officina_backup_...)",
                        onCheckedChange = { createTimestampedSubfolder = it },
                    )
                }

                if (isExporting) {
                    val p = progress
                    val fraction = if (p != null && p.totalEstimatedFiles > 0) {
                        (p.processedFiles.toFloat() / p.totalEstimatedFiles.toFloat()).coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        LinearProgressIndicator(
                            progress = { fraction },
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                            color = OfficinaColors.Primary,
                            trackColor = OfficinaColors.SurfaceContainer,
                        )
                        Text(
                            text = "${p?.processedFiles ?: 0} file esportati • ${p?.currentLabel ?: ""}",
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            color = OfficinaColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                errorMessage?.let { err ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(OfficinaColors.DangerBg)
                            .border(1.dp, OfficinaColors.DangerBorder, RoundedCornerShape(6.dp))
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = OfficinaColors.DangerFg, modifier = Modifier.size(16.dp))
                        Text(err, fontSize = 12.sp, color = OfficinaColors.DangerFg)
                    }
                }

                result?.let { res ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(OfficinaColors.SuccessBg)
                            .border(1.dp, OfficinaColors.SuccessBorder, RoundedCornerShape(6.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = OfficinaColors.SuccessFg, modifier = Modifier.size(16.dp))
                            Text("Esportazione completata con successo", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = OfficinaColors.SuccessFg)
                        }
                        Text(
                            text = "${res.exportedMachines} macchine • ${res.exportedProducts} prodotti • ${res.exportedSetups} piazzamenti • ${res.exportedFiles} file (${formatBytes(res.totalBytes)})",
                            fontSize = 12.sp,
                            color = OfficinaColors.TextPrimary,
                        )
                        Text(
                            text = res.outputDirectory,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            color = OfficinaColors.TextSecondary,
                        )
                    }
                }
            } else {
                Text(
                    text = "Ad ogni avvio l'applicazione salva automaticamente uno snapshot transazionale (VACUUM INTO) del database dell'officina reale (ultimi 10 punti conservati). Prima di ogni ripristino viene creato un ulteriore punto di sicurezza automatico.",
                    fontSize = 12.sp,
                    color = OfficinaColors.TextSecondary,
                    lineHeight = 17.sp,
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 180.dp, max = 310.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(OfficinaColors.SurfaceLow)
                        .border(1.dp, OfficinaColors.OutlineVariant, RoundedCornerShape(6.dp))
                        .verticalScroll(rememberScrollState())
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (snapshots.isEmpty()) {
                        Text(
                            text = "Nessun punto di ripristino ancora presente. Premi '+ Crea Punto di Ripristino Ora' per crearne uno immediato.",
                            fontSize = 12.sp,
                            color = OfficinaColors.TextMuted,
                            modifier = Modifier.padding(8.dp),
                        )
                    }
                    snapshots.forEach { snap ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color.White)
                                .border(1.dp, OfficinaColors.OutlineVariant, RoundedCornerShape(6.dp))
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "${snap.label} — ${snap.createdAtLabel}",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = OfficinaColors.TextPrimary,
                                )
                                Text(
                                    text = "${snap.snapshotId} • ${formatBytes(snap.byteSize)}",
                                    fontSize = 10.8.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = OfficinaColors.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            SecondaryButton(
                                text = "Ripristina",
                                icon = Icons.Outlined.Restore,
                                height = 28.dp,
                                enabled = !snapshotBusy,
                                onClick = { confirmRestoreTarget = snap },
                            )
                        }
                    }
                }
            }
        }
    }

    confirmRestoreTarget?.let { snap ->
        IndustrialAlertDialog(
            title = "Ripristina Archivio Officina",
            icon = Icons.Outlined.Restore,
            width = 450.dp,
            onDismiss = { confirmRestoreTarget = null },
            footer = {
                Spacer(Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryButton("Annulla", onClick = { confirmRestoreTarget = null })
                    DangerButton("Conferma Ripristino", onClick = {
                        confirmRestoreTarget = null
                        snapshotBusy = true
                        scope.launch {
                            val ok = workspaceUseCases.restoreDatabaseSnapshot(snap.snapshotId)
                            snapshotBusy = false
                            if (ok) {
                                onDismiss()
                                onToast("Archivio ripristinato con successo al punto del ${snap.createdAtLabel}.")
                            } else {
                                onToast("Impossibile ripristinare lo snapshot selezionato.")
                            }
                        }
                    })
                }
            },
        ) {
            Text(
                text = "Ripristinare il database dell'officina allo stato del ${snap.createdAtLabel} (${snap.label})? Verrà salvato automaticamente uno snapshot dello stato attuale prima di procedere.",
                fontSize = 12.5.sp,
                color = OfficinaColors.TextSecondary,
                lineHeight = 18.sp,
                modifier = Modifier.padding(16.dp),
            )
        }
    }
}

@Composable
private fun BackupTabPill(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (selected) OfficinaColors.Primary else OfficinaColors.SurfaceLow)
            .border(1.dp, if (selected) OfficinaColors.Primary else OfficinaColors.OutlineVariant, RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(
            text = label,
            fontSize = 11.8.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) Color.White else OfficinaColors.TextPrimary,
        )
    }
}

@Composable
private fun OptionCheckRow(
    checked: Boolean,
    enabled: Boolean,
    label: String,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = if (enabled) onCheckedChange else null,
            modifier = Modifier.size(20.dp),
        )
        Text(label, fontSize = 12.sp, color = OfficinaColors.TextPrimary)
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format("%.1f KB", kb)
    val mb = kb / 1024.0
    return String.format("%.2f MB", mb)
}
