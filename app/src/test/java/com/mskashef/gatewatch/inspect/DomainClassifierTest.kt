package com.mskashef.gatewatch.inspect

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DomainClassifierTest {
    @Test
    fun classifiesCommonCategoriesOffline() {
        assertEquals(DomainCategory.ADS, DomainClassifier.classify("googleads.g.doubleclick.net"))
        assertEquals(DomainCategory.ADS, DomainClassifier.classify("api.tapsell.ir"))
        assertEquals(DomainCategory.TRACKER, DomainClassifier.classify("graph.facebook.com"))
        assertEquals(DomainCategory.TRACKER, DomainClassifier.classify("api2.branch.io"))
        assertEquals(DomainCategory.TELEMETRY, DomainClassifier.classify("crashlyticsreports-pa.googleapis.com"))
        assertEquals(DomainCategory.PUSH, DomainClassifier.classify("mtalk.google.com"))
        assertEquals(DomainCategory.CDN, DomainClassifier.classify("scontent.cdninstagram.com"))
        assertEquals(DomainCategory.AUTH, DomainClassifier.classify("accounts.google.com"))
        assertEquals(DomainCategory.GENERAL, DomainClassifier.classify("example.org"))

        assertTrue(DomainClassifier.isSuspiciousOrTracking(DomainClassifier.classify("app-measurement.com")))
        assertFalse(DomainClassifier.isSuspiciousOrTracking(DomainClassifier.classify("example.org")))
    }
}
