package com.mskashef.gatewatch.vpn

import com.mskashef.gatewatch.inspect.DomainClassifier

data class FirewallSnapshot(
    val enabled: Boolean = true,
    val blockedCategories: Set<String> = emptySet(),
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

        if (snapshot.blockedCategories.isNotEmpty()) {
            val cat = DomainClassifier.classify(d)
            if (cat.label in snapshot.blockedCategories) {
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
