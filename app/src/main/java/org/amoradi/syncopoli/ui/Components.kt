package org.amoradi.syncopoli.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.amoradi.syncopoli.R
import org.amoradi.syncopoli.data.Outcome
import org.amoradi.syncopoli.sync.LiveSync
import org.amoradi.syncopoli.sync.Phase

/** The live view of a running sync: phase, bar, bytes, speed, time left, current file. */
@Composable
fun LiveProgressCard(live: LiveSync?, onCancel: () -> Unit, modifier: Modifier = Modifier, showProfile: Boolean = true) {
    ElevatedCard(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(Modifier.padding(20.dp)) {
            val title = when {
                live == null -> stringResource(R.string.common_live_starting)
                showProfile && live.count > 1 -> stringResource(R.string.common_live_syncing_profile_batch, live.profile, live.index, live.count)
                showProfile -> stringResource(R.string.common_live_syncing_profile, live.profile)
                else -> stringResource(R.string.common_live_syncing)
            }
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
            Spacer(Modifier.height(4.dp))
            val phaseText = when (live?.phase) {
                null, Phase.CONNECTING -> stringResource(R.string.common_live_connecting)
                Phase.CHECKING -> stringResource(R.string.common_live_comparing)
                Phase.TRANSFERRING -> live.percent?.let { stringResource(R.string.common_live_percent_done, it) } ?: stringResource(R.string.common_live_transferring)
            }
            Text(phaseText, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
            Spacer(Modifier.height(14.dp))

            val pct = live?.percent
            if (live?.phase == Phase.TRANSFERRING && pct != null) {
                val animated by animateFloatAsState(pct / 100f, label = "progress")
                LinearProgressIndicator(
                    progress = { animated },
                    modifier = Modifier.fillMaxWidth().height(8.dp),
                    strokeCap = StrokeCap.Round,
                    gapSize = 0.dp,
                    drawStopIndicator = {},
                )
            } else {
                LinearProgressIndicator(Modifier.fillMaxWidth().height(8.dp), strokeCap = StrokeCap.Round)
            }

            if (live != null && live.phase == Phase.TRANSFERRING) {
                Spacer(Modifier.height(8.dp))
                Text(
                    live.bytesTotal?.let { stringResource(R.string.live_bytes_of, formatBytes(live.bytesDone), formatBytes(it)) } ?: formatBytes(live.bytesDone),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth()) {
                    Stat(stringResource(R.string.common_live_speed), live.bytesPerSecond?.takeIf { it > 0 }?.let { formatRate(it) } ?: "–", Modifier.weight(1f))
                    Stat(stringResource(R.string.common_live_time_left), live.etaSeconds?.let { formatDuration(it) } ?: "–", Modifier.weight(1f))
                    Stat(stringResource(R.string.common_live_files_sent), formatCount(live.filesTransferred), Modifier.weight(1f))
                }
                live.currentFile?.let {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        it, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f),
                        maxLines = 1, overflow = TextOverflow.MiddleEllipsis,
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            OutlinedButton(
                onClick = onCancel, modifier = Modifier.align(Alignment.End),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onPrimaryContainer),
            ) {
                Icon(Icons.Rounded.Close, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.common_cancel))
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f), maxLines = 1)
        Text(value, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onPrimaryContainer, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

data class OutcomeStyle(val icon: ImageVector, val color: Color, val label: String)

@Composable
fun outcomeStyle(o: Outcome): OutcomeStyle = when (o) {
    Outcome.SUCCESS -> OutcomeStyle(Icons.Rounded.CheckCircle, StatusColors.success, stringResource(R.string.common_outcome_synced))
    Outcome.WARNING -> OutcomeStyle(Icons.Rounded.Warning, StatusColors.warning, stringResource(R.string.common_outcome_partly_synced))
    Outcome.FAILED -> OutcomeStyle(Icons.Rounded.Error, MaterialTheme.colorScheme.error, stringResource(R.string.common_outcome_failed))
    Outcome.CANCELLED -> OutcomeStyle(Icons.Rounded.Block, MaterialTheme.colorScheme.onSurfaceVariant, stringResource(R.string.common_outcome_cancelled))
}

/** A round tinted badge holding an icon, used as a list item's leading element. */
@Composable
fun IconBadge(icon: ImageVector, container: Color, content: Color, size: Int = 40) {
    Surface(shape = CircleShape, color = container, modifier = Modifier.size(size.dp)) {
        Box(contentAlignment = Alignment.Center) { Icon(icon, null, tint = content, modifier = Modifier.size((size * 0.55).dp)) }
    }
}

@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier) {
    Text(
        text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 8.dp),
    )
}
