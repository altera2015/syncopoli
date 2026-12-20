package org.amoradi.syncopoli.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import org.amoradi.syncopoli.R
import org.amoradi.syncopoli.data.UiPrefs
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.SyncProblem
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.amoradi.syncopoli.data.Direction
import org.amoradi.syncopoli.data.Outcome
import org.amoradi.syncopoli.data.Profile
import org.amoradi.syncopoli.data.Repo
import org.amoradi.syncopoli.data.RunRecord
import org.amoradi.syncopoli.sync.LiveStatus
import org.amoradi.syncopoli.sync.LiveSync
import org.amoradi.syncopoli.sync.SyncScheduler

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.font.FontWeight
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.amoradi.syncopoli.data.Protocol
import org.amoradi.syncopoli.sync.ErrorExplainer
import org.amoradi.syncopoli.sync.HostKeys

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(nav: Navigator) {
    val ctx = LocalContext.current
    val res = LocalResources.current
    val profiles by Repo.profiles.profiles.collectAsStateWithLifecycle()
    val history by Repo.profiles.history.collectAsStateWithLifecycle()
    val settings by Repo.settings.settings.collectAsStateWithLifecycle()
    val live by LiveStatus.live.collectAsStateWithLifecycle()
    val waiting by LiveStatus.waiting.collectAsStateWithLifecycle()
    val busyFlow = remember { SyncScheduler.busy(ctx) }
    val busy by busyFlow.collectAsStateWithLifecycle(false)
    val nextFlow = remember { SyncScheduler.nextScheduledRun(ctx) }
    val nextRun by nextFlow.collectAsStateWithLifecycle(null)
    val running = live != null || busy

    // First run: explain what's needed and go straight into the server setup.
    var welcome by remember { mutableStateOf(!settings.isServerConfigured && !welcomeSeen) }
    if (welcome) WelcomeDialog(
        onSetUp = { welcome = false; welcomeSeen = true; ServerSetup.pending = true; nav.push(Screen.Settings) },
        onDismiss = { welcome = false; welcomeSeen = true },
    )

    // Ask about the server's SSH key when it has never been trusted, or a sync failed over it.
    val hostPrompt = rememberHostKeyPrompt()
    val hostKeys = remember { HostKeys(ctx) }
    val tick = resumeTick()
    val hostKeyFailed = profiles.any { p -> history.firstOrNull { it.profile == p.name }?.isHostKeyProblem == true }
    LaunchedEffect(tick, settings.serverAddress, settings.port, settings.protocol, hostKeyFailed, running) {
        if (settings.protocol == Protocol.SSH && settings.isServerConfigured && !running &&
            (hostKeyFailed || !withContext(Dispatchers.IO) { hostKeys.isKnown(settings) })
        ) hostPrompt.check(quiet = true)
    }

    val scroll = TopAppBarDefaults.pinnedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            TopAppBar(
                title = { AppTitle() },
                actions = {
                    IconButton(onClick = { nav.push(Screen.Edit(null)) }) { Icon(Icons.Rounded.Add, stringResource(R.string.home_add_profile_desc)) }
                    IconButton(onClick = { nav.push(Screen.Settings) }) { Icon(Icons.Rounded.Settings, stringResource(R.string.home_settings_desc)) }
                },
                scrollBehavior = scroll,
            )
        },
        floatingActionButton = {
            AnimatedVisibility(profiles.isNotEmpty() && !running, enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
                ExtendedFloatingActionButton(
                    onClick = { SyncScheduler.runNow(ctx) },
                    icon = { Icon(Icons.Rounded.Sync, null) },
                    text = { Text(stringResource(if (profiles.size == 1) R.string.home_sync_now else R.string.home_sync_all)) },
                )
            }
        },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(
                top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 96.dp,
            ),
            modifier = Modifier.fillMaxSize(),
        ) {
            item { SetupCards(nav, settings.isServerConfigured) }
            item {
                Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    if (running) LiveProgressCard(live, onCancel = { SyncScheduler.cancel(ctx) })
                    else IdleSummary(profiles, history, nextRun, settings.frequencyHours, waiting?.let { it.reason to it.at })
                }
            }
            if (profiles.isEmpty()) {
                item { EmptyState(onAdd = { nav.push(Screen.Edit(null)) }) }
            } else {
                item { SectionHeader(stringResource(R.string.home_profiles_header)) }
                items(profiles, key = { it.name }) { p ->
                    ProfileRow(
                        profile = p,
                        last = history.firstOrNull { it.profile == p.name },
                        live = live?.takeIf { it.profile == p.name },
                        canRun = !running,
                        onOpen = { nav.push(Screen.Profile(p.name)) },
                        onRun = { SyncScheduler.runNow(ctx, listOf(p.name)) },
                    )
                }
            }
        }
    }
}

