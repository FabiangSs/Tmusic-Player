package com.fabiangs.mpvworkstation.ui.player

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fabiangs.mpvworkstation.R
import com.fabiangs.mpvworkstation.model.Track
import com.fabiangs.mpvworkstation.playback.EngineStatus
import com.fabiangs.mpvworkstation.playback.PlaybackState
import com.fabiangs.mpvworkstation.ui.theme.WorkstationColors
import java.util.Locale
import kotlin.math.max

@Composable
fun PlayerScreen(viewModel: PlayerViewModel = viewModel()) {
    val state by viewModel.playback.collectAsStateWithLifecycle()
    val artwork by viewModel.artwork.collectAsStateWithLifecycle()
    val techInfo by viewModel.techInfo.collectAsStateWithLifecycle()
    val library by viewModel.libraryTracks.collectAsStateWithLifecycle()
    val browser by viewModel.browser.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val scanning by viewModel.scanning.collectAsStateWithLifecycle()

    var showQueue by remember { mutableStateOf(false) }
    var showInfo by remember { mutableStateOf(false) }
    val context = LocalContext.current

    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri -> uri?.let(viewModel::takePersistableFolder) }

    val filePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> uri?.let(viewModel::openDocument) }

    val audioPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted -> if (granted) viewModel.scanLibrary() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        PlayerHeader(state)

        ArtworkPanel(artwork, state)

        TrackHeading(state)

        SeekBar(state, onSeek = viewModel::seekTo)

        TransportRow(
            state = state,
            onPrevious = viewModel::previous,
            onToggle = viewModel::togglePlayPause,
            onStop = viewModel::stop,
            onNext = viewModel::next,
        )

        VolumeRow(volume = state.volume, onChange = viewModel::setVolume)

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(onClick = { filePicker.launch(arrayOf("audio/*", "application/octet-stream")) }) {
                Text(context.getString(R.string.player_open_file))
            }
            OutlinedButton(onClick = { folderPicker.launch(null) }) {
                Text(context.getString(R.string.player_open_folder))
            }
            OutlinedButton(
                onClick = {
                    val needsPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.READ_MEDIA_AUDIO,
                        ) != PackageManager.PERMISSION_GRANTED
                    if (needsPermission) {
                        audioPermission.launch(Manifest.permission.READ_MEDIA_AUDIO)
                    } else {
                        viewModel.scanLibrary()
                    }
                },
            ) {
                Text(
                    if (scanning) "Escaneando…" else context.getString(R.string.player_scan_library),
                )
            }
            OutlinedButton(onClick = { showQueue = true }) {
                Text(context.getString(R.string.player_queue) + " (${state.queue.size})")
            }
            OutlinedButton(onClick = { showInfo = true }) {
                Text(context.getString(R.string.player_info))
            }
        }

        if (library.isNotEmpty()) {
            LibraryPreview(library, onSelect = viewModel::playLibraryTrack)
        }

        Spacer(Modifier.height(8.dp))
    }

    if (showQueue) {
        QueueDialog(
            state = state,
            onSelect = { index ->
                viewModel.playQueueIndex(index)
                showQueue = false
            },
            onDismiss = { showQueue = false },
        )
    }

    if (showInfo) {
        TrackInfoDialog(state = state, techInfo = techInfo, onDismiss = { showInfo = false })
    }

    browser?.let { browserState ->
        BrowserDialog(
            state = browserState,
            onOpenDirectory = viewModel::openDirectory,
            onPlayFile = { entry ->
                viewModel.playEntry(entry)
                viewModel.closeBrowser()
            },
            onUp = viewModel::browseUp,
            onDismiss = viewModel::closeBrowser,
        )
    }

    message?.let { text ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = viewModel::clearMessage,
            confirmButton = {
                TextButton(onClick = viewModel::clearMessage) { Text("OK") }
            },
            title = { Text("Aviso") },
            text = { Text(text) },
        )
    }
}

@Composable
private fun PlayerHeader(state: PlaybackState) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f)) {
            Text(
                "MPV AUDIO WORKSTATION",
                style = MaterialTheme.typography.labelSmall,
                color = WorkstationColors.Accent,
            )
            Text(
                "libmpv · ffmpeg · ndk",
                style = MaterialTheme.typography.bodySmall,
                color = WorkstationColors.TextMuted,
            )
        }
        EngineChip(state)
    }
    if (state.engineStatus == EngineStatus.UNAVAILABLE || state.engineStatus == EngineStatus.FAILED) {
        Surface(
            color = WorkstationColors.SurfaceHigh,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = state.statusMessage ?: "Motor no disponible",
                color = WorkstationColors.Warning,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(10.dp),
            )
        }
    }
}

@Composable
private fun EngineChip(state: PlaybackState) {
    val (label, color) = when (state.engineStatus) {
        EngineStatus.READY -> "READY" to WorkstationColors.Accent
        EngineStatus.INITIALIZING -> "INIT" to WorkstationColors.Secondary
        EngineStatus.UNAVAILABLE -> "NO LIBMPV" to WorkstationColors.Error
        EngineStatus.FAILED -> "FAILED" to WorkstationColors.Error
        EngineStatus.IDLE -> "IDLE" to WorkstationColors.TextMuted
    }
    Surface(color = WorkstationColors.SurfaceHigh, shape = RoundedCornerShape(6.dp)) {
        Text(
            label,
            color = color,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun ArtworkPanel(artwork: ImageBitmap?, state: PlaybackState) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(240.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(WorkstationColors.SurfaceHigh),
        contentAlignment = Alignment.Center,
    ) {
        if (artwork != null) {
            Image(
                bitmap = artwork,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    "♪",
                    fontSize = 56.sp,
                    color = WorkstationColors.Accent,
                )
                Text(
                    if (state.current == null) "—" else "sin carátula",
                    style = MaterialTheme.typography.bodySmall,
                    color = WorkstationColors.TextMuted,
                )
            }
        }
        if (!state.paused && state.current != null) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .height(2.dp),
                color = WorkstationColors.Accent,
                trackColor = WorkstationColors.Outline,
            )
        }
    }
}

