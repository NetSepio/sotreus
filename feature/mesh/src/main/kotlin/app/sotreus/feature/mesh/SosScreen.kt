package app.sotreus.feature.mesh

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.sotreus.core.data.mesh.sos.SosBlock
import app.sotreus.core.data.mesh.sos.SosFailure
import app.sotreus.core.data.mesh.sos.SosHold
import app.sotreus.core.data.mesh.sos.SosProgress
import app.sotreus.core.data.mesh.sos.SosRecipient
import app.sotreus.core.data.mesh.sos.SosRun
import app.sotreus.core.data.mesh.sos.SosState
import app.sotreus.core.data.mesh.sos.SosTarget
import app.sotreus.core.designsystem.theme.SotreusTheme
import app.sotreus.core.testing.FakeSotreusData
import app.sotreus.core.ui.BackTopBar
import app.sotreus.core.ui.ChipTone
import app.sotreus.core.ui.DestructiveTextButton
import app.sotreus.core.ui.GhostButton
import app.sotreus.core.ui.HoldButton
import app.sotreus.core.ui.LightButton
import app.sotreus.core.ui.MonoLabel
import app.sotreus.core.ui.PrimaryButton
import app.sotreus.core.ui.RowDivider
import app.sotreus.core.ui.ScreenColumn
import app.sotreus.core.ui.ScreenTitle
import app.sotreus.core.ui.StateChip
import app.sotreus.core.ui.WarningBanner
import app.sotreus.core.ui.ageAgo
import app.sotreus.edge.protocol.mesh.MeshNodeId
import app.sotreus.edge.protocol.mesh.SosText

/** What the SOS screen can ask for. */
internal class SosActions(
    val begin: (test: Boolean) -> Unit = {},
    val cancel: () -> Unit = {},
    val switchAndSend: () -> Unit = {},
    val safe: () -> Unit = {},
    val stopRepeating: () -> Unit = {},
    val sendAgain: () -> Unit = {},
    val close: () -> Unit = {},
    val useEdge: () -> Unit = {},
    val switchToMesh: () -> Unit = {},
    val dial: () -> Unit = {},
    val setUp: () -> Unit = {},
    val meshSettings: () -> Unit = {},
    val back: () -> Unit = {},
)

