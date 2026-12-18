package app.errand

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * The "add this stop?" check against the real route and search servers, in Davis, CA. Online, so it only runs
 * with ONLINE_TESTS=1 in the environment.
 */
class OnTheWayOnlineTest {
    private fun online() = assumeTrue(System.getenv("ONLINE_TESTS") == "1")

    private fun reminder(mode: String, value: String) = JSONObject().put("id", 1).put("type", "near").put("text", "pick up the prescription")
        .put("label", "CVS Pharmacy").put("mode", mode).put("value", value).put("lastFired", 0L)

    private val westDavis = Places.Spot(38.5617, -121.7900)
    private val eastDavis = Places.Spot(38.5600, -121.7180)
    private val cvsWest = Places.Spot(38.5615, -121.7665)

    private fun route(a: Places.Spot, b: Places.Spot) = Places.routeLine(a, b, "car") ?: error("no route")

    @Test fun aCvsHalfWayIsOffered() {
        online()
        // Across town on Covell Boulevard, past two CVS stores, neither near either end.
        val found = PlaceWatch.onTheWay(listOf(reminder("name", "CVS")), route(westDavis, eastDavis), 400.0)
        assertNotNull("no stop offered", found)
        println("offered: ${found!!.spot} ${"%.0f".format(found.offRoute)} m off the route")
        assertTrue(found.offRoute < 150)
        assertTrue(Places.distance(found.spot, westDavis) > 400 && Places.distance(found.spot, eastDavis) > 400)
    }

    @Test fun aPharmacyKindHalfWayIsOffered() {
        online()
        assertNotNull(PlaceWatch.onTheWay(listOf(reminder("kind", "pharmacy")), route(westDavis, eastDavis), 400.0))
    }

    @Test fun notWhenTheCvsIsTheDestination() {
        online()
        // Driving to the west CVS itself: that one is skipped (arriving sets the reminder off), the east one is off the way.
        assertNull(PlaceWatch.onTheWay(listOf(reminder("name", "CVS")), route(westDavis, cvsWest), 400.0))
    }

    @Test fun notWhenTheRouteIsNowhereNear() {
        online()
        // South Davis, about 3 km from the CVS stores.
        val found = PlaceWatch.onTheWay(listOf(reminder("name", "CVS")), route(Places.Spot(38.5390, -121.7800), Places.Spot(38.5390, -121.7300)), 400.0)
        assertNull(found?.let { "${it.spot} ${it.offRoute}" }, found)
    }
}