@Composable
private fun IdleSummary(
    profiles: List<Profile>, history: List<RunRecord>, nextRun: Long?, frequencyHours: Int, skipped: Pair<String, Long>?,
) {
    val latest = profiles.mapNotNull { p -> history.firstOrNull { it.profile == p.name } }
    val problems = latest.count { it.outcome == Outcome.FAILED || it.outcome == Outcome.WARNING }
    val cancelled = latest.count { it.outcome == Outcome.CANCELLED }
    val neverRun = profiles.size - latest.size
    val lastGood = history.firstOrNull { it.outcome == Outcome.SUCCESS }?.endedAt
    val (icon, headline, tint) = when {
        profiles.isEmpty() -> Triple(Icons.Rounded.CloudOff, stringResource(R.string.home_status_nothing_to_sync), MaterialTheme.colorScheme.onSurfaceVariant)
        latest.isEmpty() -> Triple(Icons.Rounded.CloudOff, stringResource(R.string.home_status_not_synced), MaterialTheme.colorScheme.onSurfaceVariant)
        problems > 0 -> Triple(
            Icons.Rounded.SyncProblem,
            pluralStringResource(R.plurals.home_status_need_attention, problems, problems),
            MaterialTheme.colorScheme.error,
        )
        cancelled > 0 || neverRun > 0 -> Triple(
            Icons.Rounded.CloudOff,
            stringResource(if (cancelled > 0) R.string.home_status_last_cancelled else R.string.home_status_some_never_synced),
            MaterialTheme.colorScheme.onSurfaceVariant,
        )
        else -> Triple(Icons.Rounded.CloudDone, stringResource(R.string.home_status_all_synced), StatusColors.success)
    }
    OutlinedCard(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(40.dp))
            Spacer(Modifier.width(16.dp))
            Column {
                Text(headline, style = MaterialTheme.typography.titleMedium)
                lastGood?.let { Text(stringResource(R.string.home_last_successful_sync, relativeTime(it)), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                val schedule = when {
                    frequencyHours <= 0 -> stringResource(R.string.home_auto_sync_off)
                    nextRun != null && nextRun - System.currentTimeMillis() > 60_000 -> stringResource(R.string.home_next_auto_sync, relativeTime(nextRun))
                    nextRun != null -> stringResource(R.string.home_auto_sync_due)
                    else -> pluralStringResource(R.plurals.home_auto_sync_every_hours, frequencyHours, frequencyHours)
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                    Icon(Icons.Rounded.Schedule, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(4.dp))
                    Text(schedule, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                skipped?.let { (reason, at) ->
                    Text(
                        stringResource(R.string.home_auto_sync_skipped, relativeTime(at), reason),
                        style = MaterialTheme.typography.bodySmall, color = StatusColors.warning,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ProfileRow(profile: Profile, last: RunRecord?, live: LiveSync?, canRun: Boolean, onOpen: () -> Unit, onRun: () -> Unit) {
    Card(
        onClick = onOpen,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Row(Modifier.padding(start = 16.dp, top = 14.dp, bottom = 14.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            val up = profile.direction == Direction.OUTGOING
            IconBadge(
                if (up) Icons.Rounded.CloudUpload else Icons.Rounded.CloudDownload,
                MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(profile.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    routeSummary(profile), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.MiddleEllipsis,
                )
                Spacer(Modifier.height(4.dp))
                when {
                    live != null -> Text(
                        live.percent?.let { stringResource(R.string.home_row_syncing_percent, it) } ?: stringResource(R.string.home_row_syncing),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                    )
                    last != null -> {
                        val st = outcomeStyle(last.outcome)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(st.icon, null, tint = st.color, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                "${last.title} · ${relativeTime(last.endedAt)}",
                                style = MaterialTheme.typography.labelMedium, color = st.color,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    else -> Text(stringResource(R.string.home_row_never_synced), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (live != null) {
                val pct = live.percent
                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    if (pct != null) CircularProgressIndicator(progress = { pct / 100f }, Modifier.size(28.dp))
                    else CircularProgressIndicator(Modifier.size(28.dp))
                }
            } else {
                IconButton(onClick = onRun, enabled = canRun) { Icon(Icons.Rounded.PlayArrow, stringResource(R.string.home_row_sync_profile_desc, profile.name)) }
            }
        }
    }
}

@Composable
fun routeSummary(p: Profile): String {
    fun short(path: String) = path.removePrefix("/storage/emulated/0/").trimEnd('/').ifEmpty { "/" }
    val src = p.sources.joinToString(", ") { short(it) }
    return if (p.direction == Direction.OUTGOING) stringResource(R.string.home_route_to_server, src, p.destination)
    else stringResource(R.string.home_route_from_server, src, short(p.destination))
}

@Composable
private fun SetupCards(nav: Navigator, serverConfigured: Boolean) {
    val ctx = LocalContext.current
    val res = LocalResources.current
    val tick = resumeTick() // re-read permissions when returning from system settings
    val fileAccess = remember(tick) { Permissions.hasFileAccess(ctx) }
    val notifications = remember(tick) { Permissions.hasNotifications(ctx) }
    val battery = remember(tick) { Permissions.isBatteryExempt(ctx) }

    val legacyStorage = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}

    val ui = remember { UiPrefs(ctx) }
    var hideNotifications by remember { mutableStateOf(ui.isDismissed(UiPrefs.CARD_NOTIFICATIONS)) }
    var hideBackground by remember { mutableStateOf(ui.isDismissed(UiPrefs.CARD_BACKGROUND)) }

    Column(Modifier.padding(horizontal = 16.dp)) {
        if (!serverConfigured) {
            SetupCard(Icons.Rounded.Dns, stringResource(R.string.home_setup_server_title), stringResource(R.string.home_setup_server_text), stringResource(R.string.home_setup_server_action)) {
                ServerSetup.pending = true
                nav.push(Screen.Settings)
            }
        }
        if (!fileAccess) {
            SetupCard(Icons.Rounded.FolderOpen, stringResource(R.string.home_setup_files_title), stringResource(R.string.home_setup_files_text), stringResource(R.string.home_setup_allow)) {
                val i = Permissions.fileAccessIntent(ctx)
                if (i != null) ctx.startActivity(i) else legacyStorage.launch(Permissions.legacyStoragePermissions)
            }
        }
        AnimatedVisibility(!notifications && !hideNotifications && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU, exit = shrinkVertically() + fadeOut()) {
            SetupCard(
                Icons.Rounded.NotificationsActive, stringResource(R.string.home_setup_notifications_title), stringResource(R.string.home_setup_notifications_text), stringResource(R.string.home_setup_notifications_action),
                onDismiss = { ui.dismiss(UiPrefs.CARD_NOTIFICATIONS); hideNotifications = true; laterInSettings(ctx) },
            ) {
                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        AnimatedVisibility(!battery && !hideBackground, exit = shrinkVertically() + fadeOut()) {
            SetupCard(
                Icons.Rounded.BatteryAlert, stringResource(R.string.home_setup_background_title), stringResource(R.string.home_setup_background_text), stringResource(R.string.home_setup_allow),
                onDismiss = { ui.dismiss(UiPrefs.CARD_BACKGROUND); hideBackground = true; laterInSettings(ctx) },
            ) {
                ctx.startActivity(Permissions.batteryExemptIntent(ctx))
            }
        }
    }
}

@Composable
private fun SetupCard(
    icon: ImageVector, title: String, text: String, action: String,
    onDismiss: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    Card(
        Modifier.fillMaxWidth().padding(vertical = 6.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.Top) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onTertiaryContainer)
                Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onTertiaryContainer)
                Row(Modifier.align(Alignment.End)) {
                    if (onDismiss != null) TextButton(onClick = onDismiss) { Text(stringResource(R.string.home_setup_not_now)) }
                    TextButton(onClick = onClick) {
                        Text(action)
                        Spacer(Modifier.width(4.dp))
                        Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}

private fun laterInSettings(ctx: android.content.Context) =
    android.widget.Toast.makeText(ctx, ctx.getString(R.string.home_setup_later_in_settings), android.widget.Toast.LENGTH_LONG).show()

/** The app's logo and name, like the header of Google's apps. */
@Composable
private fun AppTitle() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Image(painterResource(R.drawable.ic_logo), contentDescription = null, modifier = Modifier.size(32.dp))
        Spacer(Modifier.width(12.dp))
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
private fun EmptyState(onAdd: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(Icons.Rounded.FolderOpen, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
        Text(stringResource(R.string.home_empty_title), style = MaterialTheme.typography.titleLarge)
        Text(
            stringResource(R.string.home_empty_text),
            style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FilledTonalButton(onClick = onAdd) {
            Icon(Icons.Rounded.Add, null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.home_empty_add))
        }
    }
}

/** Whether the welcome dialog was shown or turned down since the app started. */
private var welcomeSeen = false

@Composable
private fun WelcomeDialog(onSetUp: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Dns, null) },
        title = { Text(stringResource(R.string.home_welcome_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.home_welcome_intro))
                Text(stringResource(R.string.home_welcome_needs_header), fontWeight = FontWeight.SemiBold)
                Text(stringResource(R.string.home_welcome_needs_list))
                Text(stringResource(R.string.home_welcome_outro))
            }
        },
        confirmButton = { Button(onClick = onSetUp) { Text(stringResource(R.string.home_welcome_set_up)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.home_welcome_later)) } },
    )
}
