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

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopMonitoring()
            return START_NOT_STICKY
        }

        if (workerThread?.isAlive == true) {
            return START_STICKY
        }

        stopping.set(false)
        startMonitoring()
        return START_STICKY
    }

    private fun startMonitoring() {
        val app = application as GateWatchApp
        val settings = app.settingsStore.settings.value
        val mode = settings.captureMode
        val targetPkg = if (mode == CaptureMode.SINGLE_APP) settings.targetPackage else null
        val targetName = if (mode == CaptureMode.SINGLE_APP) settings.targetAppName else null

        if (mode == CaptureMode.SINGLE_APP && targetPkg.isNullOrBlank()) {
            VpnStatusBus.resetStopped("No app selected for single-app filter mode.")
            stopSelf()
            return
        }

        val localizedCtx = LocaleManager.wrapContext(this, settings.language)
        ensureChannel(localizedCtx)
        val enableTlsInspection = mode == CaptureMode.SINGLE_APP && settings.tlsInspectionEnabled && !targetPkg.isNullOrBlank()
        val notification = buildNotification(localizedCtx, mode, targetName ?: targetPkg, enableTlsInspection)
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

        // Android forbids calling addAllowedApplication() and addDisallowedApplication() together:
        // - SINGLE_APP: allow only targetPkg (GateWatch itself is automatically excluded).
        // - ALL_APPS: disallow GateWatch itself to prevent VPN routing loops.
        if (targetPkg != null) {
            val allowError = runCatching {
                builder.addAllowedApplication(targetPkg)
                null
            }.getOrElse { it }
            if (allowError != null) {
                Log.e(TAG, "addAllowedApplication($targetPkg) failed", allowError)
                VpnStatusBus.resetStopped(
                    "Unable to filter app ($targetPkg): ${allowError.message ?: allowError.javaClass.simpleName}"
                )
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return
            }
        } else {
            runCatching { builder.addDisallowedApplication(packageName) }
                .onFailure { Log.e(TAG, "addDisallowedApplication($packageName) failed", it) }
        }

        val pfd = runCatching { builder.establish() }.getOrNull()
        if (pfd == null) {
            VpnStatusBus.resetStopped("Failed to establish local VPN interface.")
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }

        vpnInterface = pfd
        val singleAppUid = if (targetPkg != null) app.uidResolver.getUidForPackage(targetPkg) else null
        val flowTracker = FlowTracker(
            dao = app.database.dao(),
            uidResolver = app.uidResolver,
            protectFn = { fd -> protect(fd) },
            singleAppPackage = targetPkg,
            singleAppUid = singleAppUid,
            retentionDays = settings.retentionDays
        )
        tracker = flowTracker

        var mitmPort = 0
        if (enableTlsInspection && targetPkg != null && singleAppUid != null) {
            val proxy = LocalInspectionProxy(
                dao = app.database.dao(),
                caManager = app.caManager,
                protectSocket = { sock -> protect(sock) },
                targetUid = singleAppUid,
                targetPackage = targetPkg,
                targetAppName = targetName ?: targetPkg,
                maskSensitiveHeaders = settings.maskSensitiveHeaders
            )
            mitmPort = runCatching { proxy.start() }.getOrElse { err ->
                Log.e(TAG, "Failed to start LocalInspectionProxy", err)
                0
            }
            if (mitmPort > 0) {
                inspectionProxy = proxy
            }
        }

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
                captureMode = mode,
                targetPackage = targetPkg,
                targetAppName = targetName ?: targetPkg,
                startedAtMs = startedAt,
                tlsInspectionActive = mitmPort > 0
            )
        }

        workerThread = Thread({
            var exitCode = 0
            try {
                exitCode = zdtunEngine.run(pfd.fd, VPN_MTU, mitmPort, flowTracker)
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
                val err = if (!stopping.get() && exitCode != 0) {
                    "VPN engine stopped unexpectedly (code $exitCode)"
                } else {
                    null
                }
                VpnStatusBus.resetStopped(err)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }, "GateWatchVpnThread").apply { start() }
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
        mode: CaptureMode,
        targetLabel: String?,
        tlsInspectionActive: Boolean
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
            tlsInspectionActive && targetLabel != null ->
                context.getString(R.string.notif_text_tls_inspect, targetLabel)
            mode == CaptureMode.SINGLE_APP && targetLabel != null ->
                context.getString(R.string.notif_text_single_app, targetLabel)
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

        fun start(context: Context) {
            val intent = Intent(context, GateWatchVpnService::class.java).apply {
                action = ACTION_START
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
