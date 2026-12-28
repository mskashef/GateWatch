package com.mskashef.gatewatch.ui

import com.mskashef.gatewatch.data.FlowEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectionsModelsTest {
    private fun sampleFlow(
        id: Long,
        uid: Int = 1001,
        domain: String? = "example.com",
        tx: Long = 100L,
        rx: Long = 200L,
        startedAt: Long = 1_000_000L,
        blocked: Boolean = false
    ) = FlowEntity(
        id = id,
        uid = uid,
        packageName = "com.example.app",
        appName = "Example",
        protocol = 6,
        ipVersion = 4,
        srcIp = "10.0.0.1",
        srcPort = 40000 + id.toInt(),
        dstIp = "93.184.216.34",
        dstPort = 443,
        domain = domain,
        domainSource = "TLS_SNI",
        status = 2,
        errorCode = 0,
        txBytes = tx,
        rxBytes = rx,
        txPackets = 1,
        rxPackets = 1,
        startedAt = startedAt,
        lastSeenAt = startedAt,
        endedAt = startedAt,
        isSingleAppMode = false,
        isBlocked = blocked
    )

    @Test
    fun groupsRepeatedFlowsByAppDomainProtoAndBlockState() {
        val flows = listOf(
            sampleFlow(1, domain = "graph.facebook.com", tx = 50, rx = 100, startedAt = 10_000L),
            sampleFlow(2, domain = "graph.facebook.com", tx = 70, rx = 200, startedAt = 20_000L),
            sampleFlow(3, domain = "graph.facebook.com", tx = 0, rx = 0, startedAt = 30_000L, blocked = true),
            sampleFlow(4, domain = "example.org", tx = 10, rx = 20, startedAt = 15_000L)
        )
        val groups = ConnectionsGrouping.groupFlows(flows)
        assertEquals(3, groups.size)
        // Sorted newest first: blocked group at 30_000L
        assertTrue(groups[0].representative.isBlocked)
        assertEquals(1, groups[0].count)

        val fbAllowed = groups[1]
        assertEquals("graph.facebook.com", fbAllowed.representative.domain)
        assertEquals(2, fbAllowed.count)
        assertEquals(120L, fbAllowed.totalTxBytes)
        assertEquals(300L, fbAllowed.totalRxBytes)
        assertEquals(20_000L, fbAllowed.latestAt)
    }

    @Test
    fun filtersByTimeRangeCorrectly() {
        val now = 1_700_000_000_000L
        val flows = listOf(
            sampleFlow(1, startedAt = now - 60_000L), // 1m ago
            sampleFlow(2, startedAt = now - 20L * 60_000L), // 20m ago
            sampleFlow(3, startedAt = now - 2L * 3_600_000L) // 2h ago
        )
        assertEquals(1, ConnectionsGrouping.filterByTimeRange(flows, TimeRangeFilter.LAST_5M, now).size)
        assertEquals(2, ConnectionsGrouping.filterByTimeRange(flows, TimeRangeFilter.LAST_1H, now).size)
        assertEquals(3, ConnectionsGrouping.filterByTimeRange(flows, TimeRangeFilter.ALL, now).size)
    }
}
