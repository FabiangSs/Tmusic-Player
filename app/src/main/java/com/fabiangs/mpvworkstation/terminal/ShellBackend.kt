package com.fabiangs.mpvworkstation.terminal

import android.content.Context

/**
 * A command executor behind the terminal UI.
 *
 * The built-in backend is a real interpreter with its own command set (it is
 * *not* bash and does not pretend to be). A process backend for an external
 * shell (Termux/proot or a bundled busybox) plugs in through the same interface;
 * see docs/TERMINAL.md for the Android execution constraints.
 */
interface ShellBackend {
    val id: String
    val displayName: String

    /** False when the backend's executable/environment is missing. */
    val available: Boolean

    /** Short human description used by the `backend` command. */
    val description: String

    suspend fun execute(line: String): List<ShellLine>
}

/** Everything a built-in command may use. */
class CommandContext(
    val context: Context,
    val runScript: suspend (String) -> List<ShellLine>,
)

interface BuiltinCommand {
    val name: String
    val summary: String
    val usage: String

    suspend fun execute(ctx: CommandContext, args: List<String>): List<ShellLine>
}
