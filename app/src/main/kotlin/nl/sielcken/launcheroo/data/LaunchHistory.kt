package nl.sielcken.launcheroo.data

import kotlinx.serialization.Serializable
import kotlin.math.pow

@Serializable
data class LaunchRecord(val score: Double, val lastLaunch: Long)

/** Counts app launches on this phone. Older launches fade, so the list follows changing habits. */
@Serializable
data class LaunchHistory(
    val records: Map<String, LaunchRecord> = emptyMap(),
    /** The app that was last opened after typing a text. */
    val picks: Map<String, String> = emptyMap(),
) {

    fun afterLaunch(appId: String, now: Long): LaunchHistory =
        copy(records = records + (appId to LaunchRecord(score(appId, now) + 1, now)))

    /** Remembers [appId] for [text] and everything typed on the way there, so next time one letter can do. */
    fun afterPick(text: String, appId: String): LaunchHistory {
        val typed = (1..text.length).map { text.take(it) }.toSet()
        val kept = (picks - typed).entries.map { it.toPair() } + typed.map { it to appId }
        return copy(picks = kept.takeLast(MAX_PICKS).toMap())
    }

    /** 0 when it was never opened. */
    fun lastLaunch(appId: String): Long = records[appId]?.lastLaunch ?: 0

    fun score(appId: String, now: Long): Double {
        val record = records[appId] ?: return 0.0
        val age = (now - record.lastLaunch).coerceAtLeast(0)
        return record.score * 0.5.pow(age.toDouble() / HALF_LIFE_MS)
    }

    companion object {
        private const val HALF_LIFE_MS = 7 * 24 * 60 * 60 * 1000L
        private const val MAX_PICKS = 500
    }
}
