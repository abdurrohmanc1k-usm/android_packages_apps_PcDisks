package org.lineageos.pcdisks.ui

import android.app.Activity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ViewWeek
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.ViewWeek
import androidx.compose.material.icons.outlined.WifiTetheringError
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.focusable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.lineageos.pcdisks.DisksViewModel
import org.lineageos.pcdisks.LoadState
import org.lineageos.pcdisks.Pane
import org.lineageos.pcdisks.R
import org.lineageos.pcdisks.core.Disk
import org.lineageos.pcdisks.core.DisksCommand
import org.lineageos.pcdisks.core.Shortcuts

@Composable
fun DisksScreen(vm: DisksViewModel) {
    val context = LocalContext.current
    val activity = context as Activity
    val snackbar = remember { SnackbarHostState() }
    val focus = remember { FocusRequester() }

    LaunchedEffect(Unit) { for (action in vm.activityActions) action(activity) }
    LaunchedEffect(Unit) { for (m in vm.messages) snackbar.showSnackbar(context.getString(m.text, *m.args.toTypedArray())) }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    Box(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainer)
            .onPreviewKeyEvent { handleKey(vm, it) }.focusRequester(focus).focusable(),
    ) {
        // Clear of the system bars: the top status bar of the two-bar layout covers a maximized or fullscreen
        // window. The context menu stays outside, its position is in window coordinates.
        Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) { STATE_VIEWS.getValue(vm.loadState)(vm) }
        ContextMenuHost(vm)
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing))
    }
    DisksDialogs(vm)
}

private val STATE_VIEWS: Map<LoadState, @Composable (DisksViewModel) -> Unit> = mapOf(
    LoadState.LOADING to { _ -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingState(R.string.state_loading) } },
    LoadState.UNREACHABLE to { vm ->
        EmptyState(
            Icons.Outlined.WifiTetheringError,
            stringResource(R.string.state_unreachable),
            container = MaterialTheme.colorScheme.errorContainer,
            content = MaterialTheme.colorScheme.onErrorContainer,
        ) {
            FilledTonalButton(onClick = { vm.retry() }) {
                ButtonContent(Icons.Filled.Refresh, R.string.action_retry)
            }
        }
    },
    LoadState.READY to { vm -> ReadyView(vm) },
)

@Composable
private fun ReadyView(vm: DisksViewModel) {
    Row(Modifier.fillMaxSize()) {
        Sidebar(vm)
        Column(Modifier.weight(1f).fillMaxSize().padding(top = 4.dp, end = 8.dp, bottom = 8.dp)) {
            val disk = vm.currentDisk
            HeaderBar(vm, disk)
            Column(Modifier.fillMaxSize().clip(PanelShape).background(MaterialTheme.colorScheme.surface)) {
                JobBar(vm)
                if (disk == null) return@Column EmptyState(Icons.Outlined.Storage, stringResource(R.string.state_no_disks))
                AnimatedContent(
                    vm.pane,
                    transitionSpec = { fadeIn(tween(200, delayMillis = 60)).togetherWith(fadeOut(tween(90))) },
                    label = "pane",
                ) { pane -> PANE_VIEWS.getValue(pane)(vm, disk) }
            }
        }
    }
}

private val PANE_VIEWS: Map<Pane, @Composable (DisksViewModel, Disk) -> Unit> = mapOf(
    Pane.PARTITIONS to { vm, disk -> PartitionsView(vm, disk) },
    Pane.HEALTH to { vm, disk -> HealthView(vm, disk) },
)

/** The panes: outlined icon, and the filled one when selected. */
private val PANES: List<Triple<Pane, Pair<ImageVector, ImageVector>, Int>> = listOf(
    Triple(Pane.PARTITIONS, Icons.Outlined.ViewWeek to Icons.Filled.ViewWeek, R.string.pane_partitions),
    Triple(Pane.HEALTH, Icons.Outlined.MonitorHeart to Icons.Filled.MonitorHeart, R.string.pane_health),
)

@Composable
private fun HeaderBar(vm: DisksViewModel, disk: Disk?) {
    Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        SingleChoiceSegmentedButtonRow {
            PANES.forEachIndexed { index, (pane, icons, label) ->
                val isSelected = vm.pane == pane
                SegmentedButton(
                    selected = isSelected,
                    onClick = { vm.pane = pane },
                    shape = SegmentedButtonDefaults.itemShape(index, PANES.size),
                    icon = { Icon(if (isSelected) icons.second else icons.first, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    label = { Text(stringResource(label)) },
                )
            }
        }
        Spacer(Modifier.weight(1f))
        ToolButton(Icons.Filled.Refresh, R.string.action_refresh) { vm.run(DisksCommand.REFRESH) }
        disk?.let { DiskMenu(vm, it) }
    }
}

/** The disk menu, at the top right of the pane. */
@Composable
private fun DiskMenu(vm: DisksViewModel, disk: Disk) {
    var isOpen by remember { mutableStateOf(false) }
    Box {
        ToolButton(Icons.Filled.MoreVert, R.string.action_disk_menu) { isOpen = true }
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            MenuRows(diskEntries(vm, disk.name)) { isOpen = false }
        }
    }
}

/** While a change runs on the disk: what it is doing. */
@Composable
private fun JobBar(vm: DisksViewModel) {
    val job = vm.job ?: return
    Column(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp).clip(RowShape)
            .background(MaterialTheme.colorScheme.secondaryContainer).padding(horizontal = 20.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onSecondaryContainer)
            Spacer(Modifier.width(12.dp))
            Text(
                stringResource(R.string.job_line, stringResource(job.title), stringResource(STEP_TEXTS.getValue(job.step))),
                style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            val progress = job.progress
            Box(Modifier.weight(1f)) {
                progress?.let { LinearProgressIndicator(progress = { it.fraction }, modifier = Modifier.fillMaxWidth().height(6.dp)) }
                    ?: LinearProgressIndicator(Modifier.fillMaxWidth().height(6.dp))
            }
            progress?.let {
                Text(
                    stringResource(R.string.job_progress, sizeText(it.done), sizeText(it.total)),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(start = 12.dp),
                )
            }
            if (job.isCancellable) TextButton(onClick = vm::cancelJob) { Text(stringResource(R.string.action_stop)) }
        }
    }
}

/** An icon button with a tooltip, for the header. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ToolButton(icon: ImageVector, label: Int, enabled: Boolean = true, onClick: () -> Unit) {
    val text = stringResource(label)
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
        tooltip = { PlainTooltip { Text(text) } },
        state = rememberTooltipState(),
    ) {
        IconButton(onClick = onClick, enabled = enabled) { Icon(icon, contentDescription = text) }
    }
}

private fun handleKey(vm: DisksViewModel, event: KeyEvent): Boolean {
    if (event.type != KeyEventType.KeyDown || vm.dialog != null) return false
    val command = event.toChord()?.let { Shortcuts.commandFor(it, vm.isTyping) } ?: return false
    vm.run(command)
    return true
}
