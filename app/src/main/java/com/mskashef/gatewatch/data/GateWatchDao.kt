package com.mskashef.gatewatch.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

data class AppUsageSummary(
    val uid: Int,
    val packageName: String?,
    val appName: String,
    val connectionCount: Int,
    val blockedCount: Int,
    val totalTxBytes: Long,
    val totalRxBytes: Long,
    val lastSeenAt: Long,
    val uniqueDomains: Int
)

data class AppDomainSummary(
    val domain: String,
    val connectionCount: Int,
    val blockedCount: Int,
    val totalTxBytes: Long,
    val totalRxBytes: Long,
    val lastSeenAt: Long
)

data class TotalsSummary(
    val connectionCount: Int,
    val blockedCount: Int,
    val totalTxBytes: Long,
    val totalRxBytes: Long,
    val uniqueApps: Int,
    val uniqueDomains: Int
)

@Dao
interface GateWatchDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFlow(flow: FlowEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFlows(flows: List<FlowEntity>)

    @Update
    suspend fun updateFlows(flows: List<FlowEntity>)

    @Query("SELECT * FROM connections WHERE id = :id LIMIT 1")
    suspend fun getFlowById(id: Long): FlowEntity?

    @Query("SELECT * FROM connections ORDER BY startedAt DESC LIMIT :limit")
    fun observeRecentFlows(limit: Int = 500): Flow<List<FlowEntity>>

    @Query("SELECT * FROM connections ORDER BY startedAt DESC")
    suspend fun getAllFlowsForExport(): List<FlowEntity>

    @Query(
        """
        SELECT uid, packageName, appName,
               COUNT(*) AS connectionCount,
               COALESCE(SUM(CASE WHEN isBlocked = 1 THEN 1 ELSE 0 END), 0) AS blockedCount,
               COALESCE(SUM(txBytes), 0) AS totalTxBytes,
               COALESCE(SUM(rxBytes), 0) AS totalRxBytes,
               MAX(lastSeenAt) AS lastSeenAt,
               COUNT(DISTINCT domain) AS uniqueDomains
        FROM connections
        GROUP BY uid, packageName, appName
        ORDER BY (totalTxBytes + totalRxBytes) DESC, connectionCount DESC
        """
    )
    fun observeAppSummaries(): Flow<List<AppUsageSummary>>

    @Query(
        """
        SELECT domain,
               COUNT(*) AS connectionCount,
               COALESCE(SUM(CASE WHEN isBlocked = 1 THEN 1 ELSE 0 END), 0) AS blockedCount,
               COALESCE(SUM(txBytes), 0) AS totalTxBytes,
               COALESCE(SUM(rxBytes), 0) AS totalRxBytes,
               MAX(lastSeenAt) AS lastSeenAt
        FROM connections
        WHERE uid = :uid AND domain IS NOT NULL
        GROUP BY domain
        ORDER BY (totalTxBytes + totalRxBytes) DESC, connectionCount DESC
        LIMIT 100
        """
    )
    fun observeDomainSummariesForUid(uid: Int): Flow<List<AppDomainSummary>>

    @Query(
        """
        SELECT COUNT(*) AS connectionCount,
               COALESCE(SUM(CASE WHEN isBlocked = 1 THEN 1 ELSE 0 END), 0) AS blockedCount,
               COALESCE(SUM(txBytes), 0) AS totalTxBytes,
               COALESCE(SUM(rxBytes), 0) AS totalRxBytes,
               COUNT(DISTINCT uid) AS uniqueApps,
               COUNT(DISTINCT domain) AS uniqueDomains
        FROM connections
        """
    )
    fun observeTotals(): Flow<TotalsSummary>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertDnsEvents(events: List<DnsEntity>)

    @Query("SELECT * FROM dns_events ORDER BY timestamp DESC LIMIT :limit")
    fun observeRecentDns(limit: Int = 300): Flow<List<DnsEntity>>

    @Query("SELECT * FROM dns_events ORDER BY timestamp DESC")
    suspend fun getAllDnsForExport(): List<DnsEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHttpExchange(exchange: HttpExchangeEntity): Long

    @Query("SELECT * FROM http_exchanges ORDER BY timestamp DESC LIMIT :limit")
    fun observeRecentHttpExchanges(limit: Int = 300): Flow<List<HttpExchangeEntity>>

    @Query("SELECT * FROM http_exchanges ORDER BY timestamp DESC")
    suspend fun getAllHttpForExport(): List<HttpExchangeEntity>

    @Query("SELECT DISTINCT domain FROM connections WHERE uid = :uid AND domain IS NOT NULL")
    fun observeDomainsForUid(uid: Int): Flow<List<String>>

    @Query("DELETE FROM http_exchanges WHERE timestamp < :cutoffMs")
    suspend fun pruneHttpOlderThan(cutoffMs: Long): Int

    @Query("DELETE FROM http_exchanges")
    suspend fun clearHttpExchanges()

    @Query("SELECT COUNT(*) FROM http_exchanges")
    fun observeHttpCount(): Flow<Int>

    @Query("DELETE FROM connections WHERE startedAt < :cutoffMs")
    suspend fun pruneFlowsOlderThan(cutoffMs: Long): Int

    @Query("DELETE FROM dns_events WHERE timestamp < :cutoffMs")
    suspend fun pruneDnsOlderThan(cutoffMs: Long): Int

    @Query("DELETE FROM connections")
    suspend fun clearFlows()

    @Query("DELETE FROM dns_events")
    suspend fun clearDnsEvents()

    @Query("SELECT COUNT(*) FROM connections")
    fun observeFlowCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM dns_events")
    fun observeDnsCount(): Flow<Int>

    // --- V2Ray / Xray profiles ---
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProfile(profile: VpnProfileEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProfiles(profiles: List<VpnProfileEntity>)

    @Update
    suspend fun updateProfile(profile: VpnProfileEntity)

    @Query("SELECT * FROM vpn_profiles ORDER BY sortOrder ASC, addedAt DESC")
    fun observeProfiles(): Flow<List<VpnProfileEntity>>

    @Query("SELECT * FROM vpn_profiles WHERE id = :id LIMIT 1")
    suspend fun getProfileById(id: Long): VpnProfileEntity?

    @Query("DELETE FROM vpn_profiles WHERE id = :id")
    suspend fun deleteProfileById(id: Long)

    @Query("UPDATE vpn_profiles SET lastDelayMs = :delayMs WHERE id = :id")
    suspend fun updateProfileDelay(id: Long, delayMs: Int?)

    @Query("UPDATE vpn_profiles SET totalTxBytes = totalTxBytes + :txDelta, totalRxBytes = totalRxBytes + :rxDelta, lastConnectedAt = :timestampMs WHERE id = :id")
    suspend fun addProfileTraffic(id: Long, txDelta: Long, rxDelta: Long, timestampMs: Long)

    @Query("SELECT COUNT(*) FROM vpn_profiles")
    fun observeProfileCount(): Flow<Int>

    @Query("DELETE FROM vpn_profiles WHERE subscriptionId = :subscriptionId")
    suspend fun deleteProfilesBySubscriptionId(subscriptionId: Long)

    @Query("SELECT * FROM vpn_profiles WHERE subscriptionId = :subscriptionId ORDER BY sortOrder ASC")
    suspend fun getProfilesBySubscriptionId(subscriptionId: Long): List<VpnProfileEntity>

    @Query("DELETE FROM vpn_profiles WHERE lastDelayMs IS NOT NULL AND lastDelayMs <= 0")
    suspend fun deleteFailedProfiles(): Int

    // --- Subscriptions ---
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSubscription(sub: SubscriptionEntity): Long

    @Update
    suspend fun updateSubscription(sub: SubscriptionEntity)

    @Update
    suspend fun updateSubscriptions(subs: List<SubscriptionEntity>)

    @Query("SELECT * FROM subscriptions ORDER BY sortOrder ASC, addedAt DESC")
    fun observeSubscriptions(): Flow<List<SubscriptionEntity>>

    @Query("SELECT * FROM subscriptions WHERE id = :id LIMIT 1")
    suspend fun getSubscriptionById(id: Long): SubscriptionEntity?

    @Query("DELETE FROM subscriptions WHERE id = :id")
    suspend fun deleteSubscriptionById(id: Long)
}
