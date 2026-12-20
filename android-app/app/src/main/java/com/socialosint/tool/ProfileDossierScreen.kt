package com.socialosint.tool

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.Comment
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val DossierBg = Color(0xFF0B1120)
private val DossierCard = Color(0xFF111827)
private val DossierSubCard = Color(0xFF1E293B)
private val DossierBlue = Color(0xFF38BDF8)
private val DossierGreen = Color(0xFF4ADE80)
private val DossierYellow = Color(0xFFFACC15)
private val DossierMuted = Color(0xFF94A3B8)
private val DossierText = Color(0xFFE2E8F0)

@Composable
fun NetworkBitmapImage(
    url: String,
    contentDescription: String,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    fallback: @Composable () -> Unit = {}
) {
    var bitmap by remember(url) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(url) {
        bitmap = if (url.isNotBlank()) OsintEngine.loadNetworkBitmap(url) else null
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap!!.asImageBitmap(),
            contentDescription = contentDescription,
            contentScale = contentScale,
            modifier = modifier
        )
    } else {
        fallback()
    }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(context, "Copied $label", Toast.LENGTH_SHORT).show()
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ProfileDossierScreen(
    dossiers: List<ProfileDossier>,
    initialPlatform: String,
    networkSignals: NetworkSignals,
    correlations: List<CorrelationFinding>,
    onBack: () -> Unit,
    onOpenIsolatedWeb: (String) -> Unit
) {
    val context = LocalContext.current
    var selectedPlatform by remember(initialPlatform, dossiers) {
        mutableStateOf(
            dossiers.firstOrNull { it.platform.equals(initialPlatform, ignoreCase = true) }?.platform
                ?: dossiers.firstOrNull()?.platform.orEmpty()
        )
    }
    val active = dossiers.firstOrNull { it.platform == selectedPlatform } ?: dossiers.firstOrNull()

    Scaffold(
        containerColor = DossierBg,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = active?.let { "${it.platform} Dossier" } ?: "Profile Dossier",
                        color = DossierBlue,
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = DossierBlue
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = DossierCard)
            )
        }
    ) { padding ->
        if (active == null) {
            Box(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.Center
            ) {
                Text("No profile dossier data available.", color = DossierMuted)
            }
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(DossierBg)
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (dossiers.size > 1) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        dossiers.forEach { d ->
                            FilterChip(
                                selected = d.platform == active.platform,
                                onClick = { selectedPlatform = d.platform },
                                label = { Text("${d.platform} (${d.handle})", fontSize = 12.sp) }
                            )
                        }
                    }
                }
            }

            // 1. OVERVIEW SECTION
            item {
                Text("Overview", color = DossierBlue, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Spacer(Modifier.height(6.dp))
                Card(
                    colors = CardDefaults.cardColors(containerColor = DossierCard),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            NetworkBitmapImage(
                                url = active.avatarUrl,
                                contentDescription = "${active.displayName} avatar",
                                modifier = Modifier.size(68.dp).clip(CircleShape).background(DossierSubCard)
                            ) {
                                Box(
                                    modifier = Modifier.size(68.dp).clip(CircleShape).background(DossierSubCard),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Default.Person, contentDescription = null, tint = DossierBlue, modifier = Modifier.size(34.dp))
                                }
                            }

                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = active.displayName.ifBlank { active.handle },
                                        color = DossierText,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 18.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (active.isVerified) {
                                        Icon(
                                            Icons.Default.Verified,
                                            contentDescription = "Verified",
                                            tint = DossierBlue,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                Text("@${active.handle} • ${active.platform}", color = DossierBlue, fontSize = 13.sp)
                                val statusColor = if (active.status == "FOUND") DossierGreen else DossierYellow
                                Surface(
                                    color = statusColor.copy(alpha = 0.16f),
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        text = "${active.status} [${active.confidence}]",
                                        color = statusColor,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        }

                        if (active.bio.isNotBlank()) {
                            Text(active.bio, color = DossierText, fontSize = 13.sp, lineHeight = 18.sp)
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            StatPill("Followers", active.followersCount.ifBlank { "—" }, Modifier.weight(1f))
                            StatPill("Following", active.followingCount.ifBlank { "—" }, Modifier.weight(1f))
                            StatPill(active.postsCountLabel, active.postsOrKarmaCount.ifBlank { "—" }, Modifier.weight(1f))
                        }

                        if (active.externalLinks.isNotEmpty()) {
                            HorizontalDivider(color = Color(0xFF1F2937))
                            Text("External Links", color = DossierMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            active.externalLinks.forEach { link ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { copyToClipboard(context, "link", link) }
                                        .padding(vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(Icons.Default.Link, contentDescription = null, tint = DossierBlue, modifier = Modifier.size(15.dp))
                                    Text(link, color = DossierBlue, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }

                        if (active.avatarAHash != null) {
                            Text("Avatar Perceptual Hash (aHash): ${active.avatarAHash}", color = DossierMuted, fontSize = 11.sp)
                        }
                    }
                }
            }

            // 2. POSTS & ACTIVITY SECTION
            item {
                Text(
                    "Posts & Activity (${active.posts.size})",
                    color = DossierBlue,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
            }

            if (active.posts.isEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = DossierCard),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No recent public posts fetched for ${active.platform}. Add an official API token or Apify/ScraperAPI key in Settings if this platform requires API access for posts.",
                            color = DossierMuted,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            } else {
                items(active.posts) { post ->
                    PostCard(post)
                }
            }

            // 3. HIGHLIGHTS & NETWORK SIGNALS SECTION
            item {
                Text(
                    "Highlights & Network Signals",
                    color = DossierBlue,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
                Spacer(Modifier.height(6.dp))
                Card(
                    colors = CardDefaults.cardColors(containerColor = DossierCard),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (active.highlights.isNotEmpty()) {
                            Text("Story Highlights & Pinned Items", color = DossierText, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            active.highlights.forEach { hl ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(DossierSubCard)
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    if (hl.mediaUrl.isNotBlank()) {
                                        NetworkBitmapImage(
                                            url = hl.mediaUrl,
                                            contentDescription = hl.title,
                                            modifier = Modifier.size(44.dp).clip(RoundedCornerShape(6.dp))
                                        ) {
                                            Icon(Icons.Default.PushPin, contentDescription = null, tint = DossierBlue, modifier = Modifier.size(20.dp))
                                        }
                                    } else {
                                        Icon(Icons.Default.PushPin, contentDescription = null, tint = DossierBlue, modifier = Modifier.size(20.dp))
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(hl.title, color = DossierText, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                        Text(hl.kind, color = DossierMuted, fontSize = 11.sp)
                                    }
                                }
                            }
                        }

                        if (networkSignals.topMentionedHandles.isNotEmpty()) {
                            Text("Top-Mentioned Handles", color = DossierText, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                networkSignals.topMentionedHandles.forEach { mh ->
                                    AssistChip(
                                        onClick = { copyToClipboard(context, "handle", mh.handle) },
                                        leadingIcon = { Icon(Icons.Default.AlternateEmail, contentDescription = null, modifier = Modifier.size(14.dp)) },
                                        label = { Text("${mh.handle} (${mh.count})", fontSize = 11.sp) }
                                    )
                                }
                            }
                        }

                        if (networkSignals.extractedEmails.isNotEmpty()) {
                            Text("Extracted Emails", color = DossierText, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            networkSignals.extractedEmails.forEach { em ->
                                Row(
                                    modifier = Modifier.clickable { copyToClipboard(context, "email", em) },
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(Icons.Default.Email, contentDescription = null, tint = DossierGreen, modifier = Modifier.size(15.dp))
                                    Text(em, color = DossierGreen, fontSize = 12.sp)
                                }
                            }
                        }

                        if (networkSignals.extractedDomains.isNotEmpty()) {
                            Text("Extracted Domains", color = DossierText, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                networkSignals.extractedDomains.forEach { dom ->
                                    AssistChip(
                                        onClick = { copyToClipboard(context, "domain", dom) },
                                        leadingIcon = { Icon(Icons.Default.Language, contentDescription = null, modifier = Modifier.size(14.dp)) },
                                        label = { Text(dom, fontSize = 11.sp) }
                                    )
                                }
                            }
                        }

                        if (correlations.isNotEmpty()) {
                            Text("Cross-Platform Correlations", color = DossierText, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            correlations.forEach { c ->
                                Text("• [${c.confidence}] ${c.detail}", color = DossierGreen, fontSize = 12.sp)
                            }
                        }

                        if (active.highlights.isEmpty() &&
                            networkSignals.topMentionedHandles.isEmpty() &&
                            networkSignals.extractedEmails.isEmpty() &&
                            networkSignals.extractedDomains.isEmpty() &&
                            correlations.isEmpty()
                        ) {
                            Text("No additional network signals or cross-platform correlations detected yet.", color = DossierMuted, fontSize = 12.sp)
                        }
                    }
                }
            }

            // Optional secondary isolated preview (never automatic on tap)
            item {
                OutlinedButton(
                    onClick = { onOpenIsolatedWeb(active.profileUrl) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.OpenInNew, contentDescription = null, tint = DossierBlue, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Open Isolated In-App Web View (No Cookies)", color = DossierBlue, fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun StatPill(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        color = DossierSubCard,
        shape = RoundedCornerShape(10.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(value, color = DossierText, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1)
            Text(label, color = DossierMuted, fontSize = 11.sp, maxLines = 1)
        }
    }
}

@Composable
private fun PostCard(post: ProfilePost) {
    Card(
        colors = CardDefaults.cardColors(containerColor = DossierCard),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
                    if (post.isPinned) {
                        Icon(Icons.Default.PushPin, contentDescription = "Pinned", tint = DossierYellow, modifier = Modifier.size(14.dp))
                    }
                    if (post.title.isNotBlank()) {
                        Text(post.title, color = DossierText, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (post.timestamp.isNotBlank()) {
                    Text(post.timestamp, color = DossierMuted, fontSize = 11.sp)
                }
            }

            if (post.caption.isNotBlank()) {
                Text(post.caption, color = Color(0xFFCBD5E1), fontSize = 13.sp, lineHeight = 18.sp)
            }

            if (post.mediaThumbnailUrl.isNotBlank()) {
                NetworkBitmapImage(
                    url = post.mediaThumbnailUrl,
                    contentDescription = "Post media thumbnail",
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(DossierSubCard)
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Default.Favorite, contentDescription = "Engagement", tint = DossierBlue, modifier = Modifier.size(14.dp))
                    Text("${post.likesCount}", color = DossierMuted, fontSize = 12.sp)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Default.Comment, contentDescription = "Comments", tint = DossierBlue, modifier = Modifier.size(14.dp))
                    Text("${post.commentsCount}", color = DossierMuted, fontSize = 12.sp)
                }
                if (post.sharesCount > 0) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(Icons.Default.Share, contentDescription = "Shares", tint = DossierBlue, modifier = Modifier.size(14.dp))
                        Text("${post.sharesCount}", color = DossierMuted, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}
