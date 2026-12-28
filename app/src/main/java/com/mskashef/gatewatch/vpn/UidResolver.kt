package com.mskashef.gatewatch.vpn

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.net.ConnectivityManager
import android.os.Process
import android.util.LruCache
import com.mskashef.gatewatch.core.Formatters
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentHashMap

data class AppIdentity(
    val uid: Int,
    val packageName: String?,
    val appName: String
)

data class InstalledAppItem(
    val uid: Int,
    val packageName: String,
    val appName: String,
    val isSystem: Boolean
)

class UidResolver(context: Context) {
    private val appContext = context.applicationContext
    private val pm: PackageManager = appContext.packageManager
    private val cm: ConnectivityManager =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private val uidCache = ConcurrentHashMap<Int, AppIdentity>()
    private val iconCache = object : LruCache<String, Drawable>(96) {}

    fun clearCache() {
        uidCache.clear()
        iconCache.evictAll()
    }

    fun resolveUid(
        protocol: Int,
        srcIp: String,
        srcPort: Int,
        dstIp: String,
        dstPort: Int,
        singleAppPackage: String?,
        singleAppUid: Int?
    ): AppIdentity {
        if (singleAppUid != null && singleAppPackage != null) {
            return resolveByUid(singleAppUid, singleAppPackage)
        }

        if (protocol == Formatters.PROTO_TCP || protocol == Formatters.PROTO_UDP) {
            val uid = runCatching {
                val local = InetSocketAddress(srcIp, srcPort)
                val remote = InetSocketAddress(dstIp, dstPort)
                cm.getConnectionOwnerUid(protocol, local, remote)
            }.getOrDefault(Process.INVALID_UID)

            if (uid != Process.INVALID_UID && uid >= 0) {
                return resolveByUid(uid, null)
            }
        }

        return AppIdentity(uid = Process.INVALID_UID, packageName = null, appName = "Unknown")
    }

    fun resolveByUid(uid: Int, preferredPackage: String? = null): AppIdentity {
        uidCache[uid]?.let { cached ->
            if (preferredPackage == null || cached.packageName == preferredPackage) {
                return cached
            }
        }

        val identity = when (uid) {
            0 -> AppIdentity(0, "android.root", "Kernel / Root")
            1000 -> AppIdentity(1000, "android", "Android System")
            1051 -> AppIdentity(1051, "system.dns", "DNS Resolver (netd)")
            1052 -> AppIdentity(1052, "system.mdns", "mDNS")
            1001 -> AppIdentity(1001, "com.android.phone", "Phone / Radio")
            else -> lookupPackageIdentity(uid, preferredPackage)
        }

        if (uid >= 0) {
            uidCache[uid] = identity
        }
        return identity
    }

    private fun lookupPackageIdentity(uid: Int, preferredPackage: String?): AppIdentity {
        val pkgs = runCatching { pm.getPackagesForUid(uid) }.getOrNull()
        val chosenPkg = when {
            preferredPackage != null -> preferredPackage
            !pkgs.isNullOrEmpty() -> pkgs[0]
            else -> null
        }

        if (chosenPkg != null) {
            val label = runCatching {
                val info = pm.getApplicationInfo(chosenPkg, 0)
                pm.getApplicationLabel(info).toString()
            }.getOrNull()?.takeIf { it.isNotBlank() } ?: chosenPkg

            val displayLabel = if (!pkgs.isNullOrEmpty() && pkgs.size > 1 && preferredPackage == null) {
                "$label (+${pkgs.size - 1})"
            } else {
                label
            }
            return AppIdentity(uid = uid, packageName = chosenPkg, appName = displayLabel)
        }

        return AppIdentity(uid = uid, packageName = null, appName = "UID $uid")
    }

    fun getUidForPackage(packageName: String): Int? = runCatching {
        pm.getApplicationInfo(packageName, 0).uid
    }.getOrNull()

    fun getAppIcon(packageName: String?): Drawable? {
        if (packageName.isNullOrBlank()) return null
        iconCache.get(packageName)?.let { return it }
        val icon = runCatching { pm.getApplicationIcon(packageName) }.getOrNull() ?: return null
        iconCache.put(packageName, icon)
        return icon
    }

    fun listInstalledApps(): List<InstalledAppItem> {
        val selfPkg = appContext.packageName
        return runCatching {
            pm.getInstalledApplications(PackageManager.GET_META_DATA)
                .filter { it.packageName != selfPkg }
                .map { info ->
                    val label = runCatching { pm.getApplicationLabel(info).toString() }
                        .getOrDefault(info.packageName)
                    val isSystem = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                        (info.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
                    InstalledAppItem(
                        uid = info.uid,
                        packageName = info.packageName,
                        appName = label,
                        isSystem = isSystem
                    )
                }
                .sortedWith(compareBy<InstalledAppItem> { it.isSystem }.thenBy { it.appName.lowercase() })
        }.getOrDefault(emptyList())
    }
}
