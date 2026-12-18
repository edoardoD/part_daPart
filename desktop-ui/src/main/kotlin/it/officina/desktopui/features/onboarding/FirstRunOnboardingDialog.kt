package it.officina.desktopui.features.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.officina.desktopui.features.machines.FormField
import it.officina.desktopui.theme.*
import it.officina.kernel.api.model.*
import it.officina.kernel.api.ports.input.CncDiscoveryUseCase
import it.officina.kernel.api.ports.input.DirectoryPickerUseCase
import it.officina.kernel.api.ports.input.MachineUseCases
import it.officina.kernel.api.ports.input.WorkspaceEnvironmentUseCases
import kotlinx.coroutines.launch

private enum class OnboardingStep {
    CHOOSE_MODE,
    FIRST_MACHINE,
}

@Composable
fun FirstRunOnboardingDialog(
    profile: WorkshopProfile,
    workspaceUseCases: WorkspaceEnvironmentUseCases,
    machineUseCases: MachineUseCases,
    cncDiscoveryUseCase: CncDiscoveryUseCase,
    directoryPickerUseCase: DirectoryPickerUseCase,
    canDismiss: Boolean,
    onDismiss: () -> Unit,
    onCompleted: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var step by remember { mutableStateOf(OnboardingStep.CHOOSE_MODE) }
    var selectedMode by remember {
        mutableStateOf(
            if (profile.onboardingCompleted) profile.activeMode else WorkspaceEnvironmentMode.PRODUCTION_WORKSPACE,
        )
    }
    var companyName by remember {
        mutableStateOf(profile.companyName.ifBlank { "Officina Meccanica " })
    }
    var busy by remember { mutableStateOf(false) }

    // Step 2: Optional First CNC Machine registration
    var machineId by remember { mutableStateOf("CNC-01") }
    var machineModel by remember { mutableStateOf("Centro di Lavoro CNC") }
    var hourlyCost by remember { mutableStateOf("85,00") }
    var protocol by remember { mutableStateOf(MachineProtocol.ETHERNET_FTP) }
    var endpointPath by remember { mutableStateOf("") }
    var protocolDropdown by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<CncConnectionTestResult?>(null) }
    var testingConnection by remember { mutableStateOf(false) }
    var discoveredDevices by remember { mutableStateOf<List<DiscoveredCncDevice>>(emptyList()) }
    var scanningDevices by remember { mutableStateOf(false) }

    IndustrialAlertDialog(
        title = if (step == OnboardingStep.CHOOSE_MODE) {
            "Benvenuto in Officina CNC Platform — Configurazione Rapida"
        } else {
            "Passo 2 di 2 (Opzionale) — Collega la Tua Prima Macchina CNC"
        },
        icon = Icons.Outlined.PrecisionManufacturing,
        width = 680.dp,
        onDismiss = { if (canDismiss && !busy) onDismiss() },
        footer = {
            if (step == OnboardingStep.FIRST_MACHINE) {
                SecondaryButton(
                    text = "← Indietro",
                    enabled = !busy,
                    onClick = { step = OnboardingStep.CHOOSE_MODE },
                )
            } else if (profile.activeMode == WorkspaceEnvironmentMode.DEMO_SHOWROOM && profile.onboardingCompleted) {
                DangerButton(
                    text = "Ripristina Dati Demo",
                    onClick = {
                        if (busy) return@DangerButton
                        busy = true
                        scope.launch {
                            workspaceUseCases.resetDemoShowroom()
                            busy = false
                            onCompleted("Showroom Demo ripristinata allo stato iniziale (i dati dell'officina reale non sono stati toccati).")
                        }
                    },
                )
            }
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (canDismiss) {
                    SecondaryButton("Chiudi", enabled = !busy, onClick = onDismiss)
                }
                when (step) {
                    OnboardingStep.CHOOSE_MODE -> {
                        if (selectedMode == WorkspaceEnvironmentMode.DEMO_SHOWROOM) {
                            PrimaryButton(
                                text = "Apri Showroom Demo Precaricata",
                                icon = Icons.Outlined.PlayArrow,
                                enabled = !busy,
                                onClick = {
                                    busy = true
                                    scope.launch {
                                        workspaceUseCases.completeOnboarding(
                                            companyName = companyName.ifBlank { "Officina Demo Showroom" },
                                            targetMode = WorkspaceEnvironmentMode.DEMO_SHOWROOM,
                                        )
                                        busy = false
                                        onCompleted("Showroom Demo attiva (12 macchine, foto, esplosi e moduli Lego pronti).")
                                    }
                                },
                            )
                        } else {
                            PrimaryButton(
                                text = if (profile.onboardingCompleted) "Attiva Archivio Officina Reale" else "Continua con la Tua Officina →",
                                icon = Icons.AutoMirrored.Outlined.ArrowForward,
                                enabled = !busy && companyName.trim().isNotEmpty(),
                                onClick = {
                                    busy = true
                                    scope.launch {
                                        workspaceUseCases.completeOnboarding(
                                            companyName = companyName.trim(),
                                            targetMode = WorkspaceEnvironmentMode.PRODUCTION_WORKSPACE,
                                        )
                                        busy = false
                                        if (profile.onboardingCompleted) {
                                            onCompleted("Archivio Officina Reale attivo (${companyName.trim()}).")
                                        } else {
                                            step = OnboardingStep.FIRST_MACHINE
                                        }
                                    }
                                },
                            )
                        }
                    }

                    OnboardingStep.FIRST_MACHINE -> {
                        SecondaryButton(
                            text = "Salta, aggiungo dopo",
                            enabled = !busy,
                            onClick = {
                                onCompleted("Officina '${companyName.trim()}' pronta! Trial 30 giorni attiva.")
                            },
                        )
                        PrimaryButton(
                            text = "Registra Macchina ed Entra",
                            icon = Icons.Outlined.Check,
                            enabled = !busy && machineId.isNotBlank() && machineModel.isNotBlank(),
                            onClick = {
                                busy = true
                                scope.launch {
                                    val costVal = hourlyCost.replace(",", ".").toDoubleOrNull()?.coerceAtLeast(0.0) ?: 85.0
                                    runCatching {
                                        machineUseCases.registerMachine(
                                            id = MachineId(machineId.trim().uppercase()),
                                            manufacturerAndModel = machineModel.trim(),
                                            protocol = protocol,
                                            hourlyCost = HourlyCost(costVal),
                                            endpointPath = endpointPath.trim(),
                                        )
                                    }.onSuccess { created ->
                                        busy = false
                                        onCompleted("Officina pronta! Macchina ${created.id.value} registrata con successo.")
                                    }.onFailure { err ->
                                        busy = false
                                        onCompleted("Officina pronta (avviso registrazione macchina: ${err.message}).")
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
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 500.dp)
                .verticalScroll(rememberScrollState())
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (step == OnboardingStep.CHOOSE_MODE) {
                Text(
                    text = "Scegli come iniziare. L'ambiente della tua Officina e lo Showroom Demo usano due database completamente separati: puoi passare dall'uno all'altro in qualsiasi momento senza perdere alcun dato.",
                    fontSize = 12.5.sp,
                    color = OfficinaColors.TextSecondary,
                    lineHeight = 18.sp,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ModeSelectionCard(
                        modifier = Modifier.weight(1f),
                        selected = selectedMode == WorkspaceEnvironmentMode.PRODUCTION_WORKSPACE,
                        badge = "CONSIGLIATO PER L'OFFICINA",
                        badgeColor = OfficinaColors.SuccessFg,
                        badgeBg = OfficinaColors.SuccessBg,
                        title = "La Tua Officina (Archivio Reale)",
                        subtitle = "Database pulito dedicato ai tuoi programmi CNC, foto di staffaggio, schede PDF e attrezzaggio. Include Trial gratuita 30 giorni e upgrade licenza senza perdita dati.",
                        onClick = { selectedMode = WorkspaceEnvironmentMode.PRODUCTION_WORKSPACE },
                    )
                    ModeSelectionCard(
                        modifier = Modifier.weight(1f),
                        selected = selectedMode == WorkspaceEnvironmentMode.DEMO_SHOWROOM,
                        badge = "PRESENTAZIONE & TEST",
                        badgeColor = OfficinaColors.WarningFg,
                        badgeBg = OfficinaColors.WarningBg,
                        title = "Showroom Demo Precaricata",
                        subtitle = "Esplora subito 12 macchine utensili, cicli OP10–OP30, foto reali, tavole esplose ricambi e simulazione piani licenza Lego.",
                        onClick = { selectedMode = WorkspaceEnvironmentMode.DEMO_SHOWROOM },
                    )
                }

                if (selectedMode == WorkspaceEnvironmentMode.PRODUCTION_WORKSPACE) {
                    HorizontalDivider(thickness = 1.dp, color = OfficinaColors.OutlineVariant)
                    FormField(
                        label = "Ragione Sociale / Nome Officina (stampato anche sulle Schede PDF di Piazzamento)",
                        value = companyName,
                        onValueChange = { companyName = it },
                        modifier = Modifier.fillMaxWidth(),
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
                    Icon(Icons.Outlined.Shield, contentDescription = null, tint = OfficinaColors.Primary, modifier = Modifier.size(16.dp))
                    Column {
                        Text(
                            text = "Cartella Dati Locale Sicura (100% Offline-First, zero cloud obbligatorio)",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = OfficinaColors.TextPrimary,
                        )
                        if (profile.workspacePathLabel.isNotBlank()) {
                            Text(
                                text = profile.workspacePathLabel,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = OfficinaColors.TextSecondary,
                            )
                        }
                    }
                }
            } else {
                Text(
                    text = "Inserisci la prima macchina utensile (oppure premi 'Salta' per configurarla più tardi). Per una cartella condivisa col CNC (Watchfolder/SMB) puoi selezionarla direttamente col tasto Sfoglia.",
                    fontSize = 12.sp,
                    color = OfficinaColors.TextSecondary,
                    lineHeight = 18.sp,
                )

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FormField("Matricola (es. CNC-01)", machineId, { machineId = it }, Modifier.weight(1f), monospace = true)
                    FormField("Costo Orario (€/h)", hourlyCost, { hourlyCost = it }, Modifier.weight(1f), monospace = true)
                }
                FormField("Costruttore & Controllo (es. Mazak / Fanuc 31i / Heidenhain)", machineModel, { machineModel = it }, Modifier.fillMaxWidth())

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Bottom) {
                    Column(modifier = Modifier.weight(0.9f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Modalità Collegamento", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = OfficinaColors.TextSecondary)
                        Box {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(36.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(OfficinaColors.Surface)
                                    .border(1.dp, OfficinaColors.OutlineVariant, RoundedCornerShape(6.dp))
                                    .clickable { protocolDropdown = true }
                                    .padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(protocol.displayName, fontSize = 12.sp, color = OfficinaColors.TextPrimary)
                                Icon(Icons.Outlined.ExpandMore, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                            DropdownMenu(expanded = protocolDropdown, onDismissRequest = { protocolDropdown = false }) {
                                MachineProtocol.entries.forEach { p ->
                                    DropdownMenuItem(
                                        text = { Text(p.displayName, fontSize = 12.sp) },
                                        onClick = {
                                            protocol = p
                                            testResult = null
                                            protocolDropdown = false
                                        },
                                    )
                                }
                            }
                        }
                    }

                    FormField(
                        label = "Cartella Watchfolder / URL FTP / IP:Porta / COM",
                        value = endpointPath,
                        onValueChange = {
                            endpointPath = it
                            testResult = null
                        },
                        modifier = Modifier.weight(1.4f),
                        monospace = true,
                    )

                    if (protocol == MachineProtocol.ETHERNET_FTP) {
                        SecondaryButton(
                            text = "Sfoglia",
                            icon = Icons.Outlined.FolderOpen,
                            height = 36.dp,
                            onClick = {
                                scope.launch {
                                    directoryPickerUseCase.pickDirectory("Seleziona Cartella Watchfolder CNC")?.let {
                                        endpointPath = it
                                        testResult = null
                                    }
                                }
                            },
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    SecondaryButton(
                        text = if (scanningDevices) "Scansione..." else "Rileva Automaticamente in Rete / USB",
                        icon = Icons.Outlined.Search,
                        height = 32.dp,
                        enabled = !scanningDevices,
                        onClick = {
                            scanningDevices = true
                            scope.launch {
                                discoveredDevices = runCatching { cncDiscoveryUseCase.scanAvailableDevices().devices }.getOrDefault(emptyList())
                                scanningDevices = false
                            }
                        },
                    )
                    SecondaryButton(
                        text = if (testingConnection) "Verifica..." else "Testa Connessione",
                        icon = Icons.Outlined.Cable,
                        height = 32.dp,
                        enabled = !testingConnection && endpointPath.isNotBlank(),
                        onClick = {
                            testingConnection = true
                            scope.launch {
                                testResult = cncDiscoveryUseCase.testConnection(protocol, endpointPath)
                                testingConnection = false
                            }
                        },
                    )
                }

                if (discoveredDevices.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(OfficinaColors.SurfaceLow)
                            .border(1.dp, OfficinaColors.OutlineVariant, RoundedCornerShape(6.dp))
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text("Dispositivi rilevati (clicca per usare):", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = OfficinaColors.TextSecondary)
                        discoveredDevices.take(4).forEach { dev ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(4.dp))
                                    .clickable {
                                        protocol = dev.suggestedProtocol
                                        endpointPath = dev.suggestedEndpointPath
                                        testResult = null
                                    }
                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(dev.displayName, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = OfficinaColors.Primary)
                                Text(dev.suggestedEndpointPath, fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = OfficinaColors.TextSecondary)
                            }
                        }
                    }
                }

                testResult?.let { res ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (res.reachable) OfficinaColors.SuccessBg else OfficinaColors.WarningBg)
                            .border(1.dp, if (res.reachable) OfficinaColors.SuccessBorder else OfficinaColors.WarningBorder, RoundedCornerShape(6.dp))
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = if (res.reachable) Icons.Outlined.CheckCircle else Icons.Outlined.WarningAmber,
                            contentDescription = null,
                            tint = if (res.reachable) OfficinaColors.SuccessFg else OfficinaColors.WarningFg,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = res.diagnosticMessage,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (res.reachable) OfficinaColors.SuccessFg else OfficinaColors.WarningFg,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ModeSelectionCard(
    modifier: Modifier,
    selected: Boolean,
    badge: String,
    badgeColor: Color,
    badgeBg: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) OfficinaColors.Primary.copy(alpha = 0.05f) else Color.White)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) OfficinaColors.Primary else OfficinaColors.OutlineVariant,
                shape = RoundedCornerShape(8.dp),
            )
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(badgeBg)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text(badge, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, color = badgeColor)
            }
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .clip(CircleShape)
                    .border(2.dp, if (selected) OfficinaColors.Primary else OfficinaColors.OutlineVariant, CircleShape)
                    .background(if (selected) OfficinaColors.Primary else Color.Transparent),
            )
        }
        Text(title, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = OfficinaColors.TextPrimary)
        Text(subtitle, fontSize = 11.5.sp, color = OfficinaColors.TextSecondary, lineHeight = 16.5.sp)
    }
}
