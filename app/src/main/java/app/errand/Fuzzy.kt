package app.errand

/** Loose name matching for spoken contact and app names. */
object Fuzzy {
    fun normalize(s: String) = s.lowercase().replace("&", " and ").replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()

    fun score(spoken: String, name: String): Double {
        val a = normalize(spoken); val b = normalize(name)
        if (a.isEmpty() || b.isEmpty()) return 0.0
        if (a == b) return 1.0
        if (a.replace(" ", "") == b.replace(" ", "")) return 0.98
        val words = b.split(' ')
        if (words.first() == a) return 0.92
        if (b.startsWith("$a ")) return 0.9
        if (a in words) return 0.85
        if (b.contains(a) && a.length >= 4) return 0.8
        return ratio(a.replace(" ", ""), b.replace(" ", "")) * 0.85
    }

    fun ratio(a: String, b: String): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val d = Array(a.length + 1) { IntArray(b.length + 1) }
        for (i in 0..a.length) d[i][0] = i
        for (j in 0..b.length) d[0][j] = j
        for (i in 1..a.length) for (j in 1..b.length)
            d[i][j] = minOf(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
        return 1.0 - d[a.length][b.length].toDouble() / maxOf(a.length, b.length)
    }

    /** Every item tied for the best score (at least [threshold]): more than one means the name is ambiguous. */
    fun <T> top(spoken: String, items: Collection<T>, threshold: Double = 0.75, name: (T) -> String): List<T> {
        val scored = items.map { it to score(spoken, name(it)) }.filter { it.second >= threshold }
        val best = scored.maxOfOrNull { it.second } ?: return emptyList()
        return scored.filter { it.second >= best - 1e-9 }.map { it.first }
    }

    fun <T> best(spoken: String, items: Collection<T>, threshold: Double = 0.75, name: (T) -> String): T? =
        items.map { it to score(spoken, name(it)) }.filter { it.second >= threshold }.maxByOrNull { it.second }?.first
}
