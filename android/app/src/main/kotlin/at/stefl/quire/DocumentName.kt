package at.stefl.quire

import java.time.LocalDate

/**
 * The file name of a scan: the date of the scan, then what it is about (PLAN.md, "Name"). The same
 * rule is in ios/Quire/DocumentName.swift.
 */
object DocumentName {
    fun make(date: LocalDate, title: String? = null): String {
        val words =
            title.orEmpty().split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")
        return "$date ${words.ifEmpty { "Scan" }}"
    }
}
