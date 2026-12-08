package com.fabiangs.mpvworkstation.ui.player

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.fabiangs.mpvworkstation.library.AudioLibrary
import com.fabiangs.mpvworkstation.library.FolderEntry
import com.fabiangs.mpvworkstation.library.TrackMetadataReader
import com.fabiangs.mpvworkstation.model.TechInfo
import com.fabiangs.mpvworkstation.model.Track
import com.fabiangs.mpvworkstation.playback.PlaybackEngine
import com.fabiangs.mpvworkstation.playback.PlaybackService
import com.fabiangs.mpvworkstation.playback.PlaybackState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class BrowserState(
    val title: String,
    val uri: String,
    val entries: List<FolderEntry> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
    val canGoUp: Boolean = false,
)

class PlayerViewModel(application: Application) : AndroidViewModel(application) {

    private val library = AudioLibrary(application)
    private val metadata = TrackMetadataReader(application)

    val playback: StateFlow<PlaybackState> = PlaybackEngine.state

    private val _libraryTracks = MutableStateFlow<List<Track>>(emptyList())
    val libraryTracks: StateFlow<List<Track>> = _libraryTracks.asStateFlow()

    private val _artwork = MutableStateFlow<ImageBitmap?>(null)
    val artwork: StateFlow<ImageBitmap?> = _artwork.asStateFlow()

    private val _techInfo = MutableStateFlow<TechInfo?>(null)
    val techInfo: StateFlow<TechInfo?> = _techInfo.asStateFlow()

    private val _browser = MutableStateFlow<BrowserState?>(null)
    val browser: StateFlow<BrowserState?> = _browser.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning.asStateFlow()

    private val folderStack = ArrayDeque<Pair<String, String>>()

    init {
        viewModelScope.launch {
            playback.map { it.current?.uri }.distinctUntilChanged().collect { uri ->
                loadExtras(uri)
            }
        }
    }

    // ------------------------------------------------------------------ library

    fun scanLibrary() {
        viewModelScope.launch {
            _scanning.value = true
            library.scanMediaStore()
                .onSuccess { tracks ->
                    _libraryTracks.value = tracks
                    _message.value = "${tracks.size} pistas indexadas"
                }
                .onFailure { error ->
                    _message.value = "No se pudo leer MediaStore: ${error.message}"
                }
            _scanning.value = false
        }
    }

    fun playLibraryTrack(index: Int) {
        val tracks = _libraryTracks.value
        if (index !in tracks.indices) return
        PlaybackEngine.playAll(tracks, index)
        startService()
    }

    fun enqueueLibraryTrack(track: Track) {
        PlaybackEngine.enqueue(listOf(track))
        _message.value = "Añadido a la cola: ${track.title}"
    }

    // ------------------------------------------------------------ file browsing

    fun takePersistableFolder(uri: Uri) {
        val resolver = getApplication<Application>().contentResolver
        runCatching {
            resolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
        openFolder(uri, null)
    }

    fun openFolder(uri: Uri, parentTitle: String?) {
        viewModelScope.launch {
            _browser.value = BrowserState(
                title = parentTitle ?: "Carpeta",
                uri = uri.toString(),
                loading = true,
            )
            library.listChildren(uri)
                .onSuccess { entries ->
                    _browser.value = BrowserState(
                        title = documentsTitle(uri) ?: "Carpeta",
                        uri = uri.toString(),
                        entries = entries,
                        canGoUp = false,
                    )
                }
                .onFailure { error ->
                    _browser.value = BrowserState(
                        title = "Carpeta",
                        uri = uri.toString(),
                        error = error.message,
                    )
                }
        }
    }

    fun openDirectory(entry: FolderEntry) {
        val current = _browser.value ?: return
        folderStack.addLast(current.uri to current.title)
        viewModelScope.launch {
            _browser.value = BrowserState(title = entry.name, uri = entry.uri, loading = true)
            library.listChildren(Uri.parse(entry.uri))
                .onSuccess { children ->
                    _browser.value = BrowserState(
                        title = entry.name,
                        uri = entry.uri,
                        entries = children,
                        canGoUp = true,
                    )
                }
                .onFailure { error ->
                    _browser.value = BrowserState(
                        title = entry.name,
                        uri = entry.uri,
                        error = error.message,
                        canGoUp = true,
                    )
                }
        }
    }

    fun browseUp() {
        val previous = folderStack.removeLastOrNull() ?: return
        viewModelScope.launch {
            library.listChildren(Uri.parse(previous.first))
                .onSuccess { entries ->
                    _browser.value = BrowserState(
                        title = previous.second,
                        uri = previous.first,
                        entries = entries,
                        canGoUp = folderStack.isNotEmpty(),
                    )
                }
                .onFailure { error ->
                    _browser.value = BrowserState(
                        title = previous.second,
                        uri = previous.first,
                        error = error.message,
                        canGoUp = folderStack.isNotEmpty(),
                    )
                }
        }
    }

    fun closeBrowser() {
        _browser.value = null
        folderStack.clear()
    }

    fun playEntry(entry: FolderEntry) {
        viewModelScope.launch {
            val track = library.trackFromDocument(Uri.parse(entry.uri), metadata)
            PlaybackEngine.play(track)
            startService()
        }
    }

    fun openDocument(uri: Uri) {
        viewModelScope.launch {
            val track = library.trackFromDocument(uri, metadata)
            PlaybackEngine.play(track)
            startService()
        }
    }

    // ---------------------------------------------------------------- transport

    fun togglePlayPause() {
        startService()
        PlaybackEngine.togglePlayPause()
    }

    fun next() = PlaybackEngine.next()

    fun previous() = PlaybackEngine.previous()

    fun stop() = PlaybackEngine.stop()

    fun seekTo(seconds: Double) = PlaybackEngine.seekTo(seconds)

    fun setVolume(volume: Int) = PlaybackEngine.setVolume(volume)

    fun playQueueIndex(index: Int) {
        PlaybackEngine.playIndex(index)
        startService()
    }

    fun clearMessage() {
        _message.value = null
    }

    private fun startService() {
        PlaybackService.start(getApplication())
    }

    // ------------------------------------------------------------- track extras

    private fun loadExtras(uri: String?) {
        if (uri == null || !uri.startsWith("content://")) {
            _artwork.value = null
            _techInfo.value = null
            return
        }
        viewModelScope.launch {
            _artwork.value = metadata.artwork(Uri.parse(uri))
            _techInfo.value = metadata.techInfo(Uri.parse(uri))
        }
    }

    private suspend fun documentsTitle(uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val cursor = getApplication<Application>().contentResolver.query(
                uri,
                arrayOf(MediaStore.MediaColumns.DISPLAY_NAME),
                null,
                null,
                null,
            )
            cursor?.use { if (it.moveToFirst()) it.getString(0) else null }
        }.getOrNull()
    }
}
