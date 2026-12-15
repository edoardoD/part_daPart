package it.officina.desktopui.features.licensing

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.officina.desktopui.theme.*
import it.officina.kernel.api.licensing.*
import it.officina.kernel.api.model.PageRequest
import it.officina.kernel.api.model.PagedResult
import it.officina.kernel.api.model.SyncCursor
import it.officina.kernel.api.ports.input.LicenseUseCases
import it.officina.uigrid.GridAlignment
import it.officina.uigrid.GridColumn
import it.officina.uigrid.PagedDataGrid
import kotlinx.coroutines.launch

@Composable
fun LicensingHeader(
    onSyncEcommerceClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(Icons.Outlined.VerifiedUser, contentDescription = null, tint = OfficinaColors.Primary, modifier = Modifier.size(20.dp))
        Text(
            text = "Centro Licenze LAN & Dispositivi Connessi (workshop-server)",
            fontSize = 15.5.sp,
            fontWeight = FontWeight.Bold,
            color = OfficinaColors.TextPrimary,
        )
    }

    SecondaryButton(
        text = "Sincronizza ora con E-Commerce",
        icon = Icons.Outlined.Sync,
        height = 32.dp,
        onClick = onSyncEcommerceClick,
    )
}

@Composable
fun LicensingScreen(
    licenseUseCases: LicenseUseCases,
    syncTriggerTick: Int,
    onCertificateUpdated: (LicenseCertificate) -> Unit,
    onToast: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var cert by remember { mutableStateOf<LicenseCertificate?>(null) }
    var activeTab by remember { mutableStateOf("ONLINE") } // ONLINE, OFFLINE
    var keyInput by remember { mutableStateOf("PART-8K4M-9X2P-44LQ") }
    var offlinePayload by remember { mutableStateOf("ED25519-OFFLINE-CERT-WS01-2027") }
    var cursor by remember { mutableStateOf<SyncCursor?>(null) }
    var pageSize by remember { mutableStateOf(6) }
    var refreshTick by remember { mutableStateOf(0) }
    var leasesResult by remember { mutableStateOf(PagedResult<ConnectedDeviceLease>(emptyList(), 0, 0, pageSize)) }
    var selectedRow by remember { mutableStateOf(0) }
    var focusedCol by remember { mutableStateOf(0) }

    // Confirmation dialog state
    var confirmTitle by remember { mutableStateOf<String?>(null) }
    var confirmBody by remember { mutableStateOf("") }
    var confirmActionLabel by remember { mutableStateOf("Conferma") }
    var confirmIsDanger by remember { mutableStateOf(false) }
    var confirmCallback by remember { mutableStateOf<(() -> Unit)?>(null) }

    LaunchedEffect(cursor, pageSize, refreshTick) {
        val loadedCert = licenseUseCases.getCertificate()
        cert = loadedCert
        keyInput = loadedCert.productKey
        onCertificateUpdated(loadedCert)
        leasesResult = licenseUseCases.listDeviceLeases(PageRequest(cursor = cursor, pageSize = pageSize))
    }

    LaunchedEffect(syncTriggerTick) {
        if (syncTriggerTick > 0) {
            val res = licenseUseCases.syncWithEcommerce()
            refreshTick++
            onToast(res.message)
        }
    }

    val currentCert = cert ?: return

    val leaseColumns = remember {
        listOf(
            GridColumn<ConnectedDeviceLease>("station", "ID Postazione", fixedWidth = 125.dp, sortable = true, sortKey = { it.stationId }) { row, _, _ ->
                Text(row.stationId, fontSize = 12.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold, color = OfficinaColors.TextPrimary)
            },
            GridColumn<ConnectedDeviceLease>("machine", "Macchina Associata", weight = 1.6f, sortable = true, sortKey = { it.machineLabel }) { row, _, _ ->
                Text(row.machineLabel, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = OfficinaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            },
            GridColumn<ConnectedDeviceLease>("ip", "IP LAN", fixedWidth = 130.dp, sortable = true, sortKey = { it.lanIp }) { row, _, _ ->
                Text(row.lanIp, fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = OfficinaColors.TextSecondary)
            },
            GridColumn<ConnectedDeviceLease>("sync", "Stato Sync", fixedWidth = 185.dp) { row, _, _ ->
                when (row.syncStatus) {
                    DeviceSyncStatus.ONLINE_LAN -> StatusBadge("Online LAN", OfficinaColors.SuccessFg, OfficinaColors.SuccessBg, OfficinaColors.SuccessBorder, leadingDot = true)
                    DeviceSyncStatus.OFFLINE_LEASE -> StatusBadge("Offline (Lease locale ${row.remainingDays}g)", OfficinaColors.WarningFg, OfficinaColors.WarningBg, OfficinaColors.WarningBorder, leadingDot = true)
                    DeviceSyncStatus.REVOKED -> StatusBadge("Seat Revocato", OfficinaColors.DangerFg, OfficinaColors.DangerBg, OfficinaColors.DangerBorder, leadingDot = true)
                }
            },
            GridColumn<ConnectedDeviceLease>("lease", "Scadenza Lease Locale (SQLite)", weight = 1.2f) { row, _, _ ->
                Text(row.leaseExpiresLabel, fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = OfficinaColors.TextPrimary)
            },
            GridColumn<ConnectedDeviceLease>("actions", "Azioni", fixedWidth = 200.dp, alignment = GridAlignment.END) { row, _, _ ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Rinnova Lease",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = OfficinaColors.Primary,
                        modifier = Modifier.clickable {
                            confirmTitle = "Rinnova Lease Locale SQLite"
                            confirmBody = "Estendere il lease offline di ${row.stationId} per altri 14 giorni sulla rete LAN 192.168.10.0/24?"
                            confirmActionLabel = "Rinnova 14 Giorni"
                            confirmIsDanger = false
                            confirmCallback = {
                                scope.launch {
                                    val r = licenseUseCases.renewDeviceLease(row.stationId, 14)
                                    refreshTick++
                                    onToast(r.message)
                                }
                            }
                        },
                    )
                    Text("/", fontSize = 11.sp, color = OfficinaColors.OutlineVariant)
                    Text(
                        text = "Revoca Seat",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = OfficinaColors.DangerFg,
                        modifier = Modifier.clickable {
                            confirmTitle = "Revoca Seat Postazione"
                            confirmBody = "Attenzione: revocando il seat di ${row.stationId}, la postazione non potrà più sincronizzare part-program fino a nuova riassegnazione."
                            confirmActionLabel = "Revoca Seat"
                            confirmIsDanger = true
                            confirmCallback = {
                                scope.launch {
                                    val r = licenseUseCases.revokeDeviceSeat(row.stationId)
                                    refreshTick++
                                    onToast(r.message)
                                }
                            }
                        },
                    )
                }
            },
        )
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Top Row: 2 Side-by-Side Cards (7 cols + 5 cols)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Left Card (58%): Stato Licenza & Attivazione
            Column(
                modifier = Modifier
                    .weight(0.58f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.White)
                    .border(1.dp, OfficinaColors.OutlineVariant, RoundedCornerShape(8.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Stato Licenza & Attivazione", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = OfficinaColors.TextPrimary)
                    StatusBadge(currentCert.signatureAlgorithm, OfficinaColors.TextSecondary, OfficinaColors.SurfaceLow, OfficinaColors.OutlineVariant, monospace = true)
                }

                // Green Status Banner
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(OfficinaColors.SuccessBg)
                        .border(1.dp, OfficinaColors.SuccessBorder, RoundedCornerShape(6.dp))
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = OfficinaColors.SuccessFg, modifier = Modifier.size(18.dp))
                    Text(
                        text = "Licenza ${currentCert.status.name} • Firma Ed25519 Verificata • Scadenza: ${currentCert.expiresAtLabel} (Anti-rollback orologio OK)",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = OfficinaColors.SuccessFg,
                    )
                }

                // Tabs
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    LicenseTabButton("Attivazione Online (E-Commerce)", activeTab == "ONLINE") { activeTab = "ONLINE" }
                    LicenseTabButton("Attivazione Offline Air-Gapped (Request Code / .lic)", activeTab == "OFFLINE") { activeTab = "OFFLINE" }
                }
                HorizontalDivider(thickness = 1.dp, color = OfficinaColors.OutlineVariant)

                if (activeTab == "ONLINE") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Product Key Aziendale", fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = OfficinaColors.TextSecondary)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(36.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(OfficinaColors.SurfaceLow)
                                        .border(1.dp, OfficinaColors.OutlineVariant, RoundedCornerShape(6.dp))
                                        .padding(horizontal = 10.dp),
                                    contentAlignment = Alignment.CenterStart,
                                ) {
                                    BasicTextField(
                                        value = keyInput,
                                        onValueChange = { keyInput = it },
                                        singleLine = true,
                                        textStyle = TextStyle(
                                            fontSize = 12.sp,
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.SemiBold,
                                            color = OfficinaColors.TextPrimary,
                                        ),
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                                PrimaryButton(text = "Attiva / Aggiorna Chiave", height = 36.dp, onClick = {
                                    confirmTitle = "Attiva / Aggiorna Chiave Prodotto"
                                    confirmBody = "Verifica firma Ed25519 in corso per la chiave $keyInput. Confermare l'aggiornamento dell'entitlement locale?"
                                    confirmActionLabel = "Conferma Attivazione"
                                    confirmIsDanger = false
                                    confirmCallback = {
                                        scope.launch {
                                            val r = licenseUseCases.activateProductKey(keyInput)
                                            refreshTick++
                                            onToast(r.message)
                                        }
                                    }
                                })
                            }
                            Text(
                                text = "Solo workshop-server (Ktor) comunica in asincrono con l'e-commerce. I PC a bordo macchina lavorano 100% offline in LAN tramite Lease.",
                                fontSize = 11.sp,
                                color = OfficinaColors.TextSecondary,
                                lineHeight = 16.sp,
                            )
                        }

                        // Secondary Preview Box: Request Code + QR Pattern
                        Row(
                            modifier = Modifier
                                .width(195.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(OfficinaColors.SurfaceLow)
                                .border(1.dp, OfficinaColors.OutlineVariant, RoundedCornerShape(6.dp))
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            MiniQrBox()
                            Column {
                                Text("REQUEST CODE", fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold, color = OfficinaColors.TextSecondary)
                                Text(currentCert.requestCode, fontSize = 11.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold, color = OfficinaColors.TextPrimary)
                                Text(
                                    text = "Copia codice",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = OfficinaColors.Primary,
                                    modifier = Modifier.clickable { onToast("Request Code ${currentCert.fullRequestCode} copiato.") },
                                )
                            }
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                                Text("Request Code Macchina Server", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = OfficinaColors.TextPrimary)
                                Text(currentCert.fullRequestCode, fontSize = 12.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold, color = OfficinaColors.Primary)
                            }
                            SecondaryButton(text = "Carica File .lic", onClick = {
                                confirmTitle = "Importa File Licenza Offline (.lic)"
                                confirmBody = "Importare il certificato air-gapped firmato Ed25519 ($offlinePayload) per rinnovare la licenza locale?"
                                confirmActionLabel = "Importa .lic"
                                confirmIsDanger = false
                                confirmCallback = {
                                    scope.launch {
                                        val r = licenseUseCases.importOfflineLicense(offlinePayload)
                                        refreshTick++
                                        onToast(r.message)
                                    }
                                }
                            })
                        }
                        Text(
                            text = "Genera il file .lic firmato Ed25519 dal portale clienti offline e importalo su workshop-server.",
                            fontSize = 11.sp,
                            color = OfficinaColors.TextSecondary,
                        )
                    }
                }
            }

            // Right Card (42%): Entitlement & Moduli Lego Sbloccati
            Column(
                modifier = Modifier
                    .weight(0.42f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.White)
                    .border(1.dp, OfficinaColors.OutlineVariant, RoundedCornerShape(8.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Entitlement & Moduli Lego Sbloccati", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = OfficinaColors.TextPrimary)
                    Text(currentCert.planName, fontSize = 11.sp, fontWeight = FontWeight.Medium, color = OfficinaColors.TextSecondary)
                }

                // Progress bar
                val ratio = (currentCert.assignedMachines.toFloat() / currentCert.maxMachines.coerceAtLeast(1)).coerceIn(0f, 1f)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Macchine CNC Assegnate: ${currentCert.assignedMachines} / ${currentCert.maxMachines} (max_machines)",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = OfficinaColors.TextPrimary,
                        )
                        Text(
                            text = "${(ratio * 100).toInt()}%",
                            fontSize = 11.5.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold,
                            color = OfficinaColors.Primary,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(OfficinaColors.SurfaceContainer)
                            .border(1.dp, OfficinaColors.OutlineVariant.copy(alpha = 0.6f), RoundedCornerShape(999.dp)),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(ratio)
                                .clip(RoundedCornerShape(999.dp))
                                .background(OfficinaColors.Primary),
                        )
                    }
                }

                // 2-column grid of Module Chips
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    currentCert.modules.chunked(2).forEach { pair ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            pair.forEach { mod ->
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (mod.enabled) OfficinaColors.SuccessBg.copy(alpha = 0.7f) else OfficinaColors.SurfaceLow)
                                        .border(1.dp, if (mod.enabled) OfficinaColors.SuccessBorder else OfficinaColors.OutlineVariant, RoundedCornerShape(6.dp))
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        imageVector = if (mod.enabled) Icons.Outlined.CheckCircle else Icons.Outlined.Lock,
                                        contentDescription = null,
                                        tint = if (mod.enabled) OfficinaColors.SuccessFg else OfficinaColors.TextMuted,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Text(
                                        text = mod.displayName,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = if (mod.enabled) OfficinaColors.SuccessFg else OfficinaColors.TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        // Bottom Row: PagedDataGrid of Connected Devices & SQLite Leases
        Column(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Dispositivi Machine-Engine & License Lease in LAN", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = OfficinaColors.TextPrimary)
                    StatusBadge("SQLite Lease Sync", OfficinaColors.TextSecondary, OfficinaColors.SurfaceLow, OfficinaColors.OutlineVariant, monospace = true)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Outlined.Lan, contentDescription = null, tint = OfficinaColors.TextSecondary, modifier = Modifier.size(16.dp))
                    Text("Subnet: 192.168.10.0/24", fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = OfficinaColors.TextSecondary)
                }
            }

            PagedDataGrid(
                result = leasesResult,
                columns = leaseColumns,
                entityPluralLabel = "dispositivi",
                rowKey = { it.stationId },
                modifier = Modifier.weight(1f).fillMaxWidth(),
                selectedRowIndex = selectedRow,
                focusedColIndex = focusedCol,
                pageSizeOptions = listOf(6, 12, 25),
                onSelectionChange = { r, c -> selectedRow = r; focusedCol = c },
                onNextPage = { cursor = leasesResult.nextCursor },
                onPreviousPage = { cursor = leasesResult.previousCursor },
                onPageSizeChange = { pageSize = it; cursor = null },
            )
        }
    }

    // Confirmation AlertDialog
    confirmTitle?.let { title ->
        IndustrialAlertDialog(
            title = title,
            icon = Icons.Outlined.VerifiedUser,
            iconTint = if (confirmIsDanger) OfficinaColors.DangerFg else OfficinaColors.Primary,
            width = 440.dp,
            onDismiss = { confirmTitle = null },
            footer = {
                Spacer(Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryButton("Annulla", onClick = { confirmTitle = null })
                    if (confirmIsDanger) {
                        DangerButton(text = confirmActionLabel, onClick = {
                            confirmCallback?.invoke()
                            confirmTitle = null
                        })
                    } else {
                        PrimaryButton(text = confirmActionLabel, onClick = {
                            confirmCallback?.invoke()
                            confirmTitle = null
                        })
                    }
                }
            },
        ) {
            Text(
                text = confirmBody,
                fontSize = 12.5.sp,
                color = OfficinaColors.TextSecondary,
                lineHeight = 19.sp,
                modifier = Modifier.padding(16.dp),
            )
        }
    }
}

@Composable
private fun LicenseTabButton(label: String, selected: Boolean, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) OfficinaColors.Primary else OfficinaColors.TextSecondary,
        )
        Spacer(Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .width(120.dp)
                .height(2.dp)
                .background(if (selected) OfficinaColors.Primary else Color.Transparent),
        )
    }
}

@Composable
private fun MiniQrBox() {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(Color.White)
            .border(1.dp, OfficinaColors.OutlineVariant, RoundedCornerShape(4.dp))
            .padding(5.dp),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cell = size.width / 7f
            val pattern = listOf(
                "1110111",
                "1010101",
                "1110111",
                "0001000",
                "1011101",
                "0101010",
                "1110111",
            )
            pattern.forEachIndexed { r, row ->
                row.forEachIndexed { c, ch ->
                    if (ch == '1') {
                        drawRect(
                            color = OfficinaColors.PrimaryDark,
                            topLeft = Offset(c * cell, r * cell),
                            size = Size(cell * 0.9f, cell * 0.9f),
                        )
                    }
                }
            }
        }
    }
}
