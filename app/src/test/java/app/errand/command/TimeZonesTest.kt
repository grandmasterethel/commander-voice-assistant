package app.errand.command

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.ZoneId

class TimeZonesTest {
    private val p = CommandParser(wakePhrase = "hey google")
    private fun zone(s: String) = TimeZones.zoneFor(s)?.id

    @Test fun plain() = assertEquals(Command.TellTime(), p.parse("what time is it"))
    @Test fun inLondonEngland() = assertEquals(Command.TellTime("london england"), p.parse("What time is it in London, England?"))
    @Test fun timeInTokyo() = assertEquals(Command.TellTime("tokyo"), p.parse("what's the time in Tokyo"))
    @Test fun bareTimeIn() = assertEquals(Command.TellTime("new york"), p.parse("time in new york"))
    @Test fun rightNow() = assertEquals(Command.TellTime("sydney"), p.parse("what time is it in sydney right now"))
    @Test fun currentTimeIn() = assertEquals(Command.TellTime("paris"), p.parse("current time in paris"))

    @Test fun londonEngland() = assertEquals("Europe/London", zone("london england"))
    @Test fun cityFromDatabase() = assertEquals("Asia/Tokyo", zone("tokyo"))
    @Test fun twoWordCity() = assertEquals("America/Los_Angeles", zone("los angeles"))
    @Test fun country() = assertEquals("Asia/Kolkata", zone("india"))
    @Test fun countryAfterUnknownCity() = assertEquals("Europe/London", zone("little snoring england"))
    @Test fun zoneName() = assertEquals("America/Los_Angeles", zone("pacific time"))
    @Test fun state() = assertEquals("America/Chicago", zone("texas"))
    @Test fun unknown() = assertNull(zone("narnia"))
    @Test fun spoken() = assertEquals("London England", TimeZones.spoken("london, england"))
    @Test fun allValid() { ZoneId.of(zone("buenos aires")) }
}
