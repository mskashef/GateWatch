package com.mskashef.gatewatch.vpn

import android.util.Log
import com.mskashef.gatewatch.core.Formatters
import com.mskashef.gatewatch.data.CaptureMode
import com.mskashef.gatewatch.data.DnsEntity
import com.mskashef.gatewatch.data.DomainSource
import com.mskashef.gatewatch.data.FlowEntity
import com.mskashef.gatewatch.data.FlowStatus
import com.mskashef.gatewatch.data.GateWatchDao
import com.mskashef.gatewatch.data.ProxyMode
import com.mskashef.gatewatch.inspect.DnsParser
import com.mskashef.gatewatch.inspect.HttpHostParser
import com.mskashef.gatewatch.inspect.QuicSniParser
import com.mskashef.gatewatch.inspect.TlsSniParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicLong

data class VpnRuntimeState(
    val isRunning: Boolean = false,
    val isConnecting: Boolean = false,
    val isDisconnecting: Boolean = false,
    val captureMode: CaptureMode = CaptureMode.ALL_APPS,
    val targetPackage: String? = null,
    val targetAppName: String? = null,
    val startedAtMs: Long = 0L,
    val sessionTxBytes: Long = 0L,
    val sessionRxBytes: Long = 0L,
    val activeFlows: Int = 0,
    val totalFlows: Int = 0,
    val blockedFlows: Int = 0,
    val tlsInspectionActive: Boolean = false,
    val inspectedAppCount: Int = 0,
    val upstreamProxyActive: Boolean = false,
    val proxyMode: ProxyMode = ProxyMode.DIRECT,
    val activeProfileName: String? = null,
    val lastError: String? = null
)

object VpnStatusBus {
    private val _state = MutableStateFlow(VpnRuntimeState())
    val state: StateFlow<VpnRuntimeState> = _state.asStateFlow()

    fun update(transform: (VpnRuntimeState) -> VpnRuntimeState) {
        _state.value = transform(_state.value)
    }

    fun resetStopped(error: String? = null) {
        _state.value = VpnRuntimeState(isRunning = false, lastError = error)
    }
}

/**
 * Coordinates callbacks from the native zdtun thread, correlates DNS IP->domain mappings,
 * extracts TLS SNI / HTTP Host metadata passively, and flushes batched writes to Room.
 */
