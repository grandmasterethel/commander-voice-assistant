package app.errand.command

/** Street addresses as they're said: a house number, then words ending in a kind of street ("123 fake street, springfield"). */
object Addresses {
    private const val STREET = "(?:street|st|road|rd|avenue|ave|lane|ln|drive|dr|close|way|court|ct|place|pl|square|sq|crescent|terrace|boulevard|blvd|" +
        "gardens?|grove|hill|row|walk|mews|park|parade|highway|hwy|circle|parkway|pkwy|trail|alley|plaza|green|rise|view|quay|wharf|loop)"
    /** "123", "1 23" (said "one twenty three"), "2 thousand 100", "12b". */
    private const val NUMBER = "\\d+(?: thousand)?(?:(?: and)? \\d+)*[a-z]?"
    /** Words that end an address, or show that the number before them was a time. */
    private const val NOT_IN_NAME = "(?!(?:to|that|about|at|on|in|by|near|for|from|with|before|after|and|or|then|a|an|my|am|pm|o'clock|today|tomorrow|tonight|this|next|every|each|when|minutes?|hours?|miles?|percent)\\b)"
    private const val WORD = "$NOT_IN_NAME[a-z0-9'.]+"
    /** What may follow the street: a town, "in davis" (but not "in 20 minutes" or "in the morning"). */
    private const val TOWN = "(?:(?: in (?!\\d|an? |the |half ))?(?: ?\\b$NOT_IN_NAME(?!(?:mon|tues|wednes|thurs|fri|satur|sun)day)[a-z0-9'.]+))*"

    /** "at 123 fake street"; "the" isn't allowed in the name here, as in "at 5 clean the drive". */
    private val at = Regex("\\bat ($NUMBER (?:(?!the\\b)$WORD ){1,4}?$STREET\\b$TOWN)")
    private val whole = Regex("^($NUMBER) ((?:$WORD ){1,5}?$STREET\\b.*|broadway\\b.*)$")
    private val big = Regex("^($NUMBER) ([a-z].*)$")

    /** [place] with its house number as digits ("1 23 fake street" -> "123 fake street"), or null if it isn't an address. */
    fun parse(place: String): String? {
        whole.find(place)?.let { m -> return "${number(m.groupValues[1])} ${m.groupValues[2]}" }
        // "250 the strand": no kind of street, but too big a number for "5 guys" or "99 ranch market".
        val m = big.find(place) ?: return null
        val n = number(m.groupValues[1])
        if (n.count(Char::isDigit) < 3 || Regex("^(?:miles?|met(?:er|re)s?|feet|yards?|k(?:ilo)?m(?:et(?:er|re)s?)?|minutes?|hours?|percent)\\b").containsMatchIn(m.groupValues[2])) return null
        return "$n ${m.groupValues[2]}"
    }

    private fun number(s: String): String {
        val letter = s.takeLastWhile { it.isLetter() }.takeIf { it.length == 1 }.orEmpty()
        val n = s.removeSuffix(letter).replace(" and ", " ").trim()
        val parts = n.split(" thousand")
        if (parts.size == 1) return n.replace(" ", "") + letter
        val rest = parts[1].replace(" ", "").ifEmpty { "0" }
        return ((parts[0].replace(" ", "").toLongOrNull() ?: 0) * 1000 + (rest.toLongOrNull() ?: 0)).toString() + letter
    }

    /** "at 123 fake street" in what follows "remind me". Something has to come before it, or "to…" after: "at 10 dog walk" is a time. */
    fun find(text: String): MatchResult? =
        at.find(text)?.takeIf { text.substring(0, it.range.first).isNotBlank() || text.substring(it.range.last + 1).startsWith(" to ") }

    /** [text] with its address blanked out, the same length, so its numbers can't be taken for a time. */
    fun mask(text: String) = find(text)?.let { text.replaceRange(it.range, "x".repeat(it.value.length)) } ?: text
}
