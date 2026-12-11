package com.fabclaimer.android

import android.app.Application
import com.fabclaimer.android.auth.FabAuthManager
import com.fabclaimer.android.data.AppDatabase
import com.fabclaimer.android.data.PrefsManager
import com.fabclaimer.android.engine.FabClaimEngine
import com.fabclaimer.android.network.FabApiClient
import com.fabclaimer.android.worker.AutoSweepScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class FabClaimerApp : Application() {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var database: AppDatabase
        private set
    lateinit var prefs: PrefsManager
        private set
    lateinit var authManager: FabAuthManager
        private set
    lateinit var apiClient: FabApiClient
        private set
    lateinit var claimEngine: FabClaimEngine
        private set

    override fun onCreate() {
        super.onCreate()
        database = AppDatabase.getInstance(this)
        prefs = PrefsManager(this)
        authManager = FabAuthManager()
        apiClient = FabApiClient(authManager)
        claimEngine = FabClaimEngine(
            context = this,
            db = database,
            prefs = prefs,
            api = apiClient
        )

        appScope.launch {
            val enabled = prefs.autoSweepEnabled.first()
            if (enabled) {
                AutoSweepScheduler.schedule(this@FabClaimerApp)
            }
        }
    }
}
