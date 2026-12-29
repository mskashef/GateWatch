package com.mskashef.gatewatch.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.core.app.NotificationCompat
import com.mskashef.gatewatch.GateWatchApp
import com.mskashef.gatewatch.MainActivity
import com.mskashef.gatewatch.R
import com.mskashef.gatewatch.core.LocaleManager
import com.mskashef.gatewatch.data.CaptureMode
import kotlinx.coroutines.runBlocking
import java.util.concurrent.atomic.AtomicBoolean

class GateWatchVpnService : VpnService() {
    private var vpnInterface: ParcelFileDescriptor? = null
    private var engine: TunnelEngine? = null
    private var tracker: FlowTracker? = null
    private var inspectionProxy: LocalInspectionProxy? = null
    private var workerThread: Thread? = null
    private val stopping = AtomicBoolean(false)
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
                val alive = synchronized(stateLock) { workerThread?.isAlive == true }
                if (alive) {
                    Log.i(TAG, "Restart requested while VPN is running; cycling engine")
                    pendingRestart.set(true)
                    stopping.set(true)
                    engine?.stop()
                    return START_STICKY
                }
                pendingRestart.set(false)
                stopping.set(false)
                startMonitoring()
                return START_STICKY
            }

            else -> {
                val alive = synchronized(stateLock) { workerThread?.isAlive == true }
                if (alive) {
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
        val app = application as GateWatchApp
        val settings = app.settingsStore.settings.value

        // Always monitor metadata for ALL apps (excluding GateWatch itself and optional upstream proxy app).
        val upstreamEnabled = settings.upstreamProxyEnabled && settings.upstreamProxyPort > 0
        val upstreamHost = settings.upstreamProxyHost.ifBlank { "127.0.0.1" }
        val upstreamPort = settings.upstreamProxyPort
        val upstreamUser = settings.upstreamProxyUser
        val upstreamPass = settings.upstreamProxyPass
        val upstreamAppPkg = settings.upstreamProxyAppPackage?.takeIf { upstreamEnabled && it.isNotBlank() }

        // If upstream SOCKS5 is active, zdtun's single proxy slot is used for upstream SOCKS5
        // (keeping ALL apps working smoothly through v2rayNG/NekoBox/Clash!).
        val inspectedPackages = if (settings.tlsInspectionEnabled && !upstreamEnabled) {
            settings.inspectionPackages
        } else {
            emptySet()
        }
        val inspectedUids = inspectedPackages
            .mapNotNull { pkg -> app.uidResolver.getUidForPackage(pkg) }
            .toSet()
        val enableTlsInspection = inspectedUids.isNotEmpty()

        val localizedCtx = LocaleManager.wrapContext(this, settings.language)
        ensureChannel(localizedCtx)
        val notification = buildNotification(localizedCtx, inspectedUids.size, enableTlsInspection, upstreamEnabled)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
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

        val pfd = runCatching { builder.establish() }.getOrNull()
        if (pfd == null) {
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
                captureMode = CaptureMode.ALL_APPS,
                targetPackage = null,
                targetAppName = null,
                startedAtMs = startedAt,
                tlsInspectionActive = mitmPort > 0,
                inspectedAppCount = if (mitmPort > 0) inspectedUids.size else 0,
                upstreamProxyActive = upstreamEnabled
            )
        }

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
                inspectionProxy?.stop()
                inspectionProxy = null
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
        engine?.stop()
        // If native thread isn't running, clean up immediately
        if (workerThread?.isAlive != true) {
            runCatching { vpnInterface?.close() }
            vpnInterface = null
            VpnStatusBus.resetStopped()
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
        upstreamProxyActive: Boolean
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
            upstreamProxyActive ->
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

    companion object {
        private const val TAG = "GateWatchVpnService"
        private const val CHANNEL_ID = "gatewatch_vpn"
        private const val NOTIFICATION_ID = 1001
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
