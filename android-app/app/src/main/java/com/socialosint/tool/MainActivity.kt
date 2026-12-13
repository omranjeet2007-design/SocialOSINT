package com.socialosint.tool

import android.content.Intent
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.launch

private val AppBg = Color(0xFF0B1120)
private val CardBg = Color(0xFF111827)
private val SubCardBg = Color(0xFF1E293B)
private val AccentBlue = Color(0xFF38BDF8)
private val FoundGreen = Color(0xFF4ADE80)
private val MutedText = Color(0xFF94A3B8)
private val ErrorRed = Color(0xFFF87171)

private enum class MainTab { RECON, HISTORY, SETTINGS }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    background = AppBg,
                    surface = CardBg,
                    primary = AccentBlue,
                    onBackground = Color(0xFFE2E8F0),
                    onSurface = Color(0xFFE2E8F0)
                )
            ) {
                OsintScreen()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OsintScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dao = remember { OsintDatabase.getInstance(context).savedScanDao() }
    val savedScans by dao.observeAllScans().collectAsState(initial = emptyList())

    var currentTab by remember { mutableStateOf(MainTab.RECON) }
    var activeDossierPlatform by remember { mutableStateOf<String?>(null) }

    var usernameInput by remember { mutableStateOf("") }
    var phoneInput by remember { mutableStateOf("") }
    var domainInput by remember { mutableStateOf("") }
    var emailInput by remember { mutableStateOf("") }
    var ipInput by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("All") }
    var usePermutations by remember { mutableStateOf(false) }
    var showNotFound by remember { mutableStateOf(false) }
    var isRunning by remember { mutableStateOf(false) }
    var report by remember { mutableStateOf<OsintReport?>(null) }

    var isolatedWebUrl by remember { mutableStateOf<String?>(null) }
    var showClearAllConfirm by remember { mutableStateOf(false) }
    var apiKeys by remember { mutableStateOf(OsintEngine.loadApiKeys(context)) }
    var apiKeysSavedBanner by remember { mutableStateOf(false) }

    var availableUpdate by remember { mutableStateOf<AppUpdateInfo?>(null) }
    var updateProgress by remember { mutableStateOf<Int?>(null) }
    var updateError by remember { mutableStateOf<String?>(null) }
    var updateStatusNote by remember { mutableStateOf<String?>(null) }
    var isCheckingUpdate by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        OsintEngine.migrateLegacyVaultIfNeeded(context)
        availableUpdate = OsintEngine.checkForAppUpdate(context)
    }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            isRunning = true
            scope.launch {
                val analysis = OsintEngine.analyzeUploadedImage(context, uri)
                val updated = (report ?: OsintReport(targetLabel = analysis.fileName)).copy(imageAnalysis = analysis)
                report = updated
                OsintEngine.saveScanToRoom(context, updated)
                isRunning = false
            }
        }
    }

    if (isolatedWebUrl != null) {
        val targetUrl = isolatedWebUrl!!
        AlertDialog(
            onDismissRequest = { isolatedWebUrl = null },
            containerColor = CardBg,
            title = { Text("Isolated Private View (No Cookies)", color = AccentBlue, fontSize = 15.sp) },
            text = {
                AndroidView(
                    factory = { ctx ->
                        CookieManager.getInstance().apply {
                            removeAllCookies(null)
                            setAcceptCookie(false)
                        }
                        WebStorage.getInstance().deleteAllData()
                        WebView(ctx).apply {
                            clearCache(true)
                            clearHistory()
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = false
                            settings.databaseEnabled = false
                            webViewClient = WebViewClient()
                            loadUrl(targetUrl)
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(420.dp)
                )
            },
            confirmButton = {
                TextButton(onClick = { isolatedWebUrl = null }) {
                    Text("Close", color = AccentBlue)
                }
            }
        )
    }

    if (availableUpdate != null) {
        val upd = availableUpdate!!
        AlertDialog(
            onDismissRequest = { if (updateProgress == null) availableUpdate = null },
            containerColor = CardBg,
            title = {
                Text(
                    "Update Available (v${upd.latestVersionName})",
                    color = AccentBlue,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Installed: v${upd.currentVersionName} (build ${upd.currentVersionCode})\n" +
                            "Latest: v${upd.latestVersionName} (build ${upd.latestVersionCode})",
                        color = MutedText,
                        fontSize = 12.sp
                    )
                    Text(upd.releaseNotes, color = Color(0xFFE2E8F0), fontSize = 13.sp)
                    updateProgress?.let { pct ->
                        LinearProgressIndicator(progress = { pct / 100f }, modifier = Modifier.fillMaxWidth())
                        Text("Downloading APK: $pct%", color = AccentBlue, fontSize = 12.sp)
                    }
                    updateError?.let { err ->
                        Text(err, color = ErrorRed, fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        updateError = null
                        updateProgress = 0
                        scope.launch {
                            val res = OsintEngine.downloadAndInstallApk(context, upd.apkDownloadUrl) { pct ->
                                updateProgress = pct
                            }
                            updateProgress = null
                            res.onFailure { updateError = it.message ?: "Update failed" }
                                .onSuccess { availableUpdate = null }
                        }
                    },
                    enabled = updateProgress == null,
                    colors = ButtonDefaults.buttonColors(containerColor = AccentBlue, contentColor = AppBg)
                ) {
                    Text(if (updateProgress != null) "Downloading..." else "Update", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                if (updateProgress == null) {
                    TextButton(onClick = { availableUpdate = null }) {
                        Text("Later", color = MutedText)
                    }
                }
            }
        )
    }

    if (showClearAllConfirm) {
        AlertDialog(
            onDismissRequest = { showClearAllConfirm = false },
            containerColor = CardBg,
            title = { Text("Clear All History?", color = ErrorRed, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "This will permanently delete all ${savedScans.size} saved OSINT scan report(s) from the local SQLite database. This action cannot be undone.",
                    color = Color(0xFFE2E8F0),
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearAllConfirm = false
                        scope.launch { OsintEngine.clearAllScansFromRoom(context) }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ErrorRed, contentColor = AppBg)
                ) {
                    Text("Wipe All", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearAllConfirm = false }) {
                    Text("Cancel", color = MutedText)
                }
            }
        )
    }

    // Native In-App Profile Dossier Screen
    if (activeDossierPlatform != null && report != null) {
        BackHandler { activeDossierPlatform = null }
        ProfileDossierScreen(
            dossiers = report!!.dossiers,
            initialPlatform = activeDossierPlatform!!,
            networkSignals = report!!.networkSignals,
            correlations = report!!.correlations,
            onBack = { activeDossierPlatform = null },
            onOpenIsolatedWeb = { url -> isolatedWebUrl = url }
        )
        return
    }

    fun triggerUpdateCheck() {
        if (isCheckingUpdate) return
        isCheckingUpdate = true
        updateStatusNote = null
        scope.launch {
            val found = OsintEngine.checkForAppUpdate(context)
            isCheckingUpdate = false
            if (found != null) {
                availableUpdate = found
            } else {
                updateStatusNote = "App is up to date (v${OsintEngine.getCurrentVersionName(context)}, build ${OsintEngine.getCurrentVersionCode(context)})."
            }
        }
    }

    Scaffold(
        containerColor = AppBg,
        topBar = {
            TopAppBar(
                title = {
                    val title = when (currentTab) {
                        MainTab.RECON -> "Social OSINT"
                        MainTab.HISTORY -> "Saved Reports (${savedScans.size})"
                        MainTab.SETTINGS -> "Settings & API Keys"
                    }
                    Text(title, fontWeight = FontWeight.Bold, color = AccentBlue)
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = CardBg),
                actions = {
                    IconButton(onClick = { triggerUpdateCheck() }) {
                        if (isCheckingUpdate) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), color = AccentBlue, strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Default.SystemUpdate, contentDescription = "Check for Updates", tint = AccentBlue)
                        }
                    }
                    if (report != null && currentTab == MainTab.RECON) {
                        IconButton(onClick = {
                            val r = report!!
                            val pdfUri = OsintEngine.exportTextToPdfUri(context, r.targetLabel, OsintEngine.toJsonReport(r))
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "application/pdf"
                                putExtra(Intent.EXTRA_STREAM, pdfUri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(Intent.createChooser(intent, "Save / Share PDF"))
                        }) {
                            Icon(Icons.Default.PictureAsPdf, contentDescription = "Save PDF", tint = AccentBlue)
                        }
                        IconButton(onClick = {
                            val html = OsintEngine.toHtmlSummary(report!!)
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/html"
                                putExtra(Intent.EXTRA_SUBJECT, "OSINT HTML Report")
                                putExtra(Intent.EXTRA_TEXT, html)
                            }
                            context.startActivity(Intent.createChooser(intent, "Share HTML Report"))
                        }) {
                            Icon(Icons.Default.Code, contentDescription = "Share HTML", tint = AccentBlue)
                        }
                        IconButton(onClick = {
                            val json = OsintEngine.toJsonReport(report!!)
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "application/json"
                                putExtra(Intent.EXTRA_SUBJECT, "OSINT JSON Report")
                                putExtra(Intent.EXTRA_TEXT, json)
                            }
                            context.startActivity(Intent.createChooser(intent, "Share JSON Report"))
                        }) {
                            Icon(Icons.Default.Share, contentDescription = "Share JSON", tint = AccentBlue)
                        }
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar(containerColor = CardBg) {
                NavigationBarItem(
                    selected = currentTab == MainTab.RECON,
                    onClick = { currentTab = MainTab.RECON },
                    icon = { Icon(Icons.Default.Search, contentDescription = "Recon") },
                    label = { Text("Recon") },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = AccentBlue,
                        selectedTextColor = AccentBlue,
                        unselectedIconColor = MutedText,
                        unselectedTextColor = MutedText,
                        indicatorColor = SubCardBg
                    )
                )
                NavigationBarItem(
                    selected = currentTab == MainTab.HISTORY,
                    onClick = { currentTab = MainTab.HISTORY },
                    icon = { Icon(Icons.Default.History, contentDescription = "History") },
                    label = { Text("History") },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = AccentBlue,
                        selectedTextColor = AccentBlue,
                        unselectedIconColor = MutedText,
                        unselectedTextColor = MutedText,
                        indicatorColor = SubCardBg
                    )
                )
                NavigationBarItem(
                    selected = currentTab == MainTab.SETTINGS,
                    onClick = {
                        apiKeysSavedBanner = false
                        currentTab = MainTab.SETTINGS
                    },
                    icon = { Icon(Icons.Default.Settings, contentDescription = "Settings") },
                    label = { Text("Settings") },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = AccentBlue,
                        selectedTextColor = AccentBlue,
                        unselectedIconColor = MutedText,
                        unselectedTextColor = MutedText,
                        indicatorColor = SubCardBg
                    )
                )
            }
        }
    ) { padding ->
        when (currentTab) {
            MainTab.RECON -> {
                ReconTabContent(
                    modifier = Modifier.padding(padding),
                    usernameInput = usernameInput,
                    onUsernameChange = { usernameInput = it },
                    domainInput = domainInput,
                    onDomainChange = { domainInput = it },
                    emailInput = emailInput,
                    onEmailChange = { emailInput = it },
                    ipInput = ipInput,
                    onIpChange = { ipInput = it },
                    phoneInput = phoneInput,
                    onPhoneChange = { phoneInput = it },
                    selectedCategory = selectedCategory,
                    onCategoryChange = { selectedCategory = it },
                    usePermutations = usePermutations,
                    onPermutationsChange = { usePermutations = it },
                    showNotFound = showNotFound,
                    onShowNotFoundChange = { showNotFound = it },
                    isRunning = isRunning,
                    updateStatusNote = updateStatusNote,
                    report = report,
                    onRunRecon = {
                        val u = usernameInput.trim()
                        val p = phoneInput.trim()
                        val d = domainInput.trim()
                        val e = emailInput.trim()
                        val ip = ipInput.trim()
                        if (u.isEmpty() && p.isEmpty() && d.isEmpty() && e.isEmpty() && ip.isEmpty()) return@ReconTabContent

                        isRunning = true
                        scope.launch {
                            val matches = if (u.isNotEmpty()) {
                                val handles = if (usePermutations) OsintEngine.generateVariants(u) else listOf(u)
                                OsintEngine.runUsernameRecon(
                                    handles = handles,
                                    selectedCategory = selectedCategory,
                                    extractMeta = true,
                                    scraperApiKey = apiKeys.scraperApiKey
                                )
                            } else emptyList()

                            val (enrichments, dossiers) = if (u.isNotEmpty()) {
                                OsintEngine.fetchPublicEnrichmentsAndDossiers(u, matches, apiKeys)
                            } else emptyList<PublicEnrichmentItem>() to emptyList()

                            val networkSignals = OsintEngine.extractNetworkSignals(matches, enrichments, dossiers)
                            val corrs = OsintEngine.computeCorrelations(matches, enrichments)
                            val domRes = if (d.isNotEmpty()) OsintEngine.runDomainRecon(d) else null
                            val emailRes = if (e.isNotEmpty()) OsintEngine.runEmailRecon(e, apiKeys.hibpApiKey) else null
                            val ipRes = if (ip.isNotEmpty()) OsintEngine.lookupIpLocation(ip) else null
                            val phoneRes = if (p.isNotEmpty()) OsintEngine.analyzePhone(p) else null
                            val dorks = buildList {
                                if (u.isNotEmpty()) addAll(OsintEngine.runGoogleDorks(u, false, apiKeys.googleApiKey, apiKeys.googleCx))
                                if (p.isNotEmpty()) addAll(OsintEngine.runGoogleDorks(p, true, apiKeys.googleApiKey, apiKeys.googleCx))
                            }

                            val label = listOf(u, d, e, ip, p).filter { it.isNotEmpty() }.joinToString(" | ")
                            val newReport = OsintReport(
                                targetLabel = label,
                                usernameMatches = matches,
                                enrichments = enrichments,
                                dossiers = dossiers,
                                networkSignals = networkSignals,
                                correlations = corrs,
                                domainRecon = domRes,
                                emailRecon = emailRes,
                                ipRecon = ipRes,
                                phoneMetadata = phoneRes,
                                googleDorks = dorks
                            )
                            report = newReport
                            OsintEngine.saveScanToRoom(context, newReport)
                            isRunning = false
                        }
                    },
                    onPickImage = { imagePicker.launch("image/*") },
                    onOpenDossier = { platform -> activeDossierPlatform = platform },
                    onOpenIsolatedUrl = { url -> isolatedWebUrl = url }
                )
            }

            MainTab.HISTORY -> {
                HistoryTabContent(
                    modifier = Modifier.padding(padding),
                    savedScans = savedScans,
                    onInspectScan = { scan ->
                        val parsed = OsintEngine.fromJsonReport(scan.reportJson)
                        if (parsed != null) {
                            report = parsed
                            currentTab = MainTab.RECON
                        }
                    },
                    onExportPdf = { scan ->
                        val pdfUri = OsintEngine.exportTextToPdfUri(context, scan.targetLabel, scan.reportJson)
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "application/pdf"
                            putExtra(Intent.EXTRA_STREAM, pdfUri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(Intent.createChooser(intent, "Save / Share PDF"))
                    },
                    onDeleteScan = { scan ->
                        scope.launch { OsintEngine.deleteScanFromRoom(context, scan.id) }
                    },
                    onRequestClearAll = { showClearAllConfirm = true }
                )
            }

            MainTab.SETTINGS -> {
                SettingsTabContent(
                    modifier = Modifier.padding(padding),
                    currentVersionName = OsintEngine.getCurrentVersionName(context),
                    currentVersionCode = OsintEngine.getCurrentVersionCode(context),
                    isCheckingUpdate = isCheckingUpdate,
                    updateStatusNote = updateStatusNote,
                    apiKeys = apiKeys,
                    savedBanner = apiKeysSavedBanner,
                    onCheckUpdates = { triggerUpdateCheck() },
                    onSaveKeys = { updated ->
                        OsintEngine.saveApiKeys(context, updated)
                        apiKeys = updated
                        apiKeysSavedBanner = true
                    }
                )
            }
        }
    }
}

