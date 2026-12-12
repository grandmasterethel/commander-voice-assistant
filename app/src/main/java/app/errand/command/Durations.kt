package app.errand.command

import kotlin.math.roundToInt

/** Finds a length of time in normalized text: "1 hour and 30 minutes", "half an hour", "a minute and a half". */
object Durations {
    data class Found(val seconds: Int, val ranges: List<IntRange>)

    private const val UNIT = "(hours?|hrs?|minutes?|mins?|seconds?|secs?)"
    private val andAHalf = Regex("\\b(\\d+(?:\\.\\d+)?|an?)\\s+and\\s+a\\s+half\\s+$UNIT\\b")
    private val part = Regex("\\b(?:(\\d+(?:\\.\\d+)?)\\s*|(an?)\\s+)$UNIT\\b(\\s+and\\s+a\\s+half)?")
    private val halfHour = Regex("\\bhalf\\s+(?:an\\s+)?hour\\b")
    private val quarterHour = Regex("\\bquarter\\s+(?:of\\s+an\\s+)?hour\\b")

    private fun unitSeconds(u: String) = when (u[0]) { 'h' -> 3600; 'm' -> 60; else -> 1 }
    private fun amount(s: String) = if (s == "a" || s == "an") 1.0 else s.toDouble()

    fun find(text: String): Found? {
        var total = 0.0
        val ranges = mutableListOf<IntRange>()
        fun free(r: IntRange) = ranges.none { it.first <= r.last && r.first <= it.last }

        andAHalf.findAll(text).forEach { m ->
            total += (amount(m.groupValues[1]) + 0.5) * unitSeconds(m.groupValues[2]); ranges += m.range
        }
        halfHour.findAll(text).filter { free(it.range) }.forEach { total += 1800; ranges += it.range }
        quarterHour.findAll(text).filter { free(it.range) }.forEach { total += 900; ranges += it.range }
        part.findAll(text).filter { free(it.range) }.forEach { m ->
            val n = amount(m.groupValues[1].ifEmpty { m.groupValues[2] })
            val half = if (m.groupValues[4].isNotEmpty()) 0.5 else 0.0
            total += (n + half) * unitSeconds(m.groupValues[3]); ranges += m.range
        }
        return if (ranges.isEmpty() || total <= 0) null else Found(total.roundToInt(), ranges.sortedBy { it.first })
    }

    /** "1 hour 5 minutes", "90 seconds" -> "1 minute 30 seconds". */
    fun describe(seconds: Int): String {
        val h = seconds / 3600; val m = seconds % 3600 / 60; val s = seconds % 60
        fun p(n: Int, w: String) = if (n == 1) "1 $w" else "$n ${w}s"
        return listOfNotNull(
            p(h, "hour").takeIf { h > 0 }, p(m, "minute").takeIf { m > 0 }, p(s, "second").takeIf { s > 0 },
        ).joinToString(" ").ifEmpty { "0 seconds" }
    }
}
