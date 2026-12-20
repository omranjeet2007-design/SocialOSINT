package com.socialosint.tool

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.browser.customtabs.CustomTabsClient
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.ui.viewinterop.AndroidView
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderSpecial
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SystemUpdate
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

private val AppBg = Color(0xFF0B1120)
private val CardBg = Color(0xFF111827)
private val AccentBlue = Color(0xFF38BDF8)
private val FoundGreen = Color(0xFF4ADE80)
private val MutedText = Color(0xFF94A3B8)
private val ErrorRed = Color(0xFFF87171)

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

private fun saveHistoryEntry(context: Context, label: String, summary: String) {
    val prefs = context.getSharedPreferences("osint_history", Context.MODE_PRIVATE)
    val arr = try {
        JSONArray(prefs.getString("items", "[]") ?: "[]")
    } catch (_: Exception) {
        JSONArray()
    }
    val updated = JSONArray()
    updated.put(JSONObject().apply {
        put("label", label)
        put("summary", summary)
    })
    for (i in 0 until arr.length().coerceAtMost(14)) {
        updated.put(arr.getJSONObject(i))
    }
    prefs.edit().putString("items", updated.toString()).apply()
}

private fun loadHistoryEntries(context: Context): List<Pair<String, String>> {
    val prefs = context.getSharedPreferences("osint_history", Context.MODE_PRIVATE)
    return try {
        val arr = JSONArray(prefs.getString("items", "[]") ?: "[]")
        (0 until arr.length()).map { i ->
            val obj = arr.getJSONObject(i)
            obj.optString("label") to obj.optString("summary")
        }
    } catch (_: Exception) {
        emptyList()
    }
}

