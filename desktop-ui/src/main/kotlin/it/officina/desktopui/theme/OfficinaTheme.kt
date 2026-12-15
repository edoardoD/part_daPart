package it.officina.desktopui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import kotlinx.coroutines.delay
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/**
 * Exact Design Tokens from `DESIGN.md` and Google Stitch `design_system.md`
 * (Industrial Precision Daylight).
 */
object OfficinaColors {
    val Primary = Color(0xFF0F4C81)
    val PrimaryDark = Color(0xFF00355F)
    val PrimaryHover = Color(0xFF0B3963)
    val OnPrimary = Color(0xFFFFFFFF)
    val PrimaryContainer = Color(0xFFE6F0FA)
    val PrimaryFixed = Color(0xFFD2E4FF)
    val OnPrimaryFixed = Color(0xFF001C37)

    val Secondary = Color(0xFF515F74)
    val SecondaryDark = Color(0xFF334155)
    val SecondaryContainer = Color(0xFFD5E3FD)
    val OnSecondaryFixed = Color(0xFF0D1C2F)

    val Background = Color(0xFFF4F6F8)
    val Surface = Color(0xFFFFFFFF)
    val SurfaceSubtle = Color(0xFFF8FAFC)
    val SurfaceLow = Color(0xFFF2F4F6)
    val SurfaceContainer = Color(0xFFECEEF0)
    val SurfaceHeader = Color(0xFFEEF2F6)
    val SurfaceHigh = Color(0xFFE6E8EA)

    val Border = Color(0xFFCBD5E1)
    val OutlineVariant = Color(0xFFC2C7D1)
    val BorderStrong = Color(0xFF94A3B8)

    val TextPrimary = Color(0xFF0F172A)
    val TextSecondary = Color(0xFF475569)
    val TextMuted = Color(0xFF64748B)

    // Semantic Status Tokens
    val SuccessFg = Color(0xFF15803D)
    val SuccessBg = Color(0xFFDCFCE7)
    val SuccessBorder = Color(0xFF86EFAC)

    val InfoFg = Color(0xFF0369A1)
    val InfoBg = Color(0xFFE0F2FE)
    val InfoBorder = Color(0xFF7DD3FC)

    val WarningFg = Color(0xFFB45309)
    val WarningBg = Color(0xFFFEF3C7)
    val WarningBorder = Color(0xFFFCD34D)

    val DangerFg = Color(0xFFB91C1C)
    val DangerBg = Color(0xFFFEE2E2)
    val DangerBorder = Color(0xFFFCA5A5)
}

private val LightColorScheme = lightColorScheme(
    primary = OfficinaColors.Primary,
    onPrimary = OfficinaColors.OnPrimary,
    primaryContainer = OfficinaColors.PrimaryContainer,
    onPrimaryContainer = OfficinaColors.PrimaryDark,
    secondary = OfficinaColors.Secondary,
    onSecondary = Color.White,
    background = OfficinaColors.Background,
    onBackground = OfficinaColors.TextPrimary,
    surface = OfficinaColors.Surface,
    onSurface = OfficinaColors.TextPrimary,
    outline = OfficinaColors.Border,
    error = OfficinaColors.DangerFg,
)

@Composable
fun OfficinaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LightColorScheme,
        content = content,
    )
}

@Composable
fun StatusBadge(
    text: String,
    fg: Color,
    bg: Color,
    border: Color,
    modifier: Modifier = Modifier,
    monospace: Boolean = false,
    leadingDot: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(4.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 7.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (leadingDot) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(fg),
            )
        }
        Text(
            text = text,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = if (monospace) FontFamily.Monospace else FontFamily.SansSerif,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    height: Dp = 34.dp,
    enabled: Boolean = true,
) {
    Row(
        modifier = modifier
            .height(height)
            .clip(RoundedCornerShape(6.dp))
            .background(if (enabled) OfficinaColors.Primary else OfficinaColors.Primary.copy(alpha = 0.45f))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
        }
        Text(
            text = text,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
            maxLines = 1,
        )
    }
}

@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    height: Dp = 34.dp,
    darkFilled: Boolean = false,
    enabled: Boolean = true,
) {
    val bg = when {
        !enabled -> OfficinaColors.SurfaceContainer
        darkFilled -> OfficinaColors.Secondary
        else -> OfficinaColors.Surface
    }
    val fg = when {
        !enabled -> OfficinaColors.TextMuted
        darkFilled -> Color.White
        else -> OfficinaColors.TextPrimary
    }
    Row(
        modifier = modifier
            .height(height)
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .then(
                if (!darkFilled) Modifier.border(1.dp, OfficinaColors.Border, RoundedCornerShape(6.dp))
                else Modifier,
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(16.dp))
        }
        Text(
            text = text,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = fg,
            maxLines = 1,
        )
    }
}

