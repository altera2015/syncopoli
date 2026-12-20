package org.amoradi.syncopoli.ui

import android.Manifest
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Numbers
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Power
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiFind
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.amoradi.syncopoli.BuildConfig
import org.amoradi.syncopoli.data.ExportImport
import org.amoradi.syncopoli.data.Protocol
import org.amoradi.syncopoli.data.Repo
import org.amoradi.syncopoli.data.Settings
import org.amoradi.syncopoli.sync.HostKeys
import org.amoradi.syncopoli.sync.KeyImport
import org.amoradi.syncopoli.sync.SyncScheduler
import org.amoradi.syncopoli.sync.Tools

private sealed interface Dialog {
    data class Text(
        val title: String, val value: String, val hint: String? = null, val password: Boolean = false,
        val number: Boolean = false, val mono: Boolean = false,
        /** Returns why the value can't be saved, or null if it can. */
        val validate: (String) -> String? = { null },
        val save: (String) -> Unit,
    ) : Dialog
    data class Choice(val title: String, val options: List<String>, val selected: Int, val save: (Int) -> Unit) : Dialog
    data object Fetching : Dialog
    /** Guided setup: how to log in over SSH. */
    data object LoginChoice : Dialog
    data class Message(val title: String, val text: String) : Dialog
}

/** Set before opening Settings to be walked through the server fields one dialog at a time. */
object ServerSetup {
    var pending = false
}

