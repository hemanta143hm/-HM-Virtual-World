package com.example.game

import android.os.SystemClock
import java.util.Calendar
import java.util.GregorianCalendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.tan

enum class IndiaCityPreset(
    val code: String,
    val displayName: String,
    val latDeg: Double,
    val lonDeg: Double
) {
    DELHI("DELHI", "New Delhi", 28.6139, 77.2090),
    MUMBAI("MUMBAI", "Mumbai", 19.0760, 72.8777),
    BENGALURU("BENGALURU", "Bengaluru", 12.9716, 77.5946),
    VARANASI("VARANASI", "Varanasi", 25.3176, 82.9739),
    JAIPUR("JAIPUR", "Jaipur", 26.9124, 75.7873);

    companion object {
        fun fromCode(code: String?): IndiaCityPreset =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: DELHI
    }
}

enum class IndiaDayPhase(val label: String) {
    DAWN("Dawn"),
    MORNING("Morning"),
    DAY("Daytime"),
    AFTERNOON("Afternoon"),
    SUNSET("Sunset"),
    EVENING("Evening"),
    NIGHT("Night")
}

data class IndiaSolarSnapshot(
    val utcEpochMs: Long = 0L,
    val city: IndiaCityPreset = IndiaCityPreset.DELHI,
    val year: Int = 2026,
    val month: Int = 1,
    val dayOfMonth: Int = 1,
    val hour24: Int = 12,
    val minute: Int = 0,
    val second: Int = 0,
    val hourFloat: Float = 12f,
    val sunriseHour: Float = 6.2f,
    val sunsetHour: Float = 18.4f,
    val solarNoonHour: Float = 12.3f,
    val solarElevationDeg: Float = 45f,
    val phase: IndiaDayPhase = IndiaDayPhase.DAY,
    val nightLightFactor: Float = 0f,
    val starVisibility: Float = 0f,
    val isSyncedOnline: Boolean = false,
    val formattedClock: String = "12:00 PM IST",
    val formattedDate: String = "01 Jan",
    val formattedSunWindow: String = "Rise 06:12 • Set 06:24"
)

/**
 * Pure Kotlin India Standard Time (Asia/Kolkata) astronomical sunrise, sunset,
 * solar elevation, and atmospheric transition calculator.
 * Immune to the Android device's local TimeZone setting.
 */
object IndiaTimeEngine {
    val IST_TIME_ZONE: TimeZone = TimeZone.getTimeZone("Asia/Kolkata")
    private val MONTH_NAMES = arrayOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

