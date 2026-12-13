package com.socialosint.tool

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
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
import kotlinx.coroutines.launch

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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OsintScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var usernameInput by remember { mutableStateOf("") }
    var phoneInput by remember { mutableStateOf("") }
    var usePermutations by remember { mutableStateOf(false) }
    var foundOnly by remember { mutableStateOf(false) }
    var isRunning by remember { mutableStateOf(false) }
    var report by remember { mutableStateOf<OsintReport?>(null) }

    Scaffold(
        containerColor = AppBg,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        "Social OSINT (Public Data)",
                        fontWeight = FontWeight.Bold,
                        color = AccentBlue
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = CardBg),
                actions = {
                    if (report != null) {
                        IconButton(onClick = {
                            val json = OsintEngine.toJsonReport(report!!)
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "application/json"
                                putExtra(Intent.EXTRA_SUBJECT, "OSINT Public Recon Report")
                                putExtra(Intent.EXTRA_TEXT, json)
                            }
                            context.startActivity(Intent.createChooser(intent, "Share OSINT Report"))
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
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = CardBg),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = usernameInput,
                            onValueChange = { usernameInput = it },
                            label = { Text("Username / Handle") },
                            placeholder = { Text("e.g. octocat") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = AccentBlue,
                                unfocusedBorderColor = Color(0xFF334155)
                            )
                        )

                        OutlinedTextField(
                            value = phoneInput,
                            onValueChange = { phoneInput = it },
                            label = { Text("Phone Number (E.164)") },
                            placeholder = { Text("e.g. +919876543210") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = AccentBlue,
                                unfocusedBorderColor = Color(0xFF334155)
                            )
                        )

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
                            Text("Show FOUND profiles only", color = Color(0xFFE2E8F0), fontSize = 14.sp)
                            Switch(checked = foundOnly, onCheckedChange = { foundOnly = it })
                        }

                        Button(
                            onClick = {
                                val u = usernameInput.trim()
                                val p = phoneInput.trim()
                                if (u.isEmpty() && p.isEmpty()) return@Button
                                isRunning = true
                                scope.launch {
                                    val matches = if (u.isNotEmpty()) {
                                        val handles = if (usePermutations) OsintEngine.generateVariants(u) else listOf(u)
                                        OsintEngine.runUsernameRecon(handles)
                                    } else emptyList()

                                    val gh = if (u.isNotEmpty()) OsintEngine.fetchGitHubPublicProfile(u) else null
                                    val phone = if (p.isNotEmpty()) OsintEngine.analyzePhone(p) else null

                                    report = OsintReport(
                                        usernameMatches = matches,
                                        githubProfile = gh,
                                        phoneMetadata = phone
                                    )
                                    isRunning = false
                                }
                            },
                            enabled = !isRunning && (usernameInput.isNotBlank() || phoneInput.isNotBlank()),
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = AccentBlue, contentColor = AppBg)
                        ) {
                            if (isRunning) {
                                CircularProgressIndicator(
                                    modifier = Modifier.height(18.dp).width(18.dp),
                                    color = AppBg,
                                    strokeWidth = 2.dp
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Scanning Public Sources...", fontWeight = FontWeight.Bold)
                            } else {
                                Icon(Icons.Default.Search, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Run Public Recon", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            report?.phoneMetadata?.let { ph ->
                item {
                    SectionHeader("Phone Number Metadata")
                    Card(colors = CardDefaults.cardColors(containerColor = CardBg), shape = RoundedCornerShape(12.dp)) {
                        Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (ph.error != null) {
                                Text(ph.error, color = ErrorRed)
                            } else {
                                KeyValueRow("E.164", ph.e164.orEmpty())
                                KeyValueRow("International", ph.international.orEmpty())
                                KeyValueRow("Country", "${ph.country} (${ph.regionCode})")
                                KeyValueRow("Line Type", ph.lineType.orEmpty())
                            }
                        }
                    }
                }
            }

            report?.githubProfile?.let { gh ->
                item {
                    SectionHeader("GitHub Public Profile")
                    Card(colors = CardDefaults.cardColors(containerColor = CardBg), shape = RoundedCornerShape(12.dp)) {
                        Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            KeyValueRow("Login", gh.login)
                            gh.name?.let { KeyValueRow("Name", it) }
                            gh.bio?.let { KeyValueRow("Bio", it) }
                            gh.company?.let { KeyValueRow("Company", it) }
                            gh.location?.let { KeyValueRow("Location", it) }
                            gh.blog?.let { KeyValueRow("Blog", it) }
                            gh.twitterUsername?.let { KeyValueRow("X / Twitter", "@$it") }
                            gh.email?.let { KeyValueRow("Public Email", it) }
                            KeyValueRow("Repos / Followers", "${gh.publicRepos} / ${gh.followers}")
                        }
                    }
                }
            }

            val visibleMatches = report?.usernameMatches
                ?.filter { !foundOnly || it.isFound }
                .orEmpty()

            if (visibleMatches.isNotEmpty()) {
                item {
                    SectionHeader("Username Recon (${visibleMatches.count { it.isFound }} found)")
                }
                items(visibleMatches) { item ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = CardBg),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(item.finalUrl))
                                context.startActivity(intent)
                            }
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "${item.platform} (${item.handle})",
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFFE2E8F0)
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        item.status,
                                        color = if (item.isFound) FoundGreen else MutedText,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 12.sp
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Icon(
                                        Icons.Default.OpenInNew,
                                        contentDescription = "Open",
                                        tint = AccentBlue,
                                        modifier = Modifier.height(16.dp).width(16.dp)
                                    )
                                }
                            }
                            Text(item.finalUrl, color = AccentBlue, fontSize = 12.sp)
                            item.metadata.forEach { (k, v) ->
                                Text("$k: $v", color = MutedText, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        color = AccentBlue,
        fontWeight = FontWeight.Bold,
        fontSize = 16.sp,
        modifier = Modifier.padding(top = 4.dp)
    )
}

@Composable
private fun KeyValueRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = MutedText, fontSize = 13.sp)
        Spacer(Modifier.width(12.dp))
        Text(value, color = Color(0xFFE2E8F0), fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}