private val FREQUENCIES = listOf(0, 1, 3, 6, 8, 12, 24)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(nav: Navigator) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val s by Repo.settings.settings.collectAsStateWithLifecycle()
    var dialog by remember { mutableStateOf<Dialog?>(null) }
    val tick = resumeTick()
    val hostKeys = remember { HostKeys(ctx) }
    val tools = remember { Tools(ctx) }
    var trusted by remember { mutableStateOf(hostKeys.knownHostCount()) }
    val hostPrompt = rememberHostKeyPrompt()
    hostPrompt.onTrusted = { trusted = hostKeys.knownHostCount() }
    // In guided setup, the key import continues to the host key check.
    var guidedKeyImport by remember { mutableStateOf(false) }

    fun update(reschedule: Boolean = false, f: (Settings) -> Settings) {
        Repo.settings.update(f)
        if (reschedule) SyncScheduler.schedule(ctx)
    }

    val keyImport = remember { KeyImport(ctx) }
    val importKey = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val r = try {
                keyImport.import(ctx.contentResolver.openInputStream(uri)!!)
            } catch (e: Exception) {
                KeyImport.Result.Error("Couldn't open the file", e.message ?: e.toString())
            }
            when (r) {
                KeyImport.Result.Ok -> {
                    update { it.copy(privateKeyPath = tools.importedKey.path) }
                    Toast.makeText(ctx, "Key imported", Toast.LENGTH_SHORT).show()
                    if (guidedKeyImport) hostPrompt.check()
                }
                is KeyImport.Result.Error -> dialog = Dialog.Message(r.title, r.text)
            }
            guidedKeyImport = false
        }
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        try {
            ctx.contentResolver.openOutputStream(uri, "wt")!!.use {
                it.write(ExportImport.export(Repo.settings, Repo.profiles.profiles.value).toByteArray())
            }
            Toast.makeText(ctx, "Settings exported", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            dialog = Dialog.Message("Export failed", e.message ?: e.toString())
        }
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        try {
            val text = ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) }
            val imp = ExportImport.parse(text)
            imp.globals?.let { Repo.settings.importValues(it) }
            var added = 0
            for (p in imp.profiles) {
                Repo.profiles.upsert(p.copy(name = if (Repo.profiles.find(p.name) == null) p.name else Repo.profiles.uniqueName(p.name)))
                added++
            }
            SyncScheduler.schedule(ctx)
            dialog = Dialog.Message("Import complete", "Imported $added ${if (added == 1) "profile" else "profiles"}" +
                if (imp.globals != null) ". The server is now ${Repo.settings.current.serverAddress.ifBlank { "not set" }}: check that it's yours before syncing." else ".")
        } catch (e: Exception) {
            dialog = Dialog.Message("Import failed", "This doesn't look like a Syncopoli or Syncopoli++ export. (${e.message})")
        }
    }
    // The server dialogs, each optionally followed by the next step of the guided setup.
    fun askUsername(next: (() -> Unit)? = null) {
        val cur = Repo.settings.current
        dialog = Dialog.Text(
            "Username", cur.username,
            if (cur.protocol == Protocol.SSH) "Your login on the server" else "The user the rsync module allows",
            validate = { if (next != null && it.isBlank()) "Needed to log in" else null },
        ) { v -> update { it.copy(username = v.trim()) }; next?.invoke() }
    }
    fun askAddress(next: (() -> Unit)? = null) {
        dialog = Dialog.Text(
            "Server address", Repo.settings.current.serverAddress, "Host name or IP, e.g. 192.168.1.10",
            validate = { if (next != null && it.isBlank()) "Enter the server's name or IP address" else null },
        ) { v -> update { it.copy(serverAddress = v.trim()) }; next?.invoke() }
    }
    fun askPort(next: (() -> Unit)? = null) {
        val cur = Repo.settings.current
        dialog = Dialog.Text(
            "Port", cur.port.toString(),
            if (next != null) "Usually ${if (cur.protocol == Protocol.SSH) "22 for SSH" else "873 for the rsync daemon"}. Change it only if your server uses another." else null,
            number = true,
            validate = { v -> if (v.trim().toIntOrNull() in 1..65535) null else "Enter a number from 1 to 65535" },
        ) { v -> update { it.copy(port = v.trim().toInt()) }; next?.invoke() }
    }
    fun askProtocol(next: (() -> Unit)? = null) {
        val cur = Repo.settings.current
        dialog = Dialog.Choice("How does the server run rsync?", listOf("rsync over SSH (most common)", "rsync daemon (rsync://)"), cur.protocol.ordinal) { i ->
            val p = Protocol.entries[i]
            // Swap the default port along with the protocol, as the original app did.
            update {
                val port = when {
                    p == Protocol.Rsync && it.port == 22 -> 873
                    p == Protocol.SSH && it.port == 873 -> 22
                    else -> it.port
                }
                it.copy(protocol = p, port = port)
            }
            next?.invoke()
        }
    }
    fun guidedLogin() {
        if (Repo.settings.current.protocol == Protocol.SSH) {
            dialog = Dialog.LoginChoice
        } else {
            dialog = Dialog.Text("rsync password", Repo.settings.current.rsyncPassword, "Leave empty if the module doesn't need one", password = true) { v ->
                update { it.copy(rsyncPassword = v) }
                dialog = Dialog.Message("Server set up", "Next, add a profile on the home screen to choose what to sync.")
            }
        }
    }
    LaunchedEffect(Unit) {
        if (ServerSetup.pending) {
            ServerSetup.pending = false
            askProtocol { askAddress { askPort { askUsername { guidedLogin() } } } }
        }
    }

    val locationPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}

    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = { Text("Settings") },
                navigationIcon = { IconButton(onClick = nav::pop) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
                scrollBehavior = scroll,
            )
        },
    ) { padding ->
        LazyColumn(contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 24.dp)) {
            item { SectionHeader("Server") }
            item {
                Row(Icons.Rounded.Lan, "Protocol", if (s.protocol == Protocol.SSH) "rsync over SSH" else "rsync daemon (rsync://)") { askProtocol() }
            }
            item {
                Row(Icons.Rounded.Dns, "Address", s.serverAddress.ifBlank { "Not set" }, warn = s.serverAddress.isBlank()) { askAddress() }
            }
            item {
                Row(Icons.Rounded.Numbers, "Port", s.port.toString()) { askPort() }
            }
            item {
                Row(Icons.Rounded.Person, "Username", s.username.ifBlank { "Not set" }, warn = s.username.isBlank()) { askUsername() }
            }

            item { SectionHeader("Login") }
            if (s.protocol == Protocol.SSH) {
                val hasKey = s.privateKeyPath.isNotEmpty()
                item {
                    Row(Icons.Rounded.Key, "Private key", if (hasKey) "Imported. Tap to replace" else "None. Tap to import (recommended)") {
                        importKey.launch(arrayOf("*/*"))
                    }
                }
                if (hasKey) item {
                    Row(Icons.Rounded.Key, "Remove private key", "Log in with the password instead") {
                        tools.importedKey.delete()
                        update { it.copy(privateKeyPath = "") }
                    }
                }
                item {
                    Row(
                        Icons.Rounded.Lock, "SSH password",
                        when {
                            hasKey -> "Not used while a key is set"
                            s.sshPassword.isEmpty() -> "Not set"
                            else -> "••••••••"
                        },
                    ) {
                        dialog = Dialog.Text("SSH password", s.sshPassword, "Stored encrypted on this phone. A key is still safer.", password = true) { v -> update { it.copy(sshPassword = v) } }
                    }
                }
                item {
                    Row(
                        Icons.Rounded.VerifiedUser, "Trust server",
                        if (trusted == 0) "Needed once before the first sync" else "$trusted trusted ${if (trusted == 1) "server" else "servers"}. Tap to add",
                        warn = trusted == 0,
                    ) {
                        if (s.serverAddress.isBlank()) {
                            dialog = Dialog.Message("No server", "Enter the server address first.")
                            return@Row
                        }
                        hostPrompt.check()
                    }
                }
                if (trusted > 0) item {
                    Row(Icons.Rounded.Security, "Forget trusted servers", "Use this if the server was reinstalled") {
                        hostKeys.forgetAll(); trusted = 0
                    }
                }
            } else {
                item {
                    Row(Icons.Rounded.Lock, "rsync password", if (s.rsyncPassword.isEmpty()) "Not set" else "••••••••") {
                        dialog = Dialog.Text("rsync password", s.rsyncPassword, password = true) { v -> update { it.copy(rsyncPassword = v) } }
                    }
                }
            }

            item { SectionHeader("Automatic sync") }
            item {
                Row(Icons.Rounded.Schedule, "Frequency", if (s.frequencyHours <= 0) "Off" else "Every ${s.frequencyHours} h") {
                    dialog = Dialog.Choice(
                        "Sync automatically", FREQUENCIES.map { if (it == 0) "Off" else "Every $it ${if (it == 1) "hour" else "hours"}" },
                        FREQUENCIES.indexOf(s.frequencyHours).coerceAtLeast(0),
                    ) { i -> update(reschedule = true) { it.copy(frequencyHours = FREQUENCIES[i]) } }
                }
            }
            item {
                SwitchRow(Icons.Rounded.Wifi, "Only on Wi-Fi", "Skip automatic syncs on mobile data", s.wifiOnly) { v ->
                    update(reschedule = true) { it.copy(wifiOnly = v) }
                }
            }
            if (s.wifiOnly) {
                item {
                    Row(Icons.Rounded.WifiFind, "Only on these networks", s.wifiNames.ifBlank { "Any Wi-Fi network" }) {
                        dialog = Dialog.Text("Wi-Fi network names", s.wifiNames, "Separate names with ;  Leave empty for any network.") { v -> update { it.copy(wifiNames = v.trim()) } }
                    }
                }
                if (s.wifiNameList.isNotEmpty()) item {
                    val fine = remember(tick) { Permissions.hasLocation(ctx) }
                    val bg = remember(tick) { Permissions.hasBackgroundLocation(ctx) }
                    if (!fine) {
                        Row(Icons.Rounded.Warning, "Allow location access", "Android only shows the network name to apps with location access", warn = true) {
                            locationPerm.launch(Manifest.permission.ACCESS_FINE_LOCATION)
                        }
                    } else if (!bg && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        Row(Icons.Rounded.Warning, "Allow location all the time", "Needed to read the network name during automatic syncs. Choose \"Allow all the time\"", warn = true) {
                            locationPerm.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                        }
                    }
                }
            }
            item {
                SwitchRow(Icons.Rounded.BatteryChargingFull, "Only while charging", "Automatic syncs wait for the charger", s.chargerOnly) { v ->
                    update(reschedule = true) { it.copy(chargerOnly = v) }
                }
            }

            item { SectionHeader("Phone") }
            item {
                val ok = remember(tick) { Permissions.hasFileAccess(ctx) }
                Row(Icons.Rounded.Folder, "File access", if (ok) "Allowed" else "Not allowed: syncs can't read your folders", warn = !ok) {
                    Permissions.fileAccessIntent(ctx)?.let { ctx.startActivity(it) } ?: ctx.startActivity(Permissions.appSettingsIntent(ctx))
                }
            }
            item {
                val ok = remember(tick) { Permissions.hasNotifications(ctx) }
                Row(Icons.Rounded.Notifications, "Notifications", if (ok) "Allowed" else "Off: you won't see progress or failures", warn = !ok) {
                    if (!ok && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
                    else ctx.startActivity(Permissions.appSettingsIntent(ctx))
                }
            }
            item {
                val ok = remember(tick) { Permissions.isBatteryExempt(ctx) }
                Row(Icons.Rounded.Power, "Background syncing", if (ok) "Unrestricted" else "Restricted: long automatic syncs may be stopped", warn = !ok) {
                    if (!ok) ctx.startActivity(Permissions.batteryExemptIntent(ctx)) else ctx.startActivity(Permissions.appSettingsIntent(ctx))
                }
            }

            item { SectionHeader("Advanced") }
            item {
                Row(Icons.Rounded.Terminal, "rsync options", s.rsyncOptions, mono = true) {
                    dialog = Dialog.Text("rsync options", s.rsyncOptions, "Used by every profile. Progress options are added automatically.", mono = true) { v -> update { it.copy(rsyncOptions = v.trim()) } }
                }
            }
            item {
                SwitchRow(Icons.Rounded.Security, "Run as root", "Needs a rooted phone; reads any file", s.asRoot) { v -> update { it.copy(asRoot = v) } }
            }

            item { SectionHeader("Backup") }
            item { Row(Icons.Rounded.Upload, "Export settings", "Server settings and profiles, as a JSON file. Passwords are left out") { export.launch("syncopoli_export.json") } }
            item { Row(Icons.Rounded.Download, "Import settings", "Also reads exports from the original Syncopoli") { import.launch(arrayOf("application/json", "text/*", "*/*")) } }

            item { SectionHeader("About") }
            item {
                Row(Icons.Rounded.Info, "Syncopoli++ ${BuildConfig.VERSION_NAME}", "A modernised fork of Syncopoli by Ashkan Moradi. GPLv3. Bundles rsync 3.1.1 and the Dropbear SSH client.") {}
            }
        }
    }

    when (val d = dialog) {
        null -> {}
        is Dialog.Text -> TextDialog(d, onDismiss = { dialog = null })
        is Dialog.Choice -> ChoiceDialog(d, onDismiss = { dialog = null })
        Dialog.Fetching -> AlertDialog(
            onDismissRequest = {},
            title = { Text("Contacting ${s.serverAddress}…") },
            text = { Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) { CircularProgressIndicator() } },
            confirmButton = {},
        )
        Dialog.LoginChoice -> AlertDialog(
            onDismissRequest = { dialog = null },
            icon = { Icon(Icons.Rounded.Key, null) },
            title = { Text("How should this phone log in?") },
            text = {
                Text(
                    "A private key is safer and the usual choice: create one on your computer with ssh-keygen (without a passphrase), add its .pub to ~/.ssh/authorized_keys on the server, and copy the private key file to this phone.\n\nA password works too. It is stored encrypted, but a key is still safer."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    dialog = null; guidedKeyImport = true
                    importKey.launch(arrayOf("*/*"))
                }) { Text("Import key") }
            },
            dismissButton = {
                TextButton(onClick = {
                    dialog = Dialog.Text("SSH password", Repo.settings.current.sshPassword, "Stored encrypted on this phone. A key is still safer.", password = true) { v ->
                        update { it.copy(sshPassword = v) }
                        hostPrompt.check()
                    }
                }) { Text("Use a password") }
            },
        )
        is Dialog.Message -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text(d.title) },
            text = { Text(d.text) },
            confirmButton = { TextButton(onClick = { dialog = null }) { Text("OK") } },
        )
    }
}

