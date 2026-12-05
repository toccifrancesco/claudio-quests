package dev.claudio.quests.domain

/** Minimal RFC 4180 CSV: quoted fields may contain commas, quotes ("") and line breaks. */
object Csv {
    fun write(rows: List<List<String>>): String = buildString {
        rows.forEach { row ->
            row.forEachIndexed { i, field ->
                if (i > 0) append(',')
                append(escape(field))
            }
            append("\r\n")
        }
    }

    private fun escape(field: String): String =
        if (field.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) {
            "\"" + field.replace("\"", "\"\"") + "\""
        } else {
            field
        }

    fun parse(text: String): List<List<String>> {
        val src = text.removePrefix("﻿")
        val rows = mutableListOf<List<String>>()
        val row = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var fieldStarted = false
        var i = 0

        fun endField() {
            row += field.toString()
            field.clear()
            fieldStarted = false
        }

        fun endRow() {
            endField()
            // Skip completely empty lines.
            if (!(row.size == 1 && row[0].isEmpty())) rows += row.toList()
            row.clear()
        }

        while (i < src.length) {
            val c = src[i]
            if (inQuotes) {
                when {
                    c == '"' && i + 1 < src.length && src[i + 1] == '"' -> { field.append('"'); i++ }
                    c == '"' -> inQuotes = false
                    else -> field.append(c)
                }
            } else {
                when (c) {
                    '"' -> if (!fieldStarted && field.isEmpty()) inQuotes = true else field.append(c)
                    ',' -> { endField(); i++; continue }
                    '\r' -> {
                        endRow()
                        if (i + 1 < src.length && src[i + 1] == '\n') i++
                        i++
                        continue
                    }
                    '\n' -> { endRow(); i++; continue }
                    else -> field.append(c)
                }
                fieldStarted = true
            }
            i++
        }
        if (inQuotes) throw IllegalArgumentException("Unterminated quoted field")
        if (field.isNotEmpty() || row.isNotEmpty()) endRow()
        return rows
    }
}