@Composable
private fun ReconTabContent(
    modifier: Modifier = Modifier,
    usernameInput: String,
    onUsernameChange: (String) -> Unit,
    domainInput: String,
    onDomainChange: (String) -> Unit,
    emailInput: String,
    onEmailChange: (String) -> Unit,
    ipInput: String,
    onIpChange: (String) -> Unit,
    phoneInput: String,
    onPhoneChange: (String) -> Unit,
    selectedCategory: String,
    onCategoryChange: (String) -> Unit,
    usePermutations: Boolean,
    onPermutationsChange: (Boolean) -> Unit,
    showNotFound: Boolean,
    onShowNotFoundChange: (Boolean) -> Unit,
    isRunning: Boolean,
    updateStatusNote: String?,
    report: OsintReport?,
    onRunRecon: () -> Unit,
    onPickImage: () -> Unit,
    onOpenDossier: (String) -> Unit,
    onOpenIsolatedUrl: (String) -> Unit
) {
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(AppBg)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        updateStatusNote?.let { note ->
            item {
                InfoCard {
                    Text(note, color = FoundGreen, fontSize = 13.sp)
                }
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = CardBg),
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OsintField(usernameInput, onUsernameChange, "Username / Handle", "e.g. octocat")
                    OsintField(domainInput, onDomainChange, "Domain (DNS / RDAP / crt.sh)", "e.g. example.com")
                    OsintField(emailInput, onEmailChange, "Email (Gravatar / MX)", "e.g. user@example.com")
                    OsintField(ipInput, onIpChange, "IPv4 Address (Geo / ASN)", "e.g. 8.8.8.8")
                    OsintField(phoneInput, onPhoneChange, "Phone Number (E.164)", "e.g. +919876543210")

                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OsintEngine.categories.forEach { cat ->
                            FilterChip(
                                selected = selectedCategory == cat,
                                onClick = { onCategoryChange(cat) },
                                label = { Text(cat, fontSize = 12.sp) }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Check handle permutations", color = Color(0xFFE2E8F0), fontSize = 14.sp)
                        Switch(checked = usePermutations, onCheckedChange = onPermutationsChange)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Show failed / not-found checks", color = Color(0xFFE2E8F0), fontSize = 14.sp)
                        Switch(checked = showNotFound, onCheckedChange = onShowNotFoundChange)
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onRunRecon,
                            enabled = !isRunning && listOf(usernameInput, phoneInput, domainInput, emailInput, ipInput).any { it.isNotBlank() },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = AccentBlue, contentColor = AppBg)
                        ) {
                            if (isRunning) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), color = AppBg, strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                                Text("Scanning...", fontWeight = FontWeight.Bold)
                            } else {
                                Icon(Icons.Default.Search, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Run Recon", fontWeight = FontWeight.Bold)
                            }
                        }

                        OutlinedButton(onClick = onPickImage) {
                            Icon(Icons.Default.Image, contentDescription = "Analyze Photo", tint = AccentBlue)
                            Spacer(Modifier.width(4.dp))
                            Text("Photo AI", color = AccentBlue)
                        }
                    }
                }
            }
        }

        // Rich Profile Dossier quick launcher
        report?.dossiers?.takeIf { it.isNotEmpty() }?.let { dossiers ->
            item {
                SectionHeader("Profile Dossiers (${dossiers.size})")
                Card(
                    colors = CardDefaults.cardColors(containerColor = CardBg),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "Tap any profile below to inspect full Overview, Posts & Activity, Highlights & Network Signals inside the app.",
                            color = MutedText,
                            fontSize = 12.sp
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            dossiers.forEach { d ->
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = SubCardBg),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .width(170.dp)
                                        .clickable { onOpenDossier(d.platform) }
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            NetworkBitmapImage(
                                                url = d.avatarUrl,
                                                contentDescription = d.displayName,
                                                modifier = Modifier.size(34.dp).clip(CircleShape).background(CardBg)
                                            ) {
                                                Icon(Icons.Default.Person, contentDescription = null, tint = AccentBlue, modifier = Modifier.size(28.dp))
                                            }
                                            Column(modifier = Modifier.weight(1f)) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Text(d.platform, color = AccentBlue, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1)
                                                    if (d.isVerified) {
                                                        Spacer(Modifier.width(3.dp))
                                                        Icon(Icons.Default.Verified, contentDescription = null, tint = AccentBlue, modifier = Modifier.size(12.dp))
                                                    }
                                                }
                                                Text(
                                                    d.displayName.ifBlank { d.handle },
                                                    color = Color(0xFFE2E8F0),
                                                    fontSize = 11.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        val stats = buildString {
                                            if (d.followersCount.isNotBlank()) append("${d.followersCount} flw")
                                            if (d.posts.isNotEmpty()) {
                                                if (isNotEmpty()) append(" • ")
                                                append("${d.posts.size} posts")
                                            }
                                        }
                                        if (stats.isNotEmpty()) {
                                            Text(stats, color = FoundGreen, fontSize = 11.sp, maxLines = 1)
                                        }
                                    }
                                }
                            }
                        }
                        Button(
                            onClick = { onOpenDossier(dossiers.first().platform) },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = AccentBlue, contentColor = AppBg)
                        ) {
                            Icon(Icons.Default.Badge, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Open Native Profile Dossier", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        report?.imageAnalysis?.let { img ->
            item {
                SectionHeader("Photo Intelligence (${img.fileName})")
                InfoCard {
                    if (img.error != null) {
                        Text(img.error, color = ErrorRed)
                    } else {
                        if (img.detectedLabels.isNotEmpty()) {
                            KeyValueRow("What's in Image", img.detectedLabels.joinToString(", "))
                        } else {
                            KeyValueRow("What's in Image", "No objects/scenes detected")
                        }
                        img.gpsLocation?.let { KeyValueRow("Possible Location (GPS)", it) }
                        if (img.exifTags.isNotEmpty()) {
                            img.exifTags.forEach { (k, v) -> KeyValueRow("EXIF $k", v) }
                        } else {
                            Text("No EXIF metadata embedded.", color = MutedText, fontSize = 12.sp)
                        }
                        if (img.ipLocations.isNotEmpty()) {
                            Spacer(Modifier.height(4.dp))
                            Text("IPs Found in Image:", color = FoundGreen, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            img.ipLocations.forEach { ipGeo ->
                                if (ipGeo.error != null) {
                                    Text("${ipGeo.ip}: ${ipGeo.error}", color = ErrorRed, fontSize = 12.sp)
                                } else if (ipGeo.isPrivate) {
                                    Text("${ipGeo.ip}: Private / Local Network IP", color = MutedText, fontSize = 12.sp)
                                } else {
                                    val loc = listOfNotNull(ipGeo.city, ipGeo.region, ipGeo.country).joinToString(", ")
                                    Text("${ipGeo.ip} -> $loc (${ipGeo.isp ?: ipGeo.org ?: "Unknown ISP"})", color = FoundGreen, fontSize = 12.sp)
                                }
                            }
                        }
                        if (img.extractedText.isNotEmpty()) {
                            Spacer(Modifier.height(4.dp))
                            Text("OCR Text: ${img.extractedText}", color = MutedText, fontSize = 11.sp)
                        }
                    }
                }
            }
        }

        report?.ipRecon?.let { ip ->
            item {
                SectionHeader("IP Geolocation (${ip.ip})")
                InfoCard {
                    if (ip.error != null) Text(ip.error, color = ErrorRed)
                    else if (ip.isPrivate) KeyValueRow("Type", "Private / Local Network IP")
                    else {
                        KeyValueRow("Location", listOfNotNull(ip.city, ip.region, ip.country).joinToString(", "))
                        ip.isp?.let { KeyValueRow("ISP", it) }
                        ip.org?.let { KeyValueRow("Org", it) }
                        ip.asn?.let { KeyValueRow("ASN", "AS$it") }
                        ip.latLon?.let { KeyValueRow("Coordinates", it) }
                    }
                }
            }
        }

        report?.correlations?.takeIf { it.isNotEmpty() }?.let { corrs ->
            item {
                SectionHeader("Cross-Link Correlations")
                InfoCard {
                    corrs.forEach { c ->
                        Text("[${c.confidence}] ${c.detail}", color = FoundGreen, fontSize = 13.sp)
                    }
                }
            }
        }

        report?.networkSignals?.let { sig ->
            if (sig.topMentionedHandles.isNotEmpty() || sig.extractedEmails.isNotEmpty() || sig.extractedDomains.isNotEmpty()) {
                item {
                    SectionHeader("Network Signals")
                    InfoCard {
                        if (sig.topMentionedHandles.isNotEmpty()) {
                            KeyValueRow("Top Mentions", sig.topMentionedHandles.joinToString(", ") { "${it.handle} (${it.count})" })
                        }
                        if (sig.extractedEmails.isNotEmpty()) {
                            KeyValueRow("Emails", sig.extractedEmails.joinToString(", "))
                        }
                        if (sig.extractedDomains.isNotEmpty()) {
                            KeyValueRow("Domains", sig.extractedDomains.joinToString(", "))
                        }
                    }
                }
            }
        }

        report?.phoneMetadata?.let { ph ->
            item {
                SectionHeader("Phone Number Metadata")
                InfoCard {
                    if (ph.error != null) Text(ph.error, color = ErrorRed)
                    else {
                        KeyValueRow("E.164", ph.e164.orEmpty())
                        KeyValueRow("International", ph.international.orEmpty())
                        KeyValueRow("Country", "${ph.country} (${ph.regionCode})")
                        KeyValueRow("Line Type", ph.lineType.orEmpty())
                    }
                }
            }
        }

        report?.emailRecon?.let { em ->
            item {
                SectionHeader("Email Public Recon")
                InfoCard {
                    if (em.error != null) Text(em.error, color = ErrorRed)
                    else {
                        KeyValueRow("Email", em.email.orEmpty())
                        KeyValueRow("Mail Provider", em.mailProvider.orEmpty())
                        em.gravatarName?.let { KeyValueRow("Gravatar Name", it) }
                        em.gravatarLocation?.let { KeyValueRow("Location", it) }
                        em.gravatarBio?.let { KeyValueRow("Bio", it) }
                        em.gravatarUrl?.let { KeyValueRow("Gravatar URL", it) }
                        em.hibpBreaches?.let { breaches ->
                            KeyValueRow("HIBP Breaches", breaches.joinToString(", ").ifEmpty { "None" })
                        }
                    }
                }
            }
        }

        report?.googleDorks?.takeIf { it.isNotEmpty() }?.let { dorks ->
            item {
                SectionHeader("Google Custom Search Dorks (${dorks.size})")
                InfoCard {
                    dorks.forEach { d ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenIsolatedUrl(d.link) }
                                .padding(vertical = 4.dp)
                        ) {
                            Text("[${d.category}] ${d.title}", color = AccentBlue, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            Text(d.snippet, color = MutedText, fontSize = 11.sp)
                        }
                    }
                }
            }
        }

        report?.domainRecon?.let { dom ->
            item {
                SectionHeader("Domain Recon (${dom.domain})")
                InfoCard {
                    KeyValueRow("DNS A", dom.dnsA.joinToString(", ").ifEmpty { "None" })
                    KeyValueRow("DNS MX", dom.dnsMx.joinToString(", ").ifEmpty { "None" })
                    dom.rdapSummary.forEach { (k, v) -> KeyValueRow("RDAP $k", v) }
                    if (dom.subdomains.isNotEmpty()) {
                        Text("Subdomains (crt.sh): ${dom.subdomains.joinToString(", ")}", color = MutedText, fontSize = 12.sp)
                    }
                }
            }
        }

        report?.enrichments?.forEach { en ->
            item {
                SectionHeader("${en.source} Public API")
                InfoCard {
                    en.fields.forEach { (k, v) -> KeyValueRow(k, v) }
                }
            }
        }

        val allMatches = report?.usernameMatches.orEmpty()
        val verifiedMatches = allMatches.filter { it.isFound }
        val unverifiedMatches = allMatches.filter { it.isUnverified }
        val failedMatches = if (showNotFound) allMatches.filter { !it.isFound && !it.isUnverified } else emptyList()

        if (verifiedMatches.isNotEmpty()) {
            item { SectionHeader("Verified Matches (${verifiedMatches.size})") }
            items(verifiedMatches) { item ->
                MatchResultCard(item) { onOpenDossier(item.platform) }
            }
        }

        if (unverifiedMatches.isNotEmpty()) {
            item { SectionHeader("Needs Manual Review - Login-Walled (${unverifiedMatches.size})") }
            items(unverifiedMatches) { item ->
                MatchResultCard(item) { onOpenDossier(item.platform) }
            }
        }

        if (failedMatches.isNotEmpty()) {
            item { SectionHeader("Not Found / Soft-404 (${failedMatches.size})") }
            items(failedMatches) { item ->
                MatchResultCard(item) { /* Not found; no dossier */ }
            }
        }
    }
}

