package it.officina.desktopui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.officina.desktopui.theme.OfficinaColors
import it.officina.kernel.api.licensing.LicenseStatus
import it.officina.kernel.api.model.RuntimeCapabilities
import it.officina.kernel.api.model.WorkspaceEnvironmentMode
import it.officina.kernel.api.model.WorkshopProfile

enum class NavSection {
    MACHINES,
    TOOLING,
    CUSTOMERS,
    LICENSING,
}

/**
 * Persistent `WorkshopAppShell` matching the Stitch mockup:
 * - Collapsible Left `NavigationRail` (196dp expanded / 64dp collapsed) with max 3 entries:
 *   `Macchine`, `Attrezzaggio`, and footer `Licenza`.
 * - Top `ContextHeaderBar` (52dp).
 * - Bottom `WorkshopStatusBar` (30dp), adapting cleanly to `RuntimeCapabilities`.
 */
@Composable
fun WorkshopAppShell(
    activeSection: NavSection,
    runtimeCapabilities: RuntimeCapabilities,
    workshopProfile: WorkshopProfile,
    licenseStatus: LicenseStatus,
    assignedMachines: Int,
    maxMachines: Int,
    activeCncTransfers: Int,
    customersModuleEnabled: Boolean,
    onSelectSection: (NavSection) -> Unit,
    onOpenBackupExport: () -> Unit,
    onOpenEnvironmentWizard: () -> Unit,
    onQuickSwitchMode: (WorkspaceEnvironmentMode) -> Unit,
    headerContent: @Composable RowScope.() -> Unit,
    mainContent: @Composable BoxScope.() -> Unit,
) {
    var railCollapsed by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(OfficinaColors.Background),
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            // Left Collapsible NavigationRail
            Column(
                modifier = Modifier
                    .width(if (railCollapsed) 64.dp else 196.dp)
                    .fillMaxHeight()
                    .background(OfficinaColors.SurfaceLow)
                    .padding(vertical = 12.dp, horizontal = 8.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    // Brand Header
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = if (railCollapsed) Arrangement.Center else Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(OfficinaColors.Primary),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.PrecisionManufacturing,
                                    contentDescription = "Part da Part",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            if (!railCollapsed) {
                                Column {
                                    Text(
                                        text = "Part da Part",
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = OfficinaColors.PrimaryDark,
                                        lineHeight = 19.sp,
                                    )
                                    Text(
                                        text = "Part-Program CNC",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = OfficinaColors.TextSecondary,
                                        lineHeight = 13.sp,
                                    )
                                }
                            }
                        }
                        if (!railCollapsed) {
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .clickable { railCollapsed = true },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.ChevronLeft,
                                    contentDescription = "Comprimi barra laterale",
                                    tint = OfficinaColors.TextSecondary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }

                    // Primary Navigation Tabs
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        NavRailItem(
                            label = "Macchine",
                            icon = Icons.Outlined.PrecisionManufacturing,
                            selected = activeSection == NavSection.MACHINES,
                            collapsed = railCollapsed,
                            onClick = { onSelectSection(NavSection.MACHINES) },
                        )
                        NavRailItem(
                            label = "Attrezzaggio",
                            icon = Icons.Outlined.Build,
                            selected = activeSection == NavSection.TOOLING,
                            collapsed = railCollapsed,
                            onClick = { onSelectSection(NavSection.TOOLING) },
                        )
                        if (customersModuleEnabled) {
                            NavRailItem(
                                label = "Clienti & Analisi",
                                icon = Icons.Outlined.Groups,
                                selected = activeSection == NavSection.CUSTOMERS,
                                collapsed = railCollapsed,
                                onClick = { onSelectSection(NavSection.CUSTOMERS) },
                            )
                        }
                    }
                }

                // Footer Tab: Licenza + expand button if collapsed
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (railCollapsed) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(32.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .clickable { railCollapsed = false },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ChevronRight,
                                contentDescription = "Espandi barra laterale",
                                tint = OfficinaColors.TextSecondary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    HorizontalDivider(thickness = 1.dp, color = OfficinaColors.OutlineVariant)
                    NavRailItem(
                        label = if (workshopProfile.activeMode == WorkspaceEnvironmentMode.DEMO_SHOWROOM) {
                            "Ambiente: Demo"
                        } else {
                            "Ambiente: Officina"
                        },
                        icon = Icons.Outlined.SwapHoriz,
                        selected = false,
                        collapsed = railCollapsed,
                        onClick = onOpenEnvironmentWizard,
                    )
                    NavRailItem(
                        label = "Backup / Esporta",
                        icon = Icons.Outlined.Backup,
                        selected = false,
                        collapsed = railCollapsed,
                        onClick = onOpenBackupExport,
                    )
                    NavRailItem(
                        label = "Licenza",
                        icon = Icons.Outlined.VerifiedUser,
                        selected = activeSection == NavSection.LICENSING,
                        collapsed = railCollapsed,
                        trailingBadge = if (!railCollapsed) "$assignedMachines/$maxMachines" else null,
                        onClick = { onSelectSection(NavSection.LICENSING) },
                    )
                }
            }

            VerticalDivider(thickness = 1.dp, color = OfficinaColors.OutlineVariant)

            // Right Content Area
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            ) {
                // Top ContextHeaderBar (52dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .background(OfficinaColors.Surface)
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    content = headerContent,
                )
                HorizontalDivider(thickness = 1.dp, color = OfficinaColors.OutlineVariant)

                // Main Content Canvas
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(OfficinaColors.Background),
                    content = mainContent,
                )
            }
        }

        // Bottom WorkshopStatusBar (30dp)
        HorizontalDivider(thickness = 1.dp, color = OfficinaColors.OutlineVariant)
        val isDemo = workshopProfile.activeMode == WorkspaceEnvironmentMode.DEMO_SHOWROOM
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(30.dp)
                .background(if (isDemo) OfficinaColors.WarningBg else OfficinaColors.SurfaceContainer)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (isDemo) OfficinaColors.WarningFg else OfficinaColors.SuccessFg),
                )
                val statusLabel = when {
                    isDemo -> "SHOWROOM DEMO (Archivio Dimostrativo Isolato)"
                    runtimeCapabilities == RuntimeCapabilities.STANDALONE_LOCAL -> {
                        val name = workshopProfile.companyName.ifBlank { "Officina Reale" }
                        "$name • SQLite & Vault CAS Locale"
                    }
                    else -> "LAN Connessa • Sync attivo"
                }
                Text(
                    text = statusLabel,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isDemo) OfficinaColors.WarningFg else OfficinaColors.SuccessFg,
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color.White.copy(alpha = 0.85f))
                        .border(1.dp, if (isDemo) OfficinaColors.WarningBorder else OfficinaColors.OutlineVariant, RoundedCornerShape(4.dp))
                        .clickable {
                            val target = if (isDemo) {
                                WorkspaceEnvironmentMode.PRODUCTION_WORKSPACE
                            } else {
                                WorkspaceEnvironmentMode.DEMO_SHOWROOM
                            }
                            onQuickSwitchMode(target)
                        }
                        .padding(horizontal = 7.dp, vertical = 1.dp),
                ) {
                    Text(
                        text = if (isDemo) "Passa a Officina Reale →" else "Apri Showroom Demo",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isDemo) OfficinaColors.WarningFg else OfficinaColors.Primary,
                    )
                }
            }

            Text(
                text = "Coda CNC: $activeCncTransfers ${if (activeCncTransfers == 1) "trasferimento attivo" else "trasferimenti attivi"}",
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                color = OfficinaColors.TextPrimary,
            )

            val licenseHealthy = licenseStatus == LicenseStatus.ACTIVE || licenseStatus == LicenseStatus.TRIAL
            val licenseColor = when (licenseStatus) {
                LicenseStatus.ACTIVE, LicenseStatus.TRIAL -> OfficinaColors.PrimaryDark
                LicenseStatus.GRACE_PERIOD -> OfficinaColors.WarningFg
                LicenseStatus.EXPIRED, LicenseStatus.TAMPERED, LicenseStatus.UNLICENSED -> OfficinaColors.DangerFg
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(OfficinaColors.Surface)
                    .border(1.dp, if (licenseHealthy) OfficinaColors.OutlineVariant else licenseColor, RoundedCornerShape(4.dp))
                    .clickable { onSelectSection(NavSection.LICENSING) }
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Text(
                    text = "Licenza ${licenseStatus.name}: $assignedMachines/$maxMachines Macchine",
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    color = licenseColor,
                )
            }
        }
    }
}

@Composable
private fun NavRailItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    collapsed: Boolean,
    trailingBadge: String? = null,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(36.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(if (selected) OfficinaColors.PrimaryContainer else Color.Transparent)
            .drawBehind {
                if (selected) {
                    drawRect(
                        color = OfficinaColors.Primary,
                        topLeft = Offset.Zero,
                        size = Size(3.dp.toPx(), size.height),
                    )
                }
            }
            .clickable(onClick = onClick)
            .padding(horizontal = if (collapsed) 0.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (collapsed) Arrangement.Center else Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected) OfficinaColors.Primary else OfficinaColors.TextSecondary,
                modifier = Modifier.size(18.dp),
            )
            if (!collapsed) {
                Text(
                    text = label,
                    fontSize = 13.5.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (selected) OfficinaColors.Primary else OfficinaColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (trailingBadge != null) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(OfficinaColors.SuccessBg)
                    .padding(horizontal = 6.dp, vertical = 1.dp),
            ) {
                Text(
                    text = trailingBadge,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    color = OfficinaColors.SuccessFg,
                )
            }
        }
    }
}
