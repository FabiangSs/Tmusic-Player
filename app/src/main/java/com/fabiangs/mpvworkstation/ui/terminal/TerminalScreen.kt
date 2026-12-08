package com.fabiangs.mpvworkstation.ui.terminal

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fabiangs.mpvworkstation.R
import com.fabiangs.mpvworkstation.terminal.LineKind
import com.fabiangs.mpvworkstation.terminal.ShellLine
import com.fabiangs.mpvworkstation.ui.theme.WorkstationColors

private val QUICK_COMMANDS = listOf(
    "help",
    "mpv status",
    "mpv version",
    "sys audio",
    "sys device",
    "dsp status",
    "backend",
)

private val monoStyle = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontSize = 12.sp,
    lineHeight = 16.sp,
)

@Composable
fun TerminalScreen(viewModel: TerminalViewModel = viewModel()) {
    val lines by viewModel.lines.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()

    var input by rememberSaveable { mutableStateOf("") }
    var historyOffset by remember { mutableIntStateOf(-1) }
    val listState = rememberLazyListState()

    LaunchedEffect(lines.size) {
        if (lines.isNotEmpty()) {
            listState.animateScrollToItem(lines.lastIndex)
        }
    }

    fun submit(text: String) {
        if (text.isBlank()) return
        viewModel.submit(text)
        input = ""
        historyOffset = -1
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f)) {
                Text(
                    "TERMINAL",
                    style = MaterialTheme.typography.labelSmall,
                    color = WorkstationColors.Accent,
                )
                Text(
                    viewModel.backendLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = WorkstationColors.TextMuted,
                )
            }
            IconButton(onClick = { viewModel.clear() }) {
                Icon(Icons.Filled.Clear, contentDescription = "limpiar", tint = WorkstationColors.TextMuted)
            }
        }

        if (busy) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth(),
                color = WorkstationColors.Accent,
                trackColor = WorkstationColors.Outline,
            )
        }

        Surface(
            color = Color(0xFF06080A),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            if (lines.isEmpty()) {
                Text(
                    "sin salida",
                    style = monoStyle,
                    color = WorkstationColors.TerminalDim,
                    modifier = Modifier.padding(10.dp),
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(10.dp),
                ) {
                    itemsIndexed(lines) { _, line ->
                        Text(
                            text = line.text,
                            style = monoStyle,
                            color = colorFor(line),
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            QUICK_COMMANDS.forEach { command ->
                OutlinedButton(
                    onClick = { submit(command) },
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        horizontal = 10.dp,
                        vertical = 2.dp,
                    ),
                ) {
                    Text(command, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column {
                IconButton(
                    onClick = {
                        if (history.isNotEmpty()) {
                            historyOffset = (historyOffset + 1).coerceAtMost(history.lastIndex)
                            input = history[history.lastIndex - historyOffset]
                        }
                    },
                ) {
                    Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "historial anterior", tint = WorkstationColors.TextMuted)
                }
                IconButton(
                    onClick = {
                        if (history.isEmpty()) return@IconButton
                        historyOffset -= 1
                        if (historyOffset < 0) {
                            historyOffset = -1
                            input = ""
                        } else {
                            input = history[history.lastIndex - historyOffset]
                        }
                    },
                ) {
                    Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "historial siguiente", tint = WorkstationColors.TextMuted)
                }
            }

            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                modifier = Modifier.weight(1f),
                singleLine = true,
                textStyle = monoStyle.copy(color = WorkstationColors.TerminalText),
                placeholder = {
                    Text(
                        androidx.compose.ui.platform.LocalContext.current.getString(R.string.terminal_placeholder),
                        style = monoStyle,
                        color = WorkstationColors.TerminalDim,
                    )
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { submit(input) }),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = WorkstationColors.Surface,
                    unfocusedContainerColor = WorkstationColors.Surface,
                    focusedIndicatorColor = WorkstationColors.Accent,
                    unfocusedIndicatorColor = WorkstationColors.Outline,
                    cursorColor = WorkstationColors.Accent,
                ),
            )

            Spacer(Modifier.padding(2.dp))

            IconButton(onClick = { submit(input) }) {
                Icon(Icons.Filled.Send, contentDescription = "ejecutar", tint = WorkstationColors.Accent)
            }
        }
    }
}

private fun colorFor(line: ShellLine): Color = when (line.kind) {
    LineKind.COMMAND -> WorkstationColors.Accent
    LineKind.ERROR -> WorkstationColors.Error
    LineKind.INFO -> WorkstationColors.Secondary
    LineKind.SUCCESS -> WorkstationColors.Accent
    LineKind.OUTPUT -> WorkstationColors.TerminalText
}
