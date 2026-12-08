package com.fabiangs.mpvworkstation.terminal

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Backend for a *real* external shell (busybox/Termux-style userland).
 *
 * Android 10+ forbids executing binaries from the app data directory, but files
 * shipped in `lib/<abi>/` are exposed as `nativeLibraryDir` entries that the
 * kernel may execute (that is how Termux-derived tools and proot launchers work
 * when packaged in an APK). This backend therefore looks for a statically linked
 * shell inside `nativeLibraryDir` and runs it, with a hard timeout.
 *
 * No such binary is bundled yet, so [available] is false and the UI/terminal
 * report it as not installed instead of faking a Linux shell. Bundling busybox
 * (or a proot rootfs) is a follow-up described in docs/TERMINAL.md.
 */
class ProcessShellBackend(context: Context) : ShellBackend {

    private val binary: File? = CANDIDATE_NAMES
        .map { name -> File(context.applicationInfo.nativeLibraryDir, name) }
        .firstOrNull { it.isFile && it.canExecute() }

    override val id: String = "process"
    override val displayName: String = "Shell externa"

    override val available: Boolean
        get() = binary != null

    override val description: String
        get() = binary?.let { "ejecutable: ${it.name} (nativeLibraryDir)" }
            ?: "no instalada: coloca busybox/proot como lib/<abi>/libbusybox.so y aparecerá aquí"

    override suspend fun execute(line: String): List<ShellLine> = withContext(Dispatchers.IO) {
        val executable = binary
            ?: return@withContext listOf(failure("shell externa no instalada — ver docs/TERMINAL.md"))

        runCatching {
            coroutineScope {
                val process = ProcessBuilder(executable.absolutePath, "-c", line)
                    .redirectErrorStream(true)
                    .start()
                val output = async { process.inputStream.bufferedReader().readText() }
                val exited = process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)
                if (!exited) {
                    process.destroyForcibly()
                }
                val text = output.await()
                val lines = text.lines().filter { it.isNotEmpty() }.map { output(it) }
                lines + info("exit=${runCatching { process.exitValue() }.getOrDefault(-1)}")
            }
        }.getOrElse { throwable ->
            listOf(failure("fallo al ejecutar: ${throwable.message}"))
        }
    }

    private companion object {
        const val TIMEOUT_SECONDS = 15L
        val CANDIDATE_NAMES = listOf("libbusybox.so", "libsh.so", "libproot.so")
    }
}
