package com.paul.launcher

import org.junit.Assert.assertEquals
import org.junit.Test

class LookTilesTest {
    @Test
    fun frameLookOfReadsTheStoredPair() {
        assertEquals(FrameLook.Card, frameLookOf(AppBoxStyle.Card, true))
        assertEquals(FrameLook.Translucent, frameLookOf(AppBoxStyle.Card, false))
        assertEquals(FrameLook.Bare, frameLookOf(AppBoxStyle.Bare, false))
        assertEquals(FrameLook.Bare, frameLookOf(AppBoxStyle.Bare, true))
    }

    @Test
    fun eachLookMapsBackToItsPair() {
        assertEquals(AppBoxStyle.Card to true, FrameLook.Card.style to FrameLook.Card.opaque)
        assertEquals(AppBoxStyle.Card to false, FrameLook.Translucent.style to FrameLook.Translucent.opaque)
        assertEquals(AppBoxStyle.Bare to false, FrameLook.Bare.style to FrameLook.Bare.opaque)
    }
}
