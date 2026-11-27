package com.geoproof.pro.core

import kotlinx.serialization.Serializable
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Serializable
data class NamingRule(
    val prefix: String = "GeoProof",
    val includeDateTime: Boolean = true,
    val includeProject: Boolean = true,
    val includeSequence: Boolean = true,
    val includeLocation: Boolean = false,
    val separator: String = "_",
)

/**
 * Builds human-readable display / export names from the user's naming rule.
 * Names never overwrite each other: [unique] appends " (2)", " (3)"... when the
 * candidate already exists in the given set.
 */
object FileNamer {
    private val illegal = Regex("[\\\\/:*?\"<>|\\p{Cntrl}]")

    fun sanitize(part: String): String =
        part.replace(illegal, "").replace(Regex("\\s+"), " ").trim().take(60)

    fun build(
        rule: NamingRule,
        timeMillis: Long,
        sequence: Int,
        projectName: String? = null,
        location: String? = null,
        kind: String? = null,
    ): String {
        val sep = rule.separator.ifEmpty { "_" }
        val parts = mutableListOf<String>()
        sanitize(rule.prefix).takeIf { it.isNotEmpty() }?.let { parts += it }
        kind?.let { sanitize(it) }?.takeIf { it.isNotEmpty() }?.let { parts += it }
        if (rule.includeDateTime) parts += SimpleDateFormat("yyyyMMdd${sep}HHmmss", Locale.US).format(Date(timeMillis))
        if (rule.includeProject) projectName?.let { sanitize(it).replace(' ', '-') }?.takeIf { it.isNotEmpty() }?.let { parts += it }
        if (rule.includeLocation) location?.let { sanitize(it).replace(' ', '-') }?.takeIf { it.isNotEmpty() }?.let { parts += it }
        if (rule.includeSequence) parts += String.format(Locale.US, "%04d", sequence)
        if (parts.isEmpty()) parts += SimpleDateFormat("yyyyMMdd${sep}HHmmss", Locale.US).format(Date(timeMillis))
        return parts.joinToString(sep)
    }

    fun unique(candidate: String, existing: Set<String>): String {
        if (candidate !in existing) return candidate
        var i = 2
        while ("$candidate ($i)" in existing) i++
        return "$candidate ($i)"
    }

    fun withExtension(name: String, ext: String): String =
        if (name.endsWith(".$ext", ignoreCase = true)) name else "$name.$ext"
}
