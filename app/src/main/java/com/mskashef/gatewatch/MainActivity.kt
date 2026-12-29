package com.mskashef.gatewatch

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.GppBad
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.content.ContextCompat
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.mskashef.gatewatch.core.AppLanguage
import com.mskashef.gatewatch.core.LocaleManager
import com.mskashef.gatewatch.data.ExportFormat
import com.mskashef.gatewatch.data.ProxyMode
import com.mskashef.gatewatch.data.VpnProfileEntity
import com.mskashef.gatewatch.proxy.XrayBuildOptions
import com.mskashef.gatewatch.ui.AppDetailScreen
import com.mskashef.gatewatch.ui.AppsSummaryScreen
import com.mskashef.gatewatch.ui.ConfigEditorScreen
import com.mskashef.gatewatch.ui.ConnectionDetailScreen
import com.mskashef.gatewatch.ui.ConnectionsScreen
import com.mskashef.gatewatch.ui.FirewallScreen
import com.mskashef.gatewatch.ui.HomeScreen
import com.mskashef.gatewatch.ui.HttpExchangeDetailScreen
import com.mskashef.gatewatch.ui.HttpInspectorScreen
import com.mskashef.gatewatch.ui.MainViewModel
import com.mskashef.gatewatch.ui.MultiAppPickerDialog
import com.mskashef.gatewatch.ui.RoutingScreen
import com.mskashef.gatewatch.ui.ServersScreen
import com.mskashef.gatewatch.ui.SettingsScreen
import com.mskashef.gatewatch.ui.theme.GateWatchTheme
import com.mskashef.gatewatch.vpn.GateWatchVpnService
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class NavTab(val labelRes: Int, val icon: ImageVector) {
    HOME(R.string.nav_home, Icons.Rounded.Shield),
    SERVERS(R.string.nav_servers, Icons.Rounded.Public),
    CONNECTIONS(R.string.nav_connections, Icons.Rounded.SwapVert),
    FIREWALL(R.string.nav_firewall, Icons.Rounded.GppBad),
    SETTINGS(R.string.nav_settings, Icons.Rounded.Settings)
}

private enum class PickerPurpose {
    INSPECT_APPS,
    BLOCKED_APPS,
    DIRECT_APPS,
    PROXY_APP
}

