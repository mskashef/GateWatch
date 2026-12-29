package com.mskashef.gatewatch.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.service.quicksettings.TileService
import android.util.Log
import androidx.core.app.NotificationCompat
import com.mskashef.gatewatch.GateWatchApp
import com.mskashef.gatewatch.MainActivity
import com.mskashef.gatewatch.R
import com.mskashef.gatewatch.core.LocaleManager
import com.mskashef.gatewatch.data.CaptureMode
import com.mskashef.gatewatch.data.ProxyMode
import com.mskashef.gatewatch.proxy.XrayBuildOptions
import com.mskashef.gatewatch.proxy.XrayConfigBuilder
import com.mskashef.gatewatch.proxy.XrayCoreManager
import kotlinx.coroutines.runBlocking
import java.util.concurrent.atomic.AtomicBoolean

class GateWatchVpnService : VpnService() {
    private var vpnInterface: ParcelFileDescriptor? = null
    private var engine: TunnelEngine? = null
    private var tracker: FlowTracker? = null
    private var inspectionProxy: LocalInspectionProxy? = null
    private var xrayCore: XrayCoreManager? = null
    private var workerThread: Thread? = null
    private val stopping = AtomicBoolean(false)
    private val starting = AtomicBoolean(false)
    private val pendingRestart = AtomicBoolean(false)
    private val stateLock = Any()

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                pendingRestart.set(false)
                stopMonitoring()
                return START_NOT_STICKY
            }

            ACTION_RESTART -> {
                val busy = synchronized(stateLock) { workerThread?.isAlive == true || starting.get() }
                if (busy) {
                    Log.i(TAG, "Restart requested while VPN is running; cycling engine")
                    pendingRestart.set(true)
                    stopping.set(true)
                    VpnStatusBus.update { it.copy(isConnecting = true, isDisconnecting = false, lastError = null) }
                    engine?.stop()
                    return START_STICKY
                }
                pendingRestart.set(false)
                stopping.set(false)
                startMonitoring()
                return START_STICKY
            }

            else -> {
                val busy = synchronized(stateLock) { workerThread?.isAlive == true || starting.get() }
                if (busy) {
                    return START_STICKY
                }
                pendingRestart.set(false)
                stopping.set(false)
                startMonitoring()
                return START_STICKY
            }
        }
    }

    private fun startMonitoring() {
        if (!starting.compareAndSet(false, true)) return
        val app = application as GateWatchApp
        val settings = app.settingsStore.settings.value

        // Enter foreground & update UI state instantaneously (<1ms) so taps never feel frozen
        val localizedCtx = LocaleManager.wrapContext(this, settings.language)
        ensureChannel(localizedCtx)
        val initialNotif = buildNotification(
            context = localizedCtx,
            inspectedAppCount = 0,
            tlsInspectionActive = false,
            proxyMode = settings.proxyMode,
            activeProfileName = null
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, initialNotif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, initialNotif)
        }
        VpnStatusBus.update {
            it.copy(isConnecting = true, isDisconnecting = false, lastError = null)
        }

        // Perform all blocking startup work (DB lookup, geo copy, Xray startLoop, port wait) off the main thread
        Thread({
            try {
                startMonitoringInternal(app, settings, localizedCtx)
            } catch (t: Throwable) {
                Log.e(TAG, "startMonitoring failed", t)
                xrayCore?.stop()
                xrayCore = null
                VpnStatusBus.resetStopped(t.message ?: "Failed to start VPN")
                requestTileRefresh()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            } finally {
                starting.set(false)
            }
        }, "GateWatchVpnStart").start()
    }

    private fun startMonitoringInternal(
        app: GateWatchApp,
        settings: com.mskashef.gatewatch.data.AppSettings,
        localizedCtx: Context
    ) {
        if (stopping.get() && !pendingRestart.get()) {
            VpnStatusBus.resetStopped()
            requestTileRefresh()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }

        // Determine active routing mode: DIRECT | BUILTIN_XRAY | EXTERNAL_SOCKS5
        val requestedMode = settings.proxyMode
        val activeProfile = if (requestedMode == ProxyMode.BUILTIN_XRAY) {
            runBlocking {
                val byId = if (settings.activeProfileId > 0L) {
                    app.database.dao().getProfileById(settings.activeProfileId)
                } else null
                if (byId == null && settings.activeProfileId > 0L) {
                    app.settingsStore.setActiveProfileId(0L)
                }
                byId
            }
        } else {
            null
        }
        val useBuiltinXray = requestedMode == ProxyMode.BUILTIN_XRAY && activeProfile != null
        val useExternalSocks = requestedMode == ProxyMode.EXTERNAL_SOCKS5 && settings.upstreamProxyPort > 0
        val upstreamEnabled = useBuiltinXray || useExternalSocks
        val upstreamHost = if (useBuiltinXray) "127.0.0.1" else settings.upstreamProxyHost.ifBlank { "127.0.0.1" }
        val upstreamPort = if (useBuiltinXray) settings.builtinSocksPort else settings.upstreamProxyPort
        val upstreamUser = if (useBuiltinXray) "" else settings.upstreamProxyUser
        val upstreamPass = if (useBuiltinXray) "" else settings.upstreamProxyPass
        val upstreamAppPkg = settings.upstreamProxyAppPackage?.takeIf { useExternalSocks && it.isNotBlank() }

        // If any SOCKS5 proxy mode is active, zdtun's single proxy slot is used for it.
        val inspectedPackages = if (settings.tlsInspectionEnabled && !upstreamEnabled) {
            settings.inspectionPackages
        } else {
            emptySet()
        }
        val inspectedUids = inspectedPackages
            .mapNotNull { pkg -> app.uidResolver.getUidForPackage(pkg) }
            .toSet()
        val enableTlsInspection = inspectedUids.isNotEmpty()

        val notification = buildNotification(
            context = localizedCtx,
            inspectedAppCount = inspectedUids.size,
            tlsInspectionActive = enableTlsInspection,
            proxyMode = when {
                useBuiltinXray -> ProxyMode.BUILTIN_XRAY
                useExternalSocks -> ProxyMode.EXTERNAL_SOCKS5
                else -> ProxyMode.DIRECT
            },
            activeProfileName = activeProfile?.name
        )
        runCatching {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(NOTIFICATION_ID, notification)
        }

        // Start embedded Xray-core inside GateWatch's own UID before establishing TUN
        if (useBuiltinXray) {
            val buildOptions = XrayBuildOptions(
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
            )
            val xrayListenHost = if (settings.allowLanEnabled) "0.0.0.0" else "127.0.0.1"
            val configRes = XrayConfigBuilder.build(
                rawConfig = activeProfile.rawConfig,
                socksPort = upstreamPort,
                socksHost = xrayListenHost,
                options = buildOptions
            )
            val configJson = configRes.getOrElse { err ->
                val msg = localizedCtx.getString(R.string.servers_xray_error, err.message ?: "invalid config")
                VpnStatusBus.resetStopped(msg)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return
            }
            val core = XrayCoreManager(applicationContext)
            val startRes = core.start(configJson, upstreamPort)
            if (startRes.isFailure) {
                val msg = localizedCtx.getString(
                    R.string.servers_xray_error,
                    startRes.exceptionOrNull()?.message ?: "start failed"
                )
                core.stop()
                VpnStatusBus.resetStopped(msg)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return
            }
            xrayCore = core
        }

        val builder = Builder()
            .setSession("GateWatch")
            .setMtu(VPN_MTU)
            .addAddress(VPN_ADDR_V4, 30)
            .addRoute("0.0.0.0", 0)
            .addDnsServer("1.1.1.1")
            .addDnsServer("8.8.8.8")
            .addAddress(VPN_ADDR_V6, 126)
            .addRoute("::", 0)
            .setBlocking(false)

        // Exclude GateWatch itself to prevent VPN routing loops
        runCatching { builder.addDisallowedApplication(packageName) }
            .onFailure { Log.e(TAG, "addDisallowedApplication($packageName) failed", it) }

        // Exclude the user's upstream proxy app (e.g. v2rayNG/NekoBox/Clash) to prevent loops
        if (upstreamAppPkg != null && upstreamAppPkg != packageName) {
            runCatching { builder.addDisallowedApplication(upstreamAppPkg) }
                .onFailure { Log.e(TAG, "addDisallowedApplication($upstreamAppPkg) failed", it) }
        }

        // Per-app Direct bypass (apps that bypass VPN/Xray directly; ignored if blocked by firewall)
        val blockedSet = settings.blockedPackages
        for (pkg in settings.directPackages) {
            if (pkg == packageName || pkg == upstreamAppPkg || pkg in blockedSet) continue
            runCatching { builder.addDisallowedApplication(pkg) }
                .onFailure { Log.w(TAG, "addDisallowedApplication($pkg) failed", it) }
        }

        val pfd = runCatching { builder.establish() }.getOrNull()
        if (pfd == null) {
            xrayCore?.stop()
            xrayCore = null
            VpnStatusBus.resetStopped("Failed to establish local VPN interface.")
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }

        vpnInterface = pfd
        var mitmPort = 0
        var proxyRef: LocalInspectionProxy? = null
        if (enableTlsInspection) {
            val proxy = LocalInspectionProxy(
                dao = app.database.dao(),
                caManager = app.caManager,
                protectSocket = { sock -> protect(sock) },
                maskSensitiveHeaders = settings.maskSensitiveHeaders
            )
            mitmPort = runCatching { proxy.start() }.getOrElse { err ->
                Log.e(TAG, "Failed to start LocalInspectionProxy", err)
                0
            }
            if (mitmPort > 0) {
                proxyRef = proxy
                inspectionProxy = proxy
            }
        }

        val flowTracker = FlowTracker(
            dao = app.database.dao(),
            uidResolver = app.uidResolver,
            protectFn = { fd -> protect(fd) },
            firewallProvider = {
                val s = app.settingsStore.settings.value
                FirewallSnapshot(
                    enabled = s.firewallEnabled,
                    blockedCategories = s.blockedCategories,
                    blockedPackages = s.blockedPackages,
                    blockedDomains = s.blockedDomains
                )
            },
            loggingEnabledProvider = {
                app.settingsStore.settings.value.trafficLoggingEnabled
            },
            singleAppPackage = null,
            singleAppUid = null,
            inspectedUids = if (mitmPort > 0) inspectedUids else emptySet(),
            inspectionProxy = proxyRef,
            upstreamProxyEnabled = upstreamEnabled,
            retentionDays = settings.retentionDays
        )
        tracker = flowTracker

        val zdtunEngine = runCatching { ZdtunEngine() }.getOrElse { err ->
            Log.e(TAG, "Failed to load native zdtun library", err)
            inspectionProxy?.stop()
            inspectionProxy = null
            xrayCore?.stop()
            xrayCore = null
            runCatching { pfd.close() }
            vpnInterface = null
            runBlocking { flowTracker.flushAndClose() }
            VpnStatusBus.resetStopped("Native network engine failed to load: ${err.message}")
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }
        engine = zdtunEngine

        val startedAt = System.currentTimeMillis()
        VpnStatusBus.update {
            VpnRuntimeState(
                isRunning = true,
                isConnecting = false,
                isDisconnecting = false,
                captureMode = CaptureMode.ALL_APPS,
                targetPackage = null,
                targetAppName = null,
                startedAtMs = startedAt,
                tlsInspectionActive = mitmPort > 0,
                inspectedAppCount = if (mitmPort > 0) inspectedUids.size else 0,
                upstreamProxyActive = useExternalSocks,
                proxyMode = when {
                    useBuiltinXray -> ProxyMode.BUILTIN_XRAY
                    useExternalSocks -> ProxyMode.EXTERNAL_SOCKS5
                    else -> ProxyMode.DIRECT
                },
                activeProfileName = activeProfile?.name
            )
        }
        requestTileRefresh()

        val engineProxyHost = if (upstreamEnabled) upstreamHost else if (mitmPort > 0) "127.0.0.1" else null
        val engineProxyPort = if (upstreamEnabled) upstreamPort else mitmPort
        val engineProxyUser = if (upstreamEnabled) upstreamUser else null
        val engineProxyPass = if (upstreamEnabled) upstreamPass else null

        val currentThread = Thread({
            var exitCode = 0
            try {
                exitCode = zdtunEngine.run(
                    tunFd = pfd.fd,
                    mtu = VPN_MTU,
                    proxyHost = engineProxyHost,
                    proxyPort = engineProxyPort,
                    isUpstreamProxy = upstreamEnabled,
                    proxyUser = engineProxyUser,
                    proxyPass = engineProxyPass,
                    callbacks = flowTracker
                )
            } catch (t: Throwable) {
                Log.e(TAG, "VPN engine loop crashed", t)
                exitCode = -99
            } finally {
                // Persist per-profile traffic totals for the session
                if (useBuiltinXray && activeProfile != null) {
                    val snap = VpnStatusBus.state.value
                    val tx = snap.sessionTxBytes
                    val rx = snap.sessionRxBytes
                    if (tx > 0L || rx > 0L) {
                        runCatching {
                            runBlocking {
                                app.database.dao().addProfileTraffic(
                                    id = activeProfile.id,
                                    txDelta = tx,
                                    rxDelta = rx,
                                    timestampMs = System.currentTimeMillis()
                                )
                            }
                        }
                    }
                }
                inspectionProxy?.stop()
                inspectionProxy = null
                xrayCore?.stop()
                xrayCore = null
                runCatching { pfd.close() }
                vpnInterface = null
                runBlocking { flowTracker.flushAndClose() }
                engine = null
                tracker = null
                synchronized(stateLock) {
                    if (workerThread === Thread.currentThread()) {
                        workerThread = null
                    }
                }
                if (pendingRestart.compareAndSet(true, false)) {
                    stopping.set(false)
                    Log.i(TAG, "Restarting VPN session with updated settings")
                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                        val stillIdle = synchronized(stateLock) { workerThread?.isAlive != true }
                        if (!stopping.get() && stillIdle) {
                            startMonitoring()
                        }
                    }
                    return@Thread
                }
                val err = if (!stopping.get() && exitCode != 0) {
                    "VPN engine stopped unexpectedly (code $exitCode)"
                } else {
                    null
                }
                VpnStatusBus.resetStopped(err)
                requestTileRefresh()
                if (err != null) {
                    postUnexpectedStopAlert(localizedCtx, err)
                }
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }, "GateWatchVpnThread")
        synchronized(stateLock) {
            workerThread = currentThread
        }
        currentThread.start()
    }

    private fun stopMonitoring() {
        if (!stopping.compareAndSet(false, true)) return
        VpnStatusBus.update { it.copy(isDisconnecting = true, isConnecting = false) }
        engine?.stop()
        // If native thread isn't running, clean up immediately
        val alive = synchronized(stateLock) { workerThread?.isAlive == true || starting.get() }
        if (!alive) {
            xrayCore?.stop()
            xrayCore = null
            runCatching { vpnInterface?.close() }
            vpnInterface = null
            VpnStatusBus.resetStopped()
            requestTileRefresh()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    override fun onRevoke() {
        stopMonitoring()
        super.onRevoke()
    }

    override fun onDestroy() {
        stopMonitoring()
        super.onDestroy()
    }

    private fun ensureChannel(context: Context) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.notif_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = context.getString(R.string.notif_channel_desc)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(
        context: Context,
        inspectedAppCount: Int,
        tlsInspectionActive: Boolean,
        proxyMode: ProxyMode,
        activeProfileName: String?
    ): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, GateWatchVpnService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val text = when {
            proxyMode == ProxyMode.BUILTIN_XRAY ->
                context.getString(R.string.notif_text_builtin_xray, activeProfileName ?: "Xray")
            proxyMode == ProxyMode.EXTERNAL_SOCKS5 ->
                context.getString(R.string.notif_text_upstream_active)
            tlsInspectionActive && inspectedAppCount > 0 ->
                context.getString(R.string.notif_text_tls_inspect_multi, inspectedAppCount)
            else ->
                context.getString(R.string.notif_text_all_apps)
        }

        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_gatewatch)
            .setContentTitle(context.getString(R.string.notif_title))
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPending)
            .addAction(
                R.drawable.ic_stat_gatewatch,
                context.getString(R.string.action_stop),
                stopPending
            )
            .build()
    }

    private fun requestTileRefresh() {
        runCatching {
            TileService.requestListeningState(
                applicationContext,
                ComponentName(applicationContext, GateWatchTileService::class.java)
            )
        }
    }

    private fun postUnexpectedStopAlert(context: Context, reason: String) {
        runCatching {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val alertChannel = NotificationChannel(
                ALERT_CHANNEL_ID,
                context.getString(R.string.notif_alert_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            )
            manager.createNotificationChannel(alertChannel)

            val openIntent = Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val openPending = PendingIntent.getActivity(
                this,
                2,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val alert = NotificationCompat.Builder(context, ALERT_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_gatewatch)
                .setContentTitle(context.getString(R.string.notif_unexpected_stop_title))
                .setContentText(reason)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(openPending)
                .build()
            manager.notify(ALERT_NOTIFICATION_ID, alert)
        }
    }

    companion object {
        private const val TAG = "GateWatchVpnService"
        private const val CHANNEL_ID = "gatewatch_vpn"
        private const val ALERT_CHANNEL_ID = "gatewatch_alerts"
        private const val NOTIFICATION_ID = 1001
        private const val ALERT_NOTIFICATION_ID = 1002
        private const val VPN_MTU = 1500
        private const val VPN_ADDR_V4 = "10.215.173.1"
        private const val VPN_ADDR_V6 = "fd00:215:173::1"

        const val ACTION_START = "com.mskashef.gatewatch.action.START"
        const val ACTION_STOP = "com.mskashef.gatewatch.action.STOP"
        const val ACTION_RESTART = "com.mskashef.gatewatch.action.RESTART"

        fun start(context: Context) {
            val intent = Intent(context, GateWatchVpnService::class.java).apply {
                action = ACTION_START
            }
            context.startForegroundService(intent)
        }

        fun restart(context: Context) {
            val intent = Intent(context, GateWatchVpnService::class.java).apply {
                action = ACTION_RESTART
            }
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, GateWatchVpnService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
