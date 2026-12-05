package com.eelam.tototwende.feature.bus.export

import java.util.Locale

/** Minimal RFC 4180 CSV writer: quotes fields with commas, quotes or line breaks. */
internal class Csv(private val header: List<String>) {
    private val rows = StringBuilder().apply { appendRow(header) }

    fun row(vararg values: Any?) {
        require(values.size == header.size) { "expected ${header.size} values, got ${values.size}" }
        rows.appendRow(values.map(::cell))
    }

    override fun toString(): String = rows.toString()

    private fun StringBuilder.appendRow(cells: List<String>) {
        cells.joinTo(this, ",") { escape(it) }
        append("\r\n")
    }

    companion object {
        fun escape(value: String): String =
            if (value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) {
                "\"" + value.replace("\"", "\"\"") + "\""
            } else {
                value
            }

        /** Numbers use '.' whatever the tablet's language, so spreadsheets parse them. */
        fun cell(value: Any?): String = when (value) {
            null -> ""
            is Double -> if (value.isNaN()) "" else String.format(Locale.ROOT, "%.6f", value).trimEnd('0').trimEnd('.')
            is Float -> cell(value.toDouble())
            else -> value.toString()
        }
    }
}
