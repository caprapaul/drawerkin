package com.paul.launcher

import org.junit.Assert.assertEquals
import org.junit.Test

class ItemLookTest {
    @Test
    fun theDefaultLookAddsNoChrome() = assertEquals(0, ItemLook().chromeDp)

    @Test
    fun aTitleAddsItsLine() = assertEquals(BOX_TITLE_DP, ItemLook(showTitle = true).chromeDp)

    @Test
    fun aCardAddsItsGap() = assertEquals(BOX_GAP_DP, ItemLook(style = AppBoxStyle.Card).chromeDp)

    @Test
    fun aTitledCardAddsBoth() = assertEquals(BOX_TITLE_DP + BOX_GAP_DP, ItemLook(showTitle = true, style = AppBoxStyle.Card).chromeDp)
}
