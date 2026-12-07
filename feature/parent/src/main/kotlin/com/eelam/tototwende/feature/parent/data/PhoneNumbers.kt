package com.eelam.tototwende.feature.parent.data

/**
 * Phone numbers as parents type them, to E.164 (schema PhoneE164). Kenyan local forms are
 * accepted: 0712 345 678, 712345678, 254712345678 and +254 712 345 678 all give
 * +254712345678. Other countries need the leading +.
 */
object PhoneNumbers {
    private val e164 = Regex("""^\+[1-9][0-9]{7,14}$""")

    fun normalize(input: String): String? {
        val trimmed = input.trim()
        val plus = trimmed.startsWith("+")
        val digits = trimmed.filter(Char::isDigit)
        val candidate = when {
            plus -> "+$digits"
            digits.startsWith("254") && digits.length == 12 -> "+$digits"
            digits.startsWith("0") && digits.length == 10 -> "+254${digits.drop(1)}"
            (digits.startsWith("7") || digits.startsWith("1")) && digits.length == 9 -> "+254$digits"
            else -> return null
        }
        return candidate.takeIf { e164.matches(it) }
    }

    /** "+254 7•• ••• 678": enough to recognise, never the full number on screen. */
    fun mask(e164Number: String): String {
        if (e164Number.length < 8) return e164Number
        val cc = if (e164Number.startsWith("+254")) "+254" else e164Number.take(e164Number.length - 9)
        val rest = e164Number.removePrefix(cc)
        return "$cc ${rest.first()}•• ••• ${rest.takeLast(3)}"
    }
}