/** The SOS (mocks M10, M11). Leaving the screen stops nothing: a countdown and an SOS go on. */
@Composable
internal fun SosScreen(onBack: () -> Unit, onSetUp: () -> Unit, onMeshSettings: () -> Unit, vm: SosViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var noDialler by remember { mutableStateOf(false) }
    val actions = remember(vm) {
        SosActions(
            begin = { vm.begin(it) }, cancel = vm::cancel, switchAndSend = vm::switchAndSend, safe = vm::safe, stopRepeating = vm::stopRepeating,
            sendAgain = vm::sendAgain, close = { vm.close(); onBack() }, useEdge = { vm.useEdge() }, switchToMesh = { vm.switchToMesh() },
            // The dialler opens empty: the number to call is the owner's to choose.
            dial = { noDialler = runCatching { context.startActivity(Intent(Intent.ACTION_DIAL).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isFailure },
            setUp = onSetUp, meshSettings = onMeshSettings, back = onBack,
        )
    }
    // Only Cancel stops a countdown: a back swipe in a hurry does nothing for these few seconds.
    BackHandler(state.state is SosState.Countdown || state.state is SosState.Sending) {}
    SosContent(state, actions, noDialler)
}

@Composable
internal fun SosContent(state: SosUi, on: SosActions, noDialler: Boolean = false) {
    ScreenColumn(top = SotreusTheme.spacing.screenH) {
        val s = state.state
        // Nothing beside Cancel to press by mistake while it counts down.
        if (s !is SosState.Countdown && s !is SosState.Sending) BackTopBar(onBack = on.back, title = stringResource(R.string.mesh_title))
        when (s) {
            SosState.Idle -> Ready(state, on)
            is SosState.Countdown -> CountdownView(s, on)
            SosState.Sending -> Text(stringResource(R.string.sos_sending), style = SotreusTheme.typography.displayM, color = SotreusTheme.colors.text)
            is SosState.Blocked -> BlockedView(s, state, on)
            SosState.Switching -> SwitchingView(on)
            is SosState.Tested -> TestedView(s, on)
            is SosState.Active -> if (s.run.ended) EndedView(s.run, state, on) else ActiveView(s.run, state, on)
        }
        if (noDialler) WarningBanner(stringResource(R.string.sos_no_dialler))
    }
}

@Composable
private fun Ready(state: SosUi, on: SosActions) {
    ScreenTitle(stringResource(R.string.sos_title))
    SosSafetyLine()
    if (state.setup.targets.isEmpty()) {
        PrimaryButton(stringResource(R.string.sos_set_up_now), on.setUp)
        return
    }
    HoldButton(stringResource(app.sotreus.core.ui.R.string.sos_hold), { on.begin(false) })
    MonoLabel(stringResource(R.string.sos_goes_to))
    Column { state.setup.targets.forEach { RecipientRow(it) } }
    MonoLabel(stringResource(R.string.sos_what_is_sent))
    SosMessage(state.text(state.setup.note))
    SosPlaceNote(state)
    GhostButton(stringResource(R.string.sos_test), { on.begin(true) })
    GhostButton(stringResource(R.string.sos_change), on.setUp)
}

@Composable
private fun CountdownView(s: SosState.Countdown, on: SosActions) {
    val c = SotreusTheme.colors
    MonoLabel(stringResource(if (s.test) R.string.sos_test_kicker else R.string.sos_title))
    Text("${s.secondsLeft}", style = SotreusTheme.typography.displayXL, color = c.text, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive })
    Text(stringResource(if (s.test) R.string.sos_test_running else R.string.sos_sending_to, s.names.joinToString(", ")), style = SotreusTheme.typography.body, color = c.textSoft)
    LightButton(stringResource(R.string.mesh_cancel), on.cancel, Modifier.heightIn(min = SotreusTheme.sizes.buttonPrimary * 2.3f))
    SosSafetyLine()
}

@Composable
private fun BlockedView(s: SosState.Blocked, state: SosUi, on: SosActions) {
    ScreenTitle(stringResource(if (s.why == SosBlock.EDGE_MODE) R.string.sos_not_sent_yet else R.string.sos_not_sent))
    WarningBanner(
        when (s.why) {
            SosBlock.NO_EDGE -> stringResource(R.string.sos_no_edge)
            SosBlock.EDGE_MODE -> stringResource(R.string.sos_edge_mode)
            // The Edge's own words: it knows best what is missing.
            SosBlock.MESH -> s.error?.let { stringResource(R.string.sos_edge_says, it) } ?: stringResource(R.string.sos_edge_no_answer)
            SosBlock.CHANNELS -> stringResource(R.string.sos_channels_gone)
        },
        Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
    )
    when (s.why) {
        SosBlock.NO_EDGE -> {
            PrimaryButton(stringResource(R.string.sos_dial), on.dial)
            if (!state.edgeSource) GhostButton(stringResource(R.string.sos_connect_edge), on.useEdge)
        }
        SosBlock.EDGE_MODE -> {
            PrimaryButton(stringResource(R.string.sos_switch_and_send), on.switchAndSend)
            GhostButton(stringResource(R.string.sos_dial), on.dial)
        }
        SosBlock.MESH -> {
            PrimaryButton(stringResource(R.string.sos_dial), on.dial)
            GhostButton(stringResource(R.string.mesh_settings), on.meshSettings)
            GhostButton(stringResource(R.string.sos_try_again), { on.begin(false) })
        }
        SosBlock.CHANNELS -> {
            PrimaryButton(stringResource(R.string.sos_change), on.setUp)
            GhostButton(stringResource(R.string.sos_dial), on.dial)
        }
    }
    GhostButton(stringResource(R.string.sos_close), on.cancel)
    SosSafetyLine()
}

@Composable
private fun SwitchingView(on: SosActions) {
    ScreenTitle(stringResource(R.string.sos_not_sent_yet))
    Text(stringResource(R.string.sos_switching), style = SotreusTheme.typography.body, color = SotreusTheme.colors.textSoft, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    LightButton(stringResource(R.string.mesh_cancel), on.cancel)
    GhostButton(stringResource(R.string.sos_dial), on.dial)
    SosSafetyLine()
}

@Composable
private fun TestedView(s: SosState.Tested, on: SosActions) {
    ScreenTitle(stringResource(R.string.sos_tested))
    Text(stringResource(R.string.sos_tested_to, s.names.joinToString(", ")), style = SotreusTheme.typography.body, color = SotreusTheme.colors.textSoft)
    SosMessage(s.text)
    s.block?.let { WarningBanner(stringResource(if (it == SosBlock.EDGE_MODE) R.string.sos_hold_mode else R.string.sos_no_edge)) }
    LightButton(stringResource(R.string.sos_done), on.cancel)
}

@Composable
private fun ActiveView(run: SosRun, state: SosUi, on: SosActions) {
    val c = SotreusTheme.colors
    val reply = run.reply
    ScreenTitle(stringResource(if (reply != null) R.string.sos_replied else R.string.sos_on))
    val sent = pluralStringResource(R.plurals.sos_sent_times, run.rounds, run.rounds)
    val next = when {
        !run.repeating -> stringResource(R.string.sos_repeats_stopped)
        run.hold != null -> stringResource(R.string.sos_repeat_waiting)
        else -> ((run.nextAtMs - state.nowMs + 59_999) / 60_000).toInt().coerceAtLeast(1).let { stringResource(R.string.sos_next_in, it) }
    }
    MonoLabel("$sent · $next")
    if (reply != null) {
        Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }, verticalArrangement = Arrangement.spacedBy(SotreusTheme.spacing.xs)) {
            MonoLabel("${reply.name ?: MeshNodeId.format(reply.from)} · ${ageAgo(state.nowMs - reply.atMs)}", small = true)
            Text(reply.text, style = SotreusTheme.typography.bodyL, color = c.text)
        }
    }
    Column { run.recipients.forEach { RecipientRow(it.target, it) } }
    when (run.hold) {
        SosHold.EDGE_AWAY -> WarningBanner(stringResource(R.string.sos_hold_away))
        SosHold.EDGE_MODE -> {
            WarningBanner(stringResource(R.string.sos_hold_mode))
            GhostButton(stringResource(R.string.sos_switch_to_mesh), on.switchToMesh)
        }
        SosHold.AIRTIME -> WarningBanner(stringResource(R.string.sos_hold_airtime))
        null -> Unit
    }
    state.message?.let { WarningBanner(it) }
    if (run.placeAgeMs == null) WarningBanner(stringResource(if (run.repeating && state.locationAllowed) R.string.sos_no_place_follows else R.string.sos_no_place))
    LightButton(stringResource(R.string.sos_safe), on.safe)
    if (run.repeating) GhostButton(stringResource(R.string.sos_stop_repeating), on.stopRepeating)
    else GhostButton(stringResource(R.string.sos_send_again), on.sendAgain)
    GhostButton(stringResource(R.string.sos_dial), on.dial)
    MonoLabel(stringResource(R.string.sos_last_message))
    SosMessage(run.text)
    SosSafetyLine()
    // Not beside a repeating SOS, where a slip would end it unsaid: Stop repeating comes first.
    if (!run.repeating) DestructiveTextButton(stringResource(R.string.sos_end_silently), on.close)
}

