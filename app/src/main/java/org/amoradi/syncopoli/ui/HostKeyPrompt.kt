package org.amoradi.syncopoli.ui

import org.amoradi.syncopoli.text
import org.amoradi.syncopoli.R
import org.amoradi.syncopoli.Msg
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.GppMaybe
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.SyncProblem
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.amoradi.syncopoli.data.Protocol
import org.amoradi.syncopoli.data.Repo
import org.amoradi.syncopoli.data.Settings
import org.amoradi.syncopoli.sync.HostKeys

/**
 * Checks the server's SSH host key and walks the user through trusting it: a plain prompt for a
 * server seen for the first time, a red warning when the key differs from the one trusted before.
 */
class HostKeyPrompt internal constructor(private val hostKeys: HostKeys, private val scope: CoroutineScope) {
    internal sealed interface State {
        data object Checking : State
        data class Ask(val settings: Settings, val status: HostKeys.Status) : State
        data object Saving : State
        data class Done(val title: Msg, val text: Msg, val ok: Boolean) : State
    }

    internal var state by mutableStateOf<State?>(null)
    /** Called after the user trusts a key. */
    var onTrusted: () -> Unit = {}

    /**
     * Contacts the server and shows what to do. With [quiet], says nothing unless there is
     * something to decide: no "already trusted" message and no error if the server is offline.
     */
    fun check(quiet: Boolean = false) {
        val s = Repo.settings.current
        if (s.protocol != Protocol.SSH || s.serverAddress.isBlank()) return
        if (!quiet) state = State.Checking
        scope.launch {
            val status = hostKeys.check(s)
            state = when (status) {
                is HostKeys.Status.Trusted -> if (quiet) null else State.Ask(s, status)
                is HostKeys.Status.Unreachable -> if (quiet) null else State.Done(Msg.of(R.string.hostkey_unreachable, s.serverAddress), status.message, ok = false)
                else -> if (quiet && dismissed == key(s, status)) null else State.Ask(s, status)
            }
        }
    }

    internal fun trust(s: Settings, fingerprint: String) {
        state = State.Saving
        scope.launch {
            state = when (val r = hostKeys.trust(s, fingerprint)) {
                is HostKeys.Result.Fingerprint -> {
                    onTrusted()
                    State.Done(Msg.of(R.string.hostkey_trusted), Msg.of(R.string.hostkey_trusted_text, s.serverAddress), ok = true)
                }
                is HostKeys.Result.Error -> State.Done(Msg.of(R.string.hostkey_save_failed), r.message, ok = false)
            }
        }
    }

    internal fun dismiss() {
        (state as? State.Ask)?.let { dismissed = key(it.settings, it.status) }
        state = null
    }

    companion object {
        /** The prompt the user last turned down, so automatic checks don't ask again until the app restarts. */
        private var dismissed: String? = null
        private fun key(s: Settings, status: HostKeys.Status) = "${s.serverAddress}:${s.port}:$status"
    }
}

@Composable
fun rememberHostKeyPrompt(): HostKeyPrompt {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val prompt = remember { HostKeyPrompt(HostKeys(ctx), scope) }
    HostKeyDialogs(prompt)
    return prompt
}