@Composable
private fun HistoryTabContent(
    modifier: Modifier = Modifier,
    savedScans: List<SavedScanEntity>,
    onInspectScan: (SavedScanEntity) -> Unit,
    onExportPdf: (SavedScanEntity) -> Unit,
    onDeleteScan: (SavedScanEntity) -> Unit,
    onRequestClearAll: () -> Unit
) {
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(AppBg)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Local Case History (SQLite / Room)", color = AccentBlue, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text("All completed scans are saved locally for offline inspection.", color = MutedText, fontSize = 12.sp)
                }
                if (savedScans.isNotEmpty()) {
                    OutlinedButton(onClick = onRequestClearAll) {
                        Icon(Icons.Default.DeleteForever, contentDescription = null, tint = ErrorRed, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Clear All", color = ErrorRed, fontSize = 12.sp)
                    }
                }
            }
        }

        if (savedScans.isEmpty()) {
            item {
                InfoCard {
                    Text(
                        "No saved reports yet. Run a recon scan on the Recon tab and your full profile dossier will be stored here automatically.",
                        color = MutedText,
                        fontSize = 13.sp
                    )
                }
            }
        } else {
            items(savedScans, key = { it.id }) { scan ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = CardBg),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onInspectScan(scan) }
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(scan.targetLabel, color = Color(0xFFE2E8F0), fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Text("${scan.savedAtDisplay} • ${scan.summary}", color = FoundGreen, fontSize = 12.sp)
                            Text("Tap to open full offline dossier", color = AccentBlue, fontSize = 11.sp)
                        }
                        IconButton(onClick = { onExportPdf(scan) }) {
                            Icon(Icons.Default.PictureAsPdf, contentDescription = "Export PDF", tint = AccentBlue)
                        }
                        IconButton(onClick = { onDeleteScan(scan) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete Report", tint = ErrorRed)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsTabContent(
    modifier: Modifier = Modifier,
    currentVersionName: String,
    currentVersionCode: Long,
    isCheckingUpdate: Boolean,
    updateStatusNote: String?,
    apiKeys: ApiKeysConfig,
    savedBanner: Boolean,
    onCheckUpdates: () -> Unit,
    onSaveKeys: (ApiKeysConfig) -> Unit
) {
    var ghTok by remember(apiKeys) { mutableStateOf(apiKeys.githubToken) }
    var rdId by remember(apiKeys) { mutableStateOf(apiKeys.redditClientId) }
    var rdSec by remember(apiKeys) { mutableStateOf(apiKeys.redditClientSecret) }
    var igTok by remember(apiKeys) { mutableStateOf(apiKeys.igAccessToken) }
    var igBiz by remember(apiKeys) { mutableStateOf(apiKeys.igBusinessId) }
    var apify by remember(apiKeys) { mutableStateOf(apiKeys.apifyApiToken) }
    var scraper by remember(apiKeys) { mutableStateOf(apiKeys.scraperApiKey) }
    var gKey by remember(apiKeys) { mutableStateOf(apiKeys.googleApiKey) }
    var gCx by remember(apiKeys) { mutableStateOf(apiKeys.googleCx) }
    var hibp by remember(apiKeys) { mutableStateOf(apiKeys.hibpApiKey) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(AppBg)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeader("App Updates (GitHub Releases)")
            InfoCard {
                Text("Installed Version: v$currentVersionName (Build $currentVersionCode)", color = Color(0xFFE2E8F0), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Text("Auto-checks GitHub Releases on launch and installs signed APKs in-app.", color = MutedText, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                Button(
                    onClick = onCheckUpdates,
                    enabled = !isCheckingUpdate,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = AccentBlue, contentColor = AppBg)
                ) {
                    Icon(Icons.Default.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (isCheckingUpdate) "Checking..." else "Check for Updates", fontWeight = FontWeight.Bold)
                }
                updateStatusNote?.let { note ->
                    Spacer(Modifier.height(4.dp))
                    Text(note, color = FoundGreen, fontSize = 12.sp)
                }
            }
        }

        item {
            SectionHeader("API Keys (EncryptedSharedPreferences)")
            InfoCard {
                Text(
                    "Stored locally with AES-256 encryption. Optional user-provided keys enable reliable public profile & post extraction without login cookies (sessionid) or personal account blocks.",
                    color = MutedText,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OsintField(ghTok, { ghTok = it }, "GitHub Personal Token", "ghp_...", isSecret = true)
                    OsintField(rdId, { rdId = it }, "Reddit OAuth Client ID", "Optional (higher rate limits)")
                    OsintField(rdSec, { rdSec = it }, "Reddit OAuth Client Secret", "Optional", isSecret = true)
                    OsintField(igTok, { igTok = it }, "Meta / IG Graph Token", "Business Discovery API", isSecret = true)
                    OsintField(igBiz, { igBiz = it }, "IG Business Account ID", "Numeric ID")
                    OsintField(apify, { apify = it }, "Apify API Token", "Instagram / X public connectors", isSecret = true)
                    OsintField(scraper, { scraper = it }, "ScraperAPI Key", "Public page proxy fallback", isSecret = true)
                    OsintField(gKey, { gKey = it }, "Google API Key (Dorks & YouTube)", "AIza...", isSecret = true)
                    OsintField(gCx, { gCx = it }, "Google Custom Search CX", "Search Engine ID")
                    OsintField(hibp, { hibp = it }, "HIBP API Key", "Have I Been Pwned v3", isSecret = true)
                }
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        onSaveKeys(
                            ApiKeysConfig(
                                githubToken = ghTok,
                                googleApiKey = gKey,
                                googleCx = gCx,
                                hibpApiKey = hibp,
                                igAccessToken = igTok,
                                igBusinessId = igBiz,
                                apifyApiToken = apify,
                                scraperApiKey = scraper,
                                redditClientId = rdId,
                                redditClientSecret = rdSec
                            )
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = AccentBlue, contentColor = AppBg)
                ) {
                    Icon(Icons.Default.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Save Encrypted Keys", fontWeight = FontWeight.Bold)
                }
                if (savedBanner) {
                    Spacer(Modifier.height(4.dp))
                    Text("API keys saved securely on device.", color = FoundGreen, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun MatchResultCard(item: UsernameMatch, onClick: () -> Unit) {
    val badgeColor = when {
        item.isFound -> FoundGreen
        item.isUnverified -> Color(0xFFFACC15)
        else -> MutedText
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = CardBg),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth().clickable { onClick() }
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "${item.platform} • ${item.category} (${item.handle})",
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFE2E8F0)
                )
                Text(
                    "${item.status} [${item.confidence}]",
                    color = badgeColor,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp
                )
            }
            Text(item.finalUrl, color = AccentBlue, fontSize = 12.sp)
            item.reason?.let { Text(it, color = MutedText, fontSize = 11.sp) }
            item.metadata["public_followers"]?.let { flw ->
                Text(
                    "Followers: $flw | Following: ${item.metadata["public_following"] ?: "?"} | Posts: ${item.metadata["public_posts"] ?: "?"}",
                    color = FoundGreen,
                    fontSize = 12.sp
                )
            }
            item.metadata["bio"]?.let { Text(it, color = MutedText, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            if (item.isFound || item.isUnverified) {
                Text("Tap to open in-app Profile Dossier", color = AccentBlue, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun OsintField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    placeholder: String,
    isSecret: Boolean = false
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        placeholder = { Text(placeholder) },
        singleLine = true,
        visualTransformation = if (isSecret) PasswordVisualTransformation() else VisualTransformation.None,
        modifier = Modifier.fillMaxWidth(),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = AccentBlue,
            unfocusedBorderColor = Color(0xFF334155)
        )
    )
}

@Composable
private fun InfoCard(content: @Composable () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = CardBg), shape = RoundedCornerShape(12.dp)) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            content()
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(text = title, color = AccentBlue, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.padding(top = 4.dp))
}

@Composable
private fun KeyValueRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = MutedText, fontSize = 13.sp)
        Spacer(Modifier.width(12.dp))
        Text(value, color = Color(0xFFE2E8F0), fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}
