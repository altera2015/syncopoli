package org.amoradi.syncopoli.ui

import org.amoradi.syncopoli.text
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderShared
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SyncProblem
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.amoradi.syncopoli.R
import org.amoradi.syncopoli.data.Protocol
import org.amoradi.syncopoli.data.Repo
import org.amoradi.syncopoli.data.Settings
import org.amoradi.syncopoli.sync.RemoteBrowser

/**
 * Where the browser is. For SSH, null is the starting choice between the home folder and `/`;
 * "" is the home folder, other relative paths are inside it, absolute paths start with `/`.
 * For the rsync daemon, "" is the module list and other paths start with a module.
 */
internal object RemotePaths {
    fun child(path: String, name: String) = when (path) {
        "" -> name
        "/" -> "/$name"
        else -> "$path/$name"
    }

    fun parent(path: String, ssh: Boolean): String? = when {
        path == "" || path == "/" -> null
        path.startsWith("/") -> path.substringBeforeLast('/').ifEmpty { "/" }
        '/' in path -> path.substringBeforeLast('/')
        else -> ""
    }

    /** How a server path is shown; [path] is a real folder, not the start choice or a top level. */
    fun label(path: String, ssh: Boolean) = when {
        !ssh || path.startsWith("/") -> path
        else -> "~/$path"
    }

    /** What the profile stores: the home folder itself as ".", for rsync. */
    fun stored(path: String) = if (path == "") "." else path

    /** Where to open for a value already typed into a field. */
    fun start(current: String, ssh: Boolean): String? {
        val c = current.trim().trimEnd('/')
        return when {
            c.isEmpty() || c == "." -> if (ssh) null else ""
            ssh && c.startsWith("~/") -> c.removePrefix("~/")
            c == "~" -> ""
            else -> c
        }
    }
}

/** [RemotePaths.label], plus the named places (start choice, module list, home folder) in the app's language. */
@Composable
private fun remotePathLabel(path: String?, ssh: Boolean): String = when {
    path == null -> stringResource(R.string.browse_choose_start)
    path == "" -> stringResource(if (ssh) R.string.browse_home_path else R.string.browse_modules)
    else -> RemotePaths.label(path, ssh)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemoteFolderPicker(initial: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val settings: Settings = remember { Repo.settings.current }
    val ssh = settings.protocol == Protocol.SSH
    val browser = remember { RemoteBrowser(ctx) }
    var path by remember { mutableStateOf(RemotePaths.start(initial, ssh)) }
    var result by remember { mutableStateOf<RemoteBrowser.Result?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var newFolder by remember { mutableStateOf(false) }
    val hostPrompt = rememberHostKeyPrompt()
    hostPrompt.onTrusted = { reload++ }

    LaunchedEffect(path, reload) {
        result = null
        val p = path ?: return@LaunchedEffect
        result = browser.list(settings, p)
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(stringResource(R.string.browse_title, settings.serverAddress), style = MaterialTheme.typography.titleMedium)
                            Text(
                                remotePathLabel(path, ssh), style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.StartEllipsis,
                            )
                        }
                    },
                    navigationIcon = { IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, stringResource(R.string.browse_close)) } },
                    actions = {
                        val p = path
                        if (p != null && !(p == "" && !ssh)) {
                            IconButton(onClick = { newFolder = true }) { Icon(Icons.Rounded.CreateNewFolder, stringResource(R.string.browse_new_folder)) }
                        }
                    },
                )
            },
            bottomBar = {
                val p = path
                Surface(tonalElevation = 3.dp) {
                    Row(
                        Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.browse_cancel)) }
                        Button(
                            onClick = { p?.let { onPick(RemotePaths.stored(it)) } },
                            enabled = p != null && !(p == "" && !ssh) && result is RemoteBrowser.Result.Folders,
                            modifier = Modifier.weight(1f),
                        ) { Text(stringResource(R.string.browse_use_folder)) }
                    }
                }
            },
        ) { padding ->
            Column(Modifier.padding(padding).fillMaxSize()) {
                val p = path
                if (p == null) {
                    // SSH start: the login's home folder or the root of the filesystem.
                    ListItem(
                        modifier = Modifier.clickable { path = "" },
                        leadingContent = { Icon(Icons.Rounded.Home, null) },
                        headlineContent = { Text(stringResource(R.string.browse_home)) },
                        supportingContent = { Text(stringResource(R.string.browse_home_text, settings.username)) },
                    )
                    ListItem(
                        modifier = Modifier.clickable { path = "/" },
                        leadingContent = { Icon(Icons.Rounded.Storage, null) },
                        headlineContent = { Text(stringResource(R.string.browse_root)) },
                        supportingContent = { Text(stringResource(R.string.browse_root_text)) },
                    )
                    return@Column
                }
                RemotePaths.parent(p, ssh).let { parent ->
                    if (parent != null || (ssh && (p == "" || p == "/"))) {
                        ListItem(
                            modifier = Modifier.clickable { path = parent },
                            leadingContent = { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null) },
                            headlineContent = { Text(stringResource(R.string.browse_up)) },
                        )
                        HorizontalDivider()
                    }
                }
                when (val r = result) {
                    null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    is RemoteBrowser.Result.Error -> Column(
                        Modifier.fillMaxSize().padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(Icons.Rounded.SyncProblem, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.error)
                        Spacer(Modifier.height(12.dp))
                        Text(r.title.text(), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                        listOfNotNull(r.hint?.text(), r.detail).joinToString("\n\n").takeIf { it.isNotEmpty() }?.let {
                            Spacer(Modifier.height(8.dp))
                            Text(it, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Spacer(Modifier.height(16.dp))
                        if (r.hostKeyProblem) {
                            Button(onClick = { hostPrompt.check() }) { Text(stringResource(R.string.browse_check_server)) }
                        } else {
                            TextButton(onClick = { reload++ }) { Text(stringResource(R.string.browse_try_again)) }
                        }
                    }
                    is RemoteBrowser.Result.Folders -> if (r.names.isEmpty()) {
                        Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                            Text(
                                stringResource(if (r.modules) R.string.browse_no_modules else R.string.browse_no_folders),
                                color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
                            )
                        }
                    } else {
                        LazyColumn {
                            items(r.names) { name ->
                                ListItem(
                                    modifier = Modifier.clickable { path = RemotePaths.child(p, name) },
                                    leadingContent = {
                                        Icon(
                                            if (r.modules) Icons.Rounded.FolderShared else Icons.Rounded.Folder, null,
                                            tint = MaterialTheme.colorScheme.primary,
                                        )
                                    },
                                    headlineContent = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (newFolder) {
        var name by remember { mutableStateOf("") }
        val focus = remember { FocusRequester() }
        LaunchedEffect(Unit) { focus.requestFocus() }
        val valid = name.isNotBlank() && '/' !in name.trim()
        AlertDialog(
            onDismissRequest = { newFolder = false },
            title = { Text(stringResource(R.string.browse_new_folder_title)) },
            text = {
                Column {
                    Text(stringResource(R.string.browse_new_folder_text), style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = name, onValueChange = { name = it }, singleLine = true, label = { Text(stringResource(R.string.browse_new_folder_name)) },
                        modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    )
                }
            },
            confirmButton = {
                TextButton(enabled = valid, onClick = {
                    newFolder = false
                    path?.let { onPick(RemotePaths.stored(RemotePaths.child(it, name.trim()))) }
                }) { Text(stringResource(R.string.browse_new_folder_use)) }
            },
            dismissButton = { TextButton(onClick = { newFolder = false }) { Text(stringResource(R.string.browse_new_folder_cancel)) } },
        )
    }
}
