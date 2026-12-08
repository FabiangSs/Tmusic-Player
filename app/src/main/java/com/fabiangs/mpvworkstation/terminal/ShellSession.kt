package com.fabiangs.mpvworkstation.terminal

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Owns terminal state: output buffer, history, busy flag and the list of
 * backends. UI and ViewModel only touch this class.
 */
class ShellSession(context: Context) {

    private val appContext = context.applicationContext

    private val _lines = MutableStateFlow<List<ShellLine>>(emptyList())
    val lines: StateFlow<List<ShellLine>> = _lines.asStateFlow()

    private val _history = MutableStateFlow<List<String>>(emptyList())
    val history: StateFlow<List<String>> = _history.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    val builtin: BuiltinShellBackend
    val backends: List<ShellBackend>

    private var depth = 0
    private val maxDepth = 8

    val activeBackend: ShellBackend
        get() = backends.firstOrNull { it.available } ?: builtin

    init {
        builtin = BuiltinShellBackend(appContext) { text -> executeScript(text) }
        backends = listOf(builtin, ProcessShellBackend(appContext))
        _lines.value = listOf(
            info("MVPSH — intérprete integrado de MPV Audio Workstation"),
            info("Este shell controla el mismo motor libmpv que el reproductor."),
            output("escribe 'help' para ver los comandos, 'backend' para ver los backends"),
        )
    }

    suspend fun submit(input: String) {
        val line = input.trim()
        if (line.isEmpty()) return
        _history.update { (it + line).takeLast(200) }
        append(listOf(ShellLine("❯ $line", LineKind.COMMAND)))
        _busy.value = true
        try {
            executeInternal(line)
        } finally {
            _busy.value = false
        }
    }

    fun clear() {
        _lines.value = emptyList()
    }

    fun completions(prefix: String): List<String> = builtin.completions(prefix)

    private suspend fun executeInternal(line: String) {
        if (depth >= maxDepth) {
            append(listOf(failure("demasiada anidación de scripts")))
            return
        }
        when (line.lowercase()) {
            "clear", "cls" -> {
                clear()
                return
            }

            "history" -> {
                val entries = _history.value
                append(
                    entries.mapIndexed { index, command ->
                        output("%3d  %s".format(index + 1, command))
                    },
                )
                return
            }

            "backend" -> {
                append(
                    backends.map { backend ->
                        output(
                            "${if (backend.available) "[on] " else "[off]"} ${backend.id.padEnd(8)} ${backend.description}",
                        )
                    },
                )
                return
            }
        }
        depth++
        try {
            append(activeBackend.execute(line))
        } catch (throwable: Throwable) {
            append(listOf(failure(throwable.message ?: throwable::class.java.simpleName)))
        } finally {
            depth--
        }
    }

    /** Used by the `run` command: executes every line and returns its output. */
    private suspend fun executeScript(text: String): List<ShellLine> {
        val collected = mutableListOf<ShellLine>()
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            if (line.lowercase() in setOf("clear", "cls")) continue
            collected += ShellLine("script> $line", LineKind.COMMAND)
            if (depth >= maxDepth) {
                collected += failure("demasiada anidación de scripts")
                continue
            }
            depth++
            try {
                collected += activeBackend.execute(line)
            } catch (throwable: Throwable) {
                collected += failure(throwable.message ?: throwable::class.java.simpleName)
            } finally {
                depth--
            }
        }
        return collected
    }

    private fun append(newLines: List<ShellLine>) {
        if (newLines.isEmpty()) return
        _lines.update { current -> (current + newLines).takeLast(MAX_LINES) }
    }

    private companion object {
        const val MAX_LINES = 2000
    }
}
