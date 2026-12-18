package app.goodboy13.bignotes.core.storage

import org.junit.Assert.*
import org.junit.Test
import java.util.TimeZone

class AutoRetentionPolicyTest {

    private val dayMs = 24L * 60L * 60L * 1000L

    private fun snap(id: String, timestamp: Long, trigger: String): TimelineSnapshotSummary =
        TimelineSnapshotSummary(
            id = id,
            timestamp = timestamp,
            formattedDate = id,
            trigger = trigger,
            totalNotes = 1,
            totalFolders = 1
        )

    @Test
    fun testManualSnapshotsAreNeverDeleted() {
        val now = 100L * dayMs
        val snapshots = (0 until 20).map { i ->
            snap("auto_$i", now - i * dayMs, "Auto (App Minimized)")
        } + listOf(
            snap("manual_very_old", now - 200L * dayMs, "Manual Backup")
        )

        val toDelete = AutoRetentionPolicy.selectAutoSnapshotsToDelete(
            snapshots = snapshots,
            nowMillis = now,
            keepRecentAutoCount = 5,
            dailyWindowDays = 10,
            weeklyWindowDays = 30,
            timeZone = TimeZone.getTimeZone("UTC")
        )

        assertFalse("Manual backups must never be auto-pruned", toDelete.contains("manual_very_old"))
        assertTrue(toDelete.isNotEmpty())
    }

    @Test
    fun testKeepsRecentAutoAndOnePerDayAndWeek() {
        val now = 1_800_000_000_000L
        val snapshots = mutableListOf<TimelineSnapshotSummary>()

        // 12 very recent auto backups within the last hour (keep top 10, thin older 2 into daily bucket)
        for (i in 0 until 12) {
            snapshots.add(snap("recent_$i", now - i * 60_000L, "Auto (App Minimized)"))
        }
        // Two auto backups on day -12 (keep only the newer one of that day)
        snapshots.add(snap("d12_new", now - 12L * dayMs + 3_600_000L, "Auto (App Minimized)"))
        snapshots.add(snap("d12_old", now - 12L * dayMs, "Auto (App Minimized)"))
        // Very old auto backup beyond weekly window (56 days)
        snapshots.add(snap("expired_90d", now - 90L * dayMs, "Auto (App Minimized)"))

        val toDelete = AutoRetentionPolicy.selectAutoSnapshotsToDelete(
            snapshots = snapshots,
            nowMillis = now,
            keepRecentAutoCount = 10,
            dailyWindowDays = 14,
            weeklyWindowDays = 56,
            timeZone = TimeZone.getTimeZone("UTC")
        )

        for (i in 0 until 10) {
            assertFalse("recent_$i must be kept", toDelete.contains("recent_$i"))
        }
        assertFalse("Newest snapshot on day -12 must be kept", toDelete.contains("d12_new"))
        assertTrue("Older duplicate on day -12 must be pruned", toDelete.contains("d12_old"))
        assertTrue("Snapshot older than weekly window must be pruned", toDelete.contains("expired_90d"))
    }
}
