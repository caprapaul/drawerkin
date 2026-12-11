package com.paul.launcher

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

internal enum class PreviewKind { Search, Widget, App, AllApps }

/** One block of a mini preview: [cols] × [rows] grid cells with its top left at ([col], [row]). */
internal data class PreviewCell(val kind: PreviewKind, val col: Int, val row: Int, val cols: Int, val rows: Int)

/**
 * Where [items] land in a grid of [columns] by [maxRows], as the drawer packs them (in reading order of their cells,
 * with their sizes): each block takes the first free spot in reading order, and what doesn't fit is left out. An app
 * box fills whatever is still free with apps, one cell each.
 */
internal fun previewLayout(items: List<GridItem>, columns: Int, maxRows: Int): List<PreviewCell> {
    val taken = Array(maxRows) { BooleanArray(columns) }
    val cells = mutableListOf<PreviewCell>()

    fun place(kind: PreviewKind, w: Int, h: Int) {
        for (row in 0..maxRows - h) {
            for (col in 0..columns - w) {
                val free = (row until row + h).all { r -> (col until col + w).none { c -> taken[r][c] } }
                if (!free) continue
                for (r in row until row + h) for (c in col until col + w) taken[r][c] = true
                cells += PreviewCell(kind, col, row, w, h)
                return
            }
        }
    }

    var allApps = false
    for (item in items.inReadingOrder()) {
        when (item.section) {
            Section.Search -> place(PreviewKind.Search, columns, 1)
            is Section.AppBox -> allApps = true
            is Section.App, is Section.Shortcut -> place(PreviewKind.App, 1, 1)
            Section.SearchWith, Section.QuickResults -> {}
            is Section.Widget -> place(PreviewKind.Widget, item.width.coerceIn(1, columns), item.height.coerceIn(1, maxRows))
        }
    }
    if (allApps) {
        for (row in 0 until maxRows) for (col in 0 until columns) {
            if (!taken[row][col]) cells += PreviewCell(PreviewKind.AllApps, col, row, 1, 1)
        }
    }
    return cells
}

private val WALLPAPER = Brush.verticalGradient(listOf(Color(0xFF8FC1B5), Color(0xFF1E5650), Color(0xFF0E2A27)))
private val APP_COLOURS = listOf(
    Color(0xFF2E7D32), Color(0xFF1565C0), Color(0xFFE53935), Color(0xFFF9A825), Color(0xFFEF6C00), Color(0xFF8E24AA),
)

/** A rounded box painted like [background] would paint a drawer: theme surface, wallpaper, dimmed wallpaper or a colour. */
@Composable
internal fun PreviewBackground(
    background: DrawerBackground,
    shape: Shape,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val surface = MaterialTheme.colorScheme.surfaceContainerLowest
    Box(
        modifier
            .clip(shape)
            .drawBehind {
                when (background) {
                    DrawerBackground.Theme -> drawRect(surface)
                    DrawerBackground.Wallpaper -> drawRect(WALLPAPER)
                    DrawerBackground.DimmedWallpaper -> {
                        drawRect(WALLPAPER)
                        drawRect(Color.Black.copy(alpha = 0.5f))
                    }
                    is DrawerBackground.Solid -> drawRect(Color(background.argb))
                }
            }
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape),
        content = content,
    )
}

/**
 * A miniature of [drawer] on a grid of [columns]: its search bar, widgets and apps where the drawer would put them.
 * [iconScale] is the app circle's share of its cell, [showLabels] adds a label bar under each app.
 */
