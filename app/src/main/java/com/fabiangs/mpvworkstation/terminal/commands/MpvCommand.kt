package com.fabiangs.mpvworkstation.terminal.commands

import com.fabiangs.mpvworkstation.playback.EngineStatus
import com.fabiangs.mpvworkstation.playback.PlaybackEngine
import com.fabiangs.mpvworkstation.terminal.BuiltinCommand
import com.fabiangs.mpvworkstation.terminal.CommandContext
import com.fabiangs.mpvworkstation.terminal.ShellLine
import com.fabiangs.mpvworkstation.terminal.failure
import com.fabiangs.mpvworkstation.terminal.info
import com.fabiangs.mpvworkstation.terminal.output
import com.fabiangs.mpvworkstation.terminal.rows
import com.fabiangs.mpvworkstation.terminal.success
import java.util.Locale

/**
 * Controls the exact same mpv instance the player UI uses. No second client is
 * created here.
 */
class MpvCommand : BuiltinCommand {

    override val name = "mpv"
    override val summary = "Estado y control del motor libmpv compartido"
    override val usage = """
        mpv status | version | file
        mpv play | pause | toggle | stop | next | prev
        mpv seek <segundos | +s | -s>
        mpv volume [0-130]
        mpv load <ruta|url>
        mpv prop get <nombre>
        mpv prop set <nombre> <valor>
        mpv af [show | set <spec> | clear]
        mpv cmd <comando mpv crudo>
    """.trimIndent()

    override suspend fun execute(ctx: CommandContext, args: List<String>): List<ShellLine> {
        if (args.isEmpty()) return listOf(info(usage))
        val state = PlaybackEngine.state.value
        return when (args.first().lowercase()) {
            "status" -> statusLines()
            "version" -> listOf(output(PlaybackEngine.engineDescription()))

            "file" -> listOf(
                output(state.current?.uri ?: "sin archivo cargado"),
                output("título: ${state.current?.title ?: "—"}"),
            )

            "play", "resume" -> {
                PlaybackEngine.resume()
                listOf(success("play"))
            }

            "pause" -> {
                PlaybackEngine.pause()
                listOf(success("pause"))
            }

            "toggle" -> {
                PlaybackEngine.togglePlayPause()
                listOf(success("toggle"))
            }

            "stop" -> {
                PlaybackEngine.stop()
                listOf(success("stop"))
            }

            "next" -> {
                PlaybackEngine.next()
                listOf(success("next"))
            }

            "prev", "previous" -> {
                PlaybackEngine.previous()
                listOf(success("prev"))
            }

            "seek" -> seek(args)

            "volume", "vol" -> volume(args)

            "load" -> {
                val target = args.drop(1).joinToString(" ").trim()
                if (target.isEmpty()) return listOf(failure("uso: mpv load <ruta|url>"))
                PlaybackEngine.runMpvCommand("loadfile \"${target.replace("\"", "\\\"")}\" replace")
                    .fold(
                        onSuccess = { listOf(success("cargado: $target")) },
                        onFailure = { listOf(failure(it.message ?: "error")) },
                    )
            }

            "prop" -> property(args)

            "af" -> audioFilter(args)

            "cmd" -> {
                val raw = args.drop(1).joinToString(" ").trim()
                if (raw.isEmpty()) return listOf(failure("uso: mpv cmd <comando mpv>"))
                PlaybackEngine.runMpvCommand(raw).fold(
                    onSuccess = { listOf(success("ok")) },
                    onFailure = { listOf(failure(it.message ?: "error")) },
                )
            }

