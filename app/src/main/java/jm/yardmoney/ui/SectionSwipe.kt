package jm.yardmoney.ui

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/*
 * Moving between the sections within a page by swiping sideways, alongside the tabs that already do
 * it. The tabs stay the control everything else works through: they keep the selection, they keep
 * the accessibility, and the swipe only asks them to change it. So the bar and the content can
 * never disagree about which section is showing.
 */

/** How far a finger must travel before a swipe counts, so a scroll never changes section. */
private val SwipeDistance = 72.dp

/** A flick at least this fast moves after a shorter drag. */
private val SwipeFlickSpeed = 600.dp

/** Even a fast flick has to move this far, so a brush of the thumb does nothing. */
private val SwipeFlickMinimum = 24.dp

/**
 * Wraps a page's content so a sideways drag moves to the next or previous of [sections]. Anything
 * inside that handles its own sideways gesture — a scrolling row of chips, a chart that is dragged
 * across to pick a bar — takes the gesture first and keeps working untouched; only what they leave
 * alone reaches this.
 *
 * At either end nothing happens: the sections do not wrap round, so a swipe can never take you
 * somewhere you were not heading.
 */
@Composable
internal fun SectionSwipe(
    sections: List<String>,
    selected: String,
    select: (String) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val distance = with(density) { SwipeDistance.toPx() }
    val flickSpeed = with(density) { SwipeFlickSpeed.toPx() }
    val flickMinimum = with(density) { SwipeFlickMinimum.toPx() }
    val latestSelect by rememberUpdatedState(select)
    val latestSections by rememberUpdatedState(sections)
    val latestSelected by rememberUpdatedState(selected)
    var travelled by remember { mutableFloatStateOf(0f) }
    var armed by remember { mutableStateOf(false) }

    /** Whether moving [step] sections from here lands anywhere. */
    fun target(step: Int): String? {
        val index = latestSections.indexOf(latestSelected)
        if (index < 0) return null
        return latestSections.getOrNull(index + step)
    }

    val dragState = rememberDraggableState { delta ->
        travelled += delta
        // Dragging left brings the next section in, as the content moving with the finger would.
        val reached = abs(travelled) >= distance && target(if (travelled < 0) 1 else -1) != null
        if (reached != armed) {
            armed = reached
            // A light tick says "let go now and it will move".
            if (reached) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }
    Column(
        modifier.draggable(
            dragState,
            Orientation.Horizontal,
            reverseDirection = rtl,
            onDragStarted = {
                travelled = 0f
                armed = false
            },
            onDragStopped = { velocity ->
                val step = if (travelled < 0) 1 else -1
                val flicked =
                    abs(velocity) >= flickSpeed &&
                        abs(travelled) >= flickMinimum &&
                        (velocity < 0) == (travelled < 0)
                if (abs(travelled) >= distance || flicked) target(step)?.let { latestSelect(it) }
                travelled = 0f
                armed = false
            },
        ),
        verticalArrangement = Arrangement.spacedBy(LocalLayoutSpacing.current),
        content = content,
    )
}
