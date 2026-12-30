package app.sotreus.feature.mesh

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.sotreus.core.data.mesh.sos.SosSetup
import app.sotreus.core.data.mesh.sos.SosTarget
import app.sotreus.core.data.service.Notifications
import app.sotreus.core.designsystem.theme.SotreusTheme
import app.sotreus.core.ui.BackTopBar
import app.sotreus.core.ui.ConfirmDialog
import app.sotreus.core.ui.GhostButton
import app.sotreus.core.ui.MonoLabel
import app.sotreus.core.ui.NoteField
import app.sotreus.core.ui.PrimaryButton
import app.sotreus.core.ui.ScreenColumn
import app.sotreus.core.ui.ScreenTitle
import app.sotreus.core.ui.SwitchRow
import app.sotreus.core.ui.WarningBanner
import app.sotreus.core.ui.rememberNotificationAccess
import app.sotreus.edge.protocol.mesh.MeshText
import app.sotreus.edge.protocol.mesh.SosText

/** SOS setup (mock M9): who receives it and the note. Nothing is sent from here. */
@Composable
internal fun SosSetupScreen(onBack: () -> Unit, vm: SosViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    /** Known at once after Android's prompt; [SosUi.locationAllowed] follows a few seconds later. */
    var located by remember { mutableStateOf(vm.hasLocationPermission()) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { located = vm.hasLocationPermission() }
    val notify = rememberNotificationAccess(Notifications.CHANNEL_SOS)
    SosSetupContent(
        state, onBack, onSave = { vm.save(it, onBack) },
        locationAllowed = located || state.locationAllowed,
        onAllowLocation = { ask.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) },
        notificationsShown = notify.shown, onAllowNotifications = notify.request,
    )
}

@Composable
internal fun SosSetupContent(
    state: SosUi,
    onBack: () -> Unit,
    onSave: (SosSetup) -> Unit = {},
    locationAllowed: Boolean = true,
    onAllowLocation: () -> Unit = {},
    notificationsShown: Boolean = true,
    onAllowNotifications: () -> Unit = {},
) {
    val c = SotreusTheme.colors
    var targets by remember(state.setup) { mutableStateOf(state.setup.targets) }
    var note by remember(state.setup) { mutableStateOf(state.setup.note) }
    /** Anyone could read this one: asked about first, with the channel's name. */
    var asking by remember { mutableStateOf<Pair<SosTarget, String>?>(null) }
    val config = state.config
    val primary = config?.takeIf { it.channels.isNotEmpty() }?.sosTarget(0)
    val primaryChannel = stringResource(R.string.sos_setup_primary)
    val full = targets.size >= SosSetup.MAX_TARGETS

    fun choose(t: SosTarget, on: Boolean, readers: String?) {
        when {
            !on -> targets = targets.filterNot { it.key == t.key }
            full -> Unit
            readers != null -> asking = t to readers
            else -> targets = targets + t
        }
    }

    ScreenColumn(top = SotreusTheme.spacing.screenH) {
        BackTopBar(onBack = onBack, title = stringResource(R.string.mesh_title))
        ScreenTitle(stringResource(R.string.sos_setup_title))
        SosSafetyLine()
        Text(stringResource(R.string.sos_setup_location), style = SotreusTheme.typography.caption, color = c.textDim)
        if (!locationAllowed) {
            WarningBanner(stringResource(R.string.sos_setup_no_location))
            GhostButton(stringResource(R.string.sos_setup_allow_location), onAllowLocation)
        }

        // What was chosen earlier but is no longer offered stays listed, so it can be taken out.
        val nodes = state.nodes.map { it.sosTarget() }
        val channels = config?.channels?.indices?.map { config.sosTarget(it) }.orEmpty()
        val goneNodes = targets.filter { t -> !t.isChannel && nodes.none { it.key == t.key } }
        val goneChannels = targets.filter { t -> t.isChannel && channels.none { it.key == t.key } }

        MonoLabel(stringResource(R.string.sos_setup_nodes))
        if (nodes.isEmpty() && goneNodes.isEmpty()) Text(stringResource(R.string.sos_setup_nodes_none), style = SotreusTheme.typography.caption, color = c.textDim)
        Column {
            state.nodes.forEach { n ->
                val t = n.sosTarget()
                // Without the node's key the message is encrypted for the primary channel only.
                val readers = primary?.name?.takeIf { !n.hasKey }
                Recipient(t, targets, full, if (n.hasKey) stringResource(R.string.mesh_encrypted) else stringResource(R.string.sos_setup_no_key, readers ?: primaryChannel)) {
                    // Asks too while the Edge's channels are not known: the primary one may be public.
                    choose(t, it, (readers ?: primaryChannel).takeIf { !n.hasKey && primary?.isPublic != false })
                }
            }
            goneNodes.forEach { t -> Recipient(t, targets, full, stringResource(R.string.sos_setup_not_favourite)) { choose(t, it, null) } }
        }
        MonoLabel(stringResource(R.string.sos_setup_channels))
        if (config == null) Text(stringResource(R.string.sos_setup_channels_away), style = SotreusTheme.typography.caption, color = c.textDim)
        Column {
            channels.forEach { t ->
                Recipient(t, targets, full, stringResource(if (t.isPublic) R.string.sos_setup_public else R.string.mesh_key_private)) { choose(t, it, t.name.takeIf { t.isPublic }) }
            }
            goneChannels.forEach { t ->
                Recipient(t, targets, full, stringResource(if (config == null) R.string.sos_channel else R.string.sos_setup_channel_gone)) { choose(t, it, null) }
            }
        }
        if (full) Text(stringResource(R.string.sos_setup_full, SosSetup.MAX_TARGETS), style = SotreusTheme.typography.caption, color = c.textDim)

        NoteField(note, { note = MeshText.clip(it, SosText.NOTE_MAX_BYTES) }, stringResource(R.string.sos_setup_note_hint), stringResource(R.string.sos_setup_note))
        MonoLabel(stringResource(R.string.sos_what_is_sent))
        SosMessage(state.text(note))
        if (locationAllowed) SosPlaceNote(state.copy(locationAllowed = true))
        PrimaryButton(stringResource(R.string.mesh_save), { onSave(SosSetup(targets, note.trim())) }, enabled = targets.isNotEmpty() || state.setup.targets.isNotEmpty())

        if (!notificationsShown) {
            WarningBanner(stringResource(R.string.sos_setup_notify))
            GhostButton(stringResource(R.string.sos_setup_notify_allow), onAllowNotifications)
        }
    }
    asking?.let { (t, readers) ->
        ConfirmDialog(
            stringResource(R.string.sos_public_title), stringResource(R.string.sos_public_body, readers),
            stringResource(R.string.sos_public_add, t.name), stringResource(R.string.mesh_cancel),
            onConfirm = { targets = targets + t; asking = null }, onDismiss = { asking = null }, destructive = false,
        )
    }
}