    fun computeSolarSnapshot(
        utcEpochMs: Long,
        city: IndiaCityPreset = IndiaCityPreset.DELHI,
        isSyncedOnline: Boolean = false
    ): IndiaSolarSnapshot {
        val cal = GregorianCalendar(IST_TIME_ZONE).apply { timeInMillis = utcEpochMs }
        val year = cal.get(Calendar.YEAR)
        val month = cal.get(Calendar.MONTH) + 1
        val dayOfMonth = cal.get(Calendar.DAY_OF_MONTH)
        val dayOfYear = cal.get(Calendar.DAY_OF_YEAR)
        val daysInYear = cal.getActualMaximum(Calendar.DAY_OF_YEAR).coerceAtLeast(365)
        val hour24 = cal.get(Calendar.HOUR_OF_DAY)
        val minute = cal.get(Calendar.MINUTE)
        val second = cal.get(Calendar.SECOND)
        val hourFloat = hour24 + minute / 60f + second / 3600f

        // Compute astronomical sunrise & sunset using NOAA solar equations at local solar noon
        val gammaNoon = (2.0 * PI / daysInYear) * (dayOfYear - 1)
        val eqTimeNoon = equationOfTimeMinutes(gammaNoon)
        val declNoon = solarDeclinationRad(gammaNoon)
        val latRad = Math.toRadians(city.latDeg)

        val cosZenith = cos(Math.toRadians(90.833))
        val cosHa = ((cosZenith / (cos(latRad) * cos(declNoon))) - tan(latRad) * tan(declNoon))
            .coerceIn(-0.999, 0.999)
        val haDeg = Math.toDegrees(acos(cosHa))

        // IST is UTC + 5h30m (+330 minutes). East longitude is positive.
        val solarNoonMinIst = 720.0 - 4.0 * city.lonDeg - eqTimeNoon + 330.0
        val sunriseMinIst = solarNoonMinIst - 4.0 * haDeg
        val sunsetMinIst = solarNoonMinIst + 4.0 * haDeg

        val sunriseHour = (sunriseMinIst / 60.0).toFloat().coerceIn(4.5f, 8.0f)
        val sunsetHour = (sunsetMinIst / 60.0).toFloat().coerceIn(16.5f, 20.5f)
        val solarNoonHour = (solarNoonMinIst / 60.0).toFloat()

        // Current solar elevation at exact IST hourFloat
        val gammaNow = (2.0 * PI / daysInYear) * (dayOfYear - 1 + (hourFloat - 12.0) / 24.0)
        val eqTimeNow = equationOfTimeMinutes(gammaNow)
        val declNow = solarDeclinationRad(gammaNow)
        val trueSolarTimeMin = ((hourFloat * 60.0 + eqTimeNow + 4.0 * city.lonDeg - 330.0) % 1440.0 + 1440.0) % 1440.0
        val hourAngleRad = Math.toRadians(trueSolarTimeMin / 4.0 - 180.0)
        val sinElev = (sin(latRad) * sin(declNow) + cos(latRad) * cos(declNow) * cos(hourAngleRad))
            .coerceIn(-1.0, 1.0)
        val solarElevationDeg = Math.toDegrees(asin(sinElev)).toFloat()

        val phase = resolveDayPhase(hourFloat, sunriseHour, sunsetHour)
        val nightLightFactor = computeNightLightFactor(hourFloat, sunriseHour, sunsetHour)
        val starVisibility = computeStarVisibility(hourFloat, sunriseHour, sunsetHour)

        val hr12 = when {
            hour24 == 0 -> 12
            hour24 > 12 -> hour24 - 12
            else -> hour24
        }
        val amPm = if (hour24 < 12) "AM" else "PM"
        val formattedClock = String.format(Locale.US, "%02d:%02d %s IST", hr12, minute, amPm)
        val monthName = MONTH_NAMES[(month - 1).coerceIn(0, 11)]
        val formattedDate = String.format(Locale.US, "%02d %s", dayOfMonth, monthName)
        val formattedSunWindow = "Rise ${formatHour12(sunriseHour)} • Set ${formatHour12(sunsetHour)}"

        return IndiaSolarSnapshot(
            utcEpochMs = utcEpochMs,
            city = city,
            year = year,
            month = month,
            dayOfMonth = dayOfMonth,
            hour24 = hour24,
            minute = minute,
            second = second,
            hourFloat = hourFloat,
            sunriseHour = sunriseHour,
            sunsetHour = sunsetHour,
            solarNoonHour = solarNoonHour,
            solarElevationDeg = solarElevationDeg,
            phase = phase,
            nightLightFactor = nightLightFactor,
            starVisibility = starVisibility,
            isSyncedOnline = isSyncedOnline,
            formattedClock = formattedClock,
            formattedDate = formattedDate,
            formattedSunWindow = formattedSunWindow
        )
    }

    private fun equationOfTimeMinutes(gamma: Double): Double =
        229.18 * (
            0.000075 +
                0.001868 * cos(gamma) -
                0.032077 * sin(gamma) -
                0.014615 * cos(2.0 * gamma) -
                0.040849 * sin(2.0 * gamma)
            )

    private fun solarDeclinationRad(gamma: Double): Double =
        0.006918 -
            0.399912 * cos(gamma) +
            0.070257 * sin(gamma) -
            0.006758 * cos(2.0 * gamma) +
            0.000907 * sin(2.0 * gamma) -
            0.002697 * cos(3.0 * gamma) +
            0.00148 * sin(3.0 * gamma)

    fun resolveDayPhase(hourFloat: Float, sunriseHour: Float, sunsetHour: Float): IndiaDayPhase {
        val dawnStart = sunriseHour - 0.70f
        val morningStart = sunriseHour + 0.20f
        val dayStart = sunriseHour + 2.25f
        val afternoonStart = 12.75f
        val sunsetStart = sunsetHour - 0.65f
        val eveningStart = sunsetHour + 0.25f
        val nightStart = sunsetHour + 1.05f

        return when {
            hourFloat >= dawnStart && hourFloat < morningStart -> IndiaDayPhase.DAWN
            hourFloat >= morningStart && hourFloat < dayStart -> IndiaDayPhase.MORNING
            hourFloat >= dayStart && hourFloat < afternoonStart -> IndiaDayPhase.DAY
            hourFloat >= afternoonStart && hourFloat < sunsetStart -> IndiaDayPhase.AFTERNOON
            hourFloat >= sunsetStart && hourFloat < eveningStart -> IndiaDayPhase.SUNSET
            hourFloat >= eveningStart && hourFloat < nightStart -> IndiaDayPhase.EVENING
            else -> IndiaDayPhase.NIGHT
        }
    }

