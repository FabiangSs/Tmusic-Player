package com.fabiangs.mpvworkstation.ui.dsp

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fabiangs.mpvworkstation.dsp.DspEngine
import com.fabiangs.mpvworkstation.ui.theme.WorkstationColors
import java.util.Locale

@Composable
fun DspScreen() {
    var bands by remember { mutableStateOf<List<DspEngine.Band>>(emptyList()) }
    var response by remember { mutableStateOf<List<Float>>(emptyList()) }
    var selfTest by remember { mutableStateOf<String?>(null) }
    var engineMessage by remember { mutableStateOf("sin inicializar") }

    fun refresh() {
        bands = DspEngine.bands()
        response = DspEngine.responseCurve(DspEngine.analysisFrequencies(96)).map { it.toFloat() }
    }

    LaunchedEffect(Unit) {
        DspEngine.initialize()
        engineMessage = DspEngine.statusMessage
        refresh()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column {
            Text(
                "DSP ENGINE",
                style = MaterialTheme.typography.labelSmall,
                color = WorkstationColors.Accent,
            )
            Text(
                "C++ · NDK · biquad paramétrico",
                style = MaterialTheme.typography.bodySmall,
                color = WorkstationColors.TextMuted,
            )
        }

        Surface(
            color = WorkstationColors.SurfaceHigh,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "Motor: $engineMessage",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (DspEngine.available) WorkstationColors.Accent else WorkstationColors.Warning,
                )
                Text(
                    "El motor procesa buffers float en C++ y calcula su respuesta real. " +
                        "Aún no está insertado en la cadena de audio de libmpv (fase 5b, vía `af` o audio filter API).",
                    style = MaterialTheme.typography.bodySmall,
                    color = WorkstationColors.TextMuted,
                )
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = WorkstationColors.Surface),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "RESPUESTA EN FRECUENCIA",
                    style = MaterialTheme.typography.labelSmall,
                    color = WorkstationColors.TextMuted,
                )
                ResponsePlot(response)
                Text(
                    "20 Hz — 20 kHz · rango ±18 dB",
                    style = MaterialTheme.typography.bodySmall,
                    color = WorkstationColors.TextMuted,
                )
            }
        }

        Text(
            "ECUALIZADOR PARAMÉTRICO",
            style = MaterialTheme.typography.labelSmall,
            color = WorkstationColors.TextMuted,
        )

        if (bands.isEmpty()) {
            Text(
                "Sin bandas: el motor nativo no está disponible en este APK.",
                style = MaterialTheme.typography.bodySmall,
                color = WorkstationColors.Warning,
            )
        }

        bands.forEach { band ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.width(74.dp)) {
                    Text(
                        formatFreq(band.freqHz),
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = if (band.enabled) WorkstationColors.TextPrimary else WorkstationColors.TextMuted,
                    )
                    Text(
                        band.shape.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = WorkstationColors.TextMuted,
                    )
                }
                Slider(
                    value = band.gainDb,
                    onValueChange = { gain ->
                        DspEngine.setGain(band.index, gain)
                        refresh()
                    },
                    valueRange = -18f..18f,
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(
                        thumbColor = WorkstationColors.Accent,
                        activeTrackColor = WorkstationColors.Accent,
                        inactiveTrackColor = WorkstationColors.Outline,
                    ),
                )
                Text(
                    String.format(Locale.US, "%+.1f", band.gainDb),
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = WorkstationColors.TextPrimary,
                    modifier = Modifier.width(46.dp),
                )
                Switch(
                    checked = band.enabled,
                    onCheckedChange = { checked ->
                        DspEngine.setEnabled(band.index, checked)
                        refresh()
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = WorkstationColors.Accent,
                        checkedTrackColor = WorkstationColors.AccentDim,
                        uncheckedTrackColor = WorkstationColors.Outline,
                    ),
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = {
                    DspEngine.reset()
                    refresh()
                },
            ) {
                Text("Restablecer")
            }
            OutlinedButton(
                onClick = {
                    selfTest = DspEngine.selfTest()
                },
            ) {
                Text("Self-test")
            }
        }

        selfTest?.let { result ->
            Surface(
                color = WorkstationColors.SurfaceHigh,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    result,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = WorkstationColors.TerminalText,
                    modifier = Modifier.padding(10.dp),
                )
            }
        }

        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun ResponsePlot(response: List<Float>) {
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(150.dp)
            .background(WorkstationColors.Background, RoundedCornerShape(8.dp)),
    ) {
        val width = size.width
        val height = size.height
        val midY = height / 2f

        // 0 dB reference line
        drawLine(
            color = WorkstationColors.Outline,
            start = Offset(0f, midY),
            end = Offset(width, midY),
            strokeWidth = 1f,
        )

        if (response.size < 2) return@Canvas

        val path = Path()
        response.forEachIndexed { index, db ->
            val x = width * index / (response.size - 1).toFloat()
            val normalized = (db.coerceIn(-18f, 18f) + 18f) / 36f
            val y = height - normalized * height
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, WorkstationColors.Accent, style = Stroke(width = 2f))
    }
}

private fun formatFreq(freq: Double): String = if (freq >= 1000.0) {
    String.format(Locale.US, "%.1fk", freq / 1000.0)
} else {
    String.format(Locale.US, "%.0f", freq)
}
