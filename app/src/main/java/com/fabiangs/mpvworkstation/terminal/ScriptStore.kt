package com.fabiangs.mpvworkstation.terminal

import android.content.Context
import java.io.File

/**
 * User scripts live in the app's private files dir (`files/scripts`), one
 * command per line, `#` for comments. `run <name>` feeds them back into the
 * shell line by line.
 */
class ScriptStore(private val context: Context) {

    val directory: File
        get() = File(context.filesDir, "scripts").apply { mkdirs() }

    fun list(): List<File> =
        directory.listFiles { file -> file.isFile && file.name.endsWith(".sh") }
            ?.sortedBy { it.name.lowercase() }
            ?: emptyList()

    fun resolve(name: String): File? {
        val safe = name.substringAfterLast('/')
        if (safe.isBlank() || safe.contains("..")) return null
        val file = File(directory, if (safe.endsWith(".sh")) safe else "$safe.sh")
        return file.takeIf { it.isFile }
    }

    fun read(name: String): String? = resolve(name)?.readText()

    fun write(name: String, content: String): File {
        val safe = name.substringAfterLast('/')
        val file = File(directory, if (safe.endsWith(".sh")) safe else "$safe.sh")
        file.writeText(content)
        return file
    }
}
