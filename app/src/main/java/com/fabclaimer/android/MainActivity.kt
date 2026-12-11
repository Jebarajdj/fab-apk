package com.fabclaimer.android

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.fabclaimer.android.network.CategoryClassifier
import com.fabclaimer.android.ui.MainViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val BgDark = Color(0xFF0D1117)
private val CardDark = Color(0xFF161B22)
private val BorderDark = Color(0xFF30363D)
private val AccentBlue = Color(0xFF58A6FF)
private val AccentGreen = Color(0xFF238636)
private val TextPrimary = Color(0xFFF0F6FC)
private val TextMuted = Color(0xFF8B949E)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    background = BgDark,
                    surface = CardDark,
                    primary = AccentBlue,
                    secondary = AccentGreen,
                    onBackground = TextPrimary,
                    onSurface = TextPrimary
                )
            ) {
                FabClaimerRoot()
            }
        }
    }
}

@Composable
fun FabClaimerRoot(vm: MainViewModel = viewModel()) {
    val userInfo by vm.userInfo.collectAsState()
    val stats by vm.stats.collectAsState()
    val logs by vm.logs.collectAsState()
    val library by vm.claimedLibrary.collectAsState()
    val sniperTargets by vm.sniperTargets.collectAsState()
    val autoSweepEnabled by vm.autoSweepEnabled.collectAsState()
    val lastSweepAt by vm.lastAutoSweepAt.collectAsState()
    val selectedCategory by vm.selectedCategory.collectAsState()
    val selectedStatus by vm.selectedStatus.collectAsState()
    val searchQuery by vm.searchQuery.collectAsState()
    val captchaWebView by vm.activeCaptchaWebView.collectAsState()

    var currentTab by remember { mutableIntStateOf(0) }
    var showLoginDialog by remember { mutableStateOf(false) }

    val tabs = listOf("Auto Promos", "Sniper", "My Library", "Logs")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgDark)
            .statusBarsPadding()
            .padding(12.dp)
    ) {
        // Header & Auth Banner
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(CardDark)
                .border(1.dp, if (userInfo.authenticated) AccentGreen else BorderDark, RoundedCornerShape(10.dp))
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text("FAB Claimer Android", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text(
                    if (userInfo.authenticated) "Signed in: ${userInfo.username}" else "Not Signed In",
                    color = if (userInfo.authenticated) Color(0xFF3FB950) else TextMuted,
                    fontSize = 12.sp
                )
            }
            Button(
                onClick = { showLoginDialog = true },
                colors = ButtonDefaults.buttonColors(containerColor = AccentBlue)
            ) {
                Text(if (userInfo.authenticated) "Account" else "Login", color = Color.Black, fontWeight = FontWeight.SemiBold)
            }
        }

        Spacer(Modifier.height(8.dp))

        // Status & Stats Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(CardDark)
                .border(1.dp, BorderDark, RoundedCornerShape(8.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(stats.statusText, color = AccentBlue, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text("C:${stats.claimed}  O:${stats.owned}  S:${stats.skipped}", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }

        Spacer(Modifier.height(8.dp))

        // 12 Clickable Category Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            CategoryClassifier.ALL_CATEGORIES.forEach { chip ->
                val active = selectedCategory == chip.key
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (active) AccentBlue.copy(alpha = 0.25f) else CardDark)
                        .border(1.dp, if (active) AccentBlue else BorderDark, RoundedCornerShape(6.dp))
                        .clickable { vm.toggleCategory(chip.key) }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(chip.label, color = if (active) Color.White else TextMuted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        // Tab Bar
        TabRow(selectedTabIndex = currentTab, containerColor = CardDark, contentColor = AccentBlue) {
            tabs.forEachIndexed { idx, label ->
                Tab(
                    selected = currentTab == idx,
                    onClick = { currentTab = idx },
                    text = { Text(label, fontSize = 12.sp, maxLines = 1) }
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        // Tab Content
        Box(modifier = Modifier.weight(1f)) {
            when (currentTab) {
                0 -> AutoPromosTab(
                    isRunning = stats.isRunning,
                    autoSweepEnabled = autoSweepEnabled,
                    lastSweepAt = lastSweepAt,
                    onRunPromos = { vm.runAutoPromos() },
                    onToggleAutoSweep = { vm.toggleAutoSweep(it) }
                )
                1 -> SniperTab(
                    targets = sniperTargets,
                    isRunning = stats.isRunning,
                    onAdd = { vm.addSniperTarget(it) },
                    onRemove = { vm.removeSniperTarget(it) },
                    onRun = { vm.runSniper() }
                )
                2 -> MyLibraryTab(
                    items = library.filter {
                        (selectedCategory == "all" || it.assetCategory == selectedCategory) &&
                            (searchQuery.isBlank() || it.title.contains(searchQuery, ignoreCase = true) || it.seller.contains(searchQuery, ignoreCase = true))
                    },
                    searchQuery = searchQuery,
                    onSearchChange = { vm.setSearchQuery(it) }
                )
                3 -> LogsTab(
                    logs = logs.filter {
                        (selectedCategory == "all" || it.assetCategory == selectedCategory) &&
                            (selectedStatus == "all" || it.statusKey == selectedStatus) &&
                            (searchQuery.isBlank() || it.title.contains(searchQuery, ignoreCase = true) || it.message.contains(searchQuery, ignoreCase = true))
                    },
                    selectedStatus = selectedStatus,
                    onSelectStatus = { vm.setStatusFilter(it) },
                    onClear = { vm.clearLogs() }
                )
            }
        }
    }

    if (showLoginDialog) {
        FabLoginDialog(onDismiss = {
            showLoginDialog = false
            vm.refreshAuth()
        })
    }

    captchaWebView?.let { wv ->
        Dialog(
            onDismissRequest = {},
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(BgDark)
                    .padding(8.dp)
            ) {
                Text("Cloudflare Verification Required — Tap to Solve", color = Color(0xFFD29922), fontWeight = FontWeight.Bold, modifier = Modifier.padding(8.dp))
                AndroidView(factory = { wv }, modifier = Modifier.weight(1f).fillMaxWidth())
            }
        }
    }
}

@Composable
private fun AutoPromosTab(
    isRunning: Boolean,
    autoSweepEnabled: Boolean,
    lastSweepAt: Long?,
    onRunPromos: () -> Unit,
    onToggleAutoSweep: (Boolean) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Button(
            onClick = onRunPromos,
            enabled = !isRunning,
            modifier = Modifier.fillMaxWidth().height(48.dp),
            colors = ButtonDefaults.buttonColors(containerColor = AccentBlue)
        ) {
            Text(if (isRunning) "Scanning..." else "Scan Giveaways (Top 3)", color = Color.Black, fontWeight = FontWeight.Bold)
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(CardDark)
                .border(1.dp, BorderDark, RoundedCornerShape(10.dp))
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Auto Background Sweep (4h)", color = TextPrimary, fontWeight = FontWeight.SemiBold)
                Text("Runs Top 3 Promos & Sniper automatically via WorkManager", color = TextMuted, fontSize = 12.sp)
                val lastStr = lastSweepAt?.let {
                    "Last sweep: " + SimpleDateFormat("HH:mm, MMM d", Locale.getDefault()).format(Date(it))
                } ?: if (autoSweepEnabled) "Scheduled every 4 hours" else "Paused"
                Text(lastStr, color = AccentBlue, fontSize = 12.sp)
            }
            Switch(checked = autoSweepEnabled, onCheckedChange = onToggleAutoSweep)
        }
    }
}

@Composable
private fun SniperTab(
    targets: List<com.fabclaimer.android.data.SniperTargetEntity>,
    isRunning: Boolean,
    onAdd: (String) -> Unit,
    onRemove: (String) -> Unit,
    onRun: () -> Unit
) {
    var inputUrl by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = inputUrl,
                onValueChange = { inputUrl = it },
                placeholder = { Text("Paste fab.com/listings/... or /bundles/...", fontSize = 12.sp) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Button(
                onClick = {
                    if (inputUrl.isNotBlank()) {
                        onAdd(inputUrl.trim())
                        inputUrl = ""
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = AccentGreen)
            ) {
                Text("Add", color = Color.White)
            }
        }

        Button(
            onClick = onRun,
            enabled = !isRunning && targets.isNotEmpty(),
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = AccentBlue)
        ) {
            Text("Run Sniper Now (${targets.size})", color = Color.Black, fontWeight = FontWeight.Bold)
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(targets, key = { it.id }) { target ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(CardDark)
                        .border(1.dp, BorderDark, RoundedCornerShape(8.dp))
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(target.title, color = TextPrimary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${if (target.isBundle) "Bundle" else "Listing"} • ${target.status}", color = AccentBlue, fontSize = 11.sp)
                    }
                    TextButton(onClick = { onRemove(target.id) }) {
                        Text("Remove", color = Color(0xFFF85149), fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun MyLibraryTab(
    items: List<com.fabclaimer.android.data.ClaimedAssetEntity>,
    searchQuery: String,
    onSearchChange: (String) -> Unit
) {
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchChange,
            placeholder = { Text("Search claimed assets...", fontSize = 12.sp) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(items, key = { it.listingId }) { asset ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(CardDark)
                        .border(1.dp, BorderDark, RoundedCornerShape(8.dp))
                        .clickable {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(asset.url)))
                        }
                        .padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AsyncImage(
                        model = asset.thumbnailUrl,
                        contentDescription = asset.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(BorderDark)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(asset.title, color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${asset.seller} • ${asset.assetCategory.uppercase()}", color = TextMuted, fontSize = 11.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun LogsTab(
    logs: List<com.fabclaimer.android.data.LogEntryEntity>,
    selectedStatus: String,
    onSelectStatus: (String) -> Unit,
    onClear: () -> Unit
) {
    val statuses = listOf("all", "claimed", "owned", "skipped", "queued")
    val fmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                statuses.forEach { st ->
                    val active = selectedStatus == st
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (active) AccentBlue.copy(alpha = 0.25f) else CardDark)
                            .border(1.dp, if (active) AccentBlue else BorderDark, RoundedCornerShape(6.dp))
                            .clickable { onSelectStatus(st) }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(st.uppercase(), color = if (active) Color.White else TextMuted, fontSize = 11.sp)
                    }
                }
            }
            TextButton(onClick = onClear) { Text("Clear", color = Color(0xFFF85149), fontSize = 12.sp) }
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(logs, key = { it.id }) { log ->
                val color = when (log.statusKey) {
                    "claimed" -> Color(0xFF3FB950)
                    "owned" -> AccentBlue
                    "skipped" -> Color(0xFFD29922)
                    else -> TextMuted
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(CardDark)
                        .border(1.dp, BorderDark, RoundedCornerShape(6.dp))
                        .padding(8.dp)
                ) {
                    Text("[${fmt.format(Date(log.timestamp))}] ${log.title}", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    Text("${log.message} • ${log.assetCategory.uppercase()}", color = color, fontSize = 11.sp)
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun FabLoginDialog(onDismiss: () -> Unit) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(BgDark)
                .statusBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CardDark)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Sign in to Fab / Epic Games", color = TextPrimary, fontWeight = FontWeight.Bold)
                Button(onClick = {
                    CookieManager.getInstance().flush()
                    onDismiss()
                }, colors = ButtonDefaults.buttonColors(containerColor = AccentGreen)) {
                    Text("Done", color = Color.White)
                }
            }
            AndroidView(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        webViewClient = WebViewClient()
                        loadUrl("https://www.fab.com/login")
                    }
                }
            )
        }
    }
}
