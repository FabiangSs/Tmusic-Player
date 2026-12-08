package com.fabiangs.mpvworkstation.ui.terminal

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.fabiangs.mpvworkstation.terminal.ShellSession
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class TerminalViewModel(application: Application) : AndroidViewModel(application) {

    private val session = ShellSession(application)

    val lines = session.lines
    val history: StateFlow<List<String>> = session.history
    val busy: StateFlow<Boolean> = session.busy
    val backendLabel: String = "${session.activeBackend.displayName} · ${session.backends.size} backends"

    fun submit(input: String) {
        if (input.isBlank()) return
        viewModelScope.launch { session.submit(input) }
    }

    fun clear() = session.clear()

    fun completions(prefix: String): List<String> = session.completions(prefix)
}
