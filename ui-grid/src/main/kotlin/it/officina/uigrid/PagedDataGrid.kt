package it.officina.uigrid

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.key.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.officina.kernel.api.model.PagedResult
import kotlinx.collections.immutable.toImmutableList
import ua.wwind.table.ExperimentalTableApi
import ua.wwind.table.Table
import ua.wwind.table.config.SelectionMode
import ua.wwind.table.config.TableDefaults
import ua.wwind.table.config.TableDimensions
import ua.wwind.table.config.TableSettings
import ua.wwind.table.data.SortOrder
import ua.wwind.table.state.rememberTableState
import ua.wwind.table.tableColumns

/**
 * Industrial cursor-paginated data grid (`:ui-grid`) backed by `ua.wwind.table-kmp:table-core`.
 *
 * Provides out-of-the-box:
 * - Resizable columns (drag header dividers) & column reordering
 * - Synchronized horizontal & vertical scrolling with sticky headers
 * - Clean Material 3 Industrial Precision Daylight styling (no cluttered cell outlines)
 * - Header click sorting, single-click row selection, double-click & Enter row activation
 * - Cursor pagination footer (zero full-load in RAM)
 */
@OptIn(ExperimentalTableApi::class)
@Composable
fun <Row : Any> PagedDataGrid(
    result: PagedResult<Row>,
    columns: List<GridColumn<Row>>,
    entityPluralLabel: String,
    rowKey: (Row) -> Any,
    modifier: Modifier = Modifier,
    rowHeight: Dp = GridTokens.DefaultRowHeight,
    selectedRowIndex: Int = 0,
    focusedColIndex: Int = 0,
    sortField: String? = null,
    sortAscending: Boolean = true,
    pageSizeOptions: List<Int> = listOf(25, 50, 100),
    showPaginationFooter: Boolean = true,
    onSelectionChange: (rowIndex: Int, colIndex: Int) -> Unit = { _, _ -> },
    onRowActivate: (Row) -> Unit = {},
    onSortChange: (columnId: String) -> Unit = {},
    onNextPage: () -> Unit = {},
    onPreviousPage: () -> Unit = {},
    onPageSizeChange: (Int) -> Unit = {},
) {
    val columnIds = remember(columns) { columns.map { it.id }.toImmutableList() }
    val tableState = rememberTableState(
        columns = columnIds,
        settings = TableSettings(
            isDragEnabled = false,
            stripedRows = true,
            selectionMode = SelectionMode.Single,
            showFastFilters = false,
            showActiveFiltersHeader = false,
            enableDragToScroll = false,
        ),
        dimensions = TableDimensions(
            defaultColumnWidth = 160.dp,
            rowHeight = rowHeight,
            headerHeight = GridTokens.HeaderHeight,
            dividerThickness = 1.dp,
        ),
    )

    // Sync active sort from tableState into sorted rows for the current cursor page
    val activeSort = tableState.sort
    val displayedRows = remember(result.items, activeSort, columns) {
        val sortCol = activeSort?.let { s -> columns.firstOrNull { it.id == s.column } }
        val keyFn = sortCol?.sortKey
        if (activeSort == null || keyFn == null) {
            result.items
        } else {
            val comparator = Comparator<Row> { a, b ->
                @Suppress("UNCHECKED_CAST")
                val ka = keyFn(a) as? Comparable<Any>
                @Suppress("UNCHECKED_CAST")
                val kb = keyFn(b) as? Comparable<Any>
                when {
                    ka == null && kb == null -> 0
                    ka == null -> 1
                    kb == null -> -1
                    else -> ka.compareTo(kb)
                }
            }
            if (activeSort.order == SortOrder.DESCENDING) {
                result.items.sortedWith(comparator.reversed())
            } else {
                result.items.sortedWith(comparator)
            }
        }
    }

    // Keep tableState selection in sync with external selectedRowIndex
    LaunchedEffect(selectedRowIndex, displayedRows.size) {
        if (displayedRows.isNotEmpty()) {
            val clamped = selectedRowIndex.coerceIn(0, displayedRows.lastIndex)
            if (tableState.selectedIndex != clamped) {
                tableState.toggleSelect(clamped)
            }
        }
    }

    // Double-click detector (two clicks on the same row within 380ms activate the row)
    var lastClickRowKey by remember { mutableStateOf<Any?>(null) }
    var lastClickTimeMs by remember { mutableStateOf(0L) }

    val tableColumnsSpec = remember(columns, tableState.selectedIndex) {
        tableColumns<Row, String> {
            columns.forEach { col ->
                val defaultWidth = col.fixedWidth ?: (col.weight * 170f).dp.coerceAtLeast(140.dp)
                column(
                    key = col.id,
                    valueOf = { row -> col.sortKey?.invoke(row) ?: rowKey(row) },
                ) {
                    header(col.title)
                    width(pref = defaultWidth, min = 72.dp)
                    resizable(true)
                    align(
                        when (col.alignment) {
                            GridAlignment.START -> Alignment.CenterStart
                            GridAlignment.CENTER -> Alignment.Center
                            GridAlignment.END -> Alignment.CenterEnd
                        },
                    )
                    if (col.sortable) {
                        sortable()
                        headerClickToSort(true)
                    } else {
                        headerClickToSort(false)
                    }
                    cell { row ->
                        val rowIdx = displayedRows.indexOfFirst { rowKey(it) == rowKey(row) }
                        val isSelected = rowIdx >= 0 && rowIdx == (tableState.selectedIndex ?: selectedRowIndex)
                        col.cellContent(row, isSelected, false)
                    }
                }
            }
        }
    }

    val tableColors = TableDefaults.colors(
        headerContainerColor = GridTokens.HeaderBg,
        headerContentColor = GridTokens.TextSecondary,
        rowContainerColor = GridTokens.Surface,
        rowSelectedContainerColor = GridTokens.PrimaryContainer,
        stripedRowContainerColor = GridTokens.ZebraOdd,
        groupContainerColor = GridTokens.HeaderBg,
    )

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(GridTokens.Surface)
            .border(1.dp, GridTokens.Border, RoundedCornerShape(8.dp))
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown || displayedRows.isEmpty()) return@onPreviewKeyEvent false
                val current = (tableState.selectedIndex ?: selectedRowIndex).coerceIn(0, displayedRows.lastIndex)
                when (event.key) {
                    Key.DirectionDown -> {
                        val next = (current + 1).coerceAtMost(displayedRows.lastIndex)
                        tableState.toggleSelect(next)
                        onSelectionChange(next, focusedColIndex)
                        true
                    }
                    Key.DirectionUp -> {
                        val prev = (current - 1).coerceAtLeast(0)
                        tableState.toggleSelect(prev)
                        onSelectionChange(prev, focusedColIndex)
                        true
                    }
                    Key.Enter, Key.NumPadEnter -> {
                        displayedRows.getOrNull(current)?.let(onRowActivate)
                        true
                    }
                    else -> false
                }
            },
    ) {
        if (displayedRows.isEmpty()) {
            Box(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Nessun elemento trovato con i filtri correnti.",
                    fontSize = 13.sp,
                    color = GridTokens.TextMuted,
                )
            }
        } else {
            Table(
                itemsCount = displayedRows.size,
                itemAt = { idx -> displayedRows.getOrNull(idx) },
                state = tableState,
                columns = tableColumnsSpec,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                rowKey = { item, index -> item?.let(rowKey) ?: index },
                colors = tableColors,
                shape = RectangleShape,
                onRowClick = { row ->
                    val idx = displayedRows.indexOfFirst { rowKey(it) == rowKey(row) }
                    if (idx >= 0) {
                        onSelectionChange(idx, focusedColIndex)
                    }
                    val now = System.currentTimeMillis()
                    val key = rowKey(row)
                    if (key == lastClickRowKey && now - lastClickTimeMs <= 380L) {
                        lastClickRowKey = null
                        onRowActivate(row)
                    } else {
                        lastClickRowKey = key
                        lastClickTimeMs = now
                    }
                },
            )
        }

        // Bottom Cursor Pagination Footer (40dp)
        if (showPaginationFooter) {
            HorizontalDivider(thickness = 1.dp, color = GridTokens.Border)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(GridTokens.FooterHeight)
                    .background(GridTokens.HeaderBg)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Mostra ${result.rangeStart}–${result.rangeEnd} di ${result.totalCount} $entityPluralLabel",
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Medium,
                    color = GridTokens.TextPrimary,
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    var menuOpen by remember { mutableStateOf(false) }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text("Righe:", fontSize = 12.sp, color = GridTokens.TextSecondary)
                        Box {
                            Box(
                                modifier = Modifier
                                    .height(26.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(Color.White)
                                    .border(1.dp, GridTokens.Border, RoundedCornerShape(4.dp))
                                    .clickable { menuOpen = true }
                                    .padding(horizontal = 8.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "${result.pageSize} ▾",
                                    fontSize = 11.5.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = GridTokens.TextPrimary,
                                )
                            }
                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                pageSizeOptions.forEach { sizeOption ->
                                    DropdownMenuItem(
                                        text = { Text("$sizeOption", fontSize = 12.sp, fontFamily = FontFamily.Monospace) },
                                        onClick = {
                                            menuOpen = false
                                            onPageSizeChange(sizeOption)
                                        },
                                    )
                                }
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PaginationButton(
                            label = "← Precedente",
                            enabled = result.hasPrevious,
                            onClick = onPreviousPage,
                        )
                        PaginationButton(
                            label = "Successiva →",
                            enabled = result.hasNext,
                            onClick = onNextPage,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PaginationButton(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .height(28.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(if (enabled) Color.White else GridTokens.HeaderBg)
            .border(1.dp, GridTokens.Border, RoundedCornerShape(4.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = if (enabled) GridTokens.TextPrimary else GridTokens.TextMuted.copy(alpha = 0.6f),
        )
    }
}
