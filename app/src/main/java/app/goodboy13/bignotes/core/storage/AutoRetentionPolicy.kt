package app.goodboy13.bignotes.core.storage

import java.util.Calendar
import java.util.TimeZone

/**
 * Grandfather-Father-Son retention policy for automatic snapshots.
 *
 * Rules:
 * - Manual snapshots are always preserved.
 * - The newest [keepRecentAutoCount] auto snapshots are always preserved.
 * - For older auto snapshots within [dailyWindowDays], the newest snapshot per calendar day is kept.
 * - For older auto snapshots within [weeklyWindowDays], the newest snapshot per calendar week is kept.
 * - Remaining older auto snapshots are selected for pruning.
 */
object AutoRetentionPolicy {
    private const val DAY_MS = 24L * 60L * 60L * 1000L

    fun selectAutoSnapshotsToDelete(
        snapshots: List<TimelineSnapshotSummary>,
        nowMillis: Long,
        keepRecentAutoCount: Int = 10,
        dailyWindowDays: Int = 14,
        weeklyWindowDays: Int = 56,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Set<String> {
        val sortedAuto = snapshots
            .filter { isAutoTrigger(it.trigger) }
            .sortedByDescending { it.timestamp }

        if (sortedAuto.size <= keepRecentAutoCount) {
            return emptySet()
        }

        val dailyCutoff = nowMillis - dailyWindowDays * DAY_MS
        val weeklyCutoff = nowMillis - weeklyWindowDays * DAY_MS

        val keepIds = mutableSetOf<String>()
        val keptDays = mutableSetOf<Long>()
        val keptWeeks = mutableSetOf<Long>()

        val cal = Calendar.getInstance(timeZone)
        for ((index, snap) in sortedAuto.withIndex()) {
            if (index < keepRecentAutoCount) {
                keepIds.add(snap.id)
                continue
            }

            if (snap.timestamp >= dailyCutoff) {
                cal.timeInMillis = snap.timestamp
                val dayKey = cal.get(Calendar.YEAR).toLong() * 1000L + cal.get(Calendar.DAY_OF_YEAR).toLong()
                if (keptDays.add(dayKey)) {
                    keepIds.add(snap.id)
                }
            } else if (snap.timestamp >= weeklyCutoff) {
                cal.timeInMillis = snap.timestamp
                val weekKey = cal.get(Calendar.YEAR).toLong() * 100L + cal.get(Calendar.WEEK_OF_YEAR).toLong()
                if (keptWeeks.add(weekKey)) {
                    keepIds.add(snap.id)
                }
            }
        }

        return sortedAuto
            .asSequence()
            .map { it.id }
            .filter { !keepIds.contains(it) }
            .toSet()
    }

    fun isAutoTrigger(trigger: String): Boolean = trigger.startsWith("Auto", ignoreCase = true)
}