@Composable
private fun TrackHeading(state: PlaybackState) {
    Column(Modifier.fillMaxWidth()) {
        Text(
            text = state.current?.title ?: "Nada en reproducción",
            style = MaterialTheme.typography.headlineSmall,
            color = WorkstationColors.TextPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        val subtitle = state.current?.displaySubtitle
        Text(
            text = if (subtitle.isNullOrBlank()) {
                "abre un archivo o escanea la biblioteca"
            } else {
                subtitle
            },
            style = MaterialTheme.typography.bodySmall,
            color = WorkstationColors.TextMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (state.codec != null || state.sampleRateHz != null) {
            Text(
                text = listOfNotNull(
                    state.codec,
                    state.sampleRateHz?.let { "$it Hz" },
                    state.channels?.let { "${it}ch" },
                ).joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = WorkstationColors.Secondary,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

@Composable
private fun SeekBar(state: PlaybackState, onSeek: (Double) -> Unit) {
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }
    val duration = state.durationSec.toFloat().coerceAtLeast(0f)
    val position = if (dragging) dragValue else state.positionSec.toFloat().coerceIn(0f, max(duration, 0f))

    Column(Modifier.fillMaxWidth()) {
        Slider(
            value = position,
            onValueChange = {
                dragging = true
                dragValue = it
            },
            onValueChangeFinished = {
                dragging = false
                onSeek(dragValue.toDouble())
            },
            valueRange = 0f..(if (duration > 0f) duration else 1f),
            enabled = duration > 0f,
            colors = SliderDefaults.colors(
                thumbColor = WorkstationColors.Accent,
                activeTrackColor = WorkstationColors.Accent,
                inactiveTrackColor = WorkstationColors.Outline,
            ),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(formatTime(position.toDouble()), style = MaterialTheme.typography.bodySmall, color = WorkstationColors.TextMuted)
            Text(formatTime(duration.toDouble()), style = MaterialTheme.typography.bodySmall, color = WorkstationColors.TextMuted)
        }
    }
}

@Composable
private fun TransportRow(
    state: PlaybackState,
    onPrevious: () -> Unit,
    onToggle: () -> Unit,
    onStop: () -> Unit,
    onNext: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilledIconButton(onClick = onPrevious, enabled = state.queue.isNotEmpty()) {
            Text("⏮", fontSize = 16.sp)
        }
        FilledIconButton(
            onClick = onToggle,
            enabled = state.hasEngine || state.queue.isNotEmpty(),
            modifier = Modifier.size(56.dp),
        ) {
            Text(if (state.paused) "▶" else "⏸", fontSize = 22.sp)
        }
        FilledIconButton(onClick = onStop) {
            Text("⏹", fontSize = 14.sp)
        }
        FilledIconButton(onClick = onNext, enabled = state.queue.isNotEmpty()) {
            Text("⏭", fontSize = 16.sp)
        }
    }
}

@Composable
private fun VolumeRow(volume: Int, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(
            "VOL",
            style = MaterialTheme.typography.labelSmall,
            color = WorkstationColors.TextMuted,
            modifier = Modifier.width(34.dp),
        )
        Slider(
            value = volume.toFloat(),
            onValueChange = { onChange(it.toInt()) },
            valueRange = 0f..130f,
            modifier = Modifier.weight(1f),
            colors = SliderDefaults.colors(
                thumbColor = WorkstationColors.Secondary,
                activeTrackColor = WorkstationColors.Secondary,
                inactiveTrackColor = WorkstationColors.Outline,
            ),
        )
        Text(
            volume.toString(),
            style = MaterialTheme.typography.bodySmall,
            color = WorkstationColors.TextPrimary,
            textAlign = TextAlign.End,
            modifier = Modifier.width(32.dp),
        )
    }
}

@Composable
private fun LibraryPreview(tracks: List<Track>, onSelect: (Int) -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = WorkstationColors.Surface),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(vertical = 6.dp)) {
            Text(
                "BIBLIOTECA · ${tracks.size} PISTAS",
                style = MaterialTheme.typography.labelSmall,
                color = WorkstationColors.TextMuted,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            )
            tracks.take(8).forEachIndexed { index, track ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(index) }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            track.title,
                            style = MaterialTheme.typography.bodySmall,
                            color = WorkstationColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            track.displaySubtitle.ifBlank { formatTime(track.durationMs / 1000.0) },
                            style = MaterialTheme.typography.bodySmall,
                            color = WorkstationColors.TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        formatTime(track.durationMs / 1000.0),
                        style = MaterialTheme.typography.bodySmall,
                        color = WorkstationColors.TextMuted,
                    )
                }
            }
            if (tracks.size > 8) {
                Text(
                    "… y ${tracks.size - 8} más (usa la cola)",
                    style = MaterialTheme.typography.bodySmall,
                    color = WorkstationColors.TextMuted,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
    }
}

internal fun formatTime(seconds: Double): String {
    if (seconds.isNaN() || seconds < 0) return "--:--"
    val total = seconds.toLong()
    val hours = total / 3600
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, (total % 3600) / 60, total % 60)
    } else {
        String.format(Locale.US, "%d:%02d", total / 60, total % 60)
    }
}
