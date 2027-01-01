package nl.sielcken.launcheroo.data

import kotlinx.serialization.Serializable
import kotlin.math.pow

@Serializable
data class LaunchRecord(val score: Double, val lastLaunch: Long)

/** Counts app launches on this phone. Older launches fade, so the list follows changing habits. */
@Serializable
data class LaunchHistory(val records: Map<String, LaunchRecord> = emptyMap()) {

    fun afterLaunch(appId: String, now: Long): LaunchHistory =
        LaunchHistory(records + (appId to LaunchRecord(score(appId, now) + 1, now)))

    fun score(appId: String, now: Long): Double {
        val record = records[appId] ?: return 0.0
        val age = (now - record.lastLaunch).coerceAtLeast(0)
        return record.score * 0.5.pow(age.toDouble() / HALF_LIFE_MS)
    }

    private companion object {
        const val HALF_LIFE_MS = 7 * 24 * 60 * 60 * 1000L
    }
}
