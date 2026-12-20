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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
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
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Job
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
    var checkRegisteredAccounts by remember { mutableStateOf(false) }
    var skipPasswordRecovery by remember { mutableStateOf(false) }
    var showAccountNoticeDialog by remember { mutableStateOf(false) }
    var accountProgress by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var accountFilter by remember { mutableStateOf("Found") }
    var activeScanJob by remember { mutableStateOf<Job?>(null) }
    var ipInput by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("All") }
    var usePermutations by remember { mutableStateOf(false) }
    var showNotFound by remember { mutableStateOf(false) }
    var isRunning by remember { mutableStateOf(false) }
    var report by remember { mutableStateOf<OsintReport?>(null) }

    var isolatedWebUrl by remember { mutableStateOf<String?>(null) }
    var previewMatch by remember { mutableStateOf<UsernameMatch?>(null) }
    var lockFingerprintTarget by remember { mutableStateOf<TargetFingerprints?>(null) }
    var showClearAllConfirm by remember { mutableStateOf(false) }
    var apiKeys by remember { mutableStateOf(OsintEngine.loadApiKeys(context)) }
    var apiKeysSavedBanner by remember { mutableStateOf(false) }

    var availableUpdate by remember { mutableStateOf<AppUpdateInfo?>(null) }
    var updateProgress by remember { mutableStateOf<Int?>(null) }
    var updateError by remember { mutableStateOf<String?>(null) }
    var updateStatusNote by remember { mutableStateOf<String?>(null) }
    var isCheckingUpdate by remember { mutableStateOf(false) }
    var consentAccepted by remember { mutableStateOf(OsintEngine.hasAcceptedConsent(context)) }

    LaunchedEffect(Unit) {
        OsintEngine.migrateLegacyVaultIfNeeded(context)
        availableUpdate = OsintEngine.checkForAppUpdate(context)
    }

    if (!consentAccepted) {
        AuthorisedUseConsentScreen(
            onAccept = {
                OsintEngine.acceptConsent(context)
                consentAccepted = true
            },
            onDecline = {
                (context as? android.app.Activity)?.finish()
            }
        )
        return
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

    if (showAccountNoticeDialog) {
        AlertDialog(
            onDismissRequest = { showAccountNoticeDialog = false },
            containerColor = CardBg,
            title = { Text("Authorisation Notice", color = AccentBlue) },
            text = {
                Text(
                    "Account checks contact each site's sign-up/login/password-reset endpoints. Use only on email addresses you own or are explicitly authorised to test.",
                    color = Color(0xFFE2E8F0),
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        OsintEngine.setAcceptedAccountCheckNotice(context)
                        checkRegisteredAccounts = true
                        showAccountNoticeDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AccentBlue, contentColor = AppBg)
                ) {
                    Text("I Understand", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAccountNoticeDialog = false }) {
                    Text("Cancel", color = MutedText)
                }
            }
        )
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

    if (previewMatch != null) {
        val m = previewMatch!!
        val dName = m.metadata["display_name"] ?: m.metadata["ld_name"] ?: m.handle
        val bioTxt = m.metadata["bio"] ?: m.metadata["ld_description"] ?: ""
        AlertDialog(
            onDismissRequest = { previewMatch = null },
            containerColor = CardBg,
            title = { Text("${m.platform} (@${m.handle})", color = AccentBlue, fontWeight = FontWeight.Bold, fontSize = 16.sp) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(dName, color = Color(0xFFE2E8F0), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text(m.finalUrl, color = AccentBlue, fontSize = 12.sp)
                    if (bioTxt.isNotBlank()) {
                        Text(bioTxt, color = MutedText, fontSize = 12.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
                    }
                    if (m.status == "FOUND") {
                        OutlinedButton(
                            onClick = {
                                previewMatch = null
                                activeDossierPlatform = m.platform
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Badge, contentDescription = null, tint = AccentBlue, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Open Native Profile Dossier", color = AccentBlue, fontSize = 12.sp)
                        }
                    }
                    Button(
                        onClick = {
                            previewMatch = null
                            lockFingerprintTarget = OsintEngine.extractTargetFingerprints(m)
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = FoundGreen, contentColor = AppBg)
                    ) {
                        Icon(Icons.Default.GpsFixed, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Lock & Trace Target", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = {
                            previewMatch = null
                            isolatedWebUrl = m.finalUrl
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Open in Private Tab", color = AccentBlue, fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { previewMatch = null }) {
                    Text("Close", color = MutedText)
                }
            }
        )
    }

    if (lockFingerprintTarget != null) {
        val fp = lockFingerprintTarget!!
        var useDisplayName by remember(fp) { mutableStateOf(fp.displayName.isNotBlank()) }
        var useBioSnippet by remember(fp) { mutableStateOf(fp.bioSnippet.isNotBlank()) }
        var useAvatarHash by remember(fp) { mutableStateOf(fp.avatarAHash.isNotBlank()) }
        var selectedLinks by remember(fp) { mutableStateOf(fp.links.toSet()) }
        var selectedEmails by remember(fp) { mutableStateOf(fp.emails.toSet()) }
        var selectedHandles by remember(fp) { mutableStateOf(fp.mentionedHandles.toSet()) }

        AlertDialog(
            onDismissRequest = { lockFingerprintTarget = null },
            containerColor = CardBg,
            title = {
                Text(
                    "Lock & Trace: ${fp.anchorPlatform} (@${fp.anchorHandle})",
                    color = FoundGreen,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "Toggle fingerprints to include in the pivot scan:",
                        color = MutedText,
                        fontSize = 12.sp
                    )
                    if (fp.displayName.isNotBlank()) {
                        FilterChip(
                            selected = useDisplayName,
                            onClick = { useDisplayName = !useDisplayName },
                            label = { Text("Name: ${fp.displayName}", fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        )
                    }
                    if (fp.bioSnippet.isNotBlank()) {
                        FilterChip(
                            selected = useBioSnippet,
                            onClick = { useBioSnippet = !useBioSnippet },
                            label = { Text("Bio: ${fp.bioSnippet.take(40)}...", fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        )
                    }
                    if (fp.avatarAHash.isNotBlank()) {
                        FilterChip(
                            selected = useAvatarHash,
                            onClick = { useAvatarHash = !useAvatarHash },
                            label = { Text("Avatar aHash: ${fp.avatarAHash}", fontSize = 11.sp) }
                        )
                    }
                    fp.links.forEach { link ->
                        FilterChip(
                            selected = link in selectedLinks,
                            onClick = {
                                selectedLinks = if (link in selectedLinks) selectedLinks - link else selectedLinks + link
                            },
                            label = { Text("Link: $link", fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        )
                    }
                    fp.emails.forEach { em ->
                        FilterChip(
                            selected = em in selectedEmails,
                            onClick = {
                                selectedEmails = if (em in selectedEmails) selectedEmails - em else selectedEmails + em
                            },
                            label = { Text("Email: $em", fontSize = 11.sp) }
                        )
                    }
                    fp.mentionedHandles.forEach { h ->
                        FilterChip(
                            selected = h in selectedHandles,
                            onClick = {
                                selectedHandles = if (h in selectedHandles) selectedHandles - h else selectedHandles + h
                            },
                            label = { Text("Mention: @$h", fontSize = 11.sp) }
                        )
                    }
                    if (fp.displayName.isBlank() && fp.bioSnippet.isBlank() && fp.avatarAHash.isBlank() &&
                        fp.links.isEmpty() && fp.emails.isEmpty() && fp.mentionedHandles.isEmpty()
                    ) {
                        Text("No extra metadata fingerprints extracted; pivot will still score handle matches and run handle dorks if configured.", color = MutedText, fontSize = 11.sp)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val filteredFp = fp.copy(
                            displayName = if (useDisplayName) fp.displayName else "",
                            bioSnippet = if (useBioSnippet) fp.bioSnippet else "",
                            avatarAHash = if (useAvatarHash) fp.avatarAHash else "",
                            links = fp.links.filter { it in selectedLinks },
                            emails = fp.emails.filter { it in selectedEmails },
                            mentionedHandles = fp.mentionedHandles.filter { it in selectedHandles }
                        )
                        lockFingerprintTarget = null
                        val current = report ?: return@Button
                        isRunning = true
                        scope.launch {
                            val pivotRes = OsintEngine.pivotOnFingerprints(
                                context = context,
                                fingerprints = filteredFp,
                                allCandidates = current.usernameMatches,
                                selectedCategory = selectedCategory,
                                keys = apiKeys
                            )
                            val nextTimeline = current.timeline + ScanTimelineEvent(
                                OsintEngine.utcTimestampNow(),
                                "target_lock_pivot",
                                "Locked ${filteredFp.anchorPlatform} (@${filteredFp.anchorHandle}); scored ${pivotRes.scoredMatches.size} match(es)"
                            )
                            val updated = current.copy(targetPivot = pivotRes, timeline = nextTimeline)
                            report = updated
                            OsintEngine.saveScanToRoom(context, updated)
                            isRunning = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = FoundGreen, contentColor = AppBg)
                ) {
                    Text("Run Target Pivot", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { lockFingerprintTarget = null }) {
                    Text("Cancel", color = MutedText)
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
                            val pdfUri = OsintEngine.exportTextToPdfUri(context, r.targetLabel, OsintEngine.toReadablePdfReport(r))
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
                    checkRegisteredAccounts = checkRegisteredAccounts,
                    onCheckRegisteredAccountsChange = { want ->
                        if (want && !OsintEngine.hasAcceptedAccountCheckNotice(context)) {
                            showAccountNoticeDialog = true
                        } else {
                            checkRegisteredAccounts = want
                        }
                    },
                    skipPasswordRecovery = skipPasswordRecovery,
                    onSkipPasswordRecoveryChange = { skipPasswordRecovery = it },
                    accountProgress = accountProgress,
                    onCancelAccountScan = { activeScanJob?.cancel() },
                    accountFilter = accountFilter,
                    onAccountFilterChange = { accountFilter = it },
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
                        accountProgress = null
                        activeScanJob = scope.launch {
                            try {
                            val seedPairs = if (u.isNotEmpty() || e.isNotEmpty()) {
                                OsintEngine.generateCandidateSeeds(
                                    usernames = if (u.isNotEmpty()) listOf(u) else emptyList(),
                                    emails = if (e.isNotEmpty()) listOf(e) else emptyList(),
                                    includeVariants = usePermutations,
                                    primarySource = "seed"
                                )
                            } else emptyList()

                            val rawMatches = if (seedPairs.isNotEmpty()) {
                                OsintEngine.runUsernameRecon(
                                    handles = seedPairs.map { it.first },
                                    selectedCategory = selectedCategory,
                                    extractMeta = true,
                                    keys = apiKeys,
                                    context = context,
                                    seedSources = seedPairs.associate { (h, src) -> h.lowercase() to src },
                                    depth = 0
                                )
                            } else emptyList()

                            val primaryHandle = u.ifEmpty { seedPairs.firstOrNull()?.first.orEmpty() }
                            val (enrichments, dossiers) = if (primaryHandle.isNotEmpty()) {
                                OsintEngine.fetchPublicEnrichmentsAndDossiers(primaryHandle, rawMatches, apiKeys)
                            } else emptyList<PublicEnrichmentItem>() to emptyList()

                            val matches = OsintEngine.scoreFindingsWithEvidence(rawMatches, enrichments)

                            val networkSignals = OsintEngine.extractNetworkSignals(matches, enrichments, dossiers)
                            val corrs = OsintEngine.computeCorrelations(matches, enrichments)
                            val domRes = if (d.isNotEmpty()) OsintEngine.runDomainRecon(d) else null
                            val emailRes = if (e.isNotEmpty()) OsintEngine.runEmailRecon(e, apiKeys.hibpApiKey, apiKeys.githubToken) else null
                            val accountChecks = if (e.isNotEmpty() && checkRegisteredAccounts && emailRes?.error == null) {
                                HoleheEngine.runAccountChecks(
                                    email = e,
                                    noPasswordRecovery = skipPasswordRecovery
                                ) { done, total ->
                                    accountProgress = done to total
                                }
                            } else emptyList()
                            val ipRes = if (ip.isNotEmpty()) OsintEngine.lookupIpLocation(ip) else null
                            val phoneRes = if (p.isNotEmpty()) OsintEngine.analyzePhone(p) else null
                            val dorks = buildList {
                                if (u.isNotEmpty()) addAll(OsintEngine.runGoogleDorks(u, false, apiKeys.googleApiKey, apiKeys.googleCx))
                                if (p.isNotEmpty()) addAll(OsintEngine.runGoogleDorks(p, true, apiKeys.googleApiKey, apiKeys.googleCx))
                            }

                            val label = listOf(u, d, e, ip, p).filter { it.isNotEmpty() }.joinToString(" | ")
                            val nowTs = OsintEngine.utcTimestampNow()
                            val timeline = buildList {
                                add(ScanTimelineEvent(nowTs, "scan_start", "Started public OSINT recon for $label"))
                                if (seedPairs.isNotEmpty()) add(ScanTimelineEvent(nowTs, "depth_0_scan", "Checked ${seedPairs.size} seed(s) — ${matches.count { it.status == "FOUND" }} FOUND, ${matches.count { it.status == "INCONCLUSIVE" }} manual review"))
                                if (domRes != null) add(ScanTimelineEvent(nowTs, "domain_recon", "DNS/RDAP/crt.sh recon for $d"))
                                if (emailRes != null) add(ScanTimelineEvent(nowTs, "email_recon", "Email recon for $e"))
                                if (phoneRes != null) add(ScanTimelineEvent(nowTs, "phone_recon", "Phone metadata for $p"))
                                if (ipRes != null) add(ScanTimelineEvent(nowTs, "ip_recon", "IP recon for $ip"))
                                add(ScanTimelineEvent(OsintEngine.utcTimestampNow(), "scan_complete", "Initial scan completed"))
                            }
                            val scopeMap = mapOf(
                                "username" to u,
                                "email" to e,
                                "domain" to d,
                                "phone" to p,
                                "ip" to ip,
                                "category" to selectedCategory,
                                "max_pivot_depth" to OsintEngine.MAX_PIVOT_DEPTH.toString()
                            )
                            val targetState = OsintEngine.buildTargetState(
                                matches = matches,
                                decisions = emptyMap(),
                                seedUsername = u,
                                seedEmail = e,
                                seedDomain = d,
                                seedPhone = p
                            )
                            val baseReport = OsintReport(
                                targetLabel = label,
                                generatedAtUtc = nowTs,
                                disclaimer = OsintEngine.DISCLAIMER_TEXT,
                                scanScope = scopeMap,
                                usernameMatches = matches,
                                candidateDecisions = emptyMap(),
                                targetState = targetState,
                                timeline = timeline,
                                enrichments = enrichments,
                                dossiers = dossiers,
                                networkSignals = networkSignals,
                                correlations = corrs,
                                domainRecon = domRes,
                                emailRecon = emailRes,
                                accountChecks = accountChecks,
                                ipRecon = ipRes,
                                phoneMetadata = phoneRes,
                                googleDorks = dorks
                            )
                            val newReport = baseReport.copy(entityGraph = OsintEngine.buildEntityGraph(baseReport))
                            report = newReport
                            OsintEngine.saveScanToRoom(context, newReport)
                            } finally {
                                isRunning = false
                                accountProgress = null
                                activeScanJob = null
                            }
                        }
                    },
                    onPickImage = { imagePicker.launch("image/*") },
                    onOpenDossier = { platform -> activeDossierPlatform = platform },
                    onOpenIsolatedUrl = { url -> isolatedWebUrl = url },
                    onPreviewMatch = { m -> previewMatch = m },
                    onLockTarget = { m -> lockFingerprintTarget = OsintEngine.extractTargetFingerprints(m) },
                    onCandidateDecision = { match, decision ->
                        val current = report ?: return@ReconTabContent
                        val updatedDecisions = current.candidateDecisions.toMutableMap()
                        updatedDecisions[OsintEngine.candidateKey(match)] = decision
                        val updatedTarget = OsintEngine.buildTargetState(
                            matches = current.usernameMatches,
                            decisions = updatedDecisions,
                            seedUsername = usernameInput.trim(),
                            seedEmail = emailInput.trim(),
                            seedDomain = domainInput.trim(),
                            seedPhone = phoneInput.trim()
                        )
                        val nextTimeline = current.timeline + ScanTimelineEvent(
                            OsintEngine.utcTimestampNow(),
                            "candidate_decision",
                            "${match.platform} (@${match.handle}) marked ${decision.name}"
                        )
                        val provisional = current.copy(
                            candidateDecisions = updatedDecisions,
                            targetState = updatedTarget,
                            timeline = nextTimeline
                        )
                        val updated = provisional.copy(entityGraph = OsintEngine.buildEntityGraph(provisional))
                        report = updated
                        scope.launch { OsintEngine.saveScanToRoom(context, updated) }
                    },
                    onConfirmAllCandidates = {
                        val current = report ?: return@ReconTabContent
                        val updatedDecisions = current.candidateDecisions.toMutableMap()
                        current.usernameMatches.filter { it.status == "FOUND" }.forEach { m ->
                            updatedDecisions[OsintEngine.candidateKey(m)] = CandidateDecision.CONFIRMED
                        }
                        val updatedTarget = OsintEngine.buildTargetState(
                            matches = current.usernameMatches,
                            decisions = updatedDecisions,
                            seedUsername = usernameInput.trim(),
                            seedEmail = emailInput.trim(),
                            seedDomain = domainInput.trim(),
                            seedPhone = phoneInput.trim()
                        )
                        val nextTimeline = current.timeline + ScanTimelineEvent(
                            OsintEngine.utcTimestampNow(),
                            "confirm_all",
                            "Confirmed ${updatedTarget.confirmedProfiles.size} candidate profile(s)"
                        )
                        val provisional = current.copy(
                            candidateDecisions = updatedDecisions,
                            targetState = updatedTarget,
                            timeline = nextTimeline
                        )
                        val updated = provisional.copy(entityGraph = OsintEngine.buildEntityGraph(provisional))
                        report = updated
                        scope.launch { OsintEngine.saveScanToRoom(context, updated) }
                    },
                    onRunPivot = {
                        val current = report ?: return@ReconTabContent
                        if (isRunning || current.targetState.confirmedProfiles.isEmpty()) return@ReconTabContent
                        isRunning = true
                        scope.launch {
                            val pivoted = OsintEngine.runPivotStep(
                                context = context,
                                currentReport = current,
                                selectedCategory = selectedCategory,
                                usePermutations = usePermutations,
                                keys = apiKeys
                            )
                            report = pivoted
                            OsintEngine.saveScanToRoom(context, pivoted)
                            isRunning = false
                        }
                    }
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
                        val pdfBody = OsintEngine.fromJsonReport(scan.reportJson)?.let { OsintEngine.toReadablePdfReport(it) } ?: scan.reportJson
                        val pdfUri = OsintEngine.exportTextToPdfUri(context, scan.targetLabel, pdfBody)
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
    checkRegisteredAccounts: Boolean,
    onCheckRegisteredAccountsChange: (Boolean) -> Unit,
    skipPasswordRecovery: Boolean,
    onSkipPasswordRecoveryChange: (Boolean) -> Unit,
    accountProgress: Pair<Int, Int>?,
    onCancelAccountScan: () -> Unit,
    accountFilter: String,
    onAccountFilterChange: (String) -> Unit,
    isRunning: Boolean,
    updateStatusNote: String?,
    report: OsintReport?,
    onRunRecon: () -> Unit,
    onPickImage: () -> Unit,
    onOpenDossier: (String) -> Unit,
    onOpenIsolatedUrl: (String) -> Unit,
    onPreviewMatch: (UsernameMatch) -> Unit,
    onLockTarget: (UsernameMatch) -> Unit,
    onCandidateDecision: (UsernameMatch, CandidateDecision) -> Unit,
    onConfirmAllCandidates: () -> Unit,
    onRunPivot: () -> Unit
) {
    var expandManualReview by remember(report) { mutableStateOf(false) }
    var expandFailedChecks by remember(report) { mutableStateOf(false) }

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
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Check registered accounts (${HoleheEngine.modules.size} sites)", color = Color(0xFFE2E8F0), fontSize = 13.sp)
                        Switch(checked = checkRegisteredAccounts, onCheckedChange = onCheckRegisteredAccountsChange)
                    }
                    if (checkRegisteredAccounts) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Skip password-recovery checks", color = MutedText, fontSize = 13.sp)
                            Switch(checked = skipPasswordRecovery, onCheckedChange = onSkipPasswordRecoveryChange)
                        }
                    }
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

                    accountProgress?.let { (done, total) ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Checking accounts: $done / $total", color = AccentBlue, fontSize = 12.sp)
                            TextButton(onClick = onCancelAccountScan) {
                                Text("Cancel", color = ErrorRed, fontSize = 12.sp)
                            }
                        }
                        LinearProgressIndicator(
                            progress = { if (total > 0) done.toFloat() / total.toFloat() else 0f },
                            modifier = Modifier.fillMaxWidth()
                        )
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

        report?.let { activeReport ->
            val graph = if (activeReport.entityGraph.accounts.isEmpty() && activeReport.usernameMatches.any { it.status == "FOUND" }) {
                OsintEngine.buildEntityGraph(activeReport)
            } else {
                activeReport.entityGraph
            }
            if (graph.accounts.isNotEmpty() || graph.emails.isNotEmpty() || graph.domains.isNotEmpty() || graph.phones.isNotEmpty()) {
                item {
                    SectionHeader("Entity Graph (Person → Accounts → Emails → Domains → Phone)")
                    InfoCard {
                        Text("Person: ${graph.personLabel}", color = AccentBlue, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text("├─ Accounts (${graph.accounts.size})", color = FoundGreen, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                        if (graph.accounts.isEmpty()) {
                            Text("│   └─ None", color = MutedText, fontSize = 11.sp)
                        } else {
                            graph.accounts.forEach { acc ->
                                val tag = if (acc.confirmed) "CONFIRMED" else acc.confidence
                                Text("│   ├─ ${acc.platform} (@${acc.username}) [$tag]", color = Color(0xFFE2E8F0), fontSize = 11.sp)
                            }
                        }
                        Text("├─ Emails (${graph.emails.size})", color = AccentBlue, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                        if (graph.emails.isEmpty()) {
                            Text("│   └─ None", color = MutedText, fontSize = 11.sp)
                        } else {
                            graph.emails.forEach { em ->
                                Text("│   ├─ ${em.value} [${em.confidence}]", color = Color(0xFFE2E8F0), fontSize = 11.sp)
                            }
                        }
                        Text("├─ Domains (${graph.domains.size})", color = Color(0xFFC084FC), fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                        if (graph.domains.isEmpty()) {
                            Text("│   └─ None", color = MutedText, fontSize = 11.sp)
                        } else {
                            graph.domains.forEach { dom ->
                                Text("│   ├─ ${dom.value} [${dom.confidence}]", color = Color(0xFFE2E8F0), fontSize = 11.sp)
                            }
                        }
                        Text("└─ Phone (${graph.phones.size})", color = Color(0xFFFACC15), fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                        if (graph.phones.isEmpty()) {
                            Text("    └─ None", color = MutedText, fontSize = 11.sp)
                        } else {
                            graph.phones.forEach { ph ->
                                Text("    └─ ${ph.value} [${ph.confidence}]", color = Color(0xFFE2E8F0), fontSize = 11.sp)
                            }
                        }
                    }
                }
            }

            if (activeReport.timeline.isNotEmpty()) {
                item {
                    SectionHeader("Scan Timeline (${activeReport.timeline.size})")
                    InfoCard {
                        activeReport.timeline.forEach { ev ->
                            Text("• [${ev.timestampUtc}] ${ev.stage}: ${ev.detail}", color = MutedText, fontSize = 11.sp)
                        }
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
                        ph.national?.let { KeyValueRow("National", it) }
                        KeyValueRow("Valid / Possible", "${ph.valid} / ${ph.possible}")
                        KeyValueRow("Region (Geocoder)", ph.regionGeocoder ?: "${ph.country} (${ph.regionCode})")
                        KeyValueRow("Carrier", ph.carrier ?: "Unknown / VoIP")
                        KeyValueRow("Line Type", ph.lineType.orEmpty())
                        if (ph.timezones.isNotEmpty()) {
                            KeyValueRow("Timezones", ph.timezones.joinToString(", "))
                        }
                        if (ph.manualReviewDorks.isNotEmpty()) {
                            Spacer(Modifier.height(6.dp))
                            Text("Manual Review Dorks (Tap to open in isolated view):", color = Color(0xFFFACC15), fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                            ph.manualReviewDorks.forEach { d ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onOpenIsolatedUrl(d.url) }
                                        .padding(vertical = 3.dp)
                                ) {
                                    Text("• ${d.label}: ${d.query}", color = AccentBlue, fontSize = 12.sp)
                                }
                            }
                        }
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
                        if (em.generatedSeeds.isNotEmpty()) {
                            KeyValueRow("Generated Seeds", em.generatedSeeds.joinToString(", "))
                        }
                        em.gravatarName?.let { KeyValueRow("Gravatar Name", it) }
                        em.gravatarPreferredUsername?.let { KeyValueRow("Gravatar Username", it) }
                        em.gravatarLocation?.let { KeyValueRow("Location", it) }
                        em.gravatarBio?.let { KeyValueRow("Bio", it) }
                        em.gravatarUrl?.let { KeyValueRow("Gravatar URL", it) }
                        if (em.gravatarAccounts.isNotEmpty()) {
                            KeyValueRow("Gravatar Accounts", em.gravatarAccounts.joinToString(", "))
                        }
                        if (em.pgpKeys.isNotEmpty()) {
                            Spacer(Modifier.height(4.dp))
                            Text("PGP Keyserver Hits:", color = FoundGreen, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                            em.pgpKeys.forEach { k ->
                                Text("• [${k.source}] ${k.keyId} ${k.uid}".trim(), color = Color(0xFFE2E8F0), fontSize = 11.sp)
                            }
                        }
                        if (em.githubMatches.isNotEmpty()) {
                            Spacer(Modifier.height(4.dp))
                            Text("GitHub Email / Commit Matches:", color = FoundGreen, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                            em.githubMatches.forEach { g ->
                                Text(
                                    "• ${g.login} (${g.kind}${if (g.repo.isNotEmpty()) " • ${g.repo}" else ""})",
                                    color = AccentBlue,
                                    fontSize = 11.sp,
                                    modifier = Modifier.clickable { if (g.url.isNotEmpty()) onOpenIsolatedUrl(g.url) }
                                )
                            }
                        }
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

        report?.targetPivot?.let { tp ->
            item {
                SectionHeader("Target Pivot Dossier")
                Card(
                    colors = CardDefaults.cardColors(containerColor = CardBg),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "Locked Anchor: ${tp.fingerprints.anchorPlatform} (@${tp.fingerprints.anchorHandle})",
                            color = FoundGreen,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                        Text(tp.fingerprints.anchorUrl, color = AccentBlue, fontSize = 11.sp)
                        tp.scoredMatches.forEach { sm ->
                            val badgeColor = when {
                                sm.isAnchor -> AccentBlue
                                sm.matchScore >= 50 -> FoundGreen
                                sm.matchScore >= 20 -> Color(0xFFFACC15)
                                else -> MutedText
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(SubCardBg)
                                    .clickable { onOpenDossier(sm.platform) }
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "${sm.platform} (@${sm.username})",
                                        color = Color(0xFFE2E8F0),
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Surface(
                                        color = badgeColor.copy(alpha = 0.16f),
                                        shape = RoundedCornerShape(6.dp),
                                        modifier = Modifier.width(88.dp)
                                    ) {
                                        Text(
                                            text = if (sm.isAnchor) "ANCHOR" else "${sm.matchScore}%",
                                            color = badgeColor,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            softWrap = false,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                                Text(
                                    sm.matchReasons.joinToString(" • ").ifBlank { "No shared fingerprints with anchor" },
                                    color = MutedText,
                                    fontSize = 11.sp
                                )
                                Text(sm.finalUrl, color = AccentBlue, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        val secFound = tp.secondaryHandleRecon.filter { it.status == "FOUND" }
                        if (secFound.isNotEmpty()) {
                            Text("Secondary @Handle Hits (${secFound.size}):", color = FoundGreen, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                            secFound.forEach { s ->
                                Text(
                                    "• ${s.platform} (@${s.handle}): ${s.finalUrl}",
                                    color = AccentBlue,
                                    fontSize = 11.sp,
                                    modifier = Modifier.clickable { onOpenIsolatedUrl(s.finalUrl) }
                                )
                            }
                        }
                        if (tp.fingerprintDorks.isNotEmpty()) {
                            Text("Fingerprint Google Dorks (${tp.fingerprintDorks.size}):", color = FoundGreen, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                            tp.fingerprintDorks.forEach { d ->
                                Text(
                                    "• [${d.category}] ${d.title}",
                                    color = AccentBlue,
                                    fontSize = 11.sp,
                                    modifier = Modifier.clickable { onOpenIsolatedUrl(d.link) }
                                )
                            }
                        }
                    }
                }
            }
        }

        val allMatches = report?.usernameMatches.orEmpty()
        val foundMatches = allMatches.filter { it.status == "FOUND" }
        val inconclusiveMatches = allMatches.filter { it.status == "INCONCLUSIVE" || it.isInconclusive }
        val failedMatches = allMatches.filter { it.status == "NOT_FOUND" || it.status == "ERROR" || (!it.isFound && !it.isInconclusive && it.status != "FOUND" && it.status != "INCONCLUSIVE") }

        if (foundMatches.isNotEmpty()) {
            val confirmedMatches = foundMatches.filter {
                report?.candidateDecisions?.get(OsintEngine.candidateKey(it)) == CandidateDecision.CONFIRMED
            }
            val confirmedCount = confirmedMatches.size
            val maxDepthReached = confirmedMatches.maxOfOrNull { it.depth } ?: 0
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            SectionHeader("Found Candidates (${foundMatches.size})")
                            Text(
                                "$confirmedCount confirmed for Target",
                                color = if (confirmedCount > 0) FoundGreen else MutedText,
                                fontSize = 11.sp
                            )
                        }
                        OutlinedButton(onClick = onConfirmAllCandidates) {
                            Text("Confirm All", color = FoundGreen, fontSize = 12.sp, maxLines = 1)
                        }
                    }
                    if (confirmedCount > 0 && maxDepthReached < OsintEngine.MAX_PIVOT_DEPTH) {
                        Button(
                            onClick = onRunPivot,
                            enabled = !isRunning,
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = FoundGreen, contentColor = AppBg)
                        ) {
                            Text(
                                "Pivot from Confirmed Targets (Depth ${maxDepthReached + 1}/${OsintEngine.MAX_PIVOT_DEPTH})",
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
            items(foundMatches) { item ->
                val decision = report?.candidateDecisions?.get(OsintEngine.candidateKey(item)) ?: CandidateDecision.PENDING
                CandidateProfileCard(
                    item = item,
                    decision = decision,
                    onConfirm = { onCandidateDecision(item, CandidateDecision.CONFIRMED) },
                    onReject = { onCandidateDecision(item, CandidateDecision.REJECTED) },
                    onLockTarget = { onLockTarget(item) },
                    onOpenPreview = { onPreviewMatch(item) }
                )
            }
        }

        if (inconclusiveMatches.isNotEmpty()) {
            item {
                CollapsibleSectionHeader(
                    title = "Needs manual review (${inconclusiveMatches.size})",
                    subtitle = "Auth-gated, rate-limited, or disabled sites — not counted as findings",
                    expanded = expandManualReview,
                    accentColor = Color(0xFFFACC15),
                    onToggle = { expandManualReview = !expandManualReview }
                )
            }
            if (expandManualReview) {
                items(inconclusiveMatches) { item ->
                    MatchResultCard(item) { onOpenIsolatedUrl(item.finalUrl) }
                }
            }
        }

        val accList = report?.accountChecks.orEmpty()
        if (accList.isNotEmpty()) {
            val foundCnt = accList.count { it.status == "FOUND" }
            val errCnt = accList.count { it.status == "ERROR" || it.status == "RATE_LIMITED" }
            item {
                SectionHeader("Registered Accounts ($foundCnt found / ${accList.size} checked)")
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("Found", "All", "Errors").forEach { f ->
                        FilterChip(
                            selected = accountFilter == f,
                            onClick = { onAccountFilterChange(f) },
                            label = { Text(f, fontSize = 12.sp) }
                        )
                    }
                }
            }
            val filteredAcc = when (accountFilter) {
                "Found" -> accList.filter { it.status == "FOUND" }
                "Errors" -> accList.filter { it.status == "ERROR" || it.status == "RATE_LIMITED" }
                else -> accList
            }
            val grouped = filteredAcc.groupBy { it.category }.toSortedMap()
            grouped.forEach { (cat, catItems) ->
                item {
                    Text(
                        cat.uppercase(),
                        color = MutedText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
                items(catItems) { acc ->
                    val stColor = when (acc.status) {
                        "FOUND" -> FoundGreen
                        "RATE_LIMITED" -> Color(0xFFFACC15)
                        "ERROR" -> ErrorRed
                        else -> MutedText
                    }
                    Card(
                        colors = CardDefaults.cardColors(containerColor = CardBg),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().clickable {
                            onOpenIsolatedUrl("https://${acc.domain}")
                        }
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("${acc.name} (${acc.domain})", fontWeight = FontWeight.Bold, color = Color(0xFFE2E8F0), fontSize = 13.sp)
                                Text(acc.status, color = stColor, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                            }
                            Text("Method: ${acc.method}", color = MutedText, fontSize = 11.sp)
                            acc.emailRecovery?.let { Text("Recovery Email: $it", color = FoundGreen, fontSize = 12.sp) }
                            acc.phoneNumber?.let { Text("Recovery Phone: $it", color = FoundGreen, fontSize = 12.sp) }
                            acc.others?.forEach { (k, v) -> Text("$k: $v", color = FoundGreen, fontSize = 12.sp) }
                            acc.errorMessage?.let { Text(it, color = ErrorRed, fontSize = 11.sp) }
                        }
                    }
                }
            }
            if (filteredAcc.isEmpty() && accountFilter == "Found") {
                item {
                    InfoCard {
                        Text("No registered accounts found (or switch filter to All / Errors).", color = MutedText, fontSize = 12.sp)
                    }
                }
            }
            if (errCnt > 0 && accountFilter == "Found") {
                item {
                    Text("$errCnt site(s) returned RATE_LIMITED or ERROR (tap Errors chip to inspect).", color = MutedText, fontSize = 11.sp)
                }
            }
        }

        if (failedMatches.isNotEmpty()) {
            val showFailed = expandFailedChecks || showNotFound
            item {
                CollapsibleSectionHeader(
                    title = "Not found / Errors (${failedMatches.size})",
                    subtitle = "Collapsed by default",
                    expanded = showFailed,
                    accentColor = MutedText,
                    onToggle = { expandFailedChecks = !expandFailedChecks }
                )
            }
            if (showFailed) {
                items(failedMatches) { item ->
                    MatchResultCard(item) { /* Not found; no dossier */ }
                }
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
private fun AuthorisedUseConsentScreen(
    onAccept: () -> Unit,
    onDecline: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AppBg)
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = CardBg),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Default.Security, contentDescription = null, tint = AccentBlue, modifier = Modifier.size(28.dp))
                    Text("Authorised Use & Public Data Policy", color = AccentBlue, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                }
                Text(
                    "Social OSINT is strictly for authorised cybersecurity assessments (with target consent) or self-reconnaissance.",
                    color = Color(0xFFE2E8F0),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    "• Public data only — no login-wall, CAPTCHA, or anti-bot bypass.\n" +
                        "• No scraping of private profiles or logged-in content.\n" +
                        "• Instagram is not scraped; only the official Graph API Business Discovery token is used if provided.\n" +
                        "• No account-recovery enumeration or breach-dump scraping (only official HIBP with your own key).",
                    color = MutedText,
                    fontSize = 12.sp,
                    lineHeight = 18.sp
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = onDecline, modifier = Modifier.weight(1f)) {
                        Text("Exit", color = MutedText)
                    }
                    Button(
                        onClick = onAccept,
                        modifier = Modifier.weight(1.4f),
                        colors = ButtonDefaults.buttonColors(containerColor = AccentBlue, contentColor = AppBg)
                    ) {
                        Text("I Confirm Authorised Use", fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun CollapsibleSectionHeader(
    title: String,
    subtitle: String,
    expanded: Boolean,
    accentColor: Color,
    onToggle: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = SubCardBg),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onToggle() }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, color = accentColor, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text(subtitle, color = MutedText, fontSize = 11.sp)
            }
            Icon(
                imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = if (expanded) "Collapse" else "Expand",
                tint = accentColor
            )
        }
    }
}

@Composable
private fun CandidateProfileCard(
    item: UsernameMatch,
    decision: CandidateDecision,
    onConfirm: () -> Unit,
    onReject: () -> Unit,
    onLockTarget: () -> Unit,
    onOpenPreview: () -> Unit
) {
    val badgeColor = when {
        item.verificationState != "UNVERIFIED" -> FoundGreen
        else -> Color(0xFFFACC15)
    }
    val badgeText = if (item.verificationState == "UNVERIFIED") "UNVERIFIED [LOW]" else "FOUND [${item.confidence}]"
    val borderTint = when (decision) {
        CandidateDecision.CONFIRMED -> FoundGreen.copy(alpha = 0.12f)
        CandidateDecision.REJECTED -> ErrorRed.copy(alpha = 0.08f)
        CandidateDecision.PENDING -> CardBg
    }
    val displayName = item.metadata["display_name"] ?: item.metadata["ld_name"] ?: item.handle
    val bio = item.metadata["bio"] ?: item.metadata["ld_description"] ?: ""
    val avatarUrl = item.metadata["avatar_url"].orEmpty()
    var showWhyMatch by remember(item) { mutableStateOf(false) }

    Card(
        colors = CardDefaults.cardColors(containerColor = if (decision == CandidateDecision.PENDING) CardBg else CardBg),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().clickable { onOpenPreview() }
    ) {
        Column(
            modifier = Modifier
                .background(borderTint)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                NetworkBitmapImage(
                    url = avatarUrl,
                    contentDescription = displayName,
                    modifier = Modifier.size(44.dp).clip(CircleShape).background(SubCardBg)
                ) {
                    Icon(Icons.Default.Person, contentDescription = null, tint = AccentBlue, modifier = Modifier.size(28.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = displayName,
                        color = Color(0xFFE2E8F0),
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${item.platform} • @${item.handle}" + if (item.seedSource == "generated") " • generated" else "",
                        color = AccentBlue,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(
                    color = badgeColor.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier.width(136.dp)
                ) {
                    Text(
                        text = badgeText,
                        color = badgeColor,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            if (bio.isNotBlank()) {
                Text(bio, color = MutedText, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Text(item.finalUrl, color = AccentBlue, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(SubCardBg.copy(alpha = 0.7f))
                    .clickable { showWhyMatch = !showWhyMatch }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (item.evidence.isEmpty()) {
                        "Why this match? (No corroboration — UNVERIFIED)"
                    } else {
                        "Why this match? (${item.evidence.size} evidence signal(s))"
                    },
                    color = if (item.evidence.isEmpty()) Color(0xFFFACC15) else FoundGreen,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = if (showWhyMatch) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null,
                    tint = MutedText,
                    modifier = Modifier.size(16.dp)
                )
            }
            if (showWhyMatch) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(AppBg.copy(alpha = 0.65f))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (item.evidence.isEmpty()) {
                        Text(
                            "Matched handle on this platform only; no cross-platform avatar, bio, website, name, rel=\"me\", or Keybase proof matched yet.",
                            color = MutedText,
                            fontSize = 11.sp
                        )
                    } else {
                        item.evidence.forEach { ev ->
                            Text("• ${ev.description}", color = Color(0xFFE2E8F0), fontSize = 11.sp)
                            Text("  Source: ${ev.sourceUrl} (${ev.timestampUtc})", color = MutedText, fontSize = 10.sp)
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onConfirm,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (decision == CandidateDecision.CONFIRMED) FoundGreen else SubCardBg,
                        contentColor = if (decision == CandidateDecision.CONFIRMED) AppBg else FoundGreen
                    )
                ) {
                    Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("This is the target", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
                OutlinedButton(
                    onClick = onReject,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = if (decision == CandidateDecision.REJECTED) ErrorRed.copy(alpha = 0.2f) else Color.Transparent,
                        contentColor = if (decision == CandidateDecision.REJECTED) ErrorRed else MutedText
                    )
                ) {
                    Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Not the target", fontSize = 11.sp, maxLines = 1)
                }
            }
            OutlinedButton(
                onClick = onLockTarget,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.GpsFixed, contentDescription = null, tint = AccentBlue, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(6.dp))
                Text("Lock & Trace Target", color = AccentBlue, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }
    }
}

@Composable
private fun MatchResultCard(item: UsernameMatch, onClick: () -> Unit) {
    val isInconclusive = item.status == "INCONCLUSIVE" || item.isInconclusive
    val isFound = item.status == "FOUND"
    val badgeColor = when {
        isFound && item.verificationState != "UNVERIFIED" -> FoundGreen
        isFound -> Color(0xFFFACC15)
        isInconclusive -> Color(0xFFFACC15)
        item.status == "ERROR" -> ErrorRed
        else -> MutedText
    }
    val badgeText = when {
        isFound && item.verificationState == "UNVERIFIED" -> "UNVERIFIED [LOW]"
        isFound -> "FOUND [${item.confidence}]"
        isInconclusive -> "MANUAL REVIEW"
        item.status == "ERROR" -> "ERROR"
        else -> "NOT FOUND"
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
                    color = Color(0xFFE2E8F0),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Surface(
                    color = badgeColor.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier.width(136.dp)
                ) {
                    Text(
                        text = badgeText,
                        color = badgeColor,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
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
            if (isFound) {
                Text("Tap to open in-app Profile Dossier", color = AccentBlue, fontSize = 11.sp)
            } else if (isInconclusive) {
                Text("Tap to open in isolated view for manual review", color = Color(0xFFFACC15), fontSize = 11.sp)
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