@Composable
private fun Row(icon: ImageVector, title: String, value: String, warn: Boolean = false, mono: Boolean = false, onClick: () -> Unit) {
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        leadingContent = { Icon(icon, null, tint = if (warn) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant) },
        headlineContent = { Text(title) },
        supportingContent = {
            Text(
                value, color = if (warn) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                fontFamily = if (mono) FontFamily.Monospace else null,
            )
        },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
    )
}

@Composable
private fun SwitchRow(icon: ImageVector, title: String, summary: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        modifier = Modifier.selectable(selected = checked, role = Role.Switch, onClick = { onChange(!checked) }),
        leadingContent = { Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
        headlineContent = { Text(title) },
        supportingContent = { Text(summary) },
        trailingContent = { Switch(checked = checked, onCheckedChange = null) },
    )
}

@Composable
private fun TextDialog(d: Dialog.Text, onDismiss: () -> Unit) {
    // Focused with the old value selected, so typing replaces it.
    // Keyed on the dialog: in the guided setup one text dialog directly replaces another.
    var value by remember(d) { mutableStateOf(TextFieldValue(d.value, TextRange(0, d.value.length))) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(d) { focus.requestFocus() }
    val error = d.validate(value.text)
    fun save() {
        if (error == null) { onDismiss(); d.save(value.text) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(d.title) },
        text = {
            OutlinedTextField(
                value = value, onValueChange = { value = it }, singleLine = true,
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
                isError = error != null,
                supportingText = (error ?: d.hint)?.let { { Text(it) } },
                visualTransformation = if (d.password) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
                textStyle = if (d.mono) MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace) else MaterialTheme.typography.bodyLarge,
                keyboardOptions = KeyboardOptions(
                    keyboardType = when {
                        d.number -> KeyboardType.Number
                        d.password -> KeyboardType.Password
                        else -> KeyboardType.Uri
                    },
                    autoCorrectEnabled = false,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { save() }),
            )
        },
        confirmButton = { TextButton(onClick = ::save, enabled = error == null) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun ChoiceDialog(d: Dialog.Choice, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(d.title) },
        text = {
            Column {
                d.options.forEachIndexed { i, label ->
                    ListItem(
                        modifier = Modifier.selectable(selected = i == d.selected, role = Role.RadioButton) { onDismiss(); d.save(i) },
                        leadingContent = { RadioButton(selected = i == d.selected, onClick = null) },
                        headlineContent = { Text(label) },
                        colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