@Composable
private fun EndedView(run: SosRun, state: SosUi, on: SosActions) {
    val safe = run.safe.orEmpty()
    ScreenTitle(stringResource(R.string.sos_ended))
    Text(stringResource(R.string.sos_ended_body, SosText.SAFE), style = SotreusTheme.typography.body, color = SotreusTheme.colors.textSoft)
    Column { safe.forEach { RecipientRow(it.target, it) } }
    val waiting = safe.any { it.packets.isEmpty() && it.progress == SosProgress.SENDING }
    if (waiting && !state.link.ready) WarningBanner(stringResource(R.string.sos_ended_waiting))
    if (safe.any { it.progress == SosProgress.FAILED }) GhostButton(stringResource(R.string.sos_try_again), on.safe)
    LightButton(stringResource(R.string.sos_done), on.close)
}

/** A recipient, with how far the message got. A channel can say sent, never delivered. */
@Composable
private fun RecipientRow(t: SosTarget, r: SosRecipient? = null) {
    val c = SotreusTheme.colors
    val detail = listOfNotNull(
        stringResource(R.string.sos_channel).takeIf { t.isChannel },
        r?.takeIf { it.progress == SosProgress.FAILED }?.let {
            when (it.failure) {
                SosFailure.NO_REPLY -> stringResource(R.string.sos_failed_no_reply)
                SosFailure.CHANNEL_CHANGED -> stringResource(R.string.sos_failed_channel)
                else -> it.error ?: stringResource(R.string.sos_failed_edge)
            }
        },
    ).joinToString(" · ")
    Row(
        Modifier.fillMaxWidth().heightIn(min = SotreusTheme.sizes.minTouch).padding(vertical = SotreusTheme.spacing.l).semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(SotreusTheme.spacing.xl),
    ) {
        Column(Modifier.weight(1f)) {
            Text(t.name, style = SotreusTheme.typography.rowTitle, color = c.text)
            if (detail.isNotEmpty()) Text(detail, style = SotreusTheme.typography.caption, color = c.textMuted)
        }
        when (r?.progress) {
            SosProgress.SENDING -> StateChip(stringResource(R.string.sos_chip_sending), ChipTone.NEUTRAL)
            SosProgress.SENT -> StateChip(stringResource(R.string.sos_chip_sent), ChipTone.NEUTRAL)
            SosProgress.DELIVERED -> StateChip(stringResource(R.string.sos_chip_delivered), ChipTone.ACCENT)
            SosProgress.FAILED -> StateChip(stringResource(R.string.sos_chip_failed), ChipTone.FAILED)
            null -> Unit
        }
    }
    RowDivider()
}

