package com.fabclaimer.android.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.fabclaimer.android.FabClaimerApp
import com.fabclaimer.android.worker.AutoSweepScheduler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as FabClaimerApp
    private val db = app.database
    private val engine = app.claimEngine

    val userInfo = engine.userInfo
    val stats = engine.stats
    val activeCaptchaWebView = engine.ghostEngine.activeCaptchaWebView

    val logs = db.logDao().observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val claimedLibrary = db.claimedAssetDao().observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val sniperTargets = db.sniperTargetDao().observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val autoSweepEnabled = app.prefs.autoSweepEnabled.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)
    val lastAutoSweepAt = app.prefs.lastAutoSweepAt.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _selectedCategory = MutableStateFlow("all")
    val selectedCategory: StateFlow<String> = _selectedCategory

    private val _selectedStatus = MutableStateFlow("all")
    val selectedStatus: StateFlow<String> = _selectedStatus

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery

    init {
        viewModelScope.launch { engine.refreshAuth() }
    }

    fun refreshAuth() = viewModelScope.launch { engine.refreshAuth() }
    fun runAutoPromos() = viewModelScope.launch { engine.runAutoPromosSweep() }
    fun runSniper() = viewModelScope.launch { engine.runSniperSweep() }
    fun clearLogs() = viewModelScope.launch { db.logDao().clearAll() }

    fun addSniperTarget(url: String) = viewModelScope.launch { engine.addSniperTarget(url) }
    fun removeSniperTarget(id: String) = viewModelScope.launch { engine.removeSniperTarget(id) }

    fun toggleCategory(cat: String) {
        _selectedCategory.value = if (_selectedCategory.value == cat) "all" else cat
    }

    fun setStatusFilter(status: String) { _selectedStatus.value = status }
    fun setSearchQuery(q: String) { _searchQuery.value = q }

    fun toggleAutoSweep(enabled: Boolean) = viewModelScope.launch {
        app.prefs.setAutoSweepEnabled(enabled)
        if (enabled) AutoSweepScheduler.schedule(app)
        else AutoSweepScheduler.cancel(app)
    }
}
