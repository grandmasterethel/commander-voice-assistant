package app.errand

import org.junit.Assert.*
import org.junit.Test

class AddressLookupTest {
    private val here = Places.Spot(51.50, -0.10)
    private fun hit(lat: Double, lon: Double, town: String, house: String? = null, rank: Int = if (house == null) 26 else 30) =
        """{"lat":"$lat","lon":"$lon","name":"","place_rank":$rank,"display_name":"x","address":{${house?.let { "\"house_number\":\"$it\"," } ?: ""}"road":"High Street","town":"$town","state":"England","country_code":"gb"}}"""
    private fun pick(vararg hits: String) = Places.pickAddress("[${hits.joinToString(",")}]", "12 high street", here)

    @Test fun nearestBuildingWins() {
        val a = pick(hit(51.9, -0.1, "Farther", "12"), hit(51.51, -0.1, "Nearer"), hit(51.6, -0.1, "Near", "12"))!!
        assertEquals("12 High Street, Near", a.label); assertTrue(a.exact)
    }
    @Test fun onlyTheStreet() { val a = pick(hit(51.51, -0.1, "Near"))!!; assertEquals("High Street, Near", a.label); assertFalse(a.exact) }
    @Test fun anotherNumberIsntExact() = assertFalse(pick(hit(51.51, -0.1, "Near", "14"))!!.exact)
    @Test fun farAwayNamesTheRegion() = assertEquals("12 High Street, Far, England", pick(hit(54.9, -1.6, "Far", "12"))!!.label)
    @Test fun aTownIsNotAnAddress() = assertNull(pick(hit(51.51, -0.1, "Near", rank = 16)))
    @Test fun nothingOrRubbish() { assertNull(pick()); assertNull(Places.pickAddress("<html>", "12 high street", here)) }
    @Test fun numbers() {
        for (h in listOf("12", "12a", "10-14", "10;12")) assertTrue(h, Places.numberMatches(12, h))
        for (h in listOf(null, "112", "14", "14-16")) assertFalse("$h", Places.numberMatches(12, h))
    }
    @Test fun contactAddresses() {
        assertEquals("12 High Street, Oxford, OX1 1AA", Places.waysToWrite("Flat 3, 12 High Street, Oxford", "Flat 3, 12 High Street", "Oxford", "OX1 1AA").first())
        assertEquals(listOf("12 High Street, Oxford"), Places.waysToWrite("12 High Street, Oxford", "12 High Street, Oxford", "", ""))
        assertTrue(Places.waysToWrite("", "", "", "").isEmpty())
    }
}
