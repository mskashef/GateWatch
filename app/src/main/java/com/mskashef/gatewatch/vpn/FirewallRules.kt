package com.mskashef.gatewatch.vpn

import com.mskashef.gatewatch.inspect.DomainClassifier

data class FirewallSnapshot(
    val enabled: Boolean = true,
    val blockTrackers: Boolean = false,
    val blockedPackages: Set<String> = emptySet(),
    val blockedDomains: Set<String> = emptySet()
)

object FirewallRules {
    fun shouldBlockApp(snapshot: FirewallSnapshot, packageName: String?): Boolean {
        if (!snapshot.enabled || packageName.isNullOrBlank()) return false
        return packageName in snapshot.blockedPackages
    }

    fun shouldBlockDomain(snapshot: FirewallSnapshot, domain: String?): Boolean {
        if (!snapshot.enabled || domain.isNullOrBlank()) return false
        val d = domain.trim().lowercase().trimEnd('.')
        if (d.isEmpty()) return false

        if (snapshot.blockTrackers) {
            val cat = DomainClassifier.classify(d)
            if (DomainClassifier.isSuspiciousOrTracking(cat)) {
                return true
            }
        }

        for (rule in snapshot.blockedDomains) {
            val r = rule.trim().lowercase().removePrefix("*.").trimEnd('.')
            if (r.isEmpty()) continue
            if (d == r || d.endsWith(".$r")) {
                return true
            }
        }
        return false
    }
}