class FlowTracker(
    private val dao: GateWatchDao,
    private val uidResolver: UidResolver,
    private val protectFn: (Int) -> Boolean,
    private val firewallProvider: () -> FirewallSnapshot,
    private val loggingEnabledProvider: () -> Boolean,
    private val singleAppPackage: String?,
    private val singleAppUid: Int?,
    private val inspectedUids: Set<Int> = emptySet(),
    private val inspectionProxy: LocalInspectionProxy? = null,
    private val upstreamProxyEnabled: Boolean = false,
    private val retentionDays: Int
) : NativeTunnelCallbacks {

    private class ActiveFlow(
        val nativeId: Long,
        var dbId: Long = 0L,
        val uid: Int,
        val packageName: String?,
        val appName: String,
        val protocol: Int,
        val ipVersion: Int,
        val srcIp: String,
        val srcPort: Int,
        val dstIp: String,
        val dstPort: Int,
        var domain: String?,
        var domainSource: String,
        var status: Int = 0,
        var errorCode: Int = 0,
        var txBytes: Long = 0L,
        var rxBytes: Long = 0L,
        var lastCountedTx: Long = 0L,
        var lastCountedRx: Long = 0L,
        var txPackets: Long = 0L,
        var rxPackets: Long = 0L,
        val startedAt: Long,
        var lastSeenAt: Long,
        var endedAt: Long? = null,
        var isBlocked: Boolean = false,
        @Volatile var dirty: Boolean = true,
        @Volatile var closed: Boolean = false
    ) {
        fun toEntity(): FlowEntity = FlowEntity(
            id = dbId,
            uid = uid,
            packageName = packageName,
            appName = appName,
            protocol = protocol,
            ipVersion = ipVersion,
            srcIp = srcIp,
            srcPort = srcPort,
            dstIp = dstIp,
            dstPort = dstPort,
            domain = domain,
            domainSource = domainSource,
            status = status,
            errorCode = errorCode,
            txBytes = txBytes,
            rxBytes = rxBytes,
            txPackets = txPackets,
            rxPackets = rxPackets,
            startedAt = startedAt,
            lastSeenAt = lastSeenAt,
            endedAt = endedAt,
            isSingleAppMode = false,
            isBlocked = isBlocked
        )
    }

    private val isSingleApp = singleAppPackage != null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val activeFlows = ConcurrentHashMap<Long, ActiveFlow>()
    private val pendingClosed = ConcurrentLinkedQueue<ActiveFlow>()
    private val pendingDns = ConcurrentLinkedQueue<DnsEntity>()

    // Bounded LRU cache mapping resolved IP -> domain name
    private val ipToDomainCache = Collections.synchronizedMap(
        object : LinkedHashMap<String, String>(512, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean {
                return size > 2048
            }
        }
    )

    private val sessionTx = AtomicLong(0L)
    private val sessionRx = AtomicLong(0L)
    private val totalFlows = AtomicLong(0L)
    private val blockedFlows = AtomicLong(0L)

    init {
        scope.launch {
            runCatching {
                val cutoff = System.currentTimeMillis() - retentionDays * 86_400_000L
                dao.pruneFlowsOlderThan(cutoff)
                dao.pruneDnsOlderThan(cutoff)
                dao.pruneHttpOlderThan(cutoff)
            }
        }
        scope.launch {
            while (isActive) {
                delay(650L)
                flushToDb()
            }
        }
    }

    override fun protectSocket(fd: Int): Boolean = protectFn(fd)

    override fun onConnectionOpen(
        flowId: Long,
        ipVersion: Int,
        protocol: Int,
        srcIp: String,
        srcPort: Int,
        dstIp: String,
        dstPort: Int,
        startedAtMs: Long
    ): Int {
        val identity = uidResolver.resolveUid(
            protocol = protocol,
            srcIp = srcIp,
            srcPort = srcPort,
            dstIp = dstIp,
            dstPort = dstPort,
            singleAppPackage = singleAppPackage,
            singleAppUid = singleAppUid
        )

        val fw = firewallProvider()
        val cachedDomain = if (dstPort != 53) ipToDomainCache[dstIp] else null

        // Local Firewall: immediately block disallowed apps or known blocked domains
        if (FirewallRules.shouldBlockApp(fw, identity.packageName) ||
            FirewallRules.shouldBlockDomain(fw, cachedDomain)
        ) {
            recordBlockedFlow(
                uid = identity.uid,
                packageName = identity.packageName,
                appName = identity.appName,
                protocol = protocol,
                ipVersion = ipVersion,
                srcIp = srcIp,
                srcPort = srcPort,
                dstIp = dstIp,
                dstPort = dstPort,
                domain = cachedDomain,
                domainSource = if (cachedDomain != null) DomainSource.DNS else DomainSource.UNKNOWN,
                timestampMs = startedAtMs
            )
            return NativeTunnelCallbacks.ACTION_DROP
        }

        // Selective per-app HTTPS/HTTP inspection while ALL apps keep flowing normally
        val shouldInspect = inspectionProxy != null && identity.uid in inspectedUids
        if (shouldInspect) {
            if (protocol == Formatters.PROTO_UDP && dstPort == 443) {
                return NativeTunnelCallbacks.ACTION_DROP
            }
            if (protocol == Formatters.PROTO_TCP && dstPort in INSPECTED_TCP_PORTS) {
                val flow = ActiveFlow(
                    nativeId = flowId,
                    uid = identity.uid,
                    packageName = identity.packageName,
                    appName = identity.appName,
                    protocol = protocol,
                    ipVersion = ipVersion,
                    srcIp = srcIp,
                    srcPort = srcPort,
                    dstIp = dstIp,
                    dstPort = dstPort,
                    domain = cachedDomain,
                    domainSource = if (cachedDomain != null) DomainSource.DNS else DomainSource.UNKNOWN,
                    startedAt = startedAtMs,
                    lastSeenAt = startedAtMs
                )
                activeFlows[flowId] = flow
                totalFlows.incrementAndGet()
                inspectionProxy?.registerPendingFlow(
                    dstIp = dstIp,
                    dstPort = dstPort,
                    uid = identity.uid,
                    packageName = identity.packageName,
                    appName = identity.appName,
                    domainHint = cachedDomain
                )
                return NativeTunnelCallbacks.ACTION_INSPECT_PROXY
            }
        }

        val flow = ActiveFlow(
            nativeId = flowId,
            uid = identity.uid,
            packageName = identity.packageName,
            appName = identity.appName,
            protocol = protocol,
            ipVersion = ipVersion,
            srcIp = srcIp,
            srcPort = srcPort,
            dstIp = dstIp,
            dstPort = dstPort,
            domain = cachedDomain,
            domainSource = if (cachedDomain != null) DomainSource.DNS else DomainSource.UNKNOWN,
            startedAt = startedAtMs,
            lastSeenAt = startedAtMs
        )
        activeFlows[flowId] = flow
        totalFlows.incrementAndGet()

        // Route all allowed TCP/UDP through upstream SOCKS5 when enabled (skipping ICMP)
        return if (upstreamProxyEnabled &&
            (protocol == Formatters.PROTO_TCP || protocol == Formatters.PROTO_UDP)
        ) {
            NativeTunnelCallbacks.ACTION_INSPECT_PROXY
        } else {
            NativeTunnelCallbacks.ACTION_NORMAL
        }
    }

    private fun recordBlockedFlow(
        uid: Int,
        packageName: String?,
        appName: String,
        protocol: Int,
        ipVersion: Int,
        srcIp: String,
        srcPort: Int,
        dstIp: String,
        dstPort: Int,
        domain: String?,
        domainSource: String,
        timestampMs: Long
    ) {
        totalFlows.incrementAndGet()
        blockedFlows.incrementAndGet()
        val blockedFlow = ActiveFlow(
            nativeId = -System.nanoTime(),
            uid = uid,
            packageName = packageName,
            appName = appName,
            protocol = protocol,
            ipVersion = ipVersion,
            srcIp = srcIp,
            srcPort = srcPort,
            dstIp = dstIp,
            dstPort = dstPort,
            domain = domain,
            domainSource = domainSource,
            status = FlowStatus.BLOCKED,
            startedAt = timestampMs,
            lastSeenAt = timestampMs,
            endedAt = timestampMs,
            isBlocked = true,
            closed = true
        )
        pendingClosed.add(blockedFlow)
    }

    override fun onConnectionUpdate(
        flowId: Long,
        status: Int,
        txBytes: Long,
        rxBytes: Long,
        txPackets: Long,
        rxPackets: Long,
        lastSeenAtMs: Long
    ) {
        val flow = activeFlows[flowId] ?: return
        applyCounters(flow, status, txBytes, rxBytes, txPackets, rxPackets, lastSeenAtMs)
    }

    override fun onConnectionClose(
        flowId: Long,
        status: Int,
        errorCode: Int,
        txBytes: Long,
        rxBytes: Long,
        txPackets: Long,
        rxPackets: Long,
        lastSeenAtMs: Long
    ) {
        val flow = activeFlows.remove(flowId) ?: return
        applyCounters(flow, status, txBytes, rxBytes, txPackets, rxPackets, lastSeenAtMs)
        flow.errorCode = errorCode
        flow.endedAt = lastSeenAtMs
        flow.closed = true
        flow.dirty = true
        pendingClosed.add(flow)
    }

    private fun applyCounters(
        flow: ActiveFlow,
        status: Int,
        txBytes: Long,
        rxBytes: Long,
        txPackets: Long,
        rxPackets: Long,
        lastSeenAtMs: Long
    ) {
        val deltaTx = (txBytes - flow.lastCountedTx).coerceAtLeast(0L)
        val deltaRx = (rxBytes - flow.lastCountedRx).coerceAtLeast(0L)
        if (deltaTx > 0L) sessionTx.addAndGet(deltaTx)
        if (deltaRx > 0L) sessionRx.addAndGet(deltaRx)

        flow.lastCountedTx = txBytes
        flow.lastCountedRx = rxBytes
        flow.status = status
        flow.txBytes = txBytes
        flow.rxBytes = rxBytes
        flow.txPackets = txPackets
        flow.rxPackets = rxPackets
        flow.lastSeenAt = lastSeenAtMs
        flow.dirty = true
    }

    override fun onPayload(
        flowId: Long,
        protocol: Int,
        dstPort: Int,
        outbound: Boolean,
        isDns: Boolean,
        payload: ByteArray,
        timestampMs: Long
    ): Int {
        val flow = activeFlows[flowId] ?: return NativeTunnelCallbacks.PAYLOAD_CONTINUE
        val fw = firewallProvider()

        if (isDns) {
            val isTcp = (protocol == Formatters.PROTO_TCP)
            val dns = DnsParser.parse(payload, isTcp = isTcp) ?: return NativeTunnelCallbacks.PAYLOAD_CONTINUE
            val domain = dns.queryDomain
            if (domain != null) {
                val blocked = FirewallRules.shouldBlockDomain(fw, domain)
                if (flow.domain == null) {
                    flow.domain = domain
                    flow.domainSource = DomainSource.DNS
                    flow.dirty = true
                }
                if (blocked) {
                    flow.isBlocked = true
                    flow.status = FlowStatus.BLOCKED
                    flow.dirty = true
                    blockedFlows.incrementAndGet()
                }
                if (dns.isResponse && !blocked) {
                    for (ip in dns.resolvedIps) {
                        ipToDomainCache[ip] = domain
                    }
                }
                pendingDns.add(
                    DnsEntity(
                        uid = flow.uid,
                        packageName = flow.packageName,
                        appName = flow.appName,
                        domain = domain,
                        queryType = dns.queryType,
                        resolvedIps = if (blocked) "BLOCKED" else dns.resolvedIps.joinToString(", "),
                        rcode = dns.rcode,
                        isResponse = dns.isResponse,
                        timestamp = timestampMs
                    )
                )
                if (blocked) {
                    return NativeTunnelCallbacks.PAYLOAD_BLOCK
                }
            }
            return NativeTunnelCallbacks.PAYLOAD_CONTINUE
        }

        if (!outbound) return NativeTunnelCallbacks.PAYLOAD_CONTINUE

        if (protocol == Formatters.PROTO_TCP) {
            val sni = TlsSniParser.extractSni(payload)
            if (sni != null) {
                flow.domain = sni
                flow.domainSource = DomainSource.TLS_SNI
                flow.dirty = true
                return if (FirewallRules.shouldBlockDomain(fw, sni)) {
                    markFlowBlocked(flow)
                    NativeTunnelCallbacks.PAYLOAD_BLOCK
                } else {
                    NativeTunnelCallbacks.PAYLOAD_DONE
                }
            }

            val host = HttpHostParser.extractHost(payload)
            if (host != null) {
                flow.domain = host
                flow.domainSource = DomainSource.HTTP_HOST
                flow.dirty = true
                return if (FirewallRules.shouldBlockDomain(fw, host)) {
                    markFlowBlocked(flow)
                    NativeTunnelCallbacks.PAYLOAD_BLOCK
                } else {
                    NativeTunnelCallbacks.PAYLOAD_DONE
                }
            }
        } else if (protocol == Formatters.PROTO_UDP && dstPort == 443) {
            val quicSni = QuicSniParser.extractSni(payload)
            if (quicSni != null) {
                flow.domain = quicSni
                flow.domainSource = DomainSource.QUIC_SNI
                flow.dirty = true
                return if (FirewallRules.shouldBlockDomain(fw, quicSni)) {
                    markFlowBlocked(flow)
                    NativeTunnelCallbacks.PAYLOAD_BLOCK
                } else {
                    NativeTunnelCallbacks.PAYLOAD_DONE
                }
            }
        }

        return NativeTunnelCallbacks.PAYLOAD_CONTINUE
    }

    private fun markFlowBlocked(flow: ActiveFlow) {
        if (!flow.isBlocked) {
            flow.isBlocked = true
            flow.status = FlowStatus.BLOCKED
            flow.dirty = true
            blockedFlows.incrementAndGet()
        }
    }

    private suspend fun flushToDb() {
        runCatching {
            val loggingEnabled = loggingEnabledProvider()
            val drainedClosed = mutableListOf<ActiveFlow>()
            while (true) {
                val item = pendingClosed.poll() ?: break
                drainedClosed.add(item)
            }

            if (loggingEnabled) {
                val toInsert = mutableListOf<Pair<ActiveFlow, FlowEntity>>()
                val toUpdate = mutableListOf<FlowEntity>()

                val candidates = ArrayList<ActiveFlow>(activeFlows.values.size + drainedClosed.size)
                candidates.addAll(activeFlows.values)
                candidates.addAll(drainedClosed)

                for (flow in candidates) {
                    if (!flow.dirty) continue
                    flow.dirty = false
                    val entity = flow.toEntity().copy(isSingleAppMode = isSingleApp)
                    if (flow.dbId == 0L) {
                        toInsert.add(flow to entity)
                    } else {
                        toUpdate.add(entity)
                    }
                }

                for ((flow, entity) in toInsert) {
                    val id = dao.insertFlow(entity)
                    flow.dbId = id
                }
                if (toUpdate.isNotEmpty()) {
                    dao.updateFlows(toUpdate)
                }

                val dnsBatch = mutableListOf<DnsEntity>()
                while (dnsBatch.size < 200) {
                    val event = pendingDns.poll() ?: break
                    dnsBatch.add(event)
                }
                if (dnsBatch.isNotEmpty()) {
                    dao.insertDnsEvents(dnsBatch)
                }
            } else {
                // Keep session counters & firewall active while discarding stored metadata logs
                while (pendingDns.poll() != null) {}
                for (flow in activeFlows.values) {
                    flow.dirty = false
                }
            }

            VpnStatusBus.update { current ->
                if (!current.isRunning) current
                else current.copy(
                    sessionTxBytes = sessionTx.get(),
                    sessionRxBytes = sessionRx.get(),
                    activeFlows = activeFlows.size,
                    totalFlows = totalFlows.get().toInt(),
                    blockedFlows = blockedFlows.get().toInt()
                )
            }
        }.onFailure { err ->
            Log.e(TAG, "Failed to flush flows to DB", err)
        }
    }

    suspend fun flushAndClose() {
        flushToDb()
        scope.cancel()
    }

    companion object {
        private const val TAG = "FlowTracker"
        private val INSPECTED_TCP_PORTS = setOf(80, 443, 8080, 8443)
    }
}
