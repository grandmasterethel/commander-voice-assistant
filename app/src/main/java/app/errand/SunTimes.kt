package app.errand

import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.tan

/** Sunrise and sunset worked out on the phone (NOAA's simpler algorithm, good to a minute or two). */
object SunTimes {
    private fun rad(d: Double) = Math.toRadians(d)
    private fun deg(r: Double) = Math.toDegrees(r)
    private fun norm(d: Double, m: Double) = d - m * floor(d / m)

    /** The time of sunrise ([rise]) or sunset on [date] at [lat], [lon], in [zone]; null when the sun doesn't rise or set that day. */
    fun time(date: LocalDate, lat: Double, lon: Double, rise: Boolean, zone: ZoneId = ZoneId.systemDefault()): ZonedDateTime? {
        val n = date.dayOfYear
        val lngHour = lon / 15
        val t = n + ((if (rise) 6.0 else 18.0) - lngHour) / 24
        val m = 0.9856 * t - 3.289
        val l = norm(m + 1.916 * sin(rad(m)) + 0.020 * sin(rad(2 * m)) + 282.634, 360.0)
        var ra = norm(deg(kotlin.math.atan(0.91764 * tan(rad(l)))), 360.0)
        ra += floor(l / 90) * 90 - floor(ra / 90) * 90
        ra /= 15
        val sinDec = 0.39782 * sin(rad(l))
        val cosDec = cos(asin(sinDec))
        val cosH = (cos(rad(90.833)) - sinDec * sin(rad(lat))) / (cosDec * cos(rad(lat)))
        if (cosH > 1 || cosH < -1) return null
        val h = (if (rise) 360 - deg(acos(cosH)) else deg(acos(cosH))) / 15
        val local = h + ra - 0.06571 * t - 6.622
        val ut = norm(local - lngHour, 24.0)
        val secs = (ut * 3600).toLong()
        return date.atStartOfDay(ZoneOffset.UTC).plusSeconds(secs).withZoneSameInstant(zone).let { z ->
            // The UTC day can differ from the local one: keep the event on the asked-for local date.
            when {
                z.toLocalDate() < date -> z.plusDays(1)
                z.toLocalDate() > date -> z.minusDays(1)
                else -> z
            }
        }
    }
}