private fun openIsolatedUrl(context: Context, url: String, onFallbackWebView: (String) -> Unit) {
    try {
        val pkg = CustomTabsClient.getPackageName(context, null)
        if (pkg != null) {
            val builder = CustomTabsIntent.Builder()
            val method = builder.javaClass.methods.firstOrNull { it.name == "setEphemeralBrowsingEnabled" }
            if (method != null) {
                method.invoke(builder, true)
                val customTabsIntent = builder.build()
                customTabsIntent.intent.setPackage(pkg)
                customTabsIntent.launchUrl(context, Uri.parse(url))
                return
            }
        }
    } catch (_: Exception) {
    }
    onFallbackWebView(url)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OsintScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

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
    var showVault by remember { mutableStateOf(false) }
    var vaultItems by remember { mutableStateOf<List<SavedTargetDossier>>(emptyList()) }
    var selectedDossier by remember { mutableStateOf<SavedTargetDossier?>(null) }
    var previewMatch by remember { mutableStateOf<UsernameMatch?>(null) }
    var isolatedWebUrl by remember { mutableStateOf<String?>(null) }
    var showApiKeys by remember { mutableStateOf(false) }
    var apiKeys by remember { mutableStateOf(OsintEngine.loadApiKeys(context)) }
    var availableUpdate by remember { mutableStateOf<AppUpdateInfo?>(null) }
    var updateProgress by remember { mutableStateOf<Int?>(null) }
    var updateError by remember { mutableStateOf<String?>(null) }
    var updateStatusNote by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        availableUpdate = OsintEngine.checkForAppUpdate(context)
    }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            isRunning = true
            scope.launch {
                val analysis = OsintEngine.analyzeUploadedImage(context, uri)
                val updated = (report ?: OsintReport(targetLabel = analysis.fileName)).copy(imageAnalysis = analysis)
                report = updated
                OsintEngine.saveDossier(context, updated)
                isRunning = false
            }
        }
    }

    if (availableUpdate != null) {
        val upd = availableUpdate!!
        AlertDialog(
            onDismissRequest = { if (updateProgress == null) availableUpdate = null },
            containerColor = CardBg,
            title = { Text("Update Available (v${upd.latestVersion})", color = AccentBlue) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Installed: v${upd.currentVersion}", color = MutedText, fontSize = 13.sp)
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
                    Text(if (updateProgress != null) "Downloading..." else "Update Now", fontWeight = FontWeight.Bold)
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

    if (showApiKeys) {
        var ghTok by remember(showApiKeys) { mutableStateOf(apiKeys.githubToken) }
        var gKey by remember(showApiKeys) { mutableStateOf(apiKeys.googleApiKey) }
        var gCx by remember(showApiKeys) { mutableStateOf(apiKeys.googleCx) }
        var hibp by remember(showApiKeys) { mutableStateOf(apiKeys.hibpApiKey) }
        var igTok by remember(showApiKeys) { mutableStateOf(apiKeys.igAccessToken) }
        var igBiz by remember(showApiKeys) { mutableStateOf(apiKeys.igBusinessId) }
        AlertDialog(
            onDismissRequest = { showApiKeys = false },
            containerColor = CardBg,
            title = { Text("Settings > API Keys", color = AccentBlue) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "Stored via EncryptedSharedPreferences on your device for official APIs (GitHub, YouTube, Google Dorks, HIBP, and Meta Business Discovery).",
                        color = MutedText,
                        fontSize = 11.sp
                    )
                    OsintField(ghTok, { ghTok = it }, "GitHub Personal Token", "ghp_...")
                    OsintField(gKey, { gKey = it }, "Google API Key (Dorks & YouTube)", "AIza...")
                    OsintField(gCx, { gCx = it }, "Google Search CX", "Search Engine ID")
                    OsintField(hibp, { hibp = it }, "HIBP API Key", "Have I Been Pwned v3")
                    OsintField(igTok, { igTok = it }, "Meta / IG Graph Token", "Optional (Business Discovery)")
                    OsintField(igBiz, { igBiz = it }, "IG Business Account ID", "Numeric ID for Discovery")
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val updated = ApiKeysConfig(ghTok, gKey, gCx, hibp, igTok, igBiz)
                        OsintEngine.saveApiKeys(context, updated)
                        apiKeys = updated
                        showApiKeys = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AccentBlue, contentColor = AppBg)
                ) {
                    Text("Save Keys", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showApiKeys = false }) {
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
        AlertDialog(
            onDismissRequest = { previewMatch = null },
            containerColor = CardBg,
            title = { Text("${m.platform} (${m.handle})", color = AccentBlue) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        "Status: ${m.status} • Confidence: ${m.confidence}",
                        color = if (m.isFound) FoundGreen else Color(0xFFFACC15),
                        fontWeight = FontWeight.Bold
                    )
                    m.reason?.let { Text("Note: $it", color = MutedText, fontSize = 12.sp) }
                    Text("Public URL: ${m.finalUrl}", color = AccentBlue, fontSize = 12.sp)
                    Text(
                        "Fetched without your personal app login (unauthenticated public view).",
                        color = MutedText,
                        fontSize = 11.sp
                    )
                    if (m.metadata.isEmpty()) {
                        Text("No additional public metadata returned (profile may be private or login-gated).", color = MutedText, fontSize = 12.sp)
                    } else {
                        m.metadata.forEach { (k, v) ->
                            KeyValueRow(k, v)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        previewMatch = null
                        openIsolatedUrl(context, m.finalUrl) { fallbackUrl ->
                            isolatedWebUrl = fallbackUrl
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AccentBlue, contentColor = AppBg)
                ) {
                    Text("Open in Private Tab", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { previewMatch = null }) {
                    Text("Close", color = MutedText)
                }
            }
        )
    }

    if (selectedDossier != null) {
        val d = selectedDossier!!
        AlertDialog(
            onDismissRequest = { selectedDossier = null },
            containerColor = CardBg,
            title = { Text(d.label, color = AccentBlue) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text("${d.savedAt} • ${d.summary}", color = FoundGreen, fontSize = 12.sp)
                    Spacer(Modifier.height(8.dp))
                    Text(d.jsonReport, color = Color(0xFFE2E8F0), fontSize = 11.sp)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val pdfUri = OsintEngine.exportTextToPdfUri(context, d.label, d.jsonReport)
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "application/pdf"
                            putExtra(Intent.EXTRA_STREAM, pdfUri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(Intent.createChooser(intent, "Save / Share PDF"))
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AccentBlue, contentColor = AppBg)
                ) {
                    Text("Save PDF", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { selectedDossier = null }) {
                    Text("Close", color = MutedText)
                }
            }
        )
    }

    if (showVault) {
        AlertDialog(
            onDismissRequest = { showVault = false },
            containerColor = CardBg,
            title = { Text("Saved Target Vault (${vaultItems.size})", color = AccentBlue) },
            text = {
                if (vaultItems.isEmpty()) {
                    Text("No saved OSINT targets yet. Scans are saved automatically.", color = MutedText)
                } else {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        vaultItems.forEach { item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedDossier = item
                                        showVault = false
                                    },
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.label, fontWeight = FontWeight.Bold, color = Color(0xFFE2E8F0), fontSize = 13.sp)
                                    Text("${item.savedAt} • ${item.summary}", color = MutedText, fontSize = 11.sp)
                                }
                                IconButton(onClick = {
                                    val pdfUri = OsintEngine.exportTextToPdfUri(context, item.label, item.jsonReport)
                                    val intent = Intent(Intent.ACTION_SEND).apply {
                                        type = "application/pdf"
                                        putExtra(Intent.EXTRA_STREAM, pdfUri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(Intent.createChooser(intent, "Save / Share PDF"))
                                }) {
                                    Icon(Icons.Default.PictureAsPdf, contentDescription = "Export PDF", tint = AccentBlue)
                                }
                                IconButton(onClick = {
                                    OsintEngine.deleteDossier(context, item.id)
                                    vaultItems = OsintEngine.loadDossiers(context)
                                }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete", tint = ErrorRed)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                if (vaultItems.isNotEmpty()) {
                    TextButton(onClick = {
                        OsintEngine.clearDossiers(context)
                        vaultItems = emptyList()
                    }) {
                        Text("Clear All", color = ErrorRed)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showVault = false }) {
                    Text("Close", color = AccentBlue)
                }
            }
        )
    }

    Scaffold(
        containerColor = AppBg,
        topBar = {
            TopAppBar(
                title = {
                    Text("Social OSINT", fontWeight = FontWeight.Bold, color = AccentBlue)
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = CardBg),
                actions = {
                    IconButton(onClick = {
                        scope.launch {
                            val found = OsintEngine.checkForAppUpdate(context)
                            if (found != null) {
                                availableUpdate = found
                                updateStatusNote = null
                            } else {
                                updateStatusNote = "App is up to date (v${OsintEngine.getCurrentVersionName(context)})."
                            }
                        }
                    }) {
                        Icon(Icons.Default.SystemUpdate, contentDescription = "Check Updates", tint = AccentBlue)
                    }
                    IconButton(onClick = { showApiKeys = true }) {
                        Icon(Icons.Default.Key, contentDescription = "API Keys", tint = AccentBlue)
                    }
                    IconButton(onClick = {
                        vaultItems = OsintEngine.loadDossiers(context)
                        showVault = true
                    }) {
                        Icon(Icons.Default.FolderSpecial, contentDescription = "Saved Vault", tint = AccentBlue)
                    }
                    if (report != null) {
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
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(AppBg)
                .padding(padding)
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
                        OsintField(usernameInput, { usernameInput = it }, "Username / Handle", "e.g. octocat")
                        OsintField(domainInput, { domainInput = it }, "Domain (DNS / RDAP / crt.sh)", "e.g. example.com")
                        OsintField(emailInput, { emailInput = it }, "Email (Gravatar / MX)", "e.g. user@example.com")
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Check registered accounts (${HoleheEngine.modules.size} sites)", color = Color(0xFFE2E8F0), fontSize = 13.sp)
                            Switch(
                                checked = checkRegisteredAccounts,
                                onCheckedChange = { want ->
                                    if (want && !OsintEngine.hasAcceptedAccountCheckNotice(context)) {
                                        showAccountNoticeDialog = true
                                    } else {
                                        checkRegisteredAccounts = want
                                    }
                                }
                            )
                        }
                        if (checkRegisteredAccounts) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Skip password-recovery checks", color = MutedText, fontSize = 13.sp)
                                Switch(checked = skipPasswordRecovery, onCheckedChange = { skipPasswordRecovery = it })
                            }
                        }
                        OsintField(ipInput, { ipInput = it }, "IPv4 Address (Geo / ASN)", "e.g. 8.8.8.8")
                        OsintField(phoneInput, { phoneInput = it }, "Phone Number (E.164)", "e.g. +919876543210")

                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            OsintEngine.categories.forEach { cat ->
                                FilterChip(
                                    selected = selectedCategory == cat,
                                    onClick = { selectedCategory = cat },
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
                            Switch(checked = usePermutations, onCheckedChange = { usePermutations = it })
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Show failed / not-found checks", color = Color(0xFFE2E8F0), fontSize = 14.sp)
                            Switch(checked = showNotFound, onCheckedChange = { showNotFound = it })
                        }

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    val u = usernameInput.trim()
                                    val p = phoneInput.trim()
                                    val d = domainInput.trim()
                                    val e = emailInput.trim()
                                    val ip = ipInput.trim()
                                    if (u.isEmpty() && p.isEmpty() && d.isEmpty() && e.isEmpty() && ip.isEmpty()) return@Button

                                    isRunning = true
                                    accountProgress = null
                                    activeScanJob = scope.launch {
                                        try {
                                            val matches = if (u.isNotEmpty()) {
                                                val handles = if (usePermutations) OsintEngine.generateVariants(u) else listOf(u)
                                                OsintEngine.runUsernameRecon(handles, selectedCategory)
                                            } else emptyList()

                                            val enrichments = if (u.isNotEmpty()) OsintEngine.fetchPublicEnrichments(u, apiKeys) else emptyList()
                                            val corrs = OsintEngine.computeCorrelations(matches, enrichments)
                                            val domRes = if (d.isNotEmpty()) OsintEngine.runDomainRecon(d) else null
                                            val emailRes = if (e.isNotEmpty()) OsintEngine.runEmailRecon(e, apiKeys.hibpApiKey) else null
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
                                            val newReport = OsintReport(
                                                targetLabel = label,
                                                usernameMatches = matches,
                                                enrichments = enrichments,
                                                correlations = corrs,
                                                domainRecon = domRes,
                                                emailRecon = emailRes,
                                                accountChecks = accountChecks,
                                                ipRecon = ipRes,
                                                phoneMetadata = phoneRes,
                                                googleDorks = dorks
                                            )
                                            report = newReport
                                            OsintEngine.saveDossier(context, newReport)
                                        } finally {
                                            isRunning = false
                                            accountProgress = null
                                            activeScanJob = null
                                        }
                                    }
                                },
                                enabled = !isRunning && listOf(usernameInput, phoneInput, domainInput, emailInput, ipInput).any { it.isNotBlank() },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(containerColor = AccentBlue, contentColor = AppBg)
                            ) {
                                if (isRunning) {
                                    CircularProgressIndicator(modifier = Modifier.height(18.dp).width(18.dp), color = AppBg, strokeWidth = 2.dp)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Scanning...", fontWeight = FontWeight.Bold)
                                } else {
                                    Icon(Icons.Default.Search, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Run Recon", fontWeight = FontWeight.Bold)
                                }
                            }

                            OutlinedButton(onClick = { imagePicker.launch("image/*") }) {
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
                                TextButton(onClick = { activeScanJob?.cancel() }) {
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
                                    .clickable {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(d.link)))
                                    }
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
                                onClick = { accountFilter = f },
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
                                openIsolatedUrl(context, "https://${acc.domain}") { fallback ->
                                    isolatedWebUrl = fallback
                                }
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

            val allMatches = report?.usernameMatches.orEmpty()
            val verifiedMatches = allMatches.filter { it.isFound }
            val unverifiedMatches = allMatches.filter { it.isUnverified }
            val failedMatches = if (showNotFound) allMatches.filter { !it.isFound && !it.isUnverified } else emptyList()

            if (verifiedMatches.isNotEmpty()) {
                item {
                    SectionHeader("Verified Matches (${verifiedMatches.size})")
                }
                items(verifiedMatches) { item ->
                    MatchResultCard(item) { previewMatch = item }
                }
            }

            if (unverifiedMatches.isNotEmpty()) {
                item {
                    SectionHeader("Needs Manual Review - Login-Walled (${unverifiedMatches.size})")
                }
                items(unverifiedMatches) { item ->
                    MatchResultCard(item) { previewMatch = item }
                }
            }

            if (failedMatches.isNotEmpty()) {
                item {
                    SectionHeader("Not Found / Soft-404 (${failedMatches.size})")
                }
                items(failedMatches) { item ->
                    MatchResultCard(item) { previewMatch = item }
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${item.status} [${item.confidence}]",
                        color = badgeColor,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp
                    )
                    Spacer(Modifier.width(6.dp))
                    Icon(Icons.Default.OpenInNew, contentDescription = "Preview", tint = AccentBlue, modifier = Modifier.height(16.dp).width(16.dp))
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
            item.metadata["bio"]?.let { Text(it, color = MutedText, fontSize = 12.sp) }
        }
    }
}

@Composable
private fun OsintField(value: String, onChange: (String) -> Unit, label: String, placeholder: String) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        placeholder = { Text(placeholder) },
        singleLine = true,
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
