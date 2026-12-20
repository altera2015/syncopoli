package org.amoradi.syncopoli.ui

import org.amoradi.syncopoli.R
import org.amoradi.syncopoli.Msg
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
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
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
import org.amoradi.syncopoli.sync.Root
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
    val res = LocalResources.current
    val scope = rememberCoroutineScope()
    val s by Repo.settings.settings.collectAsStateWithLifecycle()
    var dialog by remember { mutableStateOf<Dialog?>(null) }
    val tick = resumeTick()
    val rooted = remember(tick) { Root.hasSu() }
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
                KeyImport.Result.Error(Msg.of(R.string.key_open_failed), Msg.Raw(e.message ?: e.toString()))
            }
            when (r) {
                KeyImport.Result.Ok -> {
                    update { it.copy(privateKeyPath = tools.importedKey.path) }
                    Toast.makeText(ctx, res.getString(R.string.settings_key_imported), Toast.LENGTH_SHORT).show()
                    if (guidedKeyImport) hostPrompt.check()
                }
                is KeyImport.Result.Error -> dialog = Dialog.Message(r.title.resolve(res), r.text.resolve(res))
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
            Toast.makeText(ctx, res.getString(R.string.settings_export_done), Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            dialog = Dialog.Message(res.getString(R.string.settings_export_failed), e.message ?: e.toString())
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
            val message = if (imp.globals != null) {
                val server = Repo.settings.current.serverAddress.ifBlank { res.getString(R.string.settings_import_server_not_set) }
                res.getQuantityString(R.plurals.settings_import_done_server_text, added, added, server)
            } else {
                res.getQuantityString(R.plurals.settings_import_done_text, added, added)
            }
            dialog = Dialog.Message(res.getString(R.string.settings_import_done_title), message)
        } catch (e: Exception) {
            dialog = Dialog.Message(res.getString(R.string.settings_import_failed), res.getString(R.string.settings_import_failed_text, e.message ?: e.toString()))
        }
    }
    // The server dialogs, each optionally followed by the next step of the guided setup.
    fun askUsername(next: (() -> Unit)? = null) {
        val cur = Repo.settings.current
        dialog = Dialog.Text(
            res.getString(R.string.settings_username_title), cur.username,
            res.getString(if (cur.protocol == Protocol.SSH) R.string.settings_username_hint_ssh else R.string.settings_username_hint_daemon),
            validate = { if (next != null && it.isBlank()) res.getString(R.string.settings_username_required) else null },
        ) { v -> update { it.copy(username = v.trim()) }; next?.invoke() }
    }
    fun askAddress(next: (() -> Unit)? = null) {
        dialog = Dialog.Text(
            res.getString(R.string.settings_address_dialog_title), Repo.settings.current.serverAddress, res.getString(R.string.settings_address_hint),
            validate = { if (next != null && it.isBlank()) res.getString(R.string.settings_address_required) else null },
        ) { v -> update { it.copy(serverAddress = v.trim()) }; next?.invoke() }
    }
    fun askPort(next: (() -> Unit)? = null) {
        val cur = Repo.settings.current
        dialog = Dialog.Text(
            res.getString(R.string.settings_port_title), cur.port.toString(),
            if (next != null) res.getString(if (cur.protocol == Protocol.SSH) R.string.settings_port_hint_ssh else R.string.settings_port_hint_daemon) else null,
            number = true,
            validate = { v -> if (v.trim().toIntOrNull() in 1..65535) null else res.getString(R.string.settings_port_invalid) },
        ) { v -> update { it.copy(port = v.trim().toInt()) }; next?.invoke() }
    }
    fun askProtocol(next: (() -> Unit)? = null) {
        val cur = Repo.settings.current
        dialog = Dialog.Choice(
            res.getString(R.string.settings_protocol_dialog_title),
            listOf(res.getString(R.string.settings_protocol_ssh_option), res.getString(R.string.settings_protocol_daemon)),
            cur.protocol.ordinal,
        ) { i ->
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
            dialog = Dialog.Text(res.getString(R.string.settings_rsync_password_title), Repo.settings.current.rsyncPassword, res.getString(R.string.settings_rsync_password_hint), password = true) { v ->
                update { it.copy(rsyncPassword = v) }
                dialog = Dialog.Message(res.getString(R.string.settings_setup_done_title), res.getString(R.string.settings_setup_done_text))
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
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = { IconButton(onClick = nav::pop) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.settings_back)) } },
                scrollBehavior = scroll,
            )
        },
    ) { padding ->
        LazyColumn(contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 24.dp)) {
            item { SectionHeader(stringResource(R.string.settings_section_server)) }
            item {
                Row(Icons.Rounded.Lan, stringResource(R.string.settings_protocol_title), stringResource(if (s.protocol == Protocol.SSH) R.string.settings_protocol_ssh else R.string.settings_protocol_daemon)) { askProtocol() }
            }
            item {
                Row(Icons.Rounded.Dns, stringResource(R.string.settings_address_title), s.serverAddress.ifBlank { stringResource(R.string.settings_not_set) }, warn = s.serverAddress.isBlank()) { askAddress() }
            }
            item {
                Row(Icons.Rounded.Numbers, stringResource(R.string.settings_port_title), s.port.toString()) { askPort() }
            }
            item {
                Row(Icons.Rounded.Person, stringResource(R.string.settings_username_title), s.username.ifBlank { stringResource(R.string.settings_not_set) }, warn = s.username.isBlank()) { askUsername() }
            }

            item { SectionHeader(stringResource(R.string.settings_section_login)) }
            if (s.protocol == Protocol.SSH) {
                val hasKey = s.privateKeyPath.isNotEmpty()
                item {
                    Row(Icons.Rounded.Key, stringResource(R.string.settings_private_key_title), stringResource(if (hasKey) R.string.settings_private_key_set else R.string.settings_private_key_none)) {
                        importKey.launch(arrayOf("*/*"))
                    }
                }
                if (hasKey) item {
                    Row(Icons.Rounded.Key, stringResource(R.string.settings_remove_key_title), stringResource(R.string.settings_remove_key_text)) {
                        tools.importedKey.delete()
                        update { it.copy(privateKeyPath = "") }
                    }
                }
                item {
                    Row(
                        Icons.Rounded.Lock, stringResource(R.string.settings_ssh_password_title),
                        when {
                            hasKey -> stringResource(R.string.settings_ssh_password_unused)
                            s.sshPassword.isEmpty() -> stringResource(R.string.settings_not_set)
                            else -> "••••••••"
                        },
                    ) {
                        dialog = Dialog.Text(res.getString(R.string.settings_ssh_password_title), s.sshPassword, res.getString(R.string.settings_ssh_password_hint), password = true) { v -> update { it.copy(sshPassword = v) } }
                    }
                }
                item {
                    Row(
                        Icons.Rounded.VerifiedUser, stringResource(R.string.settings_trust_server_title),
                        if (trusted == 0) stringResource(R.string.settings_trust_server_needed) else pluralStringResource(R.plurals.settings_trust_server_count, trusted, trusted),
                        warn = trusted == 0,
                    ) {
                        if (s.serverAddress.isBlank()) {
                            dialog = Dialog.Message(res.getString(R.string.settings_no_server_title), res.getString(R.string.settings_no_server_text))
                            return@Row
                        }
                        hostPrompt.check()
                    }
                }
                if (trusted > 0) item {
                    Row(Icons.Rounded.Security, stringResource(R.string.settings_forget_servers_title), stringResource(R.string.settings_forget_servers_text)) {
                        hostKeys.forgetAll(); trusted = 0
                    }
                }
            } else {
                item {
                    Row(Icons.Rounded.Lock, stringResource(R.string.settings_rsync_password_title), if (s.rsyncPassword.isEmpty()) stringResource(R.string.settings_not_set) else "••••••••") {
                        dialog = Dialog.Text(res.getString(R.string.settings_rsync_password_title), s.rsyncPassword, password = true) { v -> update { it.copy(rsyncPassword = v) } }
                    }
                }
            }

            item { SectionHeader(stringResource(R.string.settings_section_auto_sync)) }
            item {
                Row(
                    Icons.Rounded.Schedule, stringResource(R.string.settings_frequency_title),
                    if (s.frequencyHours <= 0) stringResource(R.string.settings_frequency_off)
                    else pluralStringResource(R.plurals.settings_frequency_every_short, s.frequencyHours, s.frequencyHours),
                ) {
                    dialog = Dialog.Choice(
                        res.getString(R.string.settings_frequency_dialog_title),
                        FREQUENCIES.map { if (it == 0) res.getString(R.string.settings_frequency_off) else res.getQuantityString(R.plurals.settings_frequency_every, it, it) },
                        FREQUENCIES.indexOf(s.frequencyHours).coerceAtLeast(0),
                    ) { i -> update(reschedule = true) { it.copy(frequencyHours = FREQUENCIES[i]) } }
                }
            }
            item {
                SwitchRow(Icons.Rounded.Wifi, stringResource(R.string.settings_wifi_only_title), stringResource(R.string.settings_wifi_only_text), s.wifiOnly) { v ->
                    update(reschedule = true) { it.copy(wifiOnly = v) }
                }
            }
            if (s.wifiOnly) {
                item {
                    Row(Icons.Rounded.WifiFind, stringResource(R.string.settings_wifi_names_title), s.wifiNames.ifBlank { stringResource(R.string.settings_wifi_names_any) }) {
                        dialog = Dialog.Text(res.getString(R.string.settings_wifi_names_dialog_title), s.wifiNames, res.getString(R.string.settings_wifi_names_hint)) { v -> update { it.copy(wifiNames = v.trim()) } }
                    }
                }
                if (s.wifiNameList.isNotEmpty()) item {
                    val fine = remember(tick) { Permissions.hasLocation(ctx) }
                    val bg = remember(tick) { Permissions.hasBackgroundLocation(ctx) }
                    if (!fine) {
                        Row(Icons.Rounded.Warning, stringResource(R.string.settings_location_title), stringResource(R.string.settings_location_text), warn = true) {
                            locationPerm.launch(Manifest.permission.ACCESS_FINE_LOCATION)
                        }
                    } else if (!bg && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        Row(Icons.Rounded.Warning, stringResource(R.string.settings_location_always_title), stringResource(R.string.settings_location_always_text), warn = true) {
                            locationPerm.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                        }
                    }
                }
            }
            item {
                SwitchRow(Icons.Rounded.BatteryChargingFull, stringResource(R.string.settings_charging_only_title), stringResource(R.string.settings_charging_only_text), s.chargerOnly) { v ->
                    update(reschedule = true) { it.copy(chargerOnly = v) }
                }
            }

            item { SectionHeader(stringResource(R.string.settings_section_phone)) }
            item {
                val ok = remember(tick) { Permissions.hasFileAccess(ctx) }
                Row(Icons.Rounded.Folder, stringResource(R.string.settings_file_access_title), stringResource(if (ok) R.string.settings_permission_allowed else R.string.settings_file_access_denied), warn = !ok) {
                    Permissions.fileAccessIntent(ctx)?.let { ctx.startActivity(it) } ?: ctx.startActivity(Permissions.appSettingsIntent(ctx))
                }
            }
            item {
                val ok = remember(tick) { Permissions.hasNotifications(ctx) }
                Row(Icons.Rounded.Notifications, stringResource(R.string.settings_notifications_title), stringResource(if (ok) R.string.settings_permission_allowed else R.string.settings_notifications_denied), warn = !ok) {
                    if (!ok && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
                    else ctx.startActivity(Permissions.appSettingsIntent(ctx))
                }
            }
            item {
                val ok = remember(tick) { Permissions.isBatteryExempt(ctx) }
                Row(Icons.Rounded.Power, stringResource(R.string.settings_battery_title), stringResource(if (ok) R.string.settings_battery_unrestricted else R.string.settings_battery_restricted), warn = !ok) {
                    if (!ok) ctx.startActivity(Permissions.batteryExemptIntent(ctx)) else ctx.startActivity(Permissions.appSettingsIntent(ctx))
                }
            }

            item { SectionHeader(stringResource(R.string.settings_section_advanced)) }
            item {
                Row(Icons.Rounded.Terminal, stringResource(R.string.settings_rsync_options_title), s.rsyncOptions, mono = true) {
                    dialog = Dialog.Text(res.getString(R.string.settings_rsync_options_title), s.rsyncOptions, res.getString(R.string.settings_rsync_options_hint), mono = true) { v -> update { it.copy(rsyncOptions = v.trim()) } }
                }
            }
            // Only offered on a rooted phone, but always shown while on so it can be turned off.
            if (s.asRoot || rooted) item {
                SwitchRow(Icons.Rounded.Security, stringResource(R.string.settings_root_title), stringResource(R.string.settings_root_text), s.asRoot) { v -> update { it.copy(asRoot = v) } }
            }

            item { SectionHeader(stringResource(R.string.settings_section_backup)) }
            item { Row(Icons.Rounded.Upload, stringResource(R.string.settings_export_title), stringResource(R.string.settings_export_text)) { export.launch("syncopoli_export.json") } }
            item { Row(Icons.Rounded.Download, stringResource(R.string.settings_import_title), stringResource(R.string.settings_import_text)) { import.launch(arrayOf("application/json", "text/*", "*/*")) } }

            item { SectionHeader(stringResource(R.string.settings_section_about)) }
            item {
                Row(Icons.Rounded.Info, stringResource(R.string.settings_about_version, BuildConfig.VERSION_NAME), stringResource(R.string.settings_about_text)) {}
            }
        }
    }

    when (val d = dialog) {
        null -> {}
        is Dialog.Text -> TextDialog(d, onDismiss = { dialog = null })
        is Dialog.Choice -> ChoiceDialog(d, onDismiss = { dialog = null })
        Dialog.Fetching -> AlertDialog(
            onDismissRequest = {},
            title = { Text(stringResource(R.string.settings_contacting, s.serverAddress)) },
            text = { Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) { CircularProgressIndicator() } },
            confirmButton = {},
        )
        Dialog.LoginChoice -> AlertDialog(
            onDismissRequest = { dialog = null },
            icon = { Icon(Icons.Rounded.Key, null) },
            title = { Text(stringResource(R.string.settings_login_choice_title)) },
            text = {
                Text(stringResource(R.string.settings_login_choice_text))
            },
            confirmButton = {
                TextButton(onClick = {
                    dialog = null; guidedKeyImport = true
                    importKey.launch(arrayOf("*/*"))
                }) { Text(stringResource(R.string.settings_login_choice_key)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    dialog = Dialog.Text(res.getString(R.string.settings_ssh_password_title), Repo.settings.current.sshPassword, res.getString(R.string.settings_ssh_password_hint), password = true) { v ->
                        update { it.copy(sshPassword = v) }
                        hostPrompt.check()
                    }
                }) { Text(stringResource(R.string.settings_login_choice_password)) }
            },
        )
        is Dialog.Message -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text(d.title) },
            text = { Text(d.text) },
            confirmButton = { TextButton(onClick = { dialog = null }) { Text(stringResource(R.string.settings_ok)) } },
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
        confirmButton = { TextButton(onClick = ::save, enabled = error == null) { Text(stringResource(R.string.settings_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.settings_cancel)) } },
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
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.settings_cancel)) } },
    )
}
