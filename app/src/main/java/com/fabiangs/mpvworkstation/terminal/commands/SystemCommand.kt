package com.fabiangs.mpvworkstation.terminal.commands

import android.app.ActivityManager
import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import com.fabiangs.mpvworkstation.playback.PlaybackEngine
import com.fabiangs.mpvworkstation.terminal.BuiltinCommand
import com.fabiangs.mpvworkstation.terminal.CommandContext
import com.fabiangs.mpvworkstation.terminal.ShellLine
import com.fabiangs.mpvworkstation.terminal.failure
import com.fabiangs.mpvworkstation.terminal.info
import com.fabiangs.mpvworkstation.terminal.output
import com.fabiangs.mpvworkstation.terminal.rows
import java.util.Locale

/** Reads real device/audio information from the Android framework. */
class SystemCommand : BuiltinCommand {

    override val name = "sys"
    override val summary = "Información del dispositivo y del dispositivo de audio"
    override val usage = """
        sys device
        sys audio
        sys app
    """.trimIndent()

    override suspend fun execute(ctx: CommandContext, args: List<String>): List<ShellLine> {
        return when (args.firstOrNull()?.lowercase()) {
            "device" -> device(ctx.context)
            "audio" -> audio(ctx.context)
            "app" -> app(ctx.context)
            else -> listOf(info(usage))
        }
    }

    private fun device(context: Context): List<ShellLine> {
        val activityManager = context.getSystemService(ActivityManager::class.java)
        val memory = ActivityManager.MemoryInfo()
        activityManager?.getMemoryInfo(memory)
        return rows(
            listOf(
                "dispositivo" to "${Build.MANUFACTURER} ${Build.MODEL}",
                "android" to "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
                "abis" to Build.SUPPORTED_ABIS.joinToString(", "),
                "núcleos" to Runtime.getRuntime().availableProcessors().toString(),
                "ram total" to (if (memory.totalMem > 0) formatBytes(memory.totalMem) else "—"),
                "ram libre" to (if (memory.availMem > 0) formatBytes(memory.availMem) else "—"),
                "jvm max" to formatBytes(Runtime.getRuntime().maxMemory()),
            ),
        )
    }

    private fun audio(context: Context): List<ShellLine> {
        val manager = context.getSystemService(AudioManager::class.java)
            ?: return listOf(failure("AudioManager no disponible"))
        val state = PlaybackEngine.state.value
        val devices = manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .joinToString(", ") { "${it.productName.ifBlank { "device" }} [${deviceType(it)}]" }
            .ifBlank { "—" }
        return rows(
            listOf(
                "sample rate de salida" to (manager.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE) ?: "—"),
                "frames por buffer" to (manager.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER) ?: "—"),
                "volumen del sistema" to
                    "${manager.getStreamVolume(AudioManager.STREAM_MUSIC)}/${manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)}",
                "volumen mpv" to state.volume.toString(),
                "mpv decode" to (state.sampleRateHz?.let { "$it Hz" } ?: "—"),
                "mpv salida" to (state.audioOutRateHz?.let { "$it Hz" } ?: "—"),
                "códec" to (state.codec ?: "—"),
                "dispositivos" to devices,
            ),
        )
    }

    private fun app(context: Context): List<ShellLine> {
        val packageInfo = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0)
        }.getOrNull()
        val state = PlaybackEngine.state.value
        val versionName = packageInfo?.versionName ?: "—"
        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            packageInfo?.longVersionCode?.toString() ?: "—"
        } else {
            @Suppress("DEPRECATION")
            packageInfo?.versionCode?.toString() ?: "—"
        }
        return rows(
            listOf(
                "paquete" to context.packageName,
                "versión" to "$versionName ($versionCode)",
                "motor" to state.engineStatus.name,
                "detalle motor" to (state.statusMessage ?: "—"),
                "native dir" to context.applicationInfo.nativeLibraryDir,
            ),
        )
    }

    private fun deviceType(info: AudioDeviceInfo): String = when (info.type) {
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "speaker"
        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "earpiece"
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "wired-headphones"
        AudioDeviceInfo.TYPE_WIRED_HEADSET -> "wired-headset"
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "bt-a2dp"
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "bt-sco"
        AudioDeviceInfo.TYPE_USB_DEVICE -> "usb"
        AudioDeviceInfo.TYPE_USB_HEADSET -> "usb-headset"
        AudioDeviceInfo.TYPE_HDMI -> "hdmi"
        AudioDeviceInfo.TYPE_DOCK -> "dock"
        else -> "type-${info.type}"
    }

    private fun formatBytes(bytes: Long): String =
        String.format(Locale.US, "%.1f GB", bytes / (1024.0 * 1024.0 * 1024.0))
}
