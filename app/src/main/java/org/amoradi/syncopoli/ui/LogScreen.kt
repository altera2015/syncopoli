package org.amoradi.syncopoli.ui

import android.content.Intent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import org.amoradi.syncopoli.R
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.amoradi.syncopoli.data.LogFiles
import org.amoradi.syncopoli.sync.LiveStatus
import org.amoradi.syncopoli.sync.tailText

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogScreen(nav: Navigator, name: String) {
    val ctx = LocalContext.current
    val res = LocalResources.current
    val file = remember(name) { LogFiles.file(ctx.filesDir, name) }
    val live by LiveStatus.live.collectAsStateWithLifecycle()
    val running = live?.profile == name
    var lines by remember { mutableStateOf<List<String>?>(null) }
    val listState = rememberLazyListState()

    // Re-read while this profile is syncing, so the log follows along.
    LaunchedEffect(file, running) {
        while (true) {
            lines = withContext(Dispatchers.IO) { file.tailText().lines() }
            if (!running) break
            delay(1500)
        }
    }
    LaunchedEffect(lines?.size) { lines?.let { if (it.isNotEmpty()) listState.scrollToItem(it.lastIndex) } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.log_title, name)) },
                navigationIcon = { IconButton(onClick = nav::pop) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.log_back_desc)) } },
                actions = {
                    IconButton(onClick = {
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                            .putExtra(Intent.EXTRA_SUBJECT, res.getString(R.string.log_share_subject, name))
                            .putExtra(Intent.EXTRA_TEXT, lines?.joinToString("\n").orEmpty())
                        ctx.startActivity(Intent.createChooser(send, res.getString(R.string.log_share_chooser)))
                    }, enabled = !lines.isNullOrEmpty()) { Icon(Icons.Rounded.Share, stringResource(R.string.log_share_desc)) }
                },
            )
        },
    ) { padding ->
        val l = lines
        when {
            l == null -> {}
            l.all { it.isBlank() } -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.log_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            else -> SelectionContainer(Modifier.padding(padding)) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    items(l) { line ->
                        val error = line.startsWith("rsync error") || line.startsWith("rsync:") || line.startsWith("ERROR") ||
                            line.contains("Exited:") || line.startsWith("@ERROR")
                        Text(
                            line.ifEmpty { " " },
                            fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 16.sp, softWrap = false,
                            color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
    }
}
