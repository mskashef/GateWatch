package com.mskashef.gatewatch.ui

import com.mskashef.gatewatch.data.FlowEntity
import java.util.Calendar

enum class TimeRangeFilter(val labelKey: String) {
    ALL("all"),
    LAST_5M("5m"),
    LAST_1H("1h"),
    TODAY("today")
}

data class FlowGroup(
    val key: String,
    val representative: FlowEntity,
    val flows: List<FlowEntity>,
    val count: Int,
    val totalTxBytes: Long,
    val totalRxBytes: Long,
    val latestAt: Long,
    val anyActive: Boolean
)

object ConnectionsGrouping {
    fun filterByTimeRange(
        flows: List<FlowEntity>,
        range: TimeRangeFilter,
        nowMs: Long = System.currentTimeMillis()
    ): List<FlowEntity> {
        if (range == TimeRangeFilter.ALL) return flows
        val cutoff = when (range) {
            TimeRangeFilter.LAST_5M -> nowMs - 5L * 60_000L
            TimeRangeFilter.LAST_1H -> nowMs - 60L * 60_000L
            TimeRangeFilter.TODAY -> startOfDayMs(nowMs)
            TimeRangeFilter.ALL -> 0L
        }
        return flows.filter { it.lastSeenAt >= cutoff || it.startedAt >= cutoff }
    }

    fun groupFlows(flows: List<FlowEntity>): List<FlowGroup> {
        if (flows.isEmpty()) return emptyList()
        val buckets = LinkedHashMap<String, MutableList<FlowEntity>>()
        for (f in flows) {
            val endpoint = f.domain?.lowercase() ?: "${f.dstIp}:${f.dstPort}"
            val key = "${f.uid}|${f.packageName ?: ""}|$endpoint|${f.protocol}|${if (f.isBlocked) 1 else 0}"
            buckets.getOrPut(key) { mutableListOf() }.add(f)
        }
        return buckets.entries.map { (key, list) ->
            val sorted = list.sortedByDescending { it.startedAt }
            FlowGroup(
                key = key,
                representative = sorted.first(),
                flows = sorted,
                count = sorted.size,
                totalTxBytes = sorted.sumOf { it.txBytes },
                totalRxBytes = sorted.sumOf { it.rxBytes },
                latestAt = sorted.maxOf { maxOf(it.lastSeenAt, it.startedAt) },
                anyActive = sorted.any { !it.isBlocked && it.endedAt == null }
            )
        }.sortedByDescending { it.latestAt }
    }

    /**
     * Returns a stable bucket key for section headers:
     * "recent" (last 5m), "today", "yesterday", or "day:<epochMidnightMs>".
     */
    fun timeBucketKey(epochMs: Long, nowMs: Long = System.currentTimeMillis()): String {
        if (nowMs - epochMs <= 5L * 60_000L) return BUCKET_RECENT
        val todayStart = startOfDayMs(nowMs)
        if (epochMs >= todayStart) return BUCKET_TODAY
        val yesterdayStart = startOfDayMs(todayStart - 1_000L)
        if (epochMs >= yesterdayStart) return BUCKET_YESTERDAY
        return "$BUCKET_DAY_PREFIX${startOfDayMs(epochMs)}"
    }

    fun startOfDayMs(epochMs: Long): Long {
        val cal = Calendar.getInstance()
        cal.timeInMillis = epochMs
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    const val BUCKET_RECENT = "recent"
    const val BUCKET_TODAY = "today"
    const val BUCKET_YESTERDAY = "yesterday"
    const val BUCKET_DAY_PREFIX = "day:"
}
