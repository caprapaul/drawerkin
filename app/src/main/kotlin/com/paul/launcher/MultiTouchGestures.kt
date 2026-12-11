package com.paul.launcher

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import kotlin.math.abs

/** A pinch in ends with the fingers at most this much of their span apart, a pinch out at least this much. */
private const val PinchInSpan = 0.7f
private const val PinchOutSpan = 1.4f

/** Whether this gesture takes two fingers: a two-finger swipe or a pinch. */
internal val Gesture.isMultiTouch: Boolean
    get() = when (this) {
        Gesture.TwoFingerUp, Gesture.TwoFingerDown, Gesture.TwoFingerLeft, Gesture.TwoFingerRight, Gesture.PinchIn, Gesture.PinchOut -> true
        else -> false
    }

/** The two-finger swipes and pinches that do something on this drawer. */
internal val DrawerConfig.multiTouch: Set<Gesture> get() = swipes.filterTo(LinkedHashSet()) { it.isMultiTouch }

/**
 * The two-finger gesture of two fingers from [start] to [end] (px): a pinch in when they end at most 0.7 of their
 * span apart, a pinch out at least 1.4 of it, else a two-finger swipe by the axis their midpoint moved most along (up
 * or left when negative) once it moved more than [distance], else none.
 */
internal fun multiTouchGesture(start: Pair<Offset, Offset>, end: Pair<Offset, Offset>, distance: Float): Gesture? {
    val from = (start.first - start.second).getDistance()
    val to = (end.first - end.second).getDistance()
    if (to <= from * PinchInSpan) return Gesture.PinchIn
    if (to >= from * PinchOutSpan) return Gesture.PinchOut
    val moved = (end.first + end.second) / 2f - (start.first + start.second) / 2f
    if (moved.getDistance() <= distance) return null
    return if (abs(moved.y) >= abs(moved.x)) {
        if (moved.y < 0f) Gesture.TwoFingerUp else Gesture.TwoFingerDown
    } else {
        if (moved.x < 0f) Gesture.TwoFingerLeft else Gesture.TwoFingerRight
    }
}

/**
 * Takes a touch once a second finger goes down: watching before everything inside, it consumes every change from that
 * one on, so nothing inside acts on the touch any more. When the first of the two lifts, calls [onGesture] with their
 * [multiTouchGesture] since the second went down ([SwipeDistance] the least swipe), unless a third finger went down
 * meanwhile, the touch was cancelled, or [onWidget] said, once everything inside had seen either finger's down, that
 * it went down on a widget. A touch that stays one finger is left alone.
 */
internal suspend fun PointerInputScope.detectMultiTouchGestures(onWidget: () -> Boolean, onGesture: (Gesture) -> Unit) = awaitEachGesture {
    val first = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial).id
    awaitPointerEvent(PointerEventPass.Final)
    var onAWidget = onWidget()
    var event: PointerEvent
    do {
        event = awaitPointerEvent(PointerEventPass.Initial)
        if (event.changes.none { it.pressed }) return@awaitEachGesture
    } while (event.changes.none { it.id != first && it.changedToDownIgnoreConsumed() })
    val second = event.changes.first { it.id != first && it.changedToDownIgnoreConsumed() }.id
    val start = Pair(event.at(first) ?: return@awaitEachGesture, event.at(second)!!)
    event.changes.forEach { it.consume() }
    awaitPointerEvent(PointerEventPass.Final)
    onAWidget = onAWidget || onWidget()
    var end = start
    var counts = !onAWidget
    do {
        event = awaitPointerEvent(PointerEventPass.Initial)
        val lifted = event.changes.filter { (it.id == first || it.id == second) && !it.pressed }
        // A third finger, or a cancelled touch, whose lifts come already consumed.
        if (event.changes.any { it.id != first && it.id != second && it.changedToDownIgnoreConsumed() } || lifted.any { it.isConsumed }) counts = false
        end = Pair(event.at(first) ?: end.first, event.at(second) ?: end.second)
        event.changes.forEach { it.consume() }
    } while (lifted.isEmpty() && event.changes.any { it.pressed })
    if (counts) multiTouchGesture(start, end, SwipeDistance.toPx())?.let(onGesture)
    // The rest of the touch, whichever fingers stay down, is still this gesture's.
    while (event.changes.any { it.pressed }) {
        event = awaitPointerEvent(PointerEventPass.Initial)
        event.changes.forEach { it.consume() }
    }
}

/** Where pointer [id] is in this event, null if it isn't in it. */
private fun PointerEvent.at(id: PointerId): Offset? = changes.firstOrNull { it.id == id }?.position
