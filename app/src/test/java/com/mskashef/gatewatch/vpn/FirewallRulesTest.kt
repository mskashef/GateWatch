package com.mskashef.gatewatch.vpn

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FirewallRulesTest {
    @Test
    fun blocksExactAndSubdomainMatches() {
        val snap = FirewallSnapshot(
            enabled = true,
            blockTrackers = false,
            blockedPackages = setOf("com.example.noisy"),
            blockedDomains = setOf("doubleclick.net", "*.ads.example.com")
        )
        assertTrue(FirewallRules.shouldBlockApp(snap, "com.example.noisy"))
        assertFalse(FirewallRules.shouldBlockApp(snap, "com.example.safe"))

        assertTrue(FirewallRules.shouldBlockDomain(snap, "doubleclick.net"))
        assertTrue(FirewallRules.shouldBlockDomain(snap, "googleads.g.doubleclick.net"))
        assertTrue(FirewallRules.shouldBlockDomain(snap, "sub.ads.example.com"))
        assertFalse(FirewallRules.shouldBlockDomain(snap, "notdoubleclick.net"))
        assertFalse(FirewallRules.shouldBlockDomain(snap, "wikipedia.org"))
    }

    @Test
    fun blocksTrackersWhenEnabledAndRespectsMasterToggle() {
        val active = FirewallSnapshot(enabled = true, blockTrackers = true)
        assertTrue(FirewallRules.shouldBlockDomain(active, "graph.facebook.com"))
        assertTrue(FirewallRules.shouldBlockDomain(active, "crashlyticsreports-pa.googleapis.com"))
        assertFalse(FirewallRules.shouldBlockDomain(active, "example.org"))

        val disabled = active.copy(enabled = false)
        assertFalse(FirewallRules.shouldBlockDomain(disabled, "graph.facebook.com"))
    }
}