@Composable
fun PageHistoryButtons(
    canGoBack: Boolean,
    canGoForward: Boolean,
    onBack: () -> Unit,
    onForward: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(OfficinaColors.Surface)
            .border(1.dp, OfficinaColors.OutlineVariant, RoundedCornerShape(6.dp)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(width = 36.dp, height = 32.dp)
                .background(if (canGoBack) OfficinaColors.Surface else OfficinaColors.SurfaceLow)
                .clickable(enabled = canGoBack, onClick = onBack),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Outlined.ChevronLeft,
                contentDescription = "Pagina precedente",
                tint = if (canGoBack) OfficinaColors.PrimaryDark else OfficinaColors.TextMuted.copy(alpha = 0.45f),
                modifier = Modifier.size(20.dp),
            )
        }
        Box(
            modifier = Modifier
                .width(1.dp)
                .height(32.dp)
                .background(OfficinaColors.OutlineVariant),
        )
        Box(
            modifier = Modifier
                .size(width = 36.dp, height = 32.dp)
                .background(if (canGoForward) OfficinaColors.Surface else OfficinaColors.SurfaceLow)
                .clickable(enabled = canGoForward, onClick = onForward),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Outlined.ChevronRight,
                contentDescription = "Pagina successiva",
                tint = if (canGoForward) OfficinaColors.PrimaryDark else OfficinaColors.TextMuted.copy(alpha = 0.45f),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
fun CopyCodeCell(
    code: String,
    onCopied: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val clipboard = LocalClipboardManager.current
    var copiedRecently by remember(code) { mutableStateOf(false) }

    LaunchedEffect(copiedRecently) {
        if (copiedRecently) {
            delay(1500)
            copiedRecently = false
        }
    }

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = code,
            fontSize = 11.5.sp,
            fontFamily = FontFamily.Monospace,
            color = OfficinaColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(if (copiedRecently) OfficinaColors.SuccessBg else OfficinaColors.SurfaceLow)
                .border(
                    width = 1.dp,
                    color = if (copiedRecently) OfficinaColors.SuccessBorder else OfficinaColors.OutlineVariant.copy(alpha = 0.7f),
                    shape = RoundedCornerShape(4.dp),
                )
                .clickable {
                    clipboard.setText(AnnotatedString(code))
                    copiedRecently = true
                    onCopied(code)
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (copiedRecently) Icons.Outlined.Check else Icons.Outlined.ContentCopy,
                contentDescription = "Copia codice $code",
                tint = if (copiedRecently) OfficinaColors.SuccessFg else OfficinaColors.TextSecondary,
                modifier = Modifier.size(13.dp),
            )
        }
    }
}

@Composable
fun DangerButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 34.dp,
) {
    Row(
        modifier = modifier
            .height(height)
            .clip(RoundedCornerShape(6.dp))
            .background(OfficinaColors.DangerFg)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Text(text = text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
    }
}

@Composable
fun FilterChipButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accentBg: Color? = null,
    accentFg: Color? = null,
    accentBorder: Color? = null,
) {
    val bg = when {
        selected -> OfficinaColors.Primary
        accentBg != null -> accentBg
        else -> OfficinaColors.SurfaceLow
    }
    val fg = when {
        selected -> Color.White
        accentFg != null -> accentFg
        else -> OfficinaColors.TextSecondary
    }
    val borderColor = when {
        selected -> OfficinaColors.Primary
        accentBorder != null -> accentBorder
        else -> OfficinaColors.OutlineVariant
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(bg)
            .border(1.dp, borderColor, RoundedCornerShape(4.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = fg,
            maxLines = 1,
        )
    }
}

/**
 * Centered `role="alertdialog"` modal matching Stitch mockup overlays (`rounded-xl`, `shadow-2xl`,
 * header `bg-surface-container-low`, crisp `1px` borders).
 */
@Composable
fun IndustrialAlertDialog(
    title: String,
    onDismiss: () -> Unit,
    icon: ImageVector? = null,
    iconTint: Color = OfficinaColors.Primary,
    headerBadge: (@Composable () -> Unit)? = null,
    width: Dp = 560.dp,
    footer: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .widthIn(min = 380.dp, max = width)
                .shadow(16.dp, RoundedCornerShape(10.dp))
                .clip(RoundedCornerShape(10.dp))
                .background(OfficinaColors.Surface)
                .border(1.dp, OfficinaColors.OutlineVariant, RoundedCornerShape(10.dp)),
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(OfficinaColors.SurfaceLow)
                    .padding(horizontal = 16.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (icon != null) {
                        Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
                    }
                    Text(
                        text = title,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = OfficinaColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (headerBadge != null) {
                        headerBadge()
                    }
                }
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Chiudi",
                        tint = OfficinaColors.TextSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            HorizontalDivider(thickness = 1.dp, color = OfficinaColors.OutlineVariant)

            // Body
            Column(modifier = Modifier.fillMaxWidth(), content = content)

            // Footer
            if (footer != null) {
                HorizontalDivider(thickness = 1.dp, color = OfficinaColors.OutlineVariant)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(OfficinaColors.SurfaceLow)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    content = footer,
                )
            }
        }
    }
}