// ---- Previews (FakeSotreusData) -----------------------------------------------------------------

internal fun sosPreview(state: SosState = SosState.Idle) = SosUi(
    state = state, setup = FakeSotreusData.sosSetup, link = app.sotreus.core.data.mesh.sos.SosLink(FakeSotreusData.sosRun.deviceId, connected = true, meshMode = true),
    nodes = FakeSotreusData.meshNodes.filter { it.favorite }, place = SosText.Place(FakeSotreusData.PHONE_LAT, FakeSotreusData.PHONE_LON, 8f, 0), config = FakeSotreusData.meshConfig, nowMs = FakeSotreusData.NOW,
)

@Composable
private fun Shown(state: SosState) = SotreusTheme { SosContent(sosPreview(state), SosActions()) }

@Preview(widthDp = 390, heightDp = 860, showBackground = true, backgroundColor = 0xFF0B0E13)
@Composable
private fun SosReadyPreview() = Shown(SosState.Idle)

@Preview(widthDp = 390, heightDp = 480, showBackground = true, backgroundColor = 0xFF0B0E13)
@Composable
private fun SosCountdownPreview() = Shown(SosState.Countdown(5, false, FakeSotreusData.sosSetup.targets.map { it.name }))

@Preview(widthDp = 390, heightDp = 480, showBackground = true, backgroundColor = 0xFF0B0E13)
@Composable
private fun SosNoEdgePreview() = Shown(SosState.Blocked(SosBlock.NO_EDGE))

@Preview(widthDp = 390, heightDp = 520, showBackground = true, backgroundColor = 0xFF0B0E13)
@Composable
private fun SosEdgeModePreview() = Shown(SosState.Blocked(SosBlock.EDGE_MODE))

@Preview(widthDp = 390, heightDp = 560, showBackground = true, backgroundColor = 0xFF0B0E13)
@Composable
private fun SosMeshNotReadyPreview() = Shown(SosState.Blocked(SosBlock.MESH, "mesh is not running or the LoRa region is not set"))

@Preview(widthDp = 390, heightDp = 480, showBackground = true, backgroundColor = 0xFF0B0E13)
@Composable
private fun SosTestedPreview() = Shown(SosState.Tested(FakeSotreusData.sosRun.text, FakeSotreusData.sosSetup.targets.map { it.name }, null))

@Preview(widthDp = 390, heightDp = 1000, showBackground = true, backgroundColor = 0xFF0B0E13)
@Composable
private fun SosOnPreview() = Shown(SosState.Active(FakeSotreusData.sosRun.copy(placeAgeMs = null, text = SosText.build(FakeSotreusData.sosSetup.note, null))))

@Preview(widthDp = 390, heightDp = 960, showBackground = true, backgroundColor = 0xFF0B0E13)
@Composable
private fun SosRepliedPreview() = Shown(SosState.Active(FakeSotreusData.sosRun.copy(repeating = false, reply = FakeSotreusData.sosReply)))

@Preview(widthDp = 390, heightDp = 520, showBackground = true, backgroundColor = 0xFF0B0E13)
@Composable
private fun SosEndedPreview() = Shown(SosState.Active(FakeSotreusData.sosRun.copy(repeating = false, safe = FakeSotreusData.sosRun.recipients.filter { it.progress != SosProgress.FAILED })))
