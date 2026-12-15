package it.officina.uigrid

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Error
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * One-click editable inline cell for `BatchSpreadsheetGrid` (`Domain <-> Draft`).
 * Displays dirty corner indicator (#0F4C81 triangle) and validation error styling (#FEE2E2 / #B91C1C).
 */
@Composable
fun OneClickEditableTextCell(
    value: String,
    isDirty: Boolean,
    errorMessage: String?,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    monospace: Boolean = true,
) {
    val bg = when {
        errorMessage != null -> GridTokens.ErrorBg
        isDirty -> GridTokens.DirtyBg
        else -> Color.Transparent
    }

    Row(
        modifier = modifier
            .fillMaxSize()
            .background(bg)
            .then(
                if (errorMessage != null) Modifier.border(1.dp, GridTokens.ErrorBorder) else Modifier,
            )
            .drawBehind {
                if (isDirty && errorMessage == null) {
                    val triSize = 7.dp.toPx()
                    val path = Path().apply {
                        moveTo(size.width - triSize, 0f)
                        lineTo(size.width, 0f)
                        lineTo(size.width, triSize)
                        close()
                    }
                    drawPath(path, GridTokens.Primary)
                }
            }
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(
                fontSize = 12.sp,
                fontFamily = if (monospace) FontFamily.Monospace else FontFamily.SansSerif,
                fontWeight = if (isDirty || errorMessage != null) FontWeight.SemiBold else FontWeight.Normal,
                color = when {
                    errorMessage != null -> GridTokens.ErrorText
                    isDirty -> GridTokens.Primary
                    else -> GridTokens.TextPrimary
                },
            ),
            modifier = Modifier.weight(1f),
        )
        if (errorMessage != null) {
            Icon(
                imageVector = Icons.Outlined.Error,
                contentDescription = errorMessage,
                tint = GridTokens.ErrorBorder,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
fun <T> OneClickDropdownCell(
    selectedLabel: String,
    options: List<Pair<T, String>>,
    isDirty: Boolean,
    badgeBg: Color,
    badgeTextColor: Color,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(if (isDirty) GridTokens.DirtyBg else Color.Transparent)
            .drawBehind {
                if (isDirty) {
                    val triSize = 7.dp.toPx()
                    val path = Path().apply {
                        moveTo(size.width - triSize, 0f)
                        lineTo(size.width, 0f)
                        lineTo(size.width, triSize)
                        close()
                    }
                    drawPath(path, GridTokens.Primary)
                }
            }
            .padding(vertical = 4.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(4.dp))
                .background(if (isDirty) Color.White else badgeBg)
                .then(
                    if (isDirty) Modifier.border(1.dp, GridTokens.Primary.copy(alpha = 0.4f), RoundedCornerShape(4.dp))
                    else Modifier,
                )
                .clickable { expanded = true }
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = selectedLabel,
                fontSize = 11.sp,
                fontWeight = if (isDirty) FontWeight.SemiBold else FontWeight.Medium,
                color = if (isDirty) GridTokens.Primary else badgeTextColor,
            )
            Icon(
                imageVector = Icons.Outlined.ExpandMore,
                contentDescription = null,
                tint = if (isDirty) GridTokens.Primary else badgeTextColor,
                modifier = Modifier.size(14.dp),
            )
        }

        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { (value, label) ->
                DropdownMenuItem(
                    text = { Text(label, fontSize = 12.sp) },
                    onClick = {
                        expanded = false
                        onSelect(value)
                    },
                )
            }
        }
    }
}

/**
 * Sticky Draft Action Bar shown at the bottom of `BatchSpreadsheetGrid` when edits or errors exist.
 */
@Composable
fun BatchDraftActionBar(
    dirtyCount: Int,
    errorCount: Int,
    firstErrorSummary: String?,
    onDiscard: () -> Unit,
    onValidateAndSave: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(Color.White)
            .border(1.dp, GridTokens.Border, RoundedCornerShape(8.dp))
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.Warning,
                contentDescription = null,
                tint = if (errorCount > 0) GridTokens.ErrorBorder else GridTokens.Primary,
                modifier = Modifier.size(18.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "$dirtyCount modifiche in bozza non salvate",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = GridTokens.TextPrimary,
                )
                if (errorCount > 0 && firstErrorSummary != null) {
                    Text(
                        text = "• $errorCount errore di validazione ($firstErrorSummary)",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = GridTokens.ErrorBorder,
                    )
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                modifier = Modifier
                    .height(34.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.White)
                    .border(1.dp, GridTokens.Border, RoundedCornerShape(6.dp))
                    .clickable(onClick = onDiscard)
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("Annulla Bozza", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = GridTokens.TextPrimary)
            }
            Box(
                modifier = Modifier
                    .height(34.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (errorCount == 0) GridTokens.Primary else GridTokens.Primary.copy(alpha = 0.5f))
                    .clickable(enabled = errorCount == 0, onClick = onValidateAndSave)
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CheckCircle,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp),
                    )
                    Text("Valida & Salva Distinta", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                }
            }
        }
    }
}
