package org.amoradi.syncopoli.ui

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Article
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.amoradi.syncopoli.R
import org.amoradi.syncopoli.data.Direction
import org.amoradi.syncopoli.data.Outcome
import org.amoradi.syncopoli.data.Profile
import org.amoradi.syncopoli.data.Repo
import org.amoradi.syncopoli.data.RunRecord
import org.amoradi.syncopoli.data.Trigger
import org.amoradi.syncopoli.sync.LiveStatus
import org.amoradi.syncopoli.sync.SyncScheduler

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(nav: Navigator, name: String) {
    val hostPrompt = rememberHostKeyPrompt()
    val ctx = LocalContext.current
    val profiles by Repo.profiles.profiles.collectAsStateWithLifecycle()
    val history by Repo.profiles.history.collectAsStateWithLifecycle()
    val live by LiveStatus.live.collectAsStateWithLifecycle()
    val busyFlow = remember { SyncScheduler.busy(ctx) }
    val busy by busyFlow.collectAsStateWithLifecycle(false)
    val profile = profiles.firstOrNull { it.name == name }
    if (profile == null) {
        LaunchedEffect(Unit) { nav.pop() }
        return
    }
    val runs = history.filter { it.profile == name }
    val mine = live?.takeIf { it.profile == name }
    var menu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(profile.name) },
                navigationIcon = { IconButton(onClick = nav::pop) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.profile_back)) } },
                actions = {
                    IconButton(onClick = { nav.push(Screen.Edit(name)) }) { Icon(Icons.Rounded.Edit, stringResource(R.string.profile_edit)) }
                    IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.profile_more)) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.profile_duplicate)) }, leadingIcon = { Icon(Icons.Rounded.ContentCopy, null) },
                            onClick = { menu = false; nav.push(Screen.Edit(null, copyOf = name)) },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.profile_delete)) }, leadingIcon = { Icon(Icons.Rounded.Delete, null) },
                            onClick = { menu = false; confirmDelete = true },
                        )
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 24.dp)) {
            item { RouteCard(profile) }
            item {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    if (mine != null) {
                        LiveProgressCard(mine, onCancel = { SyncScheduler.cancel(ctx) }, showProfile = false)
                    } else {
                        Row {
                            Button(
                                onClick = { SyncScheduler.runNow(ctx, listOf(name)) },
                                enabled = !busy && live == null, modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Rounded.Sync, null)
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(if (busy || live != null) R.string.profile_sync_busy else R.string.profile_sync_now))
                            }
                            Spacer(Modifier.width(8.dp))
                            OutlinedButton(onClick = { nav.push(Screen.Log(name)) }) {
                                Icon(Icons.AutoMirrored.Rounded.Article, null)
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.profile_log))
                            }
                        }
                    }
                }
            }
            runs.firstOrNull()?.takeIf { mine == null && (it.outcome == Outcome.FAILED || it.outcome == Outcome.WARNING) }?.let { last ->
                item { ProblemCard(last, onLog = { nav.push(Screen.Log(name)) }, onCheckServer = { hostPrompt.check() }) }
            }
            item { SectionHeader(stringResource(R.string.profile_history)) }
            if (runs.isEmpty()) {
                item {
                    Text(
                        stringResource(R.string.profile_no_syncs), modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(runs, key = { it.startedAt }) { HistoryRow(it) }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.profile_delete_title, name)) },
            text = { Text(stringResource(R.string.profile_delete_text)) },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; Repo.profiles.delete(name); nav.pop() }) { Text(stringResource(R.string.profile_delete_confirm)) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.profile_delete_keep)) } },
        )
    }
}

@Composable
private fun RouteCard(p: Profile) {
    val settings by Repo.settings.settings.collectAsStateWithLifecycle()
    val server = settings.serverAddress
    val serverLabel = if (p.direction == Direction.OUTGOING) {
        if (server.isBlank()) stringResource(R.string.profile_to_server_unnamed) else stringResource(R.string.profile_to_server, server)
    } else {
        if (server.isBlank()) stringResource(R.string.profile_from_server_unnamed) else stringResource(R.string.profile_from_server, server)
    }
    val (fromLabel, from, toLabel, to) = if (p.direction == Direction.OUTGOING)
        listOf(stringResource(R.string.profile_from_phone), p.sources.joinToString("\n"), serverLabel, p.destination)
    else listOf(serverLabel, p.sources.joinToString("\n"), stringResource(R.string.profile_to_phone), p.destination)
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(16.dp)) {
            PathBlock(fromLabel, from)
            Spacer(Modifier.height(12.dp))
            PathBlock(toLabel, to)
            if (p.rsyncOptions.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                PathBlock(stringResource(R.string.profile_extra_options), p.rsyncOptions)
            }
        }
    }
}

@Composable
private fun PathBlock(label: String, value: String) {
    Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(value, style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace))
}

@Composable
private fun ProblemCard(run: RunRecord, onLog: () -> Unit, onCheckServer: () -> Unit) {
    val st = outcomeStyle(run.outcome)
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (run.outcome == Outcome.FAILED) MaterialTheme.colorScheme.errorContainer
            else MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(st.icon, null, tint = st.color)
                Spacer(Modifier.width(12.dp))
                Text(run.title, style = MaterialTheme.typography.titleSmall)
            }
            run.hint?.let {
                Spacer(Modifier.height(6.dp))
                Text(it, style = MaterialTheme.typography.bodyMedium)
            }
            Row(Modifier.align(Alignment.End)) {
                TextButton(onClick = onLog) { Text(stringResource(R.string.profile_show_log)) }
                if (run.isHostKeyProblem) {
                    Spacer(Modifier.width(8.dp))
                    androidx.compose.material3.Button(onClick = onCheckServer) { Text(stringResource(R.string.profile_check_server)) }
                }
            }
        }
    }
}

@Composable
private fun HistoryRow(run: RunRecord) {
    val ctx = LocalContext.current
    val st = outcomeStyle(run.outcome)
    val scheduled = stringResource(R.string.profile_trigger_scheduled)
    val external = stringResource(R.string.profile_trigger_external)
    val details = buildList {
        add(DateUtils.formatDateTime(ctx, run.startedAt, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH))
        add(formatDuration(((run.endedAt - run.startedAt) / 1000).coerceAtLeast(1)))
        run.bytesTransferred?.takeIf { it > 0 }?.let { add(formatBytes(it)) }
        when (run.trigger) {
            Trigger.SCHEDULED -> add(scheduled)
            Trigger.EXTERNAL -> add(external)
            Trigger.MANUAL -> {}
        }
    }.joinToString(" · ")
    ListItem(
        leadingContent = { Icon(st.icon, null, tint = st.color, modifier = Modifier.size(22.dp)) },
        headlineContent = { Text(run.title) },
        supportingContent = { Text(details) },
    )
    HorizontalDivider(Modifier.padding(start = 56.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
}
