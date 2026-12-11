package com.paul.launcher

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MultiTouchGesturesTest {
    private val distance = 100f

    /** Two fingers [span] px apart side by side, their midpoint at [mid]. */
    private fun fingers(span: Float, mid: Offset = Offset(500f, 1000f)) = Pair(mid - Offset(span / 2f, 0f), mid + Offset(span / 2f, 0f))

    private fun gesture(start: Pair<Offset, Offset>, end: Pair<Offset, Offset>) = multiTouchGesture(start, end, distance)

    @Test
    fun fingersCloserByAtLeastAThirdPinchIn() {
        assertEquals(Gesture.PinchIn, gesture(fingers(400f), fingers(200f)))
        // 0.7 of the span is still a pinch in, a little more isn't.
        assertEquals(Gesture.PinchIn, gesture(fingers(400f), fingers(280f)))
        assertNull(gesture(fingers(400f), fingers(290f)))
    }

    @Test
    fun fingersFartherApartPinchOut() {
        assertEquals(Gesture.PinchOut, gesture(fingers(200f), fingers(320f)))
        assertEquals(Gesture.PinchOut, gesture(fingers(200f), fingers(280f)))
        assertNull(gesture(fingers(200f), fingers(270f)))
    }

    @Test
    fun bothFingersMovingTogetherSwipeByTheirDirection() {
        val start = fingers(300f)
        val by = { x: Float, y: Float -> fingers(300f, start.first.plus(start.second).div(2f) + Offset(x, y)) }
        assertEquals(Gesture.TwoFingerUp, gesture(start, by(0f, -200f)))
        assertEquals(Gesture.TwoFingerDown, gesture(start, by(0f, 200f)))
        assertEquals(Gesture.TwoFingerLeft, gesture(start, by(-200f, 0f)))
        assertEquals(Gesture.TwoFingerRight, gesture(start, by(200f, 0f)))
        // The axis it moved most along.
        assertEquals(Gesture.TwoFingerUp, gesture(start, by(150f, -200f)))
        assertEquals(Gesture.TwoFingerRight, gesture(start, by(200f, 150f)))
    }

    @Test
    fun aMoveNoFartherThanTheDistanceIsNothing() {
        val start = fingers(300f)
        assertNull(gesture(start, fingers(300f, Offset(500f, 980f))))
        assertNull(gesture(start, fingers(300f, Offset(500f, 900f))))
        assertNull(gesture(start, start))
    }

    @Test
    fun aPinchThatAlsoDriftsIsStillAPinch() {
        assertEquals(Gesture.PinchIn, gesture(fingers(400f), fingers(200f, Offset(700f, 600f))))
        assertEquals(Gesture.PinchOut, gesture(fingers(200f), fingers(320f, Offset(200f, 1500f))))
    }

    @Test
    fun theSpanCountsInAnyDirection() {
        // The fingers one above the other, then side by side, as far apart.
        val start = Pair(Offset(500f, 800f), Offset(500f, 1200f))
        assertNull(gesture(start, fingers(400f)))
        assertEquals(Gesture.PinchIn, gesture(start, fingers(200f)))
    }

    /** A [SwipeDrags] following every swipe, counting its calls. */
    private class CountingDrags : SwipeDrags {
        var starts = 0
        var releases = 0
        var cancels = 0
        override fun follows(gesture: Gesture) = true
        override fun start(vertical: Boolean): Float = 0f.also { starts++ }
        override fun drag(vertical: Boolean, pull: Float) = Unit
        override fun release(vertical: Boolean, velocity: Float, fling: Boolean) {
            releases++
        }
        override fun cancel() {
            cancels++
        }
    }

    @Test
    fun aCancelledTouchSwipesNothingUntilTheNextBegins() {
        val drags = CountingDrags()
        val swiped = mutableListOf<Gesture>()
        val swipes = DrawerSwipes(setOf(Gesture.SwipeUp, Gesture.PinchIn), distance = 100f, velocity = 1000f, drags = { drags }, now = { 0L }) { swiped += it }
        assertTrue(swipes.multiTouch)
        swipes.begin()
        swipes.drag(Offset(0f, -300f))
        swipes.cancel()
        assertEquals(1, drags.cancels)
        // What the touch still drags and scrolls after, and its release, as a cancelled drag's come.
        swipes.drag(Offset(0f, -300f))
        swipes.onPreScroll(Offset(0f, -300f), NestedScrollSource.UserInput)
        swipes.onPostScroll(Offset.Zero, Offset(0f, -300f), NestedScrollSource.UserInput)
        swipes.release(Velocity(0f, -5000f))
        assertEquals(emptyList<Gesture>(), swiped)
        assertEquals(1, drags.starts)
        assertEquals(0, drags.releases)
        // A cancel without a drag under way has no drawer to settle.
        swipes.cancel()
        assertEquals(1, drags.cancels)

        swipes.begin()
        swipes.drag(Offset(0f, -300f))
        swipes.release(Velocity.Zero)
        assertEquals(2, drags.starts)
        assertEquals(1, drags.releases)
        assertFalse(DrawerSwipes(setOf(Gesture.SwipeUp), 100f, 1000f, { null }) {}.multiTouch)
    }

    @Test
    fun onlyTwoFingerSwipesAndPinchesAreMultiTouch() {
        val multiTouch = Gesture.entries.filter { it.isMultiTouch }.toSet()
        assertEquals(
            setOf(Gesture.TwoFingerUp, Gesture.TwoFingerDown, Gesture.TwoFingerLeft, Gesture.TwoFingerRight, Gesture.PinchIn, Gesture.PinchOut),
            multiTouch,
        )
        assertTrue(Gesture.PinchOut.isMultiTouch)
        assertFalse(Gesture.SwipeTwiceUp.isMultiTouch)
    }
}