@Composable
private fun HostKeyDialogs(prompt: HostKeyPrompt) {
    when (val st = prompt.state) {
        null -> {}
        HostKeyPrompt.State.Checking, HostKeyPrompt.State.Saving -> AlertDialog(
            onDismissRequest = {},
            title = { Text(stringResource(if (st == HostKeyPrompt.State.Checking) R.string.prompt_contacting else R.string.prompt_saving)) },
            text = { Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) { CircularProgressIndicator() } },
            confirmButton = {},
        )
        is HostKeyPrompt.State.Done -> AlertDialog(
            onDismissRequest = { prompt.state = null },
            icon = { Icon(if (st.ok) Icons.Rounded.CheckCircle else Icons.Rounded.SyncProblem, null) },
            title = { Text(st.title.text()) },
            text = { Text(st.text.text()) },
            confirmButton = { TextButton(onClick = { prompt.state = null }) { Text(stringResource(R.string.prompt_ok)) } },
        )
        is HostKeyPrompt.State.Ask -> when (val status = st.status) {
            is HostKeys.Status.Trusted -> AlertDialog(
                onDismissRequest = { prompt.state = null },
                icon = { Icon(Icons.Rounded.CheckCircle, null) },
                title = { Text(stringResource(R.string.prompt_already_trusted)) },
                text = {
                    Column {
                        Text(stringResource(R.string.prompt_already_trusted_text, st.settings.serverAddress))
                        Fingerprint(status.fingerprint)
                    }
                },
                confirmButton = { TextButton(onClick = { prompt.state = null }) { Text(stringResource(R.string.prompt_ok)) } },
            )
            is HostKeys.Status.New -> AlertDialog(
                onDismissRequest = prompt::dismiss,
                icon = { Icon(Icons.Rounded.NewReleases, null) },
                title = { Text(stringResource(R.string.prompt_new_title)) },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        Text(stringResource(R.string.prompt_new_text, st.settings.serverAddress))
                        Fingerprint(status.fingerprint)
                        CheckHint()
                        Text(stringResource(R.string.prompt_new_footer), style = MaterialTheme.typography.bodyMedium)
                    }
                },
                confirmButton = { TextButton(onClick = { prompt.trust(st.settings, status.fingerprint) }) { Text(stringResource(R.string.prompt_trust)) } },
                dismissButton = { TextButton(onClick = prompt::dismiss) { Text(stringResource(R.string.prompt_not_now)) } },
            )
            is HostKeys.Status.Changed -> AlertDialog(
                onDismissRequest = prompt::dismiss,
                containerColor = MaterialTheme.colorScheme.errorContainer,
                iconContentColor = MaterialTheme.colorScheme.error,
                titleContentColor = MaterialTheme.colorScheme.onErrorContainer,
                textContentColor = MaterialTheme.colorScheme.onErrorContainer,
                icon = { Icon(Icons.Rounded.GppMaybe, null, Modifier.size(56.dp)) },
                title = { Text(stringResource(R.string.prompt_changed_title), fontWeight = FontWeight.Bold) },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            stringResource(R.string.prompt_changed_text, st.settings.serverAddress),
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(stringResource(R.string.prompt_presented_now), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
                        Fingerprint(status.fingerprint)
                        Text(stringResource(R.string.prompt_trusted_before), style = MaterialTheme.typography.labelLarge)
                        status.previous.forEach { Fingerprint(it, struck = true) }
                        Text(stringResource(R.string.prompt_changed_explain))
                        CheckHint()
                    }
                },
                confirmButton = {
                    Button(
                        onClick = prompt::dismiss,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
                    ) { Text(stringResource(R.string.prompt_dont_trust)) }
                },
                dismissButton = {
                    TextButton(onClick = { prompt.trust(st.settings, status.fingerprint) }) {
                        Icon(Icons.Rounded.Warning, null, Modifier.padding(end = 6.dp), tint = MaterialTheme.colorScheme.error)
                        Text(stringResource(R.string.prompt_trust_anyway), color = MaterialTheme.colorScheme.error)
                    }
                },
            )
            is HostKeys.Status.Unreachable -> prompt.state = null
        }
    }
}

@Composable
private fun Fingerprint(fp: String, struck: Boolean = false) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
    ) {
        Text(
            fp, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium,
            textDecoration = if (struck) androidx.compose.ui.text.style.TextDecoration.LineThrough else null,
            modifier = Modifier.padding(12.dp),
        )
    }
}

@Composable
private fun CheckHint() {
    Text(
        stringResource(R.string.prompt_check_hint, stringResource(R.string.prompt_check_command)),
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.padding(bottom = 8.dp),
    )
}
