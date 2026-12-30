package app.sotreus.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import app.sotreus.core.designsystem.theme.SotreusTheme

/**
 * Awareness | Mesh for the connected Edge, in the same place on Now and Mesh so either leads to the
 * other. Asks first: the Edge restarts, and only one of the two runs at a time.
 */
@Composable
fun EdgeModeToggle(mesh: Boolean, onSwitch: (mesh: Boolean) -> Unit, modifier: Modifier = Modifier) {
    var asking by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val label = stringResource(R.string.edge_mode_a11y)
    SegmentedToggle(
        listOf(false to stringResource(R.string.edge_mode_awareness), true to stringResource(R.string.edge_mode_mesh)),
        mesh, { if (it != mesh) asking = it }, modifier.semantics { contentDescription = label },
    )
    asking?.let { to ->
        ConfirmDialog(
            stringResource(if (to) R.string.edge_mode_to_mesh_title else R.string.edge_mode_to_awareness_title),
            stringResource(if (to) R.string.edge_mode_to_mesh_body else R.string.edge_mode_to_awareness_body),
            stringResource(if (to) R.string.edge_mode_to_mesh else R.string.edge_mode_to_awareness),
            stringResource(R.string.edge_mode_cancel),
            onConfirm = { asking = null; onSwitch(to) }, onDismiss = { asking = null }, destructive = false,
        )
    }
}

@Preview(widthDp = 390, showBackground = true, backgroundColor = 0xFF0B0E13)
@Composable
private fun EdgeModeTogglePreview() {
    SotreusTheme { EdgeModeToggle(mesh = true, {}) }
}
