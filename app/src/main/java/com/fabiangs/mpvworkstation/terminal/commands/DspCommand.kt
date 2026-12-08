package com.fabiangs.mpvworkstation.terminal.commands

import com.fabiangs.mpvworkstation.dsp.DspEngine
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

class DspCommand : BuiltinCommand {

    override val name = "dsp"
    override val summary = "Motor DSP nativo (ecualizador paramétrico)"
    override val usage = """
        dsp status
        dsp bands
        dsp set <índice> <ganancia_db>
        dsp setband <índice> <freq_hz> <ganancia_db> <q> [peak|lowshelf|highshelf|lowpass|highpass]
        dsp enable|disable <índice>
        dsp preamp <db>
        dsp reset
        dsp response <freq_hz>
        dsp selftest
    """.trimIndent()

    override suspend fun execute(ctx: CommandContext, args: List<String>): List<ShellLine> {
        if (!DspEngine.initialize()) {
            return listOf(failure("motor DSP no disponible: ${DspEngine.statusMessage}"))
        }
        return when (args.firstOrNull()?.lowercase()) {
            "status" -> rows(
                listOf(
                    "motor" to DspEngine.statusMessage,
                    "bandas" to DspEngine.bands().size.toString(),
                    "sample rate" to "48000 Hz (configurable por el host)",
                    "cadena mpv" to (PlaybackEngine.getProperty("af")?.takeIf { it.isNotBlank() } ?: "sin insertar"),
                ),
            )

            "bands" -> DspEngine.bands().map { band ->
                output(
                    String.format(
                        Locale.US,
                        "  [%2d] %8.1f Hz  %+5.1f dB  Q=%.2f  %s  %s",
                        band.index,
                        band.freqHz,
                        band.gainDb,
                        band.q,
                        band.shape.label,
                        if (band.enabled) "on" else "off",
                    ),
                )
            }

            "set" -> {
                val index = args.getOrNull(1)?.toIntOrNull()
                    ?: return listOf(failure("uso: dsp set <índice> <ganancia_db>"))
                val gain = args.getOrNull(2)?.toFloatOrNull()
                    ?: return listOf(failure("ganancia inválida"))
                DspEngine.setGain(index, gain)
                listOf(success("banda $index = $gain dB"))
            }

            "setband" -> {
                val index = args.getOrNull(1)?.toIntOrNull() ?: return listOf(failure(usage))
                val freq = args.getOrNull(2)?.toDoubleOrNull() ?: return listOf(failure(usage))
                val gain = args.getOrNull(3)?.toFloatOrNull() ?: return listOf(failure(usage))
                val q = args.getOrNull(4)?.toFloatOrNull() ?: 1.41f
                val shape = args.getOrNull(5)?.lowercase()?.let { requested ->
                    DspEngine.Shape.entries.firstOrNull { it.label == requested }
                } ?: DspEngine.Shape.PEAKING
                DspEngine.setBand(index, freq, gain, q, shape)
                listOf(success("banda $index: ${shape.label} $freq Hz $gain dB Q=$q"))
            }

            "enable", "disable" -> {
                val index = args.getOrNull(1)?.toIntOrNull() ?: return listOf(failure(usage))
                DspEngine.setEnabled(index, args.first().equals("enable", ignoreCase = true))
                listOf(success("banda $index actualizada"))
            }

            "preamp" -> {
                val db = args.getOrNull(1)?.toFloatOrNull() ?: return listOf(failure(usage))
                DspEngine.setPreamp(db)
                listOf(success("preamp = $db dB"))
            }

            "reset" -> {
                DspEngine.reset()
                listOf(success("filtros restablecidos"))
            }

            "response" -> {
                val freq = args.getOrNull(1)?.toDoubleOrNull() ?: return listOf(failure(usage))
                listOf(output(String.format(Locale.US, "%.2f dB @ %.1f Hz", DspEngine.responseAt(freq), freq)))
            }

            "selftest" -> listOf(output(DspEngine.selfTest()))

            else -> listOf(info(usage))
        }
    }
}
