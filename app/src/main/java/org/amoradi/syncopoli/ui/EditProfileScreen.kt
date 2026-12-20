package org.amoradi.syncopoli.ui

import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import org.amoradi.syncopoli.R
import org.amoradi.syncopoli.data.Direction
import org.amoradi.syncopoli.data.Profile
import org.amoradi.syncopoli.data.Repo

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditProfileScreen(nav: Navigator, name: String?, copyOf: String?) {
    val original = remember(name, copyOf) { (name ?: copyOf)?.let { Repo.profiles.find(it) } }
    val isNew = name == null

    var title by rememberSaveable {
        mutableStateOf(
            when {
                copyOf != null && original != null -> Repo.profiles.uniqueName(original.name)
                else -> original?.name ?: ""
            }
        )
    }
    var direction by rememberSaveable { mutableStateOf(original?.direction ?: Direction.OUTGOING) }
    val sources = rememberSaveable(saver = listSaver) { mutableStateListOf(*(original?.sources?.toTypedArray() ?: arrayOf(""))) }
    var destination by rememberSaveable { mutableStateOf(original?.destination ?: "") }
    var options by rememberSaveable { mutableStateOf(original?.rsyncOptions ?: "") }
    var showErrors by rememberSaveable { mutableStateOf(false) }
    val globalOptions = Repo.settings.current.rsyncOptions

    val local = direction == Direction.OUTGOING
    var pickTarget by rememberSaveable { mutableStateOf(-1) } // index into sources, or -2 for destination
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        val path = uri?.let { treeUriToPath(it) } ?: return@rememberLauncherForActivityResult
        when (pickTarget) {
            -2 -> destination = path
            in sources.indices -> sources[pickTarget] = path
            else -> sources.add(path)
        }
    }

    // Index into sources, -2 for the destination, -1 to add a source; null when closed.
    var remoteTarget by rememberSaveable { mutableStateOf<Int?>(null) }
    remoteTarget?.let { target ->
        val current = when (target) {
            -2 -> destination
            in sources.indices -> sources[target]
            else -> ""
        }
        RemoteFolderPicker(
            initial = current,
            onPick = { picked ->
                when (target) {
                    -2 -> destination = picked
                    in sources.indices -> sources[target] = picked
                    else -> if (sources.size == 1 && sources[0].isBlank()) sources[0] = picked else sources.add(picked)
                }
                remoteTarget = null
            },
            onDismiss = { remoteTarget = null },
        )
    }
    val serverReady = Repo.settings.current.isServerConfigured

    val nameTaken = title.isNotBlank() && title != name && Repo.profiles.find(title.trim()) != null
    val errName = when {
        title.isBlank() -> stringResource(R.string.edit_error_name_missing)
        nameTaken -> stringResource(R.string.edit_error_name_taken)
        else -> null
    }
    val errSources = if (sources.none { it.isNotBlank() }) stringResource(R.string.edit_error_no_sources) else null
    val errDest = if (destination.isBlank()) stringResource(R.string.edit_error_no_destination) else null

    fun save() {
        if (errName != null || errSources != null || errDest != null) {
            showErrors = true
            return
        }
        val p = Profile(
            name = title.trim(),
            sources = sources.map { it.trim() }.filter { it.isNotEmpty() },
            destination = destination.trim(),
            rsyncOptions = options.trim(),
            direction = direction,
        )
        Repo.profiles.upsert(p, oldName = name)
        if (isNew) nav.replace(Screen.Profile(p.name)) else {
            nav.pop()
            if (name != p.name) nav.replace(Screen.Profile(p.name))
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(if (isNew) R.string.edit_title_new else R.string.edit_title_edit)) },
                navigationIcon = { IconButton(onClick = nav::pop) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.edit_back)) } },
                actions = { TextButton(onClick = ::save) { Text(stringResource(R.string.edit_save)) } },
            )
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            OutlinedTextField(
                value = title, onValueChange = { title = it }, label = { Text(stringResource(R.string.edit_name)) },
                placeholder = { Text(stringResource(R.string.edit_name_placeholder)) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                isError = showErrors && errName != null,
                supportingText = (if (showErrors || nameTaken) errName else null)?.let { { Text(it) } },
            )

            Column {
                Text(stringResource(R.string.edit_direction), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(bottom = 8.dp))
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = direction == Direction.OUTGOING, onClick = { direction = Direction.OUTGOING },
                        shape = SegmentedButtonDefaults.itemShape(0, 2),
                        icon = { SegmentedButtonDefaults.Icon(direction == Direction.OUTGOING) { Icon(Icons.Rounded.CloudUpload, null) } },
                    ) { Text(stringResource(R.string.edit_direction_outgoing)) }
                    SegmentedButton(
                        selected = direction == Direction.INCOMING, onClick = { direction = Direction.INCOMING },
                        shape = SegmentedButtonDefaults.itemShape(1, 2),
                        icon = { SegmentedButtonDefaults.Icon(direction == Direction.INCOMING) { Icon(Icons.Rounded.CloudDownload, null) } },
                    ) { Text(stringResource(R.string.edit_direction_incoming)) }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(if (local) R.string.edit_sources_local else R.string.edit_sources_remote),
                    style = MaterialTheme.typography.labelLarge,
                )
                sources.forEachIndexed { i, s ->
                    PathField(
                        value = s, onChange = { sources[i] = it },
                        placeholder = if (local) "/storage/emulated/0/DCIM/Camera" else "/home/you/Photos",
                        onPick = if (local) ({ pickTarget = i; picker.launch(null) }) else null,
                        onBrowseServer = if (!local && serverReady) ({ remoteTarget = i }) else null,
                        onRemove = if (sources.size > 1) ({ sources.removeAt(i) }) else null,
                        isError = showErrors && errSources != null && s.isBlank(),
                    )
                }
                if (showErrors && errSources != null) Text(errSources, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (local) {
                        TextButton(onClick = { pickTarget = -1; picker.launch(null) }) {
                            Icon(Icons.Rounded.CreateNewFolder, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.edit_choose_folder))
                        }
                    } else if (serverReady) {
                        TextButton(onClick = { remoteTarget = -1 }) {
                            Icon(Icons.Rounded.Dns, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.edit_browse_server))
                        }
                    }
                    TextButton(onClick = { sources.add("") }) {
                        Icon(Icons.Rounded.Add, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.edit_type_path))
                    }
                }
                Text(
                    stringResource(R.string.edit_sources_help),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(if (local) R.string.edit_destination_remote else R.string.edit_destination_local), style = MaterialTheme.typography.labelLarge)
                PathField(
                    value = destination, onChange = { destination = it },
                    placeholder = if (local) "/srv/photos/phone" else "/storage/emulated/0/Pictures/Server",
                    onPick = if (!local) ({ pickTarget = -2; picker.launch(null) }) else null,
                    onBrowseServer = if (local && serverReady) ({ remoteTarget = -2 }) else null,
                    onRemove = null,
                    isError = showErrors && errDest != null,
                    supporting = when {
                        showErrors && errDest != null -> errDest
                        local && !serverReady -> stringResource(R.string.edit_server_not_set_up)
                        else -> null
                    },
                )
            }

            OutlinedTextField(
                value = options, onValueChange = { options = it }, label = { Text(stringResource(R.string.edit_rsync_options)) },
                placeholder = { Text("--exclude=.thumbnails") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, autoCorrectEnabled = false),
                supportingText = { Text(stringResource(R.string.edit_rsync_options_help, globalOptions)) },
            )

            Button(onClick = ::save, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text(stringResource(R.string.edit_save_profile)) }
        }
    }
}

