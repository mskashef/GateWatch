package com.mskashef.gatewatch

import android.app.Application
import com.mskashef.gatewatch.data.AppSettingsStore
import com.mskashef.gatewatch.data.GateWatchDatabase
import com.mskashef.gatewatch.inspect.LocalCaManager
import com.mskashef.gatewatch.vpn.UidResolver

class GateWatchApp : Application() {
    lateinit var settingsStore: AppSettingsStore
        private set
    lateinit var database: GateWatchDatabase
        private set
    lateinit var uidResolver: UidResolver
        private set
    lateinit var caManager: LocalCaManager
        private set

    override fun onCreate() {
        super.onCreate()
        settingsStore = AppSettingsStore(this)
        database = GateWatchDatabase.getInstance(this)
        uidResolver = UidResolver(this)
        caManager = LocalCaManager(this)
    }
}
