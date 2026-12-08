package com.fabiangs.mpvworkstation.terminal

import android.content.Context
import com.fabiangs.mpvworkstation.terminal.commands.DspCommand
import com.fabiangs.mpvworkstation.terminal.commands.MpvCommand
import com.fabiangs.mpvworkstation.terminal.commands.SystemCommand
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The default backend: a small, real command interpreter (not bash) with a
 * documented command set. Every command talks to real Android/libmpv/DSP APIs.
 */
class BuiltinShellBackend(
    context: Context,
    private val scriptRunner: suspend (String) -> List<ShellLine>,
) : ShellBackend {

    private val scripts = ScriptStore(context)
    private val commandContext = CommandContext(context, scriptRunner)

    private val commands: Map<String, BuiltinCommand> = listOf(
        MpvCommand(),
        SystemCommand(),
        DspCommand(),
    ).associateBy { it.name }

    override val id: String = "builtin"
    override val displayName: String = "mvpsh (intérprete integrado)"
    override val available: Boolean = true
    override val description: String =
        "Intérprete propio con comandos mpv/sys/dsp/run. No es bash ni un shell Linux."

    override suspend fun execute(line: String): List<ShellLine> = withContext(Dispatchers.IO) {
        val parsed = CommandParser.parse(line) ?: return@withContext emptyList()
        when (parsed.name) {
            "help", "?" -> help(parsed.args)
            "echo" -> listOf(output(parsed.args.joinToString(" ")))
            "scripts" -> scripts(parsed.args)
            "run" -> runScript(parsed.args)
            else -> commands[parsed.name]?.execute(commandContext, parsed.args)
                ?: listOf(failure("comando desconocido: ${parsed.name} — prueba 'help'"))
        }
    }

    fun completions(prefix: String): List<String> {
        val names = commands.keys + setOf("help", "echo", "scripts", "run", "clear", "history", "backend")
        return names.filter { it.startsWith(prefix, ignoreCase = true) }.sorted()
    }

    private fun help(args: List<String>): List<ShellLine> {
        if (args.isNotEmpty()) {
            val target = args.first().lowercase()
            val command = commands[target]
            return if (command != null) {
                listOf(info(command.summary), output(command.usage))
            } else {
                shellHelp(target)
            }
        }
        return buildList {
            add(info("Comandos disponibles"))
            add(output("  shell: help, echo, clear, history, backend, scripts, run <nombre>"))
            commands.values.sortedBy { it.name }.forEach { command ->
                add(output("  ${command.name.padEnd(8)} ${command.summary}"))
            }
            add(info("Escribe '<comando>' para ver su uso, p. ej. 'mpv'."))
        }
    }

    private fun shellHelp(target: String): List<ShellLine> = when (target) {
        "clear", "cls" -> listOf(output("clear — limpia la salida del terminal"))
        "history" -> listOf(output("history — muestra el historial de comandos"))
        "backend" -> listOf(output("backend — lista los backends de shell y su disponibilidad"))
        "scripts" -> listOf(output("scripts [list|read <nombre>] — scripts en files/scripts/*.sh"))
        "run" -> listOf(output("run <nombre> — ejecuta un script línea a línea"))
        "echo" -> listOf(output("echo <texto> — imprime el texto"))
        else -> listOf(failure("sin ayuda para '$target'"))
    }

    private fun scripts(args: List<String>): List<ShellLine> = when (args.firstOrNull()?.lowercase()) {
        "read" -> {
            val name = args.getOrNull(1) ?: return listOf(failure("uso: scripts read <nombre>"))
            val content = scripts.read(name)
                ?: return listOf(failure("script no encontrado: $name"))
            content.lines().map { output(it) }
        }

        else -> {
            val files = scripts.list()
            if (files.isEmpty()) {
                listOf(
                    info("No hay scripts en ${scripts.directory.absolutePath}"),
                    output("crea uno con: adb push archivo.sh /data/local/tmp y copia con la terminal, o desde la app"),
                )
            } else {
                files.map { output("  ${it.name}  (${it.length()} bytes)") }
            }
        }
    }

    private suspend fun runScript(args: List<String>): List<ShellLine> {
        val name = args.firstOrNull() ?: return listOf(failure("uso: run <nombre>"))
        val content = scripts.read(name) ?: return listOf(failure("script no encontrado: $name"))
        // Execution goes back through the session, which owns the recursion guard.
        return scriptRunner(content)
    }
}
