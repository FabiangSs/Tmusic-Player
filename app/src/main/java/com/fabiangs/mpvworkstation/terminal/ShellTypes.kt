package com.fabiangs.mpvworkstation.terminal

enum class LineKind { COMMAND, OUTPUT, ERROR, INFO, SUCCESS }

data class ShellLine(val text: String, val kind: LineKind = LineKind.OUTPUT)

data class ParsedCommand(val name: String, val args: List<String>)

fun output(text: String) = ShellLine(text, LineKind.OUTPUT)
fun info(text: String) = ShellLine(text, LineKind.INFO)
fun success(text: String) = ShellLine(text, LineKind.SUCCESS)
fun failure(text: String) = ShellLine(text, LineKind.ERROR)

fun rows(pairs: List<Pair<String, String>>, indent: String = "  "): List<ShellLine> {
    if (pairs.isEmpty()) return emptyList()
    val width = pairs.maxOf { it.first.length }
    return pairs.map { (key, value) ->
        output("$indent${key.padEnd(width)}  $value")
    }
}

/** Splits a command line honouring single/double quotes and `#` comments. */
object CommandParser {

    fun parse(line: String): ParsedCommand? {
        val tokens = tokenize(line)
        if (tokens.isEmpty()) return null
        return ParsedCommand(tokens.first().lowercase(), tokens.drop(1))
    }

    fun tokenize(line: String): List<String> {
        val tokens = mutableListOf<String>()
        val current = StringBuilder()
        var quote: Char? = null
        var started = false

        for (ch in line) {
            when {
                quote != null -> {
                    if (ch == quote) quote = null else current.append(ch)
                }

                ch == '"' || ch == '\'' -> {
                    quote = ch
                    started = true
                }

                ch == '#' -> break

                ch.isWhitespace() -> {
                    if (started) {
                        tokens += current.toString()
                        current.clear()
                        started = false
                    }
                }

                else -> {
                    current.append(ch)
                    started = true
                }
            }
        }
        if (started) tokens += current.toString()
        return tokens
    }
}
