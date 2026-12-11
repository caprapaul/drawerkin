package com.paul.launcher

/** How a scrolling list settles: Page turns a whole page at a time, Item stops with an element (row, line or icon) at its start, Free scrolls freely. */
enum class ScrollSnap { Page, Item, Free }

/**
 * The look of a placed widget, the search bar, Search with or Quick results: whether its name shows above it
 * ([showTitle]), its frame [style] and [opaque] card, which way it [scroll]s and how it [snap]s.
 */
data class ItemLook(
    val showTitle: Boolean = false,
    val style: AppBoxStyle = AppBoxStyle.Bare,
    val opaque: Boolean = false,
    val scroll: BoxScroll = BoxScroll.Auto,
    val snap: ScrollSnap = ScrollSnap.Free,
)

/** The height in dp this look adds around its content: its title line when shown and a Card's [BOX_GAP_DP]. */
val ItemLook.chromeDp: Int
    get() = (if (showTitle) BOX_TITLE_DP else 0) + (if (style == AppBoxStyle.Card) BOX_GAP_DP else 0)