@Composable
private fun Recipient(t: SosTarget, chosen: List<SosTarget>, full: Boolean, subtitle: String, onChange: (Boolean) -> Unit) {
    val on = chosen.any { it.key == t.key }
    SwitchRow(t.name, on, onChange, subtitle = subtitle, enabled = on || !full)
}

/** Said in setup and on the SOS screen, word for word (issue 6). */
@Composable
internal fun SosSafetyLine() = Text(stringResource(R.string.sos_safety), style = SotreusTheme.typography.body, color = SotreusTheme.colors.textSoft)

/** Under the message: that a place is still being looked for, or that it would go without one. */
@Composable
internal fun SosPlaceNote(state: SosUi) {
    if (state.place != null) return
    val text = when {
        !state.locationAllowed -> R.string.sos_setup_no_location
        state.locating -> R.string.sos_locating
        else -> R.string.sos_ready_no_place
    }
    Text(stringResource(text), style = SotreusTheme.typography.caption, color = SotreusTheme.colors.textDim)
}

/** The message exactly as it goes out. */
@Composable
internal fun SosMessage(text: String) {
    val c = SotreusTheme.colors
    Text(
        text, style = SotreusTheme.typography.monoValue, color = c.text,
        modifier = Modifier.fillMaxWidth().background(c.surface, SotreusTheme.shapes.panel).border(1.dp, c.line, SotreusTheme.shapes.panel).padding(SotreusTheme.spacing.xxl),
    )
}

@Preview(widthDp = 390, heightDp = 1180, showBackground = true, backgroundColor = 0xFF0B0E13)
@Composable
private fun SosSetupPreview() {
    SotreusTheme { SosSetupContent(sosPreview(), {}) }
}

/** The Edge was not reached in this run, and this phone's location is off. */
@Preview(widthDp = 390, heightDp = 1180, showBackground = true, backgroundColor = 0xFF0B0E13)
@Composable
private fun SosSetupAwayPreview() {
    SotreusTheme { SosSetupContent(sosPreview().copy(config = null, nodes = emptyList(), place = null), {}, locationAllowed = false, notificationsShown = false) }
}