@Composable
internal fun DrawerPreview(
    drawer: DrawerConfig,
    columns: Int,
    modifier: Modifier = Modifier,
    iconScale: Float = 0.6f,
    showLabels: Boolean = false,
    maxRows: Int = 6,
) {
    val cells = remember(drawer.items, columns, maxRows) { previewLayout(drawer.items, columns, maxRows) }
    val plain = drawer.background == DrawerBackground.Theme
    val widgetFill = if (plain) MaterialTheme.colorScheme.primaryContainer else Color.White.copy(alpha = 0.82f)
    val barFill = if (plain) MaterialTheme.colorScheme.outline else Color.White.copy(alpha = 0.8f)
    val dotFill = if (plain) MaterialTheme.colorScheme.outline.copy(alpha = 0.6f) else Color.White.copy(alpha = 0.5f)
    val labelFill = if (plain) MaterialTheme.colorScheme.outline.copy(alpha = 0.5f) else Color.White.copy(alpha = 0.7f)
    PreviewBackground(drawer.background, MaterialTheme.shapes.medium, modifier) {
        Canvas(Modifier.fillMaxSize().padding(5.dp)) {
            val cellW = size.width / columns
            val cellH = size.height / maxRows
            val inset = 2.dp.toPx()
            var apps = 0
            for (cell in cells) {
                val x = cell.col * cellW
                val y = cell.row * cellH
                when (cell.kind) {
                    PreviewKind.Search -> drawRoundRect(
                        barFill,
                        Offset(x + inset, y + cellH * 0.3f),
                        Size(cell.cols * cellW - 2 * inset, cellH * 0.4f),
                        CornerRadius(cellH),
                        style = Stroke(1.2.dp.toPx()),
                    )
                    PreviewKind.Widget -> drawRoundRect(
                        widgetFill,
                        Offset(x + inset, y + inset),
                        Size(cell.cols * cellW - 2 * inset, cell.rows * cellH - 2 * inset),
                        CornerRadius(cellH * 0.3f),
                    )
                    PreviewKind.App, PreviewKind.AllApps -> {
                        val d = minOf(cellW, cellH) * iconScale
                        val colour = if (cell.kind == PreviewKind.App && !plain) APP_COLOURS[apps++ % APP_COLOURS.size] else dotFill
                        val top = y + (cellH - d) / 2 - if (showLabels) cellH * 0.1f else 0f
                        drawCircle(colour, d / 2, Offset(x + cellW / 2, top + d / 2))
                        if (showLabels) {
                            drawRoundRect(
                                labelFill,
                                Offset(x + cellW / 2 - d * 0.4f, top + d + cellH * 0.06f),
                                Size(d * 0.8f, cellH * 0.08f),
                                CornerRadius(cellH * 0.04f),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** The four background tiles' mini scene: a search bar and a widget on [background]; the Colour tile is a patchwork. */
@Composable
internal fun BackgroundTile(background: DrawerBackground, patchwork: Boolean, modifier: Modifier = Modifier) {
    PreviewBackground(background, MaterialTheme.shapes.large, modifier) {
        Canvas(Modifier.fillMaxSize()) {
            if (patchwork) {
                val w = size.width / 2
                val h = size.height / 2
                drawRect(Color(0xFF8E24AA), Offset.Zero, Size(w, h))
                drawRect(Color(0xFF1E88E5), Offset(w, 0f), Size(w, h))
                drawRect(Color(0xFFFB8C00), Offset(0f, h), Size(w, h))
                drawRect(Color(0xFF43A047), Offset(w, h), Size(w, h))
            }
            val bar = if (background == DrawerBackground.Theme) Color(0xFF8A908C) else Color.White.copy(alpha = 0.75f)
            val block = if (background == DrawerBackground.Theme) Color(0xFFB9BFBB) else Color.White.copy(alpha = 0.4f)
            val pad = size.width * 0.1f
            drawRoundRect(bar, Offset(pad, size.height * 0.14f), Size(size.width - 2 * pad, size.height * 0.1f), CornerRadius(size.height))
            drawRoundRect(block, Offset(pad, size.height * 0.36f), Size(size.width * 0.38f, size.height * 0.3f), CornerRadius(size.height * 0.1f))
        }
    }
}