@Composable
private fun PathField(
    value: String, onChange: (String) -> Unit, placeholder: String,
    onPick: (() -> Unit)?, onRemove: (() -> Unit)?, isError: Boolean, supporting: String? = null,
    onBrowseServer: (() -> Unit)? = null,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = value, onValueChange = onChange, singleLine = true, modifier = Modifier.weight(1f),
            placeholder = { Text(placeholder) }, isError = isError,
            textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
            trailingIcon = when {
                onPick != null -> { { IconButton(onClick = onPick) { Icon(Icons.Rounded.FolderOpen, stringResource(R.string.edit_choose_folder)) } } }
                onBrowseServer != null -> { { IconButton(onClick = onBrowseServer) { Icon(Icons.Rounded.Dns, stringResource(R.string.edit_browse_server)) } } }
                else -> null
            },
            supportingText = supporting?.let { { Text(it) } },
        )
        if (onRemove != null) IconButton(onClick = onRemove) { Icon(Icons.Rounded.Close, stringResource(R.string.edit_remove)) }
    }
}

private val listSaver = androidx.compose.runtime.saveable.listSaver<MutableList<String>, String>(
    save = { it.toList() }, restore = { mutableStateListOf(*it.toTypedArray()) },
)

/** Turns a folder picked with the system picker into the file path rsync needs. */
fun treeUriToPath(uri: Uri): String? {
    val docId = DocumentsContract.getTreeDocumentId(uri) // "primary:DCIM/Camera" or "1234-ABCD:Photos"
    val volume = docId.substringBefore(':')
    val rel = docId.substringAfter(':', "")
    val root = if (volume.equals("primary", ignoreCase = true)) Environment.getExternalStorageDirectory().path else "/storage/$volume"
    return if (rel.isEmpty()) root else "$root/$rel"
}
