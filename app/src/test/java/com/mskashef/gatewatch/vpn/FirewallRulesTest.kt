package com.mskashef.gatewatch.vpn

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FirewallRulesTest {
    @Test
    fun blocksExactAndSubdomainMatches() {
        val snap = FirewallSnapshot(
            enabled = true,
            blockedCategories = emptySet(),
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
    fun blocksIndividualGlobalCategoriesAndRespectsMasterToggle() {
        val trackersOnly = FirewallSnapshot(enabled = true, blockedCategories = setOf("TRACKER"))
        assertTrue(FirewallRules.shouldBlockDomain(trackersOnly, "graph.facebook.com"))
        assertFalse(FirewallRules.shouldBlockDomain(trackersOnly, "crashlyticsreports-pa.googleapis.com"))
        assertFalse(FirewallRules.shouldBlockDomain(trackersOnly, "googleads.g.doubleclick.net"))

        val adsAndPush = FirewallSnapshot(enabled = true, blockedCategories = setOf("ADS", "PUSH"))
        assertTrue(FirewallRules.shouldBlockDomain(adsAndPush, "api.tapsell.ir"))
        assertTrue(FirewallRules.shouldBlockDomain(adsAndPush, "mtalk.google.com"))
        assertFalse(FirewallRules.shouldBlockDomain(adsAndPush, "example.org"))

        val disabled = adsAndPush.copy(enabled = false)
        assertFalse(FirewallRules.shouldBlockDomain(disabled, "api.tapsell.ir"))
    }
}
