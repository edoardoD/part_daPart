package it.officina.uigrid

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class GridAlignment {
    START,
    CENTER,
    END,
}

enum class SortDirection {
    NONE,
    ASC,
    DESC,
}

/**
 * Typed declarative column specification for industrial data grids (`PagedDataGrid` & `BatchSpreadsheetGrid`).
 */
data class GridColumn<Row>(
    val id: String,
    val title: String,
    val weight: Float = 1f,
    val fixedWidth: Dp? = null,
    val alignment: GridAlignment = GridAlignment.START,
    val sortable: Boolean = false,
    val sortKey: ((Row) -> Comparable<*>?)? = null,
    val priority: Int = 100,
    val cellContent: @Composable (row: Row, isRowSelected: Boolean, isCellFocused: Boolean) -> Unit,
)

/**
 * Open/Closed Extension Point (OCP): Lego modules register additional columns onto Kernel grids
 * without modifying Kernel screens.
 */
interface GridColumnProvider<Row> {
    val moduleId: String
    val priority: Int
    fun provideColumns(): List<GridColumn<Row>>
}

class GridColumnRegistry<Row>(
    baseColumns: List<GridColumn<Row>>,
    providers: List<GridColumnProvider<Row>> = emptyList(),
) {
    val columns: List<GridColumn<Row>> = (baseColumns + providers.sortedBy { it.priority }.flatMap { it.provideColumns() })
        .sortedBy { it.priority }
}

object GridTokens {
    val Primary = Color(0xFF0F4C81)
    val PrimaryDark = Color(0xFF00355F)
    val PrimaryContainer = Color(0xFFE6F0FA)
    val HeaderBg = Color(0xFFEEF2F6)
    val Surface = Color(0xFFFFFFFF)
    val ZebraOdd = Color(0xFFF8FAFC)
    val Border = Color(0xFFCBD5E1)
    val TextPrimary = Color(0xFF0F172A)
    val TextSecondary = Color(0xFF475569)
    val TextMuted = Color(0xFF64748B)
    val DirtyBg = Color(0xFFEFF6FF)
    val ErrorBg = Color(0xFFFEE2E2)
    val ErrorBorder = Color(0xFFB91C1C)
    val ErrorText = Color(0xFF93000A)
    val HeaderHeight = 36.dp
    val DefaultRowHeight = 38.dp
    val FooterHeight = 40.dp
}
