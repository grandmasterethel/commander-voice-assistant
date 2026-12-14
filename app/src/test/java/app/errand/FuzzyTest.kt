package app.errand

import org.junit.Assert.assertEquals
import org.junit.Test

class FuzzyTest {
    private val contacts = listOf("Bob Smith", "Bob Jones", "Alice Bobson", "Robert Brown")

    @Test fun firstNameSharedByTwoIsATie() = assertEquals(listOf("Bob Smith", "Bob Jones"), Fuzzy.top("bob", contacts) { it })
    @Test fun fullNameIsUnique() = assertEquals(listOf("Bob Jones"), Fuzzy.top("bob jones", contacts) { it })
    @Test fun noMatch() = assertEquals(emptyList<String>(), Fuzzy.top("zebedee", contacts) { it })
}