private sealed interface EditorTarget {
    data object CreateNew : EditorTarget
    data class EditExisting(val profile: VpnProfileEntity) : EditorTarget
}

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    override fun attachBaseContext(newBase: Context) {
        val prefs = newBase.getSharedPreferences("gatewatch_settings", Context.MODE_PRIVATE)
        val savedCode = prefs.getString("language", null)
        val lang = if (savedCode != null) {
            AppLanguage.fromCode(savedCode)
        } else {
            LocaleManager.resolveInitialLanguage(newBase)
        }
        super.attachBaseContext(LocaleManager.wrapContext(newBase, lang))
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshCaState()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val settings by viewModel.settings.collectAsState()
            val baseConfig = LocalConfiguration.current
            // Wrap this Activity in a ContextWrapper overriding getResources()/getAssets() instead
            // of calling createConfigurationContext() directly or Activity.recreate().
            // - Avoids Activity.recreate() so MIUI/HyperOS never drops window focus (frontWin:<null> ANR).
            // - Keeps MainActivity in the ContextWrapper chain so rememberLauncherForActivityResult
            //   and BackHandler resolve ActivityResultRegistryOwner / OnBackPressedDispatcherOwner.
            val localizedResources = remember(settings.language, baseConfig) {
                LocaleManager.wrapContext(this@MainActivity, settings.language).resources
            }
            val localizedContext = remember(localizedResources) {
                object : android.content.ContextWrapper(this@MainActivity) {
                    override fun getResources(): android.content.res.Resources = localizedResources
                    override fun getAssets(): android.content.res.AssetManager = localizedResources.assets
                }
            }
            val localizedConfig = remember(localizedResources) {
                localizedResources.configuration
            }
            val layoutDirection = if (settings.language == AppLanguage.PERSIAN) {
                LayoutDirection.Rtl
            } else {
                LayoutDirection.Ltr
            }

            CompositionLocalProvider(
                LocalContext provides localizedContext,
                LocalConfiguration provides localizedConfig,
                LocalLayoutDirection provides layoutDirection
            ) {
                GateWatchTheme(
                    themeMode = settings.themeMode,
                    dynamicColor = settings.dynamicColor
                ) {
                    GateWatchRoot(
                        activity = this,
                        viewModel = viewModel,
                        onLanguageChanged = { lang ->
                            viewModel.setLanguage(lang)
                        }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GateWatchRoot(
    activity: Activity,
    viewModel: MainViewModel,
    onLanguageChanged: (AppLanguage) -> Unit
) {
    val settings by viewModel.settings.collectAsState()
    val vpnState by viewModel.vpnState.collectAsState()
    val totals by viewModel.totals.collectAsState()
    val flows by viewModel.filteredFlows.collectAsState()
    val dnsEvents by viewModel.dnsEvents.collectAsState()
    val appSummaries by viewModel.appSummaries.collectAsState()
    val vpnProfiles by viewModel.vpnProfiles.collectAsState()
    val subscriptions by viewModel.subscriptions.collectAsState()
    val testingProfileIds by viewModel.testingProfileIds.collectAsState()
    val batchTestProgress by viewModel.batchTestProgress.collectAsState()
    val updatingSubIds by viewModel.updatingSubIds.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val protocolFilter by viewModel.protocolFilter.collectAsState()
    val appFilterLabel by viewModel.appFilterLabel.collectAsState()
    val installedApps by viewModel.installedApps.collectAsState()
    val isLoadingApps by viewModel.isLoadingApps.collectAsState()
    val selectedFlow by viewModel.selectedFlow.collectAsState()
    val selectedHttp by viewModel.selectedHttpExchange.collectAsState()
    val selectedAppSummary by viewModel.selectedAppSummary.collectAsState()
    val selectedAppDomains by viewModel.selectedAppDomains.collectAsState()
    val httpExchanges by viewModel.httpExchanges.collectAsState()
    val flowCount by viewModel.flowCount.collectAsState()
    val dnsCount by viewModel.dnsCount.collectAsState()
    val httpCount by viewModel.httpCount.collectAsState()
    val caInfo by viewModel.caInfo.collectAsState()
    val isCaInstalled by viewModel.isCaInstalled.collectAsState()

    var currentTab by remember { mutableStateOf(NavTab.HOME) }
    var activePicker by remember { mutableStateOf<PickerPurpose?>(null) }
    var showHttpInspector by remember { mutableStateOf(false) }
    var showAppsSummary by remember { mutableStateOf(false) }
    var showRoutingScreen by remember { mutableStateOf(false) }
    var editorTarget by remember { mutableStateOf<EditorTarget?>(null) }

    // Hoist scroll states above tab switching and overlay returns so scroll position is preserved
    val homeScrollState = rememberScrollState()
    val firewallScrollState = rememberScrollState()
    val settingsScrollState = rememberScrollState()
    val flowsListState = rememberLazyListState()
    val dnsListState = rememberLazyListState()

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context: Context = LocalContext.current

    val vpnPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            GateWatchVpnService.start(activity)
        } else {
            scope.launch {
                snackbarHostState.showSnackbar(context.getString(R.string.home_vpn_denied))
            }
        }
    }

    val qrScanLauncher = rememberLauncherForActivityResult(
        contract = ScanContract()
    ) { result ->
        val scanned = result.contents?.trim().orEmpty()
        if (scanned.isNotEmpty()) {
            viewModel.importProfilesFromText(scanned) { count ->
                scope.launch {
                    val msg = if (count > 0) {
                        context.getString(R.string.servers_qr_imported)
                    } else {
                        context.getString(R.string.servers_import_failed)
                    }
                    snackbarHostState.showSnackbar(msg)
                }
            }
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            val opts = ScanOptions().apply {
                setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                setBeepEnabled(false)
                setOrientationLocked(false)
            }
            qrScanLauncher.launch(opts)
        } else {
            scope.launch {
                snackbarHostState.showSnackbar(context.getString(R.string.servers_camera_denied))
            }
        }
    }

    fun launchQrScanner() {
        if (ContextCompat.checkSelfPermission(activity, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            val opts = ScanOptions().apply {
                setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                setBeepEnabled(false)
                setOrientationLocked(false)
            }
            qrScanLauncher.launch(opts)
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        val prepareIntent = VpnService.prepare(activity)
        if (prepareIntent != null) {
            vpnPermissionLauncher.launch(prepareIntent)
        } else {
            GateWatchVpnService.start(activity)
        }
    }

    val exportCaLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/x-x509-ca-cert")
    ) { uri ->
        if (uri != null) {
            viewModel.ensureAndExportCa(uri) { res ->
                scope.launch {
                    val msg = res.fold(
                        onSuccess = { context.getString(R.string.tls_ca_exported) },
                        onFailure = { context.getString(R.string.export_failed, it.message ?: "error") }
                    )
                    snackbarHostState.showSnackbar(msg)
                }
            }
        }
    }

    val exportCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(ExportFormat.CSV.mimeType)
    ) { uri ->
        if (uri != null) {
            viewModel.exportLogs(uri, ExportFormat.CSV) { res ->
                scope.launch {
                    val msg = res.fold(
                        onSuccess = { context.getString(R.string.export_success, it) },
                        onFailure = { context.getString(R.string.export_failed, it.message ?: "error") }
                    )
                    snackbarHostState.showSnackbar(msg)
                }
            }
        }
    }

    val exportJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(ExportFormat.JSON.mimeType)
    ) { uri ->
        if (uri != null) {
            viewModel.exportLogs(uri, ExportFormat.JSON) { res ->
                scope.launch {
                    val msg = res.fold(
                        onSuccess = { context.getString(R.string.export_success, it) },
                        onFailure = { context.getString(R.string.export_failed, it.message ?: "error") }
                    )
                    snackbarHostState.showSnackbar(msg)
                }
            }
        }
    }

    fun startOrStopVpn() {
        if (vpnState.isRunning) {
            if (settings.alwaysOnFirewallMode) {
                val nextMode = if (vpnState.proxyMode == ProxyMode.DIRECT) {
                    settings.lastProxyMode
                } else {
                    ProxyMode.DIRECT
                }
                if (nextMode == ProxyMode.BUILTIN_XRAY && vpnProfiles.none { it.id == settings.activeProfileId }) {
                    currentTab = NavTab.SERVERS
                    scope.launch {
                        snackbarHostState.showSnackbar(context.getString(R.string.home_xray_no_profile))
                    }
                    return
                }
                viewModel.setProxyMode(nextMode)
                GateWatchVpnService.restart(activity)
                if (nextMode == ProxyMode.DIRECT) {
                    scope.launch {
                        snackbarHostState.showSnackbar(context.getString(R.string.home_switched_to_direct))
                    }
                }
            } else {
                GateWatchVpnService.stop(activity)
            }
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(activity, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }
        val prepareIntent = VpnService.prepare(activity)
        if (prepareIntent != null) {
            vpnPermissionLauncher.launch(prepareIntent)
        } else {
            GateWatchVpnService.start(activity)
        }
    }

    fun stopServiceCompletely() {
        GateWatchVpnService.stop(activity)
    }

    fun triggerExport(format: ExportFormat) {
        val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
        val filename = "gatewatch-$stamp.${format.extension}"
        if (format == ExportFormat.CSV) {
            exportCsvLauncher.launch(filename)
        } else {
            exportJsonLauncher.launch(filename)
        }
    }

    val detailHttp = selectedHttp
    if (detailHttp != null) {
        HttpExchangeDetailScreen(
            exchange = detailHttp,
            settings = settings,
            onBack = { viewModel.selectHttpExchange(null) }
        )
        return
    }

    if (showHttpInspector) {
        BackHandler { showHttpInspector = false }
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(stringResource(R.string.tls_open_http_logs), fontWeight = FontWeight.Bold) },
                    navigationIcon = {
                        IconButton(onClick = { showHttpInspector = false }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.action_back)
                            )
                        }
                    }
                )
            }
        ) { padding ->
            Box(modifier = Modifier.fillMaxSize().padding(padding)) {
                HttpInspectorScreen(
                    exchanges = httpExchanges,
                    settings = settings,
                    onSelectExchange = viewModel::selectHttpExchange
                )
            }
        }
        return
    }

    fun restartIfXrayRunning() {
        if (vpnState.isRunning && settings.proxyMode == ProxyMode.BUILTIN_XRAY) {
            GateWatchVpnService.restart(activity)
            scope.launch {
                snackbarHostState.showSnackbar(context.getString(R.string.proxy_restarting_applied))
            }
        }
    }

    val currentEditor = editorTarget
    if (currentEditor != null) {
        val editingProfile = (currentEditor as? EditorTarget.EditExisting)?.profile
        ConfigEditorScreen(
            profile = editingProfile,
            buildOptions = XrayBuildOptions(
                bypassLan = settings.bypassLan,
                bypassIran = settings.bypassIran,
                customDirectRules = settings.customDirectRules,
                customProxyRules = settings.customProxyRules,
                customBlockRules = settings.customBlockRules,
                remoteDns = settings.remoteDns,
                domesticDns = settings.domesticDns,
                fakeDnsEnabled = settings.fakeDnsEnabled,
                fragmentEnabled = settings.fragmentEnabled,
                muxEnabled = settings.muxEnabled,
                allowInsecureGlobal = settings.allowInsecureGlobal
            ),
            socksPort = settings.builtinSocksPort,
            onSave = { existing, updated ->
                viewModel.saveOrCreateProfile(existing, updated) { saved ->
                    editorTarget = null
                    if (existing != null &&
                        vpnState.isRunning &&
                        settings.proxyMode == ProxyMode.BUILTIN_XRAY &&
                        settings.activeProfileId == saved.id
                    ) {
                        GateWatchVpnService.restart(activity)
                    }
                    scope.launch {
                        snackbarHostState.showSnackbar(context.getString(R.string.editor_saved))
                    }
                }
            },
            onBack = { editorTarget = null }
        )
        return
    }

    if (showRoutingScreen) {
        BackHandler { showRoutingScreen = false }
        RoutingScreen(
            settings = settings,
            onToggleBypassLan = {
                viewModel.setBypassLan(it)
                restartIfXrayRunning()
            },
            onToggleBypassIran = {
                viewModel.setBypassIran(it)
                restartIfXrayRunning()
            },
            onOpenDirectAppsPicker = {
                viewModel.loadInstalledApps()
                activePicker = PickerPurpose.DIRECT_APPS
            },
            onAddRule = { target, rule ->
                viewModel.addRoutingRule(target, rule)
                restartIfXrayRunning()
            },
            onRemoveRule = { target, rule ->
                viewModel.removeRoutingRule(target, rule)
                restartIfXrayRunning()
            },
            onSaveDns = { remote, domestic, fake ->
                viewModel.setDnsSettings(remote, domestic, fake)
                restartIfXrayRunning()
            },
            onToggleFragment = {
                viewModel.setFragmentEnabled(it)
                restartIfXrayRunning()
            },
            onToggleMux = {
                viewModel.setMuxEnabled(it)
                restartIfXrayRunning()
            },
            onToggleAllowLan = {
                viewModel.setAllowLanEnabled(it)
                restartIfXrayRunning()
            },
            onBack = { showRoutingScreen = false }
        )
        // Allow DIRECT_APPS picker dialog to appear over RoutingScreen
        if (activePicker == PickerPurpose.DIRECT_APPS) {
            MultiAppPickerDialog(
                apps = installedApps,
                isLoading = isLoadingApps,
                selectedPackages = settings.directPackages,
                uidResolver = viewModel.uidResolver,
                titleOverride = stringResource(R.string.routing_direct_apps_title, settings.directPackages.size),
                onConfirm = { pkgs ->
                    viewModel.setDirectPackages(pkgs)
                    if (vpnState.isRunning) {
                        GateWatchVpnService.restart(activity)
                    }
                },
                onDismiss = { activePicker = null }
            )
        }
        return
    }

    val appDetail = selectedAppSummary
    if (appDetail != null) {
        AppDetailScreen(
            summary = appDetail,
            domains = selectedAppDomains,
            settings = settings,
            uidResolver = viewModel.uidResolver,
            onToggleBlockApp = viewModel::toggleBlockedPackage,
            onToggleBlockDomain = { viewModel.toggleBlockedDomain(it) },
            onViewConnections = {
                viewModel.filterByApp(appDetail.uid, appDetail.appName)
                viewModel.selectAppSummary(null)
                showAppsSummary = false
                currentTab = NavTab.CONNECTIONS
            },
            onBack = { viewModel.selectAppSummary(null) }
        )
        return
    }

    if (showAppsSummary) {
        BackHandler { showAppsSummary = false }
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(stringResource(R.string.nav_apps), fontWeight = FontWeight.Bold) },
                    navigationIcon = {
                        IconButton(onClick = { showAppsSummary = false }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.action_back)
                            )
                        }
                    }
                )
            }
        ) { padding ->
            Box(modifier = Modifier.fillMaxSize().padding(padding)) {
                AppsSummaryScreen(
                    summaries = appSummaries,
                    uidResolver = viewModel.uidResolver,
                    onSelectApp = { summary -> viewModel.selectAppSummary(summary) }
                )
            }
        }
        return
    }

    val detail = selectedFlow
    if (detail != null) {
        ConnectionDetailScreen(
            flow = detail,
            settings = settings,
            uidResolver = viewModel.uidResolver,
            onToggleBlockApp = { pkg -> viewModel.toggleBlockedPackage(pkg) },
            onToggleBlockDomain = { dom -> viewModel.toggleBlockedDomain(dom) },
            onBack = { viewModel.selectFlow(null) }
        )
        return
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    val title = if (currentTab == NavTab.HOME) {
                        stringResource(R.string.app_name)
                    } else {
                        stringResource(currentTab.labelRes)
                    }
                    Text(text = title, fontWeight = FontWeight.Bold)
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            NavigationBar {
                NavTab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = currentTab == tab,
                        onClick = { currentTab = tab },
                        icon = { Icon(tab.icon, contentDescription = stringResource(tab.labelRes)) },
                        label = { Text(stringResource(tab.labelRes), maxLines = 1) }
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (currentTab) {
                NavTab.HOME -> HomeScreen(
                    settings = settings,
                    vpnState = vpnState,
                    activeProfile = vpnProfiles.firstOrNull { it.id == settings.activeProfileId },
                    totals = totals,
                    scrollState = homeScrollState,
                    onStartStop = ::startOrStopVpn,
                    onStopServiceCompletely = ::stopServiceCompletely,
                    onSelectProxyMode = { mode ->
                        viewModel.setProxyMode(mode)
                        if (vpnState.isRunning) {
                            GateWatchVpnService.restart(activity)
                            scope.launch {
                                snackbarHostState.showSnackbar(context.getString(R.string.proxy_restarting_applied))
                            }
                        }
                    },
                    onDisableTlsInspection = {
                        viewModel.setTlsInspectionEnabled(false)
                        if (vpnState.tlsInspectionActive) {
                            scope.launch {
                                snackbarHostState.showSnackbar(context.getString(R.string.home_tls_disabled_restart_hint))
                            }
                        }
                    },
                    onOpenServers = { currentTab = NavTab.SERVERS },
                    onOpenRouting = { showRoutingScreen = true },
                    onOpenApps = { showAppsSummary = true },
                    onOpenFirewall = { currentTab = NavTab.FIREWALL },
                    onOpenSettings = { currentTab = NavTab.SETTINGS }
                )

                NavTab.SERVERS -> ServersScreen(
                    profiles = vpnProfiles,
                    subscriptions = subscriptions,
                    activeProfileId = settings.activeProfileId,
                    selectedGroupId = settings.lastServersGroupId,
                    onSelectGroup = viewModel::setLastServersGroupId,
                    onReorderSubscriptions = viewModel::reorderSubscriptions,
                    isVpnRunning = if (settings.alwaysOnFirewallMode) {
                        vpnState.isRunning && vpnState.proxyMode != ProxyMode.DIRECT
                    } else {
                        vpnState.isRunning
                    },
                    isVpnTransitioning = vpnState.isConnecting || vpnState.isDisconnecting,
                    testingProfileIds = testingProfileIds,
                    batchTestProgress = batchTestProgress,
                    updatingSubIds = updatingSubIds,
                    settings = settings,
                    onStartStop = ::startOrStopVpn,
                    onSelectProfile = { profile ->
                        viewModel.selectVpnProfile(profile.id)
                        if (settings.proxyMode != ProxyMode.BUILTIN_XRAY) {
                            viewModel.setProxyMode(ProxyMode.BUILTIN_XRAY)
                        }
                        if (vpnState.isRunning) {
                            GateWatchVpnService.restart(activity)
                            scope.launch {
                                snackbarHostState.showSnackbar(context.getString(R.string.proxy_restarting_applied))
                            }
                        }
                    },
                    onImportRaw = { rawText ->
                        viewModel.importProfilesFromText(rawText) { count ->
                            scope.launch {
                                val msg = if (count > 0) {
                                    context.getString(R.string.servers_imported_count, count)
                                } else {
                                    context.getString(R.string.servers_import_failed)
                                }
                                snackbarHostState.showSnackbar(msg)
                            }
                        }
                    },
                    onScanQr = ::launchQrScanner,
                    onTestOneDelay = viewModel::testProfileDelay,
                    onTestAllDelay = viewModel::testAllProfilesDelay,
                    onTestSubDelay = viewModel::testSubscriptionProfilesDelay,
                    onRemoveFailed = {
                        viewModel.removeFailedProfiles { removed ->
                            scope.launch {
                                snackbarHostState.showSnackbar(
                                    context.getString(R.string.servers_removed_failed_count, removed)
                                )
                            }
                        }
                    },
                    onSelectFastest = { groupId, onSelected ->
                        viewModel.selectFastestProfile(groupId) { best, changed ->
                            if (best != null) {
                                onSelected(best.id)
                                if (vpnState.isRunning && changed) {
                                    GateWatchVpnService.restart(activity)
                                }
                                scope.launch {
                                    val msgRes = if (changed) {
                                        R.string.servers_fastest_selected
                                    } else {
                                        R.string.servers_fastest_already
                                    }
                                    snackbarHostState.showSnackbar(
                                        context.getString(msgRes, best.name, best.lastDelayMs ?: 0)
                                    )
                                }
                            } else {
                                scope.launch {
                                    snackbarHostState.showSnackbar(context.getString(R.string.servers_fastest_none_reachable))
                                }
                            }
                        }
                    },
                    onCreateManual = { editorTarget = EditorTarget.CreateNew },
                    onEditConfig = { editorTarget = EditorTarget.EditExisting(it) },
                    onDeleteProfile = { profile ->
                        viewModel.deleteVpnProfile(profile) {
                            scope.launch {
                                snackbarHostState.showSnackbar(context.getString(R.string.servers_deleted))
                            }
                        }
                    },
                    onCopyMessage = {
                        scope.launch {
                            snackbarHostState.showSnackbar(context.getString(R.string.servers_copied))
                        }
                    },
                    onSaveSubscription = { existing, name, url, ua ->
                        viewModel.addOrUpdateSubscription(existing, name, url, ua) { res ->
                            scope.launch {
                                val msg = res.fold(
                                    onSuccess = { cnt -> context.getString(R.string.subs_updated_count, name.ifBlank { "Subscription" }, cnt) },
                                    onFailure = { err -> context.getString(R.string.subs_update_failed, err.message ?: "error") }
                                )
                                snackbarHostState.showSnackbar(msg)
                            }
                        }
                    },
                    onUpdateSubscription = { sub ->
                        viewModel.updateSubscription(sub) { res ->
                            scope.launch {
                                val msg = res.fold(
                                    onSuccess = { cnt -> context.getString(R.string.subs_updated_count, sub.name, cnt) },
                                    onFailure = { err -> context.getString(R.string.subs_update_failed, err.message ?: "error") }
                                )
                                snackbarHostState.showSnackbar(msg)
                            }
                        }
                    },
                    onUpdateAllSubscriptions = {
                        viewModel.updateAllSubscriptions { ok, fail ->
                            scope.launch {
                                snackbarHostState.showSnackbar("Updated: $ok · Failed: $fail")
                            }
                        }
                    },
                    onDeleteSubscription = { sub ->
                        viewModel.deleteSubscription(sub) {
                            scope.launch {
                                snackbarHostState.showSnackbar(context.getString(R.string.subs_deleted))
                            }
                        }
                    }
                )

                NavTab.CONNECTIONS -> ConnectionsScreen(
                    flows = flows,
                    dnsEvents = dnsEvents,
                    searchQuery = searchQuery,
                    protocolFilter = protocolFilter,
                    appFilterLabel = appFilterLabel,
                    settings = settings,
                    uidResolver = viewModel.uidResolver,
                    flowsListState = flowsListState,
                    dnsListState = dnsListState,
                    onSearchChange = viewModel::setSearchQuery,
                    onFilterChange = viewModel::setProtocolFilter,
                    onClearAppFilter = { viewModel.filterByApp(null, null) },
                    onToggleAutoScroll = viewModel::setAutoScrollConnections,
                    onEnableTrafficLogging = { viewModel.setTrafficLoggingEnabled(true) },
                    onSelectFlow = viewModel::selectFlow
                )

                NavTab.FIREWALL -> FirewallScreen(
                    settings = settings,
                    vpnState = vpnState,
                    totals = totals,
                    scrollState = firewallScrollState,
                    uidResolver = viewModel.uidResolver,
                    onToggleFirewall = viewModel::setFirewallEnabled,
                    onToggleAlwaysOnFirewall = viewModel::setAlwaysOnFirewallMode,
                    onToggleBlockTrackers = viewModel::setBlockTrackersEnabled,
                    onToggleCategory = viewModel::setCategoryBlocked,
                    onOpenBlockedAppsPicker = {
                        viewModel.loadInstalledApps()
                        activePicker = PickerPurpose.BLOCKED_APPS
                    },
                    onAddBlockedDomain = viewModel::addBlockedDomain,
                    onRemoveBlockedDomain = viewModel::removeBlockedDomain
                )

                NavTab.SETTINGS -> SettingsScreen(
                    settings = settings,
                    flowCount = flowCount,
                    dnsCount = dnsCount,
                    httpCount = httpCount,
                    caInfo = caInfo,
                    isCaInstalled = isCaInstalled,
                    scrollState = settingsScrollState,
                    onLanguageChange = onLanguageChanged,
                    onThemeChange = viewModel::setThemeMode,
                    onDynamicColorChange = viewModel::setDynamicColor,
                    onCalendarChange = viewModel::setCalendarType,
                    onRetentionChange = viewModel::setRetentionDays,
                    onTrafficLoggingChange = viewModel::setTrafficLoggingEnabled,
                    onOpenRouting = { showRoutingScreen = true },
                    onMaskSensitiveHeadersChange = viewModel::setMaskSensitiveHeaders,
                    onSaveUpstreamProxy = { enabled, host, port, user, pass, appPkg ->
                        viewModel.setUpstreamProxy(enabled, host, port, user, pass, appPkg)
                        if (vpnState.isRunning) {
                            GateWatchVpnService.restart(activity)
                            scope.launch {
                                snackbarHostState.showSnackbar(context.getString(R.string.proxy_restarting_applied))
                            }
                        }
                    },
                    onOpenProxyAppPicker = {
                        viewModel.loadInstalledApps()
                        activePicker = PickerPurpose.PROXY_APP
                    },
                    onToggleTlsInspection = viewModel::setTlsInspectionEnabled,
                    onOpenInspectAppsPicker = {
                        viewModel.loadInstalledApps()
                        activePicker = PickerPurpose.INSPECT_APPS
                    },
                    onExportCa = { exportCaLauncher.launch("gatewatch-ca.crt") },
                    onOpenSecuritySettings = {
                        val intent = Intent(Settings.ACTION_SECURITY_SETTINGS)
                        runCatching { activity.startActivity(intent) }
                    },
                    onOpenHttpInspector = { showHttpInspector = true },
                    onClearLogs = {
                        viewModel.clearAllLogs {
                            scope.launch {
                                snackbarHostState.showSnackbar(context.getString(R.string.logs_cleared))
                            }
                        }
                    },
                    onExport = ::triggerExport
                )
            }
        }
    }

    when (activePicker) {
        PickerPurpose.INSPECT_APPS -> MultiAppPickerDialog(
            apps = installedApps,
            isLoading = isLoadingApps,
            selectedPackages = settings.inspectionPackages,
            uidResolver = viewModel.uidResolver,
            onConfirm = { viewModel.setInspectionPackages(it) },
            onDismiss = { activePicker = null }
        )

        PickerPurpose.BLOCKED_APPS -> MultiAppPickerDialog(
            apps = installedApps,
            isLoading = isLoadingApps,
            selectedPackages = settings.blockedPackages,
            uidResolver = viewModel.uidResolver,
            onConfirm = { viewModel.setBlockedPackages(it) },
            onDismiss = { activePicker = null }
        )

        PickerPurpose.DIRECT_APPS -> Unit

        PickerPurpose.PROXY_APP -> MultiAppPickerDialog(
            apps = installedApps,
            isLoading = isLoadingApps,
            selectedPackages = settings.upstreamProxyAppPackage?.let { setOf(it) } ?: emptySet(),
            uidResolver = viewModel.uidResolver,
            singleSelect = true,
            titleOverride = stringResource(R.string.proxy_exclude_app_title),
            onConfirm = { selection ->
                viewModel.setUpstreamProxy(
                    settings.upstreamProxyEnabled,
                    settings.upstreamProxyHost,
                    settings.upstreamProxyPort,
                    settings.upstreamProxyUser,
                    settings.upstreamProxyPass,
                    selection.firstOrNull()
                )
                if (vpnState.isRunning && settings.upstreamProxyEnabled) {
                    GateWatchVpnService.restart(activity)
                    scope.launch {
                        snackbarHostState.showSnackbar(context.getString(R.string.proxy_restarting_applied))
                    }
                }
            },
            onDismiss = { activePicker = null }
        )

        null -> Unit
    }
}