    /**
     * Smooth factor in [0f, 1f]:
     * 1.0 throughout night, smoothly fades down across sunrise, 0.0 during full daylight,
     * smoothly ramps up across sunset/dusk so streetlamps and windows turn on automatically at dusk.
     */
    fun computeNightLightFactor(hourFloat: Float, sunriseHour: Float, sunsetHour: Float): Float {
        val morningFadeStart = sunriseHour - 0.20f
        val morningFadeEnd = sunriseHour + 0.35f
        val eveningRampStart = sunsetHour - 0.25f
        val eveningRampEnd = sunsetHour + 0.35f

        return when {
            hourFloat < morningFadeStart -> 1f
            hourFloat <= morningFadeEnd -> 1f - smoothstep((hourFloat - morningFadeStart) / (morningFadeEnd - morningFadeStart))
            hourFloat < eveningRampStart -> 0f
            hourFloat <= eveningRampEnd -> smoothstep((hourFloat - eveningRampStart) / (eveningRampEnd - eveningRampStart))
            else -> 1f
        }
    }

    fun computeStarVisibility(hourFloat: Float, sunriseHour: Float, sunsetHour: Float): Float {
        val dawnFadeStart = sunriseHour - 0.95f
        val dawnFadeEnd = sunriseHour - 0.15f
        val duskFadeStart = sunsetHour + 0.20f
        val duskFadeEnd = sunsetHour + 0.90f

        return when {
            hourFloat < dawnFadeStart -> 1f
            hourFloat <= dawnFadeEnd -> 1f - smoothstep((hourFloat - dawnFadeStart) / (dawnFadeEnd - dawnFadeStart))
            hourFloat < duskFadeStart -> 0f
            hourFloat <= duskFadeEnd -> smoothstep((hourFloat - duskFadeStart) / (duskFadeEnd - duskFadeStart))
            else -> 1f
        }
    }

    private fun smoothstep(t: Float): Float {
        val c = t.coerceIn(0f, 1f)
        return c * c * (3f - 2f * c)
    }

    private fun formatHour12(hourFloat: Float): String {
        val totalMinutes = floor(hourFloat * 60f).toInt().coerceIn(0, 1439)
        val h24 = totalMinutes / 60
        val m = totalMinutes % 60
        val h12 = if (h24 == 0) 12 else if (h24 > 12) h24 - 12 else h24
        val amPm = if (h24 < 12) "AM" else "PM"
        return String.format(Locale.US, "%02d:%02d %s", h12, m, amPm)
    }
}

/**
 * Authoritative world clock tracker:
 * - Online: anchors authoritative server epoch to device monotonic elapsedRealtime() so tampering
 *   with device wall clock does not affect synchronized room lighting/schedules.
 * - Disconnect: keeps monotonic anchor active and marks isOnlineSynced = false until reconnected.
 * - Pure Offline launch: reads device wall clock converted directly to Asia/Kolkata.
 */
class ServerClockSync(
    private val monotonicClockMs: () -> Long = { SystemClock.elapsedRealtime() },
    private val wallClockMs: () -> Long = { System.currentTimeMillis() }
) {
    @Volatile
    private var serverEpochAtSyncMs: Long? = null

    @Volatile
    private var monotonicAtSyncMs: Long = 0L

    @Volatile
    var isOnlineSynced: Boolean = false
        private set

    fun syncFromServer(serverTimeMs: Long, rttMs: Long = 0L) {
        if (serverTimeMs <= 1_500_000_000_000L) return
        val adjusted = serverTimeMs + (rttMs.coerceIn(0L, 4_000L) / 2L)
        serverEpochAtSyncMs = adjusted
        monotonicAtSyncMs = monotonicClockMs()
        isOnlineSynced = true
    }

    fun markOffline() {
        isOnlineSynced = false
    }

    fun clearSync() {
        serverEpochAtSyncMs = null
        monotonicAtSyncMs = 0L
        isOnlineSynced = false
    }

    fun currentEpochMs(): Long {
        val anchor = serverEpochAtSyncMs
        return if (anchor != null) {
            val delta = (monotonicClockMs() - monotonicAtSyncMs).coerceAtLeast(0L)
            anchor + delta
        } else {
            wallClockMs()
        }
    }
}