            else -> listOf(failure("subcomando desconocido: ${args.first()} (usa: mpv)"))
        }
    }

    private fun statusLines(): List<ShellLine> {
        val state = PlaybackEngine.state.value
        val props = PlaybackEngine.propertySnapshot()
        val status = when (state.engineStatus) {
            EngineStatus.READY -> "READY"
            EngineStatus.INITIALIZING -> "INITIALIZING"
            EngineStatus.UNAVAILABLE -> "UNAVAILABLE (libmpv no incluido)"
            EngineStatus.FAILED -> "FAILED"
            EngineStatus.IDLE -> "IDLE"
        }
        val position = formatTime(state.positionSec)
        val duration = formatTime(state.durationSec)
        return rows(
            listOf(
                "motor" to status,
                "detalle" to (state.statusMessage ?: "—"),
                "archivo" to (state.current?.title ?: "—"),
                "uri" to (state.current?.uri ?: "—"),
                "estado" to if (state.paused) "pausado" else "reproduciendo",
                "posición" to "$position / $duration",
                "volumen" to state.volume.toString(),
                "códec" to (state.codec ?: props["audio-codec-name"] ?: "—"),
                "frecuencia" to (state.sampleRateHz?.let { "$it Hz" } ?: "—"),
                "canales" to (state.channels?.toString() ?: "—"),
                "salida audio" to (state.audioOutRateHz?.let { "$it Hz" } ?: "—"),
                "filtros af" to (state.audioFilters ?: "ninguno"),
                "cola" to "${state.queue.size} pista(s), índice ${state.queueIndex}",
            ),
        )
    }

    private fun seek(args: List<String>): List<ShellLine> {
        val raw = args.getOrNull(1) ?: return listOf(failure("uso: mpv seek <segundos | +s | -s>"))
        val value = raw.removePrefix("+").toDoubleOrNull()
            ?: return listOf(failure("valor inválido: $raw"))
        return when {
            raw.startsWith("+") -> {
                PlaybackEngine.seekBy(value)
                listOf(success("seek +$value s"))
            }

            raw.startsWith("-") -> {
                PlaybackEngine.seekBy(-value)
                listOf(success("seek -$value s"))
            }

            else -> {
                PlaybackEngine.seekTo(value)
                listOf(success("seek $value s"))
            }
        }
    }

    private fun volume(args: List<String>): List<ShellLine> {
        val raw = args.getOrNull(1)
        if (raw == null) {
            return listOf(output("volumen actual: ${PlaybackEngine.state.value.volume}"))
        }
        val value = raw.removeSuffix("%").toIntOrNull()
            ?: return listOf(failure("valor inválido: $raw"))
        if (value !in 0..130) return listOf(failure("rango válido: 0..130"))
        PlaybackEngine.setVolume(value)
        return listOf(success("volumen = $value"))
    }

    private fun property(args: List<String>): List<ShellLine> {
        val action = args.getOrNull(1)?.lowercase()
        return when (action) {
            "get" -> {
                val name = args.getOrNull(2) ?: return listOf(failure("uso: mpv prop get <nombre>"))
                val value = PlaybackEngine.getProperty(name)
                listOf(if (value == null) failure("$name: no disponible") else output("$name = $value"))
            }

            "set" -> {
                val name = args.getOrNull(2) ?: return listOf(failure("uso: mpv prop set <nombre> <valor>"))
                val value = args.drop(3).joinToString(" ")
                PlaybackEngine.setProperty(name, value).fold(
                    onSuccess = { listOf(success("$name = $value")) },
                    onFailure = { listOf(failure(it.message ?: "error")) },
                )
            }

            else -> listOf(failure(usage))
        }
    }

    private fun audioFilter(args: List<String>): List<ShellLine> {
        val action = args.getOrNull(1)?.lowercase() ?: "show"
        return when (action) {
            "show", "list" -> listOf(
                output("af = ${PlaybackEngine.getProperty("af")?.takeIf(String::isNotBlank) ?: "(vacío)"}"),
            )

            "set" -> {
                val spec = args.drop(2).joinToString(" ").trim()
                if (spec.isEmpty()) return listOf(failure("uso: mpv af set <spec ffmpeg>"))
                PlaybackEngine.setAudioFilters(spec).fold(
                    onSuccess = { listOf(success("af = $spec")) },
                    onFailure = { listOf(failure(it.message ?: "error")) },
                )
            }

            "clear", "off" -> PlaybackEngine.setAudioFilters("").fold(
                onSuccess = { listOf(success("filtros eliminados")) },
                onFailure = { listOf(failure(it.message ?: "error")) },
            )

            else -> listOf(failure("uso: mpv af [show|set <spec>|clear]"))
        }
    }

    private fun formatTime(seconds: Double): String {
        if (seconds.isNaN() || seconds < 0) return "--:--"
        val total = seconds.toLong()
        return String.format(Locale.US, "%d:%02d", total / 60, total % 60)
    }
}
