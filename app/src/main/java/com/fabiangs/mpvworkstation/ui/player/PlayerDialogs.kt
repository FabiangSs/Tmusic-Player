package com.fabiangs.mpvworkstation.ui.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.fabiangs.mpvworkstation.library.FolderEntry
import com.fabiangs.mpvworkstation.model.TechInfo
import com.fabiangs.mpvworkstation.playback.PlaybackState
import com.fabiangs.mpvworkstation.ui.theme.WorkstationColors

@Composable
fun QueueDialog(state: PlaybackState, onSelect: (Int) -> Unit, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = WorkstationColors.Surface,
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp)) {
                Text(
                    "COLA DE REPRODUCCIÓN (${state.queue.size})",
                    style = MaterialTheme.typography.labelSmall,
                    color = WorkstationColors.Accent,
                )
                if (state.queue.isEmpty()) {
                    Text(
                        "La cola está vacía. Reproduce un archivo o una pista de la biblioteca.",
                        style = MaterialTheme.typography.bodySmall,
                        color = WorkstationColors.TextMuted,
                        modifier = Modifier.padding(vertical = 12.dp),
                    )
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                        itemsIndexed(state.queue) { index, track ->
                            val isCurrent = index == state.queueIndex
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelect(index) }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    (index + 1).toString().padStart(2, '0'),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isCurrent) WorkstationColors.Accent else WorkstationColors.TextMuted,
                                    modifier = Modifier.padding(end = 10.dp),
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        track.title,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (isCurrent) WorkstationColors.Accent else WorkstationColors.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (track.displaySubtitle.isNotBlank()) {
                                        Text(
                                            track.displaySubtitle,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = WorkstationColors.TextMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                Text(
                                    formatTime(track.durationMs / 1000.0),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = WorkstationColors.TextMuted,
                                )
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Cerrar") }
                }
            }
        }
    }
}

@Composable
fun TrackInfoDialog(state: PlaybackState, techInfo: TechInfo?, onDismiss: () -> Unit) {
    val rows = buildList {
        add("Motor" to if (state.hasEngine) (state.statusMessage ?: "READY") else (state.statusMessage ?: "no disponible"))
        add("Archivo" to (state.current?.title ?: "—"))
        add("URI" to (state.current?.uri ?: "—"))
        if (state.codec != null) add("Códec (mpv)" to state.codec!!)
        state.sampleRateHz?.let { add("Frecuencia (mpv)" to "$it Hz") }
        state.channels?.let { add("Canales (mpv)" to it.toString()) }
        addAll(techInfo?.rows().orEmpty())
        add("Filtros af" to (state.audioFilters ?: "ninguno"))
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } },
        title = { Text("Información técnica", style = MaterialTheme.typography.titleMedium) },
        text = {
            LazyColumn(modifier = Modifier.heightIn(max = 400.dp)) {
                items(rows) { (key, value) ->
                    Column(Modifier.padding(vertical = 4.dp)) {
                        Text(
                            key.uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            color = WorkstationColors.TextMuted,
                        )
                        Text(
                            value,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = WorkstationColors.TextPrimary,
                        )
                    }
                }
            }
        },
    )
}

@Composable
fun BrowserDialog(
    state: BrowserState,
    onOpenDirectory: (FolderEntry) -> Unit,
    onPlayFile: (FolderEntry) -> Unit,
    onUp: () -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = WorkstationColors.Surface,
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp)) {
                Text(
                    state.title.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = WorkstationColors.Accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (state.loading) {
                    Text(
                        "cargando…",
                        style = MaterialTheme.typography.bodySmall,
                        color = WorkstationColors.TextMuted,
                        modifier = Modifier.padding(vertical = 12.dp),
                    )
                }
                state.error?.let { error ->
                    Text(
                        error,
                        style = MaterialTheme.typography.bodySmall,
                        color = WorkstationColors.Error,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                }
                LazyColumn(modifier = Modifier.heightIn(max = 380.dp)) {
                    if (state.canGoUp) {
                        item {
                            Text(
                                "↩ ..",
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = WorkstationColors.Secondary,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(onClick = onUp)
                                    .padding(vertical = 8.dp),
                            )
                        }
                    }
                    items(state.entries) { entry ->
                        val enabled = entry.isDirectory || entry.isAudio
                        Text(
                            text = if (entry.isDirectory) "▸ ${entry.name}" else "  ${entry.name}",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = when {
                                !enabled -> WorkstationColors.TextMuted
                                entry.isDirectory -> WorkstationColors.TextPrimary
                                else -> WorkstationColors.Accent
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = enabled) {
                                    if (entry.isDirectory) onOpenDirectory(entry) else onPlayFile(entry)
                                }
                                .padding(vertical = 8.dp),
                        )
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Cerrar") }
                }
            }
        }
    }
}
