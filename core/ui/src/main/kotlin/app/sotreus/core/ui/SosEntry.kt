package app.sotreus.core.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import app.sotreus.core.designsystem.theme.SotreusTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val HOLD_MS = 1_500
private const val HOLD_FILL_ALPHA = 0.45f

/**
 * A pill that acts only after a steady hold (mocks M1, M10): it fills from the left meanwhile and
 * empties when let go early. An unsteady finger neither scrolls the screen nor cancels it; leaving
 * the button does. TalkBack and switches use the long-press action.
 */
@Composable
fun HoldButton(text: String, onHeld: () -> Unit, modifier: Modifier = Modifier) {
    val c = SotreusTheme.colors
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val held by rememberUpdatedState(onHeld)
    val fill = remember { Animatable(0f) }
    Box(
        modifier.fillMaxWidth().heightIn(min = SotreusTheme.sizes.buttonPrimary).clip(SotreusTheme.shapes.pill)
            .background(c.accentTint).border(SotreusTheme.spacing.xs / 4, c.accent, SotreusTheme.shapes.pill)
            .drawBehind { drawRect(c.accent.copy(alpha = HOLD_FILL_ALPHA), size = Size(size.width * fill.value, size.height)) }
            .semantics(mergeDescendants = true) { role = Role.Button; onLongClick(label = text) { held(); true } }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    val hold = scope.launch {
                        // The time counts by the clock, not the drawing: with animations off the fill is instant.
                        launch { fill.animateTo(1f, tween(HOLD_MS, easing = LinearEasing)) }
                        delay(HOLD_MS.toLong())
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        held()
                    }
                    do {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        change.consume()
                        val inside = change.position.x in 0f..size.width.toFloat() && change.position.y in -size.height.toFloat()..size.height * 2f
                    } while (change.pressed && inside)
                    hold.cancel()
                    scope.launch { fill.animateTo(0f) }
                }
            }
            .padding(horizontal = SotreusTheme.spacing.xxl, vertical = SotreusTheme.spacing.l),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = SotreusTheme.typography.buttonPrimary, color = c.text, textAlign = TextAlign.Center) }
}

/** What the SOS button on Mesh does. */
enum class SosEntryState {
    /** Nobody chosen yet. */
    SET_UP,
    READY,
    /** One is on, or was just started or refused: its screen says how it stands. */
    ON,
}

/** The way to the SOS on Mesh (mock M1). */
@Composable
fun SosEntry(state: SosEntryState, onHeld: () -> Unit, onOpen: () -> Unit, onSetUp: () -> Unit, modifier: Modifier = Modifier) {
    when (state) {
        SosEntryState.SET_UP -> GhostButton(stringResource(R.string.sos_set_up), onSetUp, modifier)
        SosEntryState.READY -> HoldButton(stringResource(R.string.sos_hold), onHeld, modifier)
        SosEntryState.ON -> PrimaryButton(stringResource(R.string.sos_open), onOpen, modifier)
    }
}

@Preview(widthDp = 390, showBackground = true, backgroundColor = 0xFF0B0E13)
@Composable
private fun SosEntryPreview() {
    SotreusTheme {
        Column(Modifier.padding(SotreusTheme.spacing.screenH), verticalArrangement = Arrangement.spacedBy(SotreusTheme.spacing.section)) {
            SosEntryState.entries.forEach { SosEntry(it, {}, {}, {}) }
        }
    }
}
