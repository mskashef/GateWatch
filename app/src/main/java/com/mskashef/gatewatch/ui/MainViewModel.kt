package com.mskashef.gatewatch.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mskashef.gatewatch.GateWatchApp
import com.mskashef.gatewatch.core.AppLanguage
import com.mskashef.gatewatch.core.CalendarType
import com.mskashef.gatewatch.core.Formatters
import com.mskashef.gatewatch.data.AppDomainSummary
import com.mskashef.gatewatch.data.AppSettings
import com.mskashef.gatewatch.data.AppUsageSummary
import com.mskashef.gatewatch.data.CaptureMode
import com.mskashef.gatewatch.data.DnsEntity
import com.mskashef.gatewatch.data.DomainSource
import com.mskashef.gatewatch.data.ExportFormat
import com.mskashef.gatewatch.data.ExportManager
import com.mskashef.gatewatch.data.FlowEntity
import com.mskashef.gatewatch.data.FlowStatus
import com.mskashef.gatewatch.data.HttpExchangeEntity
import com.mskashef.gatewatch.data.ProxyMode
import com.mskashef.gatewatch.data.SubscriptionEntity
import com.mskashef.gatewatch.data.ThemeMode
import com.mskashef.gatewatch.data.TotalsSummary
import com.mskashef.gatewatch.data.VpnProfileEntity
import com.mskashef.gatewatch.inspect.CaInfo
import com.mskashef.gatewatch.inspect.DomainClassifier
import com.mskashef.gatewatch.proxy.DelayTester
import com.mskashef.gatewatch.proxy.ShareLinkParser
import com.mskashef.gatewatch.proxy.SubscriptionManager
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import com.mskashef.gatewatch.vpn.InstalledAppItem
import com.mskashef.gatewatch.vpn.VpnRuntimeState
import com.mskashef.gatewatch.vpn.VpnStatusBus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class ConnectionFilter {
    ALL, BLOCKED, TRACKERS, TCP, UDP, DNS, TLS, QUIC, HTTP
}

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as GateWatchApp
    private val dao = app.database.dao()
    val settingsStore = app.settingsStore
    val uidResolver = app.uidResolver
    private val caManager = app.caManager

    val settings: StateFlow<AppSettings> = settingsStore.settings
    val vpnState: StateFlow<VpnRuntimeState> = VpnStatusBus.state

    private val _caInfo = MutableStateFlow(caManager.getCaInfo())
    val caInfo: StateFlow<CaInfo> = _caInfo.asStateFlow()

    private val _isCaInstalled = MutableStateFlow(caManager.isCaInstalledInSystem())
    val isCaInstalled: StateFlow<Boolean> = _isCaInstalled.asStateFlow()

    val httpExchanges: StateFlow<List<HttpExchangeEntity>> = dao.observeRecentHttpExchanges(300).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val httpCount: StateFlow<Int> = dao.observeHttpCount().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = 0
    )

    val dnsEvents: StateFlow<List<DnsEntity>> = dao.observeRecentDns(300).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    private val _selectedHttpExchange = MutableStateFlow<HttpExchangeEntity?>(null)
    val selectedHttpExchange: StateFlow<HttpExchangeEntity?> = _selectedHttpExchange.asStateFlow()

    private val _selectedAppSummary = MutableStateFlow<AppUsageSummary?>(null)
    val selectedAppSummary: StateFlow<AppUsageSummary?> = _selectedAppSummary.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val selectedAppDomains: StateFlow<List<AppDomainSummary>> = _selectedAppSummary
        .flatMapLatest { summary ->
            if (summary == null) flowOf(emptyList())
            else dao.observeDomainSummariesForUid(summary.uid)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val totals: StateFlow<TotalsSummary> = dao.observeTotals().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = TotalsSummary(0, 0, 0, 0, 0, 0)
    )

    val flowCount: StateFlow<Int> = dao.observeFlowCount().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = 0
    )

    val dnsCount: StateFlow<Int> = dao.observeDnsCount().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = 0
    )

    val appSummaries: StateFlow<List<AppUsageSummary>> = dao.observeAppSummaries().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val vpnProfiles: StateFlow<List<VpnProfileEntity>> = dao.observeProfiles().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val subscriptions: StateFlow<List<SubscriptionEntity>> = dao.observeSubscriptions().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    private val _testingProfileIds = MutableStateFlow<Set<Long>>(emptySet())
    val testingProfileIds: StateFlow<Set<Long>> = _testingProfileIds.asStateFlow()

    private val _batchTestProgress = MutableStateFlow<Pair<Int, Int>?>(null)
    val batchTestProgress: StateFlow<Pair<Int, Int>?> = _batchTestProgress.asStateFlow()

    private val _updatingSubIds = MutableStateFlow<Set<Long>>(emptySet())
    val updatingSubIds: StateFlow<Set<Long>> = _updatingSubIds.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _protocolFilter = MutableStateFlow(ConnectionFilter.ALL)
    val protocolFilter: StateFlow<ConnectionFilter> = _protocolFilter.asStateFlow()

    private val _appFilterUid = MutableStateFlow<Int?>(null)
    val appFilterUid: StateFlow<Int?> = _appFilterUid.asStateFlow()

    private val _appFilterLabel = MutableStateFlow<String?>(null)
    val appFilterLabel: StateFlow<String?> = _appFilterLabel.asStateFlow()

    private val _installedApps = MutableStateFlow<List<InstalledAppItem>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppItem>> = _installedApps.asStateFlow()

    private val _isLoadingApps = MutableStateFlow(false)
    val isLoadingApps: StateFlow<Boolean> = _isLoadingApps.asStateFlow()

    init {
        loadInstalledApps()
    }

    private val _selectedFlow = MutableStateFlow<FlowEntity?>(null)
    val selectedFlow: StateFlow<FlowEntity?> = _selectedFlow.asStateFlow()

    val filteredFlows: StateFlow<List<FlowEntity>> = combine(
        dao.observeRecentFlows(600),
        _searchQuery,
        _protocolFilter,
        _appFilterUid
    ) { flows, query, filter, uidFilter ->
        val q = query.trim().lowercase()
        flows.filter { f ->
            if (uidFilter != null && f.uid != uidFilter) return@filter false
            val matchesFilter = when (filter) {
                ConnectionFilter.ALL -> true
                ConnectionFilter.BLOCKED -> f.isBlocked || f.status == FlowStatus.BLOCKED
                ConnectionFilter.TRACKERS -> DomainClassifier.isSuspiciousOrTracking(DomainClassifier.classify(f.domain))
                ConnectionFilter.TCP -> f.protocol == Formatters.PROTO_TCP
                ConnectionFilter.UDP -> f.protocol == Formatters.PROTO_UDP
                ConnectionFilter.DNS -> f.dstPort == 53 || f.srcPort == 53 || f.domainSource == DomainSource.DNS
                ConnectionFilter.TLS -> f.dstPort == 443 || f.domainSource == DomainSource.TLS_SNI
                ConnectionFilter.QUIC -> (f.protocol == Formatters.PROTO_UDP && f.dstPort == 443) || f.domainSource == DomainSource.QUIC_SNI
                ConnectionFilter.HTTP -> f.dstPort == 80 || f.domainSource == DomainSource.HTTP_HOST
            }
            if (!matchesFilter) return@filter false
            if (q.isEmpty()) return@filter true
            (f.domain?.lowercase()?.contains(q) == true) ||
                f.appName.lowercase().contains(q) ||
                (f.packageName?.lowercase()?.contains(q) == true) ||
                f.dstIp.lowercase().contains(q) ||
                f.dstPort.toString().contains(q) ||
                f.uid.toString() == q
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    fun loadInstalledApps(forceRefresh: Boolean = false) {
        if (!forceRefresh && (_installedApps.value.isNotEmpty() || _isLoadingApps.value)) return
        _isLoadingApps.value = true
        viewModelScope.launch {
            val apps = withContext(Dispatchers.IO) { uidResolver.listInstalledApps() }
            _installedApps.value = apps
            _isLoadingApps.value = false
        }
    }

    fun setSearchQuery(value: String) {
        _searchQuery.value = value
    }

    fun setProtocolFilter(filter: ConnectionFilter) {
        _protocolFilter.value = filter
    }

    fun filterByApp(uid: Int?, label: String?) {
        _appFilterUid.value = uid
        _appFilterLabel.value = label
    }

    fun selectFlow(flow: FlowEntity?) {
        _selectedFlow.value = flow
    }

    fun selectHttpExchange(exchange: HttpExchangeEntity?) {
        _selectedHttpExchange.value = exchange
    }

    fun selectAppSummary(summary: AppUsageSummary?) {
        _selectedAppSummary.value = summary
    }

    fun refreshCaState() {
        viewModelScope.launch(Dispatchers.IO) {
            _caInfo.value = caManager.getCaInfo()
            _isCaInstalled.value = caManager.isCaInstalledInSystem()
        }
    }

    fun ensureAndExportCa(uri: Uri, onComplete: (Result<String>) -> Unit) {
        viewModelScope.launch {
            val res = caManager.exportCaPem(uri)
            _caInfo.value = caManager.getCaInfo()
            _isCaInstalled.value = caManager.isCaInstalledInSystem()
            onComplete(res)
        }
    }

    fun regenerateCa(onDone: (CaInfo) -> Unit) {
        viewModelScope.launch {
            val info = withContext(Dispatchers.IO) { caManager.regenerateCa() }
            _caInfo.value = info
            _isCaInstalled.value = false
            onDone(info)
        }
    }

    fun setLanguage(language: AppLanguage) = settingsStore.setLanguage(language)
    fun setThemeMode(mode: ThemeMode) = settingsStore.setThemeMode(mode)
    fun setDynamicColor(enabled: Boolean) = settingsStore.setDynamicColor(enabled)
    fun setCalendarType(type: CalendarType) = settingsStore.setCalendarType(type)
    fun setCaptureMode(mode: CaptureMode) = settingsStore.setCaptureMode(mode)
    fun setTargetApp(pkg: String, label: String) = settingsStore.setTargetApp(pkg, label)
    fun setRetentionDays(days: Int) = settingsStore.setRetentionDays(days)
    fun setTlsInspectionEnabled(enabled: Boolean) = settingsStore.setTlsInspectionEnabled(enabled)
    fun setInspectionPackages(packages: Set<String>) = settingsStore.setInspectionPackages(packages)
    fun toggleInspectionPackage(pkg: String) = settingsStore.toggleInspectionPackage(pkg)
    fun clearInspectionPackages() = settingsStore.setInspectionPackages(emptySet())
    fun setMaskSensitiveHeaders(enabled: Boolean) = settingsStore.setMaskSensitiveHeaders(enabled)

    fun setFirewallEnabled(enabled: Boolean) = settingsStore.setFirewallEnabled(enabled)
    fun setBlockTrackersEnabled(enabled: Boolean) = settingsStore.setBlockTrackersEnabled(enabled)
    fun setCategoryBlocked(categoryLabel: String, blocked: Boolean) = settingsStore.setCategoryBlocked(categoryLabel, blocked)
    fun setBlockedPackages(packages: Set<String>) = settingsStore.setBlockedPackages(packages)
    fun toggleBlockedPackage(pkg: String) = settingsStore.toggleBlockedPackage(pkg)
    fun clearBlockedPackages() = settingsStore.setBlockedPackages(emptySet())
    fun addBlockedDomain(domain: String) = settingsStore.addBlockedDomain(domain)
    fun removeBlockedDomain(domain: String) = settingsStore.removeBlockedDomain(domain)
    fun toggleBlockedDomain(domain: String): Boolean = settingsStore.toggleBlockedDomain(domain)
    fun setUpstreamProxy(
        enabled: Boolean,
        host: String,
        port: Int,
        user: String,
        pass: String,
        appPackage: String?
    ) = settingsStore.setUpstreamProxy(enabled, host, port, user, pass, appPackage)

    fun setAutoScrollConnections(enabled: Boolean) = settingsStore.setAutoScrollConnections(enabled)
    fun setTrafficLoggingEnabled(enabled: Boolean) = settingsStore.setTrafficLoggingEnabled(enabled)
    fun setBypassLan(enabled: Boolean) = settingsStore.setBypassLan(enabled)
    fun setBypassIran(enabled: Boolean) = settingsStore.setBypassIran(enabled)
    fun addRoutingRule(target: String, rule: String) = settingsStore.addRoutingRule(target, rule)
    fun removeRoutingRule(target: String, rule: String) = settingsStore.removeRoutingRule(target, rule)
    fun setDnsSettings(remote: String, domestic: String, fakeDns: Boolean) =
        settingsStore.setDnsSettings(remote, domestic, fakeDns)
    fun setFragmentEnabled(enabled: Boolean) = settingsStore.setFragmentEnabled(enabled)
    fun setMuxEnabled(enabled: Boolean) = settingsStore.setMuxEnabled(enabled)
    fun setAllowInsecureGlobal(enabled: Boolean) = settingsStore.setAllowInsecureGlobal(enabled)
    fun setDirectPackages(packages: Set<String>) = settingsStore.setDirectPackages(packages)
    fun setAllowLanEnabled(enabled: Boolean) = settingsStore.setAllowLanEnabled(enabled)
    fun setAlwaysOnFirewallMode(enabled: Boolean) = settingsStore.setAlwaysOnFirewallMode(enabled)
    fun setLastServersGroupId(groupId: Long) = settingsStore.setLastServersGroupId(groupId)

    fun reorderSubscriptions(orderedIds: List<Long>) {
        val currentMap = subscriptions.value.associateBy { it.id }
        val updated = orderedIds.mapIndexedNotNull { idx, id ->
            currentMap[id]?.copy(sortOrder = idx)
        }
        if (updated.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            dao.updateSubscriptions(updated)
        }
    }

    fun saveOrCreateProfile(
        existing: VpnProfileEntity?,
        updated: VpnProfileEntity,
        onDone: (VpnProfileEntity) -> Unit
    ) {
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) {
                if (existing == null) {
                    val inserted = updated.copy(
                        id = 0,
                        sortOrder = vpnProfiles.value.size,
                        addedAt = System.currentTimeMillis()
                    )
                    val newId = dao.insertProfile(inserted)
                    inserted.copy(id = newId)
                } else {
                    val merged = updated.copy(id = existing.id)
                    dao.updateProfile(merged)
                    merged
                }
            }
            if (existing == null && settings.value.activeProfileId == 0L && saved.id > 0L) {
                settingsStore.setActiveProfileId(saved.id)
            }
            onDone(saved)
        }
    }

    fun selectFastestProfile(
        groupId: Long,
        onResult: (profile: VpnProfileEntity?, changed: Boolean) -> Unit
    ) {
        val candidates = when {
            groupId > 0L -> vpnProfiles.value.filter { it.subscriptionId == groupId }
            groupId == 0L -> vpnProfiles.value.filter { it.subscriptionId == null }
            else -> vpnProfiles.value
        }
        if (candidates.isEmpty()) {
            onResult(null, false)
            return
        }

        val cachedBest = candidates
            .filter { it.lastDelayMs != null && it.lastDelayMs > 0 }
            .minByOrNull { it.lastDelayMs!! }

        if (cachedBest != null) {
            val changed = settings.value.activeProfileId != cachedBest.id ||
                settings.value.proxyMode != ProxyMode.BUILTIN_XRAY
            if (changed) {
                settingsStore.setActiveProfileId(cachedBest.id)
                if (settings.value.proxyMode != ProxyMode.BUILTIN_XRAY) {
                    settingsStore.setProxyMode(ProxyMode.BUILTIN_XRAY)
                }
            }
            onResult(cachedBest, changed)
            return
        }

        // No valid cached ping in this group yet: ping them first, then select the fastest
        if (_batchTestProgress.value != null) return
        viewModelScope.launch {
            val measured = measureDelayBatch(candidates)
            val bestEntry = measured.entries
                .filter { it.value != null && it.value!! > 0 }
                .minByOrNull { it.value!! }
            val best = bestEntry?.let { entry ->
                candidates.firstOrNull { it.id == entry.key }?.copy(lastDelayMs = entry.value)
            }
            if (best != null) {
                val changed = settings.value.activeProfileId != best.id ||
                    settings.value.proxyMode != ProxyMode.BUILTIN_XRAY
                if (changed) {
                    settingsStore.setActiveProfileId(best.id)
                    if (settings.value.proxyMode != ProxyMode.BUILTIN_XRAY) {
                        settingsStore.setProxyMode(ProxyMode.BUILTIN_XRAY)
                    }
                }
                onResult(best, changed)
            } else {
                onResult(null, false)
            }
        }
    }

    fun setProxyMode(mode: ProxyMode) = settingsStore.setProxyMode(mode)

    fun selectVpnProfile(profileId: Long) = settingsStore.setActiveProfileId(profileId)

    fun importProfilesFromText(rawText: String, onDone: (Int) -> Unit) {
        viewModelScope.launch {
            val parsed = withContext(Dispatchers.IO) { ShareLinkParser.parseBatch(rawText) }
            if (parsed.isEmpty()) {
                onDone(0)
                return@launch
            }
            val firstNewId = withContext(Dispatchers.IO) {
                val baseOrder = vpnProfiles.value.size
                var firstId = 0L
                parsed.forEachIndexed { idx, cfg ->
                    val id = dao.insertProfile(cfg.toEntity(sortOrder = baseOrder + idx))
                    if (idx == 0) firstId = id
                }
                firstId
            }
            if (settings.value.activeProfileId == 0L && firstNewId > 0L) {
                settingsStore.setActiveProfileId(firstNewId)
            }
            onDone(parsed.size)
        }
    }

    fun renameVpnProfile(profile: VpnProfileEntity, newName: String) {
        val clean = newName.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            dao.updateProfile(profile.copy(name = clean))
        }
    }

    fun deleteVpnProfile(profile: VpnProfileEntity, onDone: () -> Unit) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { dao.deleteProfileById(profile.id) }
            if (settings.value.activeProfileId == profile.id) {
                val next = vpnProfiles.value.firstOrNull { it.id != profile.id }?.id ?: 0L
                settingsStore.setActiveProfileId(next)
            }
            onDone()
        }
    }

    fun testProfileDelay(profile: VpnProfileEntity) {
        if (profile.id in _testingProfileIds.value) return
        viewModelScope.launch {
            _testingProfileIds.value = _testingProfileIds.value + profile.id
            val delayMs = DelayTester.measureRealDelay(app, profile.rawConfig)
            withContext(Dispatchers.IO) { dao.updateProfileDelay(profile.id, delayMs) }
            _testingProfileIds.value = _testingProfileIds.value - profile.id
        }
    }

    fun testAllProfilesDelay() = testProfilesDelayBatch(vpnProfiles.value)

    fun testSubscriptionProfilesDelay(subscriptionId: Long) {
        val subset = vpnProfiles.value.filter { it.subscriptionId == subscriptionId }
        testProfilesDelayBatch(subset)
    }

    private fun testProfilesDelayBatch(list: List<VpnProfileEntity>) {
        if (list.isEmpty() || _batchTestProgress.value != null) return
        viewModelScope.launch {
            measureDelayBatch(list)
        }
    }

    private suspend fun measureDelayBatch(list: List<VpnProfileEntity>): Map<Long, Int?> {
        val total = list.size
        var done = 0
        val results = LinkedHashMap<Long, Int?>(total)
        _batchTestProgress.value = 0 to total
        val sem = Semaphore(4)
        kotlinx.coroutines.coroutineScope {
            val jobs = list.map { profile ->
                async(Dispatchers.IO) {
                    sem.withPermit {
                        _testingProfileIds.value = _testingProfileIds.value + profile.id
                        val delayMs = DelayTester.measureRealDelay(app, profile.rawConfig)
                        dao.updateProfileDelay(profile.id, delayMs)
                        _testingProfileIds.value = _testingProfileIds.value - profile.id
                        synchronized(results) {
                            results[profile.id] = delayMs
                            done++
                            _batchTestProgress.value = done to total
                        }
                    }
                }
            }
            jobs.awaitAll()
        }
        _batchTestProgress.value = null
        return results
    }

    fun removeFailedProfiles(onDone: (Int) -> Unit) {
        viewModelScope.launch {
            val removed = withContext(Dispatchers.IO) { dao.deleteFailedProfiles() }
            if (removed > 0) {
                val currentActive = settings.value.activeProfileId
                val stillExists = withContext(Dispatchers.IO) { dao.getProfileById(currentActive) != null }
                if (!stillExists) {
                    settingsStore.setActiveProfileId(vpnProfiles.value.firstOrNull()?.id ?: 0L)
                }
            }
            onDone(removed)
        }
    }

    fun addOrUpdateSubscription(
        existing: SubscriptionEntity?,
        name: String,
        url: String,
        userAgent: String,
        onDone: (Result<Int>) -> Unit
    ) {
        val cleanUrl = url.trim()
        if (cleanUrl.isEmpty()) return
        viewModelScope.launch {
            val subId = withContext(Dispatchers.IO) {
                if (existing == null) {
                    dao.insertSubscription(
                        SubscriptionEntity(
                            name = name.trim().ifBlank { "Subscription" },
                            url = cleanUrl,
                            userAgent = userAgent.trim(),
                            sortOrder = subscriptions.value.size
                        )
                    )
                } else {
                    dao.updateSubscription(
                        existing.copy(
                            name = name.trim().ifBlank { existing.name },
                            url = cleanUrl,
                            userAgent = userAgent.trim()
                        )
                    )
                    existing.id
                }
            }
            val sub = withContext(Dispatchers.IO) { dao.getSubscriptionById(subId) }
            if (sub != null) {
                updateSubscription(sub, onDone)
            }
        }
    }

    fun updateSubscription(sub: SubscriptionEntity, onDone: (Result<Int>) -> Unit) {
        if (sub.id in _updatingSubIds.value) return
        viewModelScope.launch {
            _updatingSubIds.value = _updatingSubIds.value + sub.id
            val res = SubscriptionManager.fetch(sub.url, sub.userAgent)
            val mappedResult = res.map { fetched ->
                withContext(Dispatchers.IO) {
                    val prevActiveId = settings.value.activeProfileId
                    val prevActiveRaw = dao.getProfileById(prevActiveId)?.rawConfig

                    dao.deleteProfilesBySubscriptionId(sub.id)
                    var newActiveId = 0L
                    var firstId = 0L
                    fetched.configs.forEachIndexed { idx, cfg ->
                        val entity = cfg.toEntity(sortOrder = idx).copy(subscriptionId = sub.id)
                        val insertedId = dao.insertProfile(entity)
                        if (idx == 0) firstId = insertedId
                        if (prevActiveRaw != null && cfg.rawConfig.trim() == prevActiveRaw.trim()) {
                            newActiveId = insertedId
                        }
                    }

                    val updatedSub = sub.copy(
                        name = if (sub.name == "Subscription" && !fetched.suggestedTitle.isNullOrBlank()) {
                            fetched.suggestedTitle
                        } else sub.name,
                        uploadBytes = fetched.userInfo.uploadBytes,
                        downloadBytes = fetched.userInfo.downloadBytes,
                        totalBytes = fetched.userInfo.totalBytes,
                        expireAtMs = fetched.userInfo.expireAtMs,
                        updateIntervalHours = fetched.updateIntervalHours,
                        webPageUrl = fetched.webPageUrl,
                        supportUrl = fetched.supportUrl,
                        announce = fetched.announce,
                        lastUpdatedAt = System.currentTimeMillis(),
                        nodeCount = fetched.configs.size,
                        lastError = null
                    )
                    dao.updateSubscription(updatedSub)

                    if (newActiveId > 0L) {
                        settingsStore.setActiveProfileId(newActiveId)
                    } else if (settings.value.activeProfileId == 0L && firstId > 0L) {
                        settingsStore.setActiveProfileId(firstId)
                    }
                }
                fetched.configs.size
            }.onFailure { err ->
                withContext(Dispatchers.IO) {
                    dao.updateSubscription(sub.copy(lastError = err.message ?: "Update failed"))
                }
            }
            _updatingSubIds.value = _updatingSubIds.value - sub.id
            onDone(mappedResult)
        }
    }

    fun updateAllSubscriptions(onComplete: (Int, Int) -> Unit) {
        val list = subscriptions.value.filter { it.enabled }
        if (list.isEmpty()) return
        viewModelScope.launch {
            var ok = 0
            var fail = 0
            val prevActiveRaw = withContext(Dispatchers.IO) {
                dao.getProfileById(settings.value.activeProfileId)?.rawConfig
            }
            var replacementActiveId = 0L
            for (sub in list) {
                val res = SubscriptionManager.fetch(sub.url, sub.userAgent)
                if (res.isSuccess) {
                    val fetched = res.getOrThrow()
                    withContext(Dispatchers.IO) {
                        dao.deleteProfilesBySubscriptionId(sub.id)
                        fetched.configs.forEachIndexed { idx, cfg ->
                            val insertedId = dao.insertProfile(cfg.toEntity(sortOrder = idx).copy(subscriptionId = sub.id))
                            if (replacementActiveId == 0L && prevActiveRaw != null && cfg.rawConfig.trim() == prevActiveRaw.trim()) {
                                replacementActiveId = insertedId
                            }
                        }
                        dao.updateSubscription(
                            sub.copy(
                                name = if (sub.name == "Subscription" && !fetched.suggestedTitle.isNullOrBlank()) {
                                    fetched.suggestedTitle
                                } else sub.name,
                                uploadBytes = fetched.userInfo.uploadBytes,
                                downloadBytes = fetched.userInfo.downloadBytes,
                                totalBytes = fetched.userInfo.totalBytes,
                                expireAtMs = fetched.userInfo.expireAtMs,
                                updateIntervalHours = fetched.updateIntervalHours,
                                webPageUrl = fetched.webPageUrl,
                                supportUrl = fetched.supportUrl,
                                announce = fetched.announce,
                                lastUpdatedAt = System.currentTimeMillis(),
                                nodeCount = fetched.configs.size,
                                lastError = null
                            )
                        )
                    }
                    ok++
                } else {
                    withContext(Dispatchers.IO) {
                        dao.updateSubscription(
                            sub.copy(lastError = res.exceptionOrNull()?.message ?: "Update failed")
                        )
                    }
                    fail++
                }
            }
            if (replacementActiveId > 0L) {
                settingsStore.setActiveProfileId(replacementActiveId)
            } else {
                val stillExists = withContext(Dispatchers.IO) {
                    dao.getProfileById(settings.value.activeProfileId) != null
                }
                if (!stillExists) {
                    val fallbackId = vpnProfiles.value.firstOrNull()?.id ?: 0L
                    settingsStore.setActiveProfileId(fallbackId)
                }
            }
            onComplete(ok, fail)
        }
    }

    fun deleteSubscription(sub: SubscriptionEntity, onDone: () -> Unit) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                dao.deleteProfilesBySubscriptionId(sub.id)
                dao.deleteSubscriptionById(sub.id)
                val stillExists = dao.getProfileById(settings.value.activeProfileId) != null
                if (!stillExists) {
                    settingsStore.setActiveProfileId(0L)
                }
            }
            onDone()
        }
    }

    fun clearAllLogs(onDone: () -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            dao.clearFlows()
            dao.clearDnsEvents()
            dao.clearHttpExchanges()
            withContext(Dispatchers.Main) { onDone() }
        }
    }

    fun exportLogs(
        uri: Uri,
        format: ExportFormat,
        onComplete: (Result<Int>) -> Unit
    ) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                val flows = dao.getAllFlowsForExport()
                val dns = dao.getAllDnsForExport()
                val http = dao.getAllHttpForExport()
                ExportManager.exportConnections(app, uri, format, flows, dns, http)
            }
            onComplete(result)
        }
    }
}
