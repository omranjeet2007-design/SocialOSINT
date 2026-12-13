package com.socialosint.tool

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.util.LruCache
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import androidx.exifinterface.media.ExifInterface
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.google.i18n.phonenumbers.NumberParseException
import com.google.i18n.phonenumbers.PhoneNumberUtil
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import java.io.File
import java.net.URI
import java.net.URLEncoder
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

data class SiteRule(
    val name: String,
    val urlTemplate: String,
    val category: String,
    val errorText: String? = null,
    val redirectContains: String? = null
)

data class UsernameMatch(
    val handle: String,
    val platform: String,
    val category: String,
    val status: String,
    val confidence: String,
    val finalUrl: String,
    val isFound: Boolean,
    val isUnverified: Boolean = false,
    val reason: String? = null,
    val metadata: Map<String, String> = emptyMap()
)

data class PublicEnrichmentItem(
    val source: String,
    val fields: Map<String, String>
)

data class ProfilePost(
    val platform: String,
    val title: String = "",
    val caption: String = "",
    val timestamp: String = "",
    val likesCount: Int = 0,
    val commentsCount: Int = 0,
    val sharesCount: Int = 0,
    val mediaThumbnailUrl: String = "",
    val postUrl: String = "",
    val isPinned: Boolean = false
)

data class ProfileHighlight(
    val platform: String,
    val title: String,
    val kind: String = "Highlight",
    val mediaUrl: String = "",
    val url: String = ""
)

data class ProfileDossier(
    val platform: String,
    val handle: String,
    val status: String,
    val confidence: String,
    val profileUrl: String,
    val displayName: String,
    val isVerified: Boolean = false,
    val bio: String = "",
    val avatarUrl: String = "",
    val avatarAHash: String? = null,
    val externalLinks: List<String> = emptyList(),
    val followersCount: String = "",
    val followingCount: String = "",
    val postsOrKarmaCount: String = "",
    val postsCountLabel: String = "Posts",
    val posts: List<ProfilePost> = emptyList(),
    val highlights: List<ProfileHighlight> = emptyList(),
    val rawFields: Map<String, String> = emptyMap()
)

data class NetworkSignalHandle(
    val handle: String,
    val count: Int
)

data class NetworkSignals(
    val topMentionedHandles: List<NetworkSignalHandle> = emptyList(),
    val extractedEmails: List<String> = emptyList(),
    val extractedDomains: List<String> = emptyList()
)

data class DomainReconResult(
    val domain: String,
    val dnsA: List<String> = emptyList(),
    val dnsMx: List<String> = emptyList(),
    val rdapSummary: Map<String, String> = emptyMap(),
    val subdomains: List<String> = emptyList()
)

data class EmailReconResult(
    val email: String? = null,
    val mailProvider: String? = null,
    val gravatarName: String? = null,
    val gravatarBio: String? = null,
    val gravatarLocation: String? = null,
    val gravatarUrl: String? = null,
    val hibpBreaches: List<String>? = null,
    val error: String? = null
)

data class PhoneMetadata(
    val e164: String? = null,
    val international: String? = null,
    val country: String? = null,
    val regionCode: String? = null,
    val lineType: String? = null,
    val error: String? = null
)

data class CorrelationFinding(
    val confidence: String,
    val detail: String
)

data class IpGeoResult(
    val ip: String,
    val country: String? = null,
    val region: String? = null,
    val city: String? = null,
    val isp: String? = null,
    val org: String? = null,
    val asn: String? = null,
    val latLon: String? = null,
    val isPrivate: Boolean = false,
    val error: String? = null
)

data class ImageAnalysisResult(
    val fileName: String,
    val exifTags: Map<String, String> = emptyMap(),
    val gpsLocation: String? = null,
    val detectedLabels: List<String> = emptyList(),
    val extractedText: String = "",
    val detectedIps: List<String> = emptyList(),
    val ipLocations: List<IpGeoResult> = emptyList(),
    val error: String? = null
)

data class ApiKeysConfig(
    val githubToken: String = "",
    val googleApiKey: String = "",
    val googleCx: String = "",
    val hibpApiKey: String = "",
    val igAccessToken: String = "",
    val igBusinessId: String = "",
    val apifyApiToken: String = "",
    val scraperApiKey: String = "",
    val redditClientId: String = "",
    val redditClientSecret: String = ""
)

data class GoogleDorkResult(
    val category: String,
    val title: String,
    val link: String,
    val snippet: String
)

data class AppUpdateInfo(
    val currentVersionName: String,
    val currentVersionCode: Long,
    val latestVersionName: String,
    val latestVersionCode: Long,
    val releaseNotes: String,
    val apkDownloadUrl: String
)

data class OsintReport(
    val targetLabel: String,
    val usernameMatches: List<UsernameMatch> = emptyList(),
    val enrichments: List<PublicEnrichmentItem> = emptyList(),
    val dossiers: List<ProfileDossier> = emptyList(),
    val networkSignals: NetworkSignals = NetworkSignals(),
    val correlations: List<CorrelationFinding> = emptyList(),
    val domainRecon: DomainReconResult? = null,
    val emailRecon: EmailReconResult? = null,
    val ipRecon: IpGeoResult? = null,
    val phoneMetadata: PhoneMetadata? = null,
    val googleDorks: List<GoogleDorkResult> = emptyList(),
    val imageAnalysis: ImageAnalysisResult? = null
)

object OsintEngine {
    private val userAgents = listOf(
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36",
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36",
        "Mozilla/5.0 (X11; Linux x86_64; rv:125.0) Gecko/20100101 Firefox/125.0"
    )

    val categories = listOf("All", "Social", "Developer", "Creator", "Gaming")

    private val sites = listOf(
        SiteRule("Instagram", "https://www.instagram.com/{}/", "Social", redirectContains = "/accounts/login"),
        SiteRule("Reddit", "https://www.reddit.com/user/{}", "Social", errorText = "Sorry, nobody on Reddit goes by that name.", redirectContains = "/login"),
        SiteRule("X (Twitter)", "https://x.com/{}", "Social", errorText = "This account doesn't exist", redirectContains = "/i/flow/login"),
        SiteRule("Snapchat", "https://www.snapchat.com/add/{}", "Social"),
        SiteRule("LinkedIn", "https://www.linkedin.com/in/{}", "Social", redirectContains = "/authwall"),
        SiteRule("GitHub", "https://github.com/{}", "Developer"),
        SiteRule("Bluesky", "https://bsky.app/profile/{}.bsky.social", "Social"),
        SiteRule("Pinterest", "https://www.pinterest.com/{}/", "Social"),
        SiteRule("GitLab", "https://gitlab.com/{}", "Developer", redirectContains = "/users/sign_in"),
        SiteRule("Dev.to", "https://dev.to/{}", "Developer"),
        SiteRule("Keybase", "https://keybase.io/{}", "Developer"),
        SiteRule("PyPI", "https://pypi.org/user/{}/", "Developer"),
        SiteRule("npm", "https://www.npmjs.com/~{}", "Developer"),
        SiteRule("DockerHub", "https://hub.docker.com/u/{}", "Developer"),
        SiteRule("CodePen", "https://codepen.io/{}", "Developer"),
        SiteRule("Kaggle", "https://www.kaggle.com/{}", "Developer"),
        SiteRule("HuggingFace", "https://huggingface.co/{}", "Developer"),
        SiteRule("HackerNews", "https://news.ycombinator.com/user?id={}", "Developer", errorText = "No such user."),
        SiteRule("Medium", "https://medium.com/@{}", "Creator"),
        SiteRule("Linktree", "https://linktr.ee/{}", "Creator"),
        SiteRule("Behance", "https://www.behance.net/{}", "Creator"),
        SiteRule("Dribbble", "https://dribbble.com/{}", "Creator"),
        SiteRule("SoundCloud", "https://soundcloud.com/{}", "Creator"),
        SiteRule("Patreon", "https://www.patreon.com/{}", "Creator"),
        SiteRule("Steam", "https://steamcommunity.com/id/{}", "Gaming", errorText = "The specified profile could not be found."),
        SiteRule("Twitch", "https://www.twitch.tv/{}", "Gaming")
    )

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val bitmapCache = object : LruCache<String, Bitmap>(32) {}

    suspend fun loadNetworkBitmap(url: String): Bitmap? = withContext(Dispatchers.IO) {
        if (!url.startsWith("http://") && !url.startsWith("https://")) return@withContext null
        bitmapCache.get(url)?.let { return@withContext it }
        try {
            val req = Request.Builder().url(url).header("User-Agent", userAgents.first()).build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val bytes = resp.body?.bytes() ?: return@withContext null
                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@withContext null
                bitmapCache.put(url, bmp)
                bmp
            }
        } catch (_: Exception) {
            null
        }
    }

    fun generateVariants(username: String): List<String> {
        val base = username.trim()
        if (base.isEmpty()) return emptyList()
        return listOf(base, "${base}_", "_$base", "$base.dev", "the$base")
            .distinctBy { it.lowercase(Locale.US) }
    }

    suspend fun runUsernameRecon(
        handles: List<String>,
        selectedCategory: String = "All",
        extractMeta: Boolean = true,
        scraperApiKey: String = "",
        concurrency: Int = 6
    ): List<UsernameMatch> = coroutineScope {
        val activeSites = if (selectedCategory == "All") sites else sites.filter { it.category == selectedCategory }
        val semaphore = Semaphore(concurrency)
        handles.flatMap { handle ->
            val encoded = withContext(Dispatchers.IO) { URLEncoder.encode(handle, "UTF-8") }
            activeSites.map { site ->
                async(Dispatchers.IO) {
                    semaphore.withPermit {
                        checkSite(handle, encoded, site, extractMeta, scraperApiKey)
                    }
                }
            }
        }.awaitAll()
    }

    private val soft404Phrases = listOf(
        "isn't available",
        "is not available",
        "doesn't exist",
        "does not exist",
        "doesn\u2019t exist",
        "not found",
        "page not found",
        "user not found",
        "profile not found",
        "profile could not be found",
        "nobody on reddit",
        "nobody on reddit goes by that name",
        "no such user",
        "this account doesn't exist",
        "this account doesn\u2019t exist",
        "account suspended",
        "sorry, this page isn't available",
        "couldn't find this account"
    )
    private val loginWallMarkers = listOf(
        "/accounts/login",
        "/login",
        "/users/sign_in",
        "/challenge",
        "/checkpoint",
        "/authwall",
        "/uas/login",
        "/i/flow/login",
        "servicelogin"
    )
    private val loginWallTitles = listOf(
        "log in",
        "sign in",
        "join linkedin",
        "login \u2022 instagram",
        "sign up for twitter",
        "log in to x"
    )

    private fun handleMatchesExact(handle: String, candidate: String?): Boolean {
        val h = handle.trim().lowercase(Locale.US)
        val c = candidate?.trim()?.lowercase(Locale.US).orEmpty()
        if (h.isEmpty() || c.isEmpty()) return false
        val regex = Regex("""(?:^|[^a-z0-9._-])${Regex.escape(h)}(?:$|[^a-z0-9._-])""")
        return regex.containsMatchIn(c)
    }

    private fun containsSoft404(text: String?, extraErrorText: String? = null): Boolean {
        val low = text?.lowercase(Locale.US).orEmpty()
        if (low.isEmpty()) return false
        if (!extraErrorText.isNullOrBlank() && low.contains(extraErrorText.lowercase(Locale.US))) return true
        return soft404Phrases.any { it in low }
    }

    private fun computeAvatarAHash(avatarUrl: String): String? {
        if (!avatarUrl.startsWith("http://") && !avatarUrl.startsWith("https://")) return null
        return try {
            val req = Request.Builder().url(avatarUrl).header("User-Agent", userAgents.random()).build()
            client.newCall(req).execute().use { resp ->
                if (resp.code != 200) return null
                val bytes = resp.body?.bytes() ?: return null
                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
                val scaled = Bitmap.createScaledBitmap(bmp, 8, 8, true)
                val pixels = IntArray(64)
                scaled.getPixels(pixels, 0, 8, 0, 0, 8, 8)
                val grays = pixels.map { px ->
                    (Color.red(px) * 299 + Color.green(px) * 587 + Color.blue(px) * 114) / 1000
                }
                val avg = grays.average()
                var hash = 0L
                grays.forEachIndexed { idx, g ->
                    if (g >= avg) hash = hash or (1L shl (63 - idx))
                }
                bmp.recycle()
                scaled.recycle()
                java.lang.Long.toHexString(hash).padStart(16, '0')
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun hammingDistanceHex(h1: String, h2: String): Int {
        return try {
            val x = java.lang.Long.parseUnsignedLong(h1, 16) xor java.lang.Long.parseUnsignedLong(h2, 16)
            java.lang.Long.bitCount(x)
        } catch (_: Exception) {
            64
        }
    }

    private fun executePageFetch(url: String, useScraperApiKey: String = ""): Triple<Int, String, String>? {
        val fetchUrl = if (useScraperApiKey.isNotBlank()) {
            "https://api.scraperapi.com/?api_key=${URLEncoder.encode(useScraperApiKey.trim(), "UTF-8")}&url=${URLEncoder.encode(url, "UTF-8")}"
        } else {
            url
        }
        val request = Request.Builder()
            .url(fetchUrl)
            .header("User-Agent", userAgents.random())
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "en-US,en;q=0.9")
            .build()
        client.newCall(request).execute().use { resp ->
            val code = resp.code
            val finalUrl = if (useScraperApiKey.isNotBlank()) url else resp.request.url.toString()
            val body = resp.body?.string().orEmpty()
            return Triple(code, finalUrl, body)
        }
    }

    private suspend fun checkSite(
        handle: String,
        encodedHandle: String,
        site: SiteRule,
        extractMeta: Boolean,
        scraperApiKey: String
    ): UsernameMatch {
        val targetUrl = site.urlTemplate.replace("{}", encodedHandle)
        var lastError = "Request failed"

        for (attempt in 0..1) {
            try {
                var result = executePageFetch(targetUrl) ?: continue
                var code = result.first
                var finalUrl = result.second
                var body = result.third
                var finalLow = finalUrl.lowercase(Locale.US)

                if ((code == 429 || code == 503) && attempt == 0 && scraperApiKey.isBlank()) {
                    delay(2000L)
                    continue
                }

                val hitWall = code in listOf(401, 403, 429, 999) ||
                    (site.redirectContains != null && finalUrl.contains(site.redirectContains)) ||
                    loginWallMarkers.any { it in finalLow }

                if (hitWall && scraperApiKey.isNotBlank()) {
                    executePageFetch(targetUrl, scraperApiKey)?.let { proxied ->
                        code = proxied.first
                        finalUrl = proxied.second
                        body = proxied.third
                        finalLow = finalUrl.lowercase(Locale.US)
                    }
                }

                if ((site.redirectContains != null && finalUrl.contains(site.redirectContains)) ||
                    loginWallMarkers.any { it in finalLow }
                ) {
                    return UsernameMatch(
                        handle, site.name, site.category,
                        status = "UNVERIFIED",
                        confidence = "LOW",
                        finalUrl = finalUrl,
                        isFound = false,
                        isUnverified = true,
                        reason = "Login or challenge redirect"
                    )
                }

                if (code in listOf(401, 403, 429, 999)) {
                    return UsernameMatch(
                        handle, site.name, site.category,
                        status = "UNVERIFIED",
                        confidence = "LOW",
                        finalUrl = finalUrl,
                        isFound = false,
                        isUnverified = true,
                        reason = "HTTP $code auth gate or rate limit"
                    )
                }

                val metadata = extractMetadata(body, site.name)
                val pageTitleLow = metadata["title"]?.lowercase(Locale.US).orEmpty()
                val ogTitleLow = metadata["og:title"]?.lowercase(Locale.US).orEmpty()
                if (loginWallTitles.any { it in pageTitleLow || it in ogTitleLow }) {
                    return UsernameMatch(
                        handle, site.name, site.category,
                        status = "UNVERIFIED",
                        confidence = "LOW",
                        finalUrl = finalUrl,
                        isFound = false,
                        isUnverified = true,
                        reason = "Login-wall title detected"
                    )
                }

                val isSoft404 = code != 200 ||
                    containsSoft404(body, site.errorText) ||
                    containsSoft404(metadata["og:title"]) ||
                    containsSoft404(metadata["title"])

                if (isSoft404) {
                    return UsernameMatch(
                        handle, site.name, site.category,
                        status = "NOT_FOUND ($code)",
                        confidence = "LOW",
                        finalUrl = finalUrl,
                        isFound = false,
                        reason = "HTTP $code or soft-404 signature"
                    )
                }

                val strictCandidates = listOf(
                    metadata["og:title"],
                    metadata["og:url"],
                    metadata["canonical_url"],
                    metadata["json_username"],
                    metadata["ld_identifier"],
                    metadata["ld_alternateName"],
                    metadata["ld_url"]
                )
                val secondaryCandidates = listOf(
                    metadata["twitter:title"],
                    metadata["title"],
                    metadata["ld_name"]
                )

                val signatureMatch = strictCandidates.any { handleMatchesExact(handle, it) }
                val secondaryMatch = secondaryCandidates.any { handleMatchesExact(handle, it) }

                if (!signatureMatch && !secondaryMatch) {
                    return UsernameMatch(
                        handle, site.name, site.category,
                        status = "NOT_FOUND",
                        confidence = "LOW",
                        finalUrl = finalUrl,
                        isFound = false,
                        reason = "Exact handle absent from og:title, og:url, canonical URL, and profile JSON"
                    )
                }

                val enrichedMeta = if (extractMeta) metadata.toMutableMap() else mutableMapOf()
                if (extractMeta) {
                    enrichedMeta["avatar_url"]?.let { avatarUrl ->
                        computeAvatarAHash(avatarUrl)?.let { ahash ->
                            enrichedMeta["avatar_ahash"] = ahash
                        }
                    }
                }

                return UsernameMatch(
                    handle = handle,
                    platform = site.name,
                    category = site.category,
                    status = "FOUND",
                    confidence = if (signatureMatch) "HIGH" else "MEDIUM",
                    finalUrl = finalUrl,
                    isFound = true,
                    metadata = enrichedMeta
                )
            } catch (e: Exception) {
                lastError = e.javaClass.simpleName
                if (attempt == 0) delay(600L)
            }
        }

        return UsernameMatch(handle, site.name, site.category, "ERROR ($lastError)", "LOW", targetUrl, false)
    }

    private fun extractMetadata(html: String, platform: String = ""): Map<String, String> {
        val doc = Jsoup.parse(html)
        val meta = linkedMapOf<String, String>()

        for (prop in listOf("og:title", "og:url", "og:description", "og:image", "twitter:title", "twitter:description", "twitter:image", "description")) {
            val el = doc.selectFirst("meta[property=$prop]") ?: doc.selectFirst("meta[name=$prop]")
            val content = el?.attr("content")?.trim()
            if (!content.isNullOrEmpty() && (prop != "description" || !meta.containsKey("og:description"))) {
                meta[prop] = content.take(320)
            }
        }

        (meta["og:image"] ?: meta["twitter:image"])?.let { meta["avatar_url"] = it }
        doc.selectFirst("link[rel~=\\bcanonical\\b]")?.attr("href")?.trim()?.takeIf { it.isNotEmpty() }?.let {
            meta["canonical_url"] = it.take(320)
        }
        (meta["og:title"] ?: meta["twitter:title"])?.let {
            meta["display_name"] = it.substringBefore("(").substringBefore("|").trim().take(120)
        }
        (meta["og:description"] ?: meta["description"] ?: meta["twitter:description"])?.let { meta["bio"] = it.take(280) }

        val title = doc.title().trim()
        if (title.isNotEmpty()) meta["title"] = title.take(160)

        doc.select("script[type=application/ld+json]").forEach { script ->
            val raw = script.data().trim()
            if (raw.isNotEmpty()) {
                try {
                    val obj = if (raw.startsWith("[")) JSONArray(raw).optJSONObject(0) else JSONObject(raw)
                    val entity = obj?.optJSONObject("mainEntity") ?: obj
                    if (entity != null) {
                        entity.optString("name").takeIf { it.isNotEmpty() && !meta.containsKey("ld_name") }?.let {
                            meta["ld_name"] = it.take(160)
                        }
                        entity.optString("alternateName").takeIf { it.isNotEmpty() && !meta.containsKey("ld_alternateName") }?.let {
                            meta["ld_alternateName"] = it.take(120)
                        }
                        entity.optString("identifier").takeIf { it.isNotEmpty() && !meta.containsKey("ld_identifier") }?.let {
                            meta["ld_identifier"] = it.take(120)
                        }
                        entity.optString("url").takeIf { it.isNotEmpty() && !meta.containsKey("ld_url") }?.let {
                            meta["ld_url"] = it.take(240)
                        }
                        entity.optString("description").takeIf { it.isNotEmpty() && !meta.containsKey("ld_description") }?.let {
                            meta["ld_description"] = it.take(240)
                        }
                        entity.optJSONArray("sameAs")?.let { arr ->
                            val same = (0 until arr.length().coerceAtMost(6)).mapNotNull { i ->
                                arr.optString(i).takeIf { s -> s.isNotEmpty() }
                            }
                            if (same.isNotEmpty() && !meta.containsKey("ld_sameAs")) {
                                meta["ld_sameAs"] = same.joinToString(", ")
                            }
                        }
                    }
                } catch (_: Exception) {
                }
            }
        }

        if (platform.equals("Snapchat", ignoreCase = true) || html.contains("__NEXT_DATA__")) {
            doc.selectFirst("script#__NEXT_DATA__")?.data()?.takeIf { it.isNotBlank() }?.let { rawNext ->
                try {
                    val props = JSONObject(rawNext).optJSONObject("props")?.optJSONObject("pageProps")
                    val userProfile = props?.optJSONObject("userProfile")
                    val pub = userProfile?.optJSONObject("publicProfileInfo") ?: userProfile?.optJSONObject("userInfo")
                    if (pub != null) {
                        pub.optString("username").takeIf { it.isNotEmpty() }?.let { meta["json_username"] = it.take(80) }
                        pub.optString("title").takeIf { it.isNotEmpty() }?.let { meta["display_name"] = it.take(120) }
                        pub.optString("bio").takeIf { it.isNotEmpty() }?.let { meta["bio"] = it.take(280) }
                        pub.optString("subscriberCount").takeIf { it.isNotEmpty() && it != "0" }?.let { meta["public_followers"] = it }
                        if (pub.optInt("badge", 0) > 0 || pub.optBoolean("badge", false)) meta["is_verified"] = "true"
                        pub.optString("websiteUrl").takeIf { it.isNotEmpty() }?.let { meta["external_website"] = it.take(240) }
                        val avatar = pub.optString("squareHeroImageUrl").ifEmpty { pub.optString("snapcodeImageUrl") }
                        if (avatar.startsWith("http")) meta["avatar_url"] = avatar
                    }
                    val hlList = JSONArray()
                    listOf("curatedHighlights", "spotlightHighlights").forEach { key ->
                        val arr = props?.optJSONArray(key) ?: return@forEach
                        for (i in 0 until arr.length().coerceAtMost(5)) {
                            val item = arr.optJSONObject(i) ?: continue
                            val hlTitle = item.optJSONObject("storyTitle")?.optString("value")
                                ?: item.optString("title").ifEmpty { "Story Highlight" }
                            val thumb = item.optJSONObject("thumbnailUrl")?.optString("value")
                                ?: item.optString("thumbnailUrl")
                            hlList.put(JSONObject().apply {
                                put("title", hlTitle)
                                put("mediaUrl", thumb)
                                put("kind", "Story Highlight")
                            })
                        }
                    }
                    if (hlList.length() > 0) meta["snap_highlights_json"] = hlList.toString()
                } catch (_: Exception) {
                }
            }
        }

        val descText = meta["og:description"] ?: meta["description"] ?: ""
        val igStatsRegex = Regex("""([\d.,]+[KMBkmb]?)\s+Followers?,\s*([\d.,]+[KMBkmb]?)\s+Following,\s*([\d.,]+[KMBkmb]?)\s+Posts?""", RegexOption.IGNORE_CASE)
        igStatsRegex.find(descText)?.let { m ->
            meta["public_followers"] = m.groupValues[1]
            meta["public_following"] = m.groupValues[2]
            meta["public_posts"] = m.groupValues[3]
        }

        val relMe = doc.select("a[rel~=\\bme\\b][href^=http]")
            .mapNotNull { it.attr("href").trim().takeIf { h -> h.isNotEmpty() } }
            .distinct().take(6)
        if (relMe.isNotEmpty()) meta["public_links"] = relMe.joinToString(", ")

        val mailto = doc.select("a[href^=mailto:]")
            .mapNotNull { it.attr("href").removePrefix("mailto:").substringBefore("?").trim().takeIf { e -> e.contains("@") } }
            .distinct().take(3)
        if (mailto.isNotEmpty()) meta["public_mailto"] = mailto.joinToString(", ")

        return meta
    }

    private fun getRedditOAuthToken(clientId: String, clientSecret: String): String? {
        if (clientId.isBlank() || clientSecret.isBlank()) return null
        return try {
            val req = Request.Builder()
                .url("https://www.reddit.com/api/v1/access_token")
                .header("Authorization", Credentials.basic(clientId.trim(), clientSecret.trim()))
                .header("User-Agent", "SocialOsintTool-Android/2.1")
                .post(FormBody.Builder().add("grant_type", "client_credentials").build())
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val json = JSONObject(resp.body?.string().orEmpty())
                json.optString("access_token").takeIf { it.isNotEmpty() }
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun runApifyActorSync(actorId: String, payloadJson: String, apiToken: String): JSONArray? {
        if (apiToken.isBlank()) return null
        return try {
            val url = "https://api.apify.com/v2/acts/$actorId/run-sync-get-dataset-items?token=${URLEncoder.encode(apiToken.trim(), "UTF-8")}"
            val req = Request.Builder()
                .url(url)
                .post(payloadJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.code !in 200..201) return null
                JSONArray(resp.body?.string().orEmpty())
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun formatEpochDate(seconds: Long): String {
        if (seconds <= 0L) return ""
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date(seconds * 1000L))
    }

    suspend fun fetchPublicEnrichmentsAndDossiers(
        username: String,
        matches: List<UsernameMatch>,
        keys: ApiKeysConfig = ApiKeysConfig()
    ): Pair<List<PublicEnrichmentItem>, List<ProfileDossier>> = withContext(Dispatchers.IO) {
        val clean = username.trim()
        val encoded = URLEncoder.encode(clean, "UTF-8")
        val items = mutableListOf<PublicEnrichmentItem>()
        val apiDossiers = linkedMapOf<String, ProfileDossier>()

        // 1. GitHub REST API (overview + repos)
        val ghHeaders = if (keys.githubToken.isNotBlank()) {
            mapOf("Authorization" to "Bearer ${keys.githubToken.trim()}", "Accept" to "application/vnd.github+json")
        } else {
            mapOf("Accept" to "application/vnd.github+json")
        }
        fetchJson("https://api.github.com/users/$encoded", ghHeaders)?.let { json ->
            val fields = linkedMapOf<String, String>()
            listOf("login", "name", "bio", "company", "location", "blog", "twitter_username", "email", "public_repos", "followers", "following", "avatar_url", "html_url")
                .forEach { k ->
                    val v = json.optString(k)
                    if (v.isNotEmpty() && v != "null") fields[k] = v
                }
            if (fields.isNotEmpty()) items.add(PublicEnrichmentItem("GitHub", fields))

            val posts = mutableListOf<ProfilePost>()
            val highlights = mutableListOf<ProfileHighlight>()
            fetchJsonArray("https://api.github.com/users/$encoded/repos?sort=updated&per_page=8", ghHeaders)?.let { repos ->
                for (i in 0 until repos.length().coerceAtMost(6)) {
                    val r = repos.optJSONObject(i) ?: continue
                    val name = r.optString("name")
                    val desc = r.optString("description").takeIf { it != "null" }.orEmpty()
                    val lang = r.optString("language").takeIf { it != "null" && it.isNotEmpty() }
                    val stars = r.optInt("stargazers_count", 0)
                    val forks = r.optInt("forks_count", 0)
                    val caption = listOfNotNull(desc.takeIf { it.isNotBlank() }, lang?.let { "Language: $it" }).joinToString(" • ")
                    val repoUrl = r.optString("html_url")
                    posts.add(
                        ProfilePost(
                            platform = "GitHub",
                            title = name,
                            caption = caption,
                            timestamp = r.optString("updated_at").take(10),
                            likesCount = stars,
                            commentsCount = r.optInt("open_issues_count", 0),
                            sharesCount = forks,
                            postUrl = repoUrl
                        )
                    )
                    if (stars > 0 && highlights.size < 3) {
                        highlights.add(ProfileHighlight("GitHub", "$name ($stars★)", "Top Repository", url = repoUrl))
                    }
                }
            }
            val links = listOfNotNull(fields["blog"]?.takeIf { it.startsWith("http") || it.contains(".") }?.let {
                if (it.startsWith("http")) it else "https://$it"
            })
            apiDossiers["github"] = ProfileDossier(
                platform = "GitHub",
                handle = fields["login"] ?: clean,
                status = "FOUND",
                confidence = "HIGH",
                profileUrl = fields["html_url"] ?: "https://github.com/$encoded",
                displayName = fields["name"] ?: fields["login"] ?: clean,
                isVerified = false,
                bio = fields["bio"].orEmpty(),
                avatarUrl = fields["avatar_url"].orEmpty(),
                externalLinks = links,
                followersCount = fields["followers"].orEmpty(),
                followingCount = fields["following"].orEmpty(),
                postsOrKarmaCount = fields["public_repos"].orEmpty(),
                postsCountLabel = "Repos",
                posts = posts,
                highlights = highlights,
                rawFields = fields
            )
        }

        // 2. Keybase
        fetchJson("https://keybase.io/_/api/1.0/user/lookup.json?usernames=$encoded")?.let { json ->
            val them = json.optJSONArray("them")?.optJSONObject(0)
            if (them != null) {
                val fields = linkedMapOf<String, String>()
                them.optJSONObject("profile")?.let { p ->
                    listOf("full_name", "bio", "location").forEach { k ->
                        val v = p.optString(k)
                        if (v.isNotEmpty() && v != "null") fields[k] = v
                    }
                }
                val proofs = them.optJSONObject("proofs_summary")?.optJSONArray("all")
                if (proofs != null && proofs.length() > 0) {
                    val list = (0 until proofs.length().coerceAtMost(6)).mapNotNull { i ->
                        proofs.optJSONObject(i)?.let { "${it.optString("proof_type")}:${it.optString("nametag")}" }
                    }
                    if (list.isNotEmpty()) fields["verified_proofs"] = list.joinToString(", ")
                }
                if (fields.isNotEmpty()) items.add(PublicEnrichmentItem("Keybase", fields))
            }
        }

        // 3. Reddit public JSON / optional OAuth
        val rdToken = getRedditOAuthToken(keys.redditClientId, keys.redditClientSecret)
        val rdHeaders = if (rdToken != null) mapOf("Authorization" to "Bearer $rdToken") else emptyMap()
        val rdBase = if (rdToken != null) "https://oauth.reddit.com" else "https://www.reddit.com"
        fetchJson("$rdBase/user/$encoded/about.json", rdHeaders)?.optJSONObject("data")?.let { d ->
            val fields = linkedMapOf<String, String>()
            val rdName = d.optString("name")
            if (rdName.isNotEmpty()) {
                fields["name"] = rdName
                fields["total_karma"] = d.optInt("total_karma").toString()
                val sub = d.optJSONObject("subreddit")
                val desc = sub?.optString("public_description").takeIf { !it.isNullOrEmpty() && it != "null" }.orEmpty()
                if (desc.isNotEmpty()) fields["bio"] = desc.take(240)
                val avatar = d.optString("snoovatar_img").ifEmpty { d.optString("icon_img") }.substringBefore("?")
                val rdVerified = d.optBoolean("verified", false)
                val followers = sub?.optInt("subscribers", 0)?.takeIf { it > 0 }?.toString().orEmpty()
                if (followers.isNotEmpty()) fields["followers"] = followers
                items.add(PublicEnrichmentItem("Reddit", fields))

                val posts = mutableListOf<ProfilePost>()
                val highlights = mutableListOf<ProfileHighlight>()
                fetchJson("$rdBase/user/$encoded/submitted.json?limit=8", rdHeaders)?.optJSONObject("data")?.optJSONArray("children")?.let { children ->
                    for (i in 0 until children.length().coerceAtMost(6)) {
                        val pd = children.optJSONObject(i)?.optJSONObject("data") ?: continue
                        val thumb = pd.optString("thumbnail").takeIf { it.startsWith("http") }.orEmpty()
                        val pinned = pd.optBoolean("stickied", false)
                        val title = pd.optString("title")
                        val postUrl = "https://www.reddit.com${pd.optString("permalink")}"
                        val cap = pd.optString("selftext").takeIf { it.isNotBlank() }?.take(220)
                            ?: "r/${pd.optString("subreddit")}"
                        posts.add(
                            ProfilePost(
                                platform = "Reddit",
                                title = title,
                                caption = cap,
                                timestamp = formatEpochDate(pd.optLong("created_utc", 0L)),
                                likesCount = pd.optInt("score", 0),
                                commentsCount = pd.optInt("num_comments", 0),
                                mediaThumbnailUrl = thumb,
                                postUrl = postUrl,
                                isPinned = pinned
                            )
                        )
                        if (pinned) {
                            highlights.add(ProfileHighlight("Reddit", title, "Pinned Post", thumb, postUrl))
                        }
                    }
                }
                apiDossiers["reddit"] = ProfileDossier(
                    platform = "Reddit",
                    handle = rdName,
                    status = "FOUND",
                    confidence = "HIGH",
                    profileUrl = "https://www.reddit.com/user/$rdName",
                    displayName = sub?.optString("title")?.takeIf { it.isNotBlank() } ?: rdName,
                    isVerified = rdVerified,
                    bio = desc,
                    avatarUrl = avatar,
                    followersCount = followers,
                    postsOrKarmaCount = fields["total_karma"].orEmpty(),
                    postsCountLabel = "Karma",
                    posts = posts,
                    highlights = highlights,
                    rawFields = fields
                )
            }
        }

        // 4. Bluesky public actor + feed
        val actor = if (clean.contains(".")) clean else "$clean.bsky.social"
        fetchJson("https://public.api.bsky.app/xrpc/app.bsky.actor.getProfile?actor=${URLEncoder.encode(actor, "UTF-8")}")?.let { d ->
            val fields = linkedMapOf<String, String>()
            listOf("handle", "displayName", "description", "followersCount", "followsCount", "postsCount").forEach { k ->
                val v = d.optString(k)
                if (v.isNotEmpty() && v != "null") fields[k] = v.take(240)
            }
            if (fields.isNotEmpty()) items.add(PublicEnrichmentItem("Bluesky", fields))
            val posts = mutableListOf<ProfilePost>()
            fetchJson("https://public.api.bsky.app/xrpc/app.bsky.feed.getAuthorFeed?actor=${URLEncoder.encode(actor, "UTF-8")}&limit=6")?.optJSONArray("feed")?.let { feed ->
                for (i in 0 until feed.length().coerceAtMost(6)) {
                    val post = feed.optJSONObject(i)?.optJSONObject("post") ?: continue
                    val rec = post.optJSONObject("record")
                    val thumb = post.optJSONObject("embed")?.optJSONArray("images")?.optJSONObject(0)?.optString("thumb").orEmpty()
                    posts.add(
                        ProfilePost(
                            platform = "Bluesky",
                            caption = rec?.optString("text")?.take(240).orEmpty(),
                            timestamp = rec?.optString("createdAt")?.take(10).orEmpty(),
                            likesCount = post.optInt("likeCount", 0),
                            commentsCount = post.optInt("replyCount", 0),
                            sharesCount = post.optInt("repostCount", 0),
                            mediaThumbnailUrl = thumb
                        )
                    )
                }
            }
            apiDossiers["bluesky"] = ProfileDossier(
                platform = "Bluesky",
                handle = fields["handle"] ?: actor,
                status = "FOUND",
                confidence = "HIGH",
                profileUrl = "https://bsky.app/profile/${fields["handle"] ?: actor}",
                displayName = fields["displayName"] ?: clean,
                bio = fields["description"].orEmpty(),
                avatarUrl = d.optString("avatar"),
                followersCount = fields["followersCount"].orEmpty(),
                followingCount = fields["followsCount"].orEmpty(),
                postsOrKarmaCount = fields["postsCount"].orEmpty(),
                postsCountLabel = "Posts",
                posts = posts,
                rawFields = fields
            )
        }

        // 5. Dev.to public API + articles
        fetchJson("https://dev.to/api/users/by_username?url=$encoded")?.let { d ->
            val fields = linkedMapOf<String, String>()
            listOf("username", "name", "summary", "location", "website_url", "joined_at").forEach { k ->
                val v = d.optString(k)
                if (v.isNotEmpty() && v != "null") fields[k] = v.take(240)
            }
            if (fields.isNotEmpty()) items.add(PublicEnrichmentItem("Dev.to", fields))
            val posts = mutableListOf<ProfilePost>()
            fetchJsonArray("https://dev.to/api/articles?username=$encoded&per_page=6")?.let { arts ->
                for (i in 0 until arts.length().coerceAtMost(6)) {
                    val a = arts.optJSONObject(i) ?: continue
                    posts.add(
                        ProfilePost(
                            platform = "Dev.to",
                            title = a.optString("title"),
                            caption = a.optString("description").take(200),
                            timestamp = a.optString("published_at").take(10),
                            likesCount = a.optInt("positive_reactions_count", 0),
                            commentsCount = a.optInt("comments_count", 0),
                            mediaThumbnailUrl = a.optString("cover_image").takeIf { it != "null" }.orEmpty(),
                            postUrl = a.optString("url")
                        )
                    )
                }
            }
            apiDossiers["dev.to"] = ProfileDossier(
                platform = "Dev.to",
                handle = fields["username"] ?: clean,
                status = "FOUND",
                confidence = "HIGH",
                profileUrl = "https://dev.to/${fields["username"] ?: clean}",
                displayName = fields["name"] ?: clean,
                bio = fields["summary"].orEmpty(),
                avatarUrl = d.optString("profile_image"),
                externalLinks = listOfNotNull(fields["website_url"]?.takeIf { it.startsWith("http") }),
                postsOrKarmaCount = posts.size.toString(),
                postsCountLabel = "Articles",
                posts = posts,
                rawFields = fields
            )
        }

        // 6. YouTube Data API v3
        if (keys.googleApiKey.isNotBlank()) {
            val ytUrl = "https://www.googleapis.com/youtube/v3/channels?part=snippet,statistics" +
                "&forHandle=@$encoded&key=${URLEncoder.encode(keys.googleApiKey.trim(), "UTF-8")}"
            fetchJson(ytUrl)?.optJSONArray("items")?.optJSONObject(0)?.let { ch ->
                val fields = linkedMapOf<String, String>()
                ch.optJSONObject("snippet")?.let { s ->
                    s.optString("title").takeIf { it.isNotEmpty() }?.let { fields["title"] = it }
                    s.optString("customUrl").takeIf { it.isNotEmpty() }?.let { fields["handle"] = it }
                }
                ch.optJSONObject("statistics")?.let { st ->
                    st.optString("subscriberCount").takeIf { it.isNotEmpty() }?.let { fields["subscribers"] = it }
                    st.optString("videoCount").takeIf { it.isNotEmpty() }?.let { fields["videos"] = it }
                    st.optString("viewCount").takeIf { it.isNotEmpty() }?.let { fields["views"] = it }
                }
                if (fields.isNotEmpty()) items.add(PublicEnrichmentItem("YouTube API", fields))
            }
        }

        // 7. Official Instagram Graph API (Business Discovery)
        var igLoaded = false
        if (keys.igAccessToken.isNotBlank() && keys.igBusinessId.isNotBlank()) {
            val bdFields = "business_discovery.username($clean){username,name,biography,profile_picture_url,followers_count,follows_count,media_count,website,media.limit(6){caption,media_type,media_url,thumbnail_url,timestamp,like_count,comments_count,permalink}}"
            val igUrl = "https://graph.facebook.com/v19.0/${URLEncoder.encode(keys.igBusinessId.trim(), "UTF-8")}" +
                "?fields=${URLEncoder.encode(bdFields, "UTF-8")}&access_token=${URLEncoder.encode(keys.igAccessToken.trim(), "UTF-8")}"
            fetchJson(igUrl)?.optJSONObject("business_discovery")?.let { bd ->
                val fields = linkedMapOf<String, String>()
                listOf("username", "name", "biography", "followers_count", "follows_count", "media_count", "website").forEach { k ->
                    val v = bd.optString(k)
                    if (v.isNotEmpty() && v != "null") fields[k] = v.take(240)
                }
                if (fields.isNotEmpty()) {
                    items.add(PublicEnrichmentItem("Instagram Business Discovery", fields))
                    igLoaded = true
                }
                val posts = mutableListOf<ProfilePost>()
                val mediaArr = bd.optJSONObject("media")?.optJSONArray("data")
                if (mediaArr != null) {
                    for (i in 0 until mediaArr.length().coerceAtMost(6)) {
                        val m = mediaArr.optJSONObject(i) ?: continue
                        posts.add(
                            ProfilePost(
                                platform = "Instagram",
                                title = m.optString("media_type"),
                                caption = m.optString("caption").take(240),
                                timestamp = m.optString("timestamp").take(10),
                                likesCount = m.optInt("like_count", 0),
                                commentsCount = m.optInt("comments_count", 0),
                                mediaThumbnailUrl = m.optString("thumbnail_url").ifEmpty { m.optString("media_url") },
                                postUrl = m.optString("permalink")
                            )
                        )
                    }
                }
                val un = fields["username"] ?: clean
                apiDossiers["instagram"] = ProfileDossier(
                    platform = "Instagram",
                    handle = un,
                    status = "FOUND",
                    confidence = "HIGH",
                    profileUrl = "https://www.instagram.com/$un/",
                    displayName = fields["name"] ?: un,
                    bio = fields["biography"].orEmpty(),
                    avatarUrl = bd.optString("profile_picture_url"),
                    externalLinks = listOfNotNull(fields["website"]?.takeIf { it.startsWith("http") }),
                    followersCount = fields["followers_count"].orEmpty(),
                    followingCount = fields["follows_count"].orEmpty(),
                    postsOrKarmaCount = fields["media_count"].orEmpty(),
                    postsCountLabel = "Posts",
                    posts = posts,
                    rawFields = fields
                )
            }
        }

        // 8. Optional Apify public-data connectors (when user supplies Apify API token)
        if (keys.apifyApiToken.isNotBlank()) {
            if (!igLoaded) {
                val igPayload = JSONObject().put("usernames", JSONArray().put(clean)).toString()
                runApifyActorSync("apify~instagram-profile-scraper", igPayload, keys.apifyApiToken)?.optJSONObject(0)?.let { ig ->
                    val fields = linkedMapOf<String, String>()
                    val un = ig.optString("username").ifEmpty { clean }
                    fields["username"] = un
                    ig.optString("fullName").takeIf { it.isNotEmpty() }?.let { fields["name"] = it }
                    ig.optString("biography").takeIf { it.isNotEmpty() }?.let { fields["bio"] = it.take(240) }
                    ig.optString("followersCount").takeIf { it.isNotEmpty() }?.let { fields["followers"] = it }
                    ig.optString("followsCount").takeIf { it.isNotEmpty() }?.let { fields["following"] = it }
                    ig.optString("postsCount").takeIf { it.isNotEmpty() }?.let { fields["posts"] = it }
                    items.add(PublicEnrichmentItem("Instagram (Apify)", fields))
                    val posts = mutableListOf<ProfilePost>()
                    ig.optJSONArray("latestPosts")?.let { arr ->
                        for (i in 0 until arr.length().coerceAtMost(6)) {
                            val p = arr.optJSONObject(i) ?: continue
                            posts.add(
                                ProfilePost(
                                    platform = "Instagram",
                                    title = p.optString("type", "Post"),
                                    caption = p.optString("caption").take(240),
                                    timestamp = p.optString("timestamp").take(10),
                                    likesCount = p.optInt("likesCount", 0),
                                    commentsCount = p.optInt("commentsCount", 0),
                                    mediaThumbnailUrl = p.optString("displayUrl"),
                                    postUrl = p.optString("url")
                                )
                            )
                        }
                    }
                    apiDossiers["instagram"] = ProfileDossier(
                        platform = "Instagram",
                        handle = un,
                        status = "FOUND",
                        confidence = "HIGH",
                        profileUrl = "https://www.instagram.com/$un/",
                        displayName = fields["name"] ?: un,
                        isVerified = ig.optBoolean("verified", false),
                        bio = fields["bio"].orEmpty(),
                        avatarUrl = ig.optString("profilePicUrlHD").ifEmpty { ig.optString("profilePicUrl") },
                        externalLinks = listOfNotNull(ig.optString("externalUrl").takeIf { it.startsWith("http") }),
                        followersCount = fields["followers"].orEmpty(),
                        followingCount = fields["following"].orEmpty(),
                        postsOrKarmaCount = fields["posts"].orEmpty(),
                        postsCountLabel = "Posts",
                        posts = posts,
                        rawFields = fields
                    )
                }
            }

            val xPayload = JSONObject()
                .put("twitterHandles", JSONArray().put(clean))
                .put("maxItems", 6)
                .toString()
            runApifyActorSync("apidojo~twitter-user-scraper", xPayload, keys.apifyApiToken)?.optJSONObject(0)?.let { xu ->
                val un = xu.optString("userName").ifEmpty { clean }
                val fields = linkedMapOf(
                    "username" to un,
                    "name" to xu.optString("name"),
                    "followers" to xu.optString("followers"),
                    "following" to xu.optString("following"),
                    "posts" to xu.optString("statusesCount")
                )
                items.add(PublicEnrichmentItem("X / Twitter (Apify)", fields))
                apiDossiers["x (twitter)"] = ProfileDossier(
                    platform = "X (Twitter)",
                    handle = un,
                    status = "FOUND",
                    confidence = "HIGH",
                    profileUrl = xu.optString("url").ifEmpty { "https://x.com/$un" },
                    displayName = xu.optString("name").ifEmpty { un },
                    isVerified = xu.optBoolean("isBlueVerified", false) || xu.optBoolean("isVerified", false),
                    bio = xu.optString("description").take(240),
                    avatarUrl = xu.optString("profilePicture"),
                    followersCount = xu.optString("followers"),
                    followingCount = xu.optString("following"),
                    postsOrKarmaCount = xu.optString("statusesCount"),
                    postsCountLabel = "Posts",
                    rawFields = fields
                )
            }
        }

        // Merge HTML recon matches with deep API dossiers
        val mergedDossiers = mutableListOf<ProfileDossier>()
        val usedApiKeys = mutableSetOf<String>()

        matches.filter { it.isFound || it.isUnverified }.forEach { m ->
            val key = m.platform.lowercase(Locale.US)
            val api = apiDossiers[key]
            val meta = m.metadata
            val links = buildList {
                meta["external_website"]?.takeIf { it.startsWith("http") }?.let { add(it) }
                meta["public_links"]?.split(",")?.map { it.trim() }?.filter { it.startsWith("http") }?.let { addAll(it) }
                meta["ld_sameAs"]?.split(",")?.map { it.trim() }?.filter { it.startsWith("http") }?.let { addAll(it) }
                api?.externalLinks?.let { addAll(it) }
            }.distinct()

            val snapHighlights = mutableListOf<ProfileHighlight>()
            meta["snap_highlights_json"]?.let { raw ->
                try {
                    val arr = JSONArray(raw)
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        snapHighlights.add(
                            ProfileHighlight(
                                platform = m.platform,
                                title = obj.optString("title", "Highlight"),
                                kind = obj.optString("kind", "Story Highlight"),
                                mediaUrl = obj.optString("mediaUrl")
                            )
                        )
                    }
                } catch (_: Exception) {
                }
            }

            if (api != null) {
                usedApiKeys.add(key)
                mergedDossiers.add(
                    api.copy(
                        avatarAHash = meta["avatar_ahash"],
                        externalLinks = links,
                        highlights = (api.highlights + snapHighlights).distinctBy { it.title }
                    )
                )
            } else {
                mergedDossiers.add(
                    ProfileDossier(
                        platform = m.platform,
                        handle = m.handle,
                        status = m.status,
                        confidence = m.confidence,
                        profileUrl = m.finalUrl,
                        displayName = meta["display_name"] ?: meta["ld_name"] ?: m.handle,
                        isVerified = meta["is_verified"] == "true",
                        bio = meta["bio"] ?: meta["ld_description"] ?: m.reason.orEmpty(),
                        avatarUrl = meta["avatar_url"].orEmpty(),
                        avatarAHash = meta["avatar_ahash"],
                        externalLinks = links,
                        followersCount = meta["public_followers"].orEmpty(),
                        followingCount = meta["public_following"].orEmpty(),
                        postsOrKarmaCount = meta["public_posts"].orEmpty(),
                        postsCountLabel = "Posts",
                        highlights = snapHighlights,
                        rawFields = meta
                    )
                )
            }
        }

        apiDossiers.forEach { (k, dossier) ->
            if (k !in usedApiKeys) mergedDossiers.add(dossier)
        }

        items to mergedDossiers
    }

    fun extractNetworkSignals(
        matches: List<UsernameMatch>,
        enrichments: List<PublicEnrichmentItem>,
        dossiers: List<ProfileDossier>
    ): NetworkSignals {
        val mentionRegex = Regex("""(?<![a-zA-Z0-9._-])@([a-zA-Z0-9._-]{2,32})""")
        val emailRegex = Regex("""[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}""")
        val urlRegex = Regex("""https?://[^\s"'<>)\]]+""", RegexOption.IGNORE_CASE)

        val mentionCounts = linkedMapOf<String, Int>()
        val emails = linkedSetOf<String>()
        val domains = linkedSetOf<String>()
        val corpus = mutableListOf<String>()

        dossiers.forEach { d ->
            corpus.add(d.bio)
            corpus.addAll(d.externalLinks)
            d.posts.forEach { p ->
                corpus.add("${p.title} ${p.caption} ${p.postUrl}")
            }
        }
        matches.filter { it.isFound }.forEach { m ->
            m.metadata["public_mailto"]?.let { corpus.add(it) }
        }
        enrichments.forEach { e ->
            e.fields["twitter_username"]?.let { h ->
                val clean = h.removePrefix("@").lowercase(Locale.US)
                mentionCounts[clean] = (mentionCounts[clean] ?: 0) + 1
            }
            e.fields.values.forEach { corpus.add(it) }
        }

        val blob = corpus.joinToString("\n")
        mentionRegex.findAll(blob).forEach { m ->
            val h = m.groupValues[1].lowercase(Locale.US)
            mentionCounts[h] = (mentionCounts[h] ?: 0) + 1
        }
        emailRegex.findAll(blob).forEach { emails.add(it.value.lowercase(Locale.US)) }
        urlRegex.findAll(blob).forEach { m ->
            try {
                val host = URI(m.value).host?.lowercase(Locale.US)?.removePrefix("www.")
                if (!host.isNullOrBlank() && "." in host) domains.add(host)
            } catch (_: Exception) {
            }
        }

        val topMentions = mentionCounts.entries
            .sortedByDescending { it.value }
            .take(10)
            .map { NetworkSignalHandle("@${it.key}", it.value) }

        return NetworkSignals(
            topMentionedHandles = topMentions,
            extractedEmails = emails.take(15),
            extractedDomains = domains.take(15)
        )
    }

    private fun fetchJson(url: String, extraHeaders: Map<String, String> = emptyMap()): JSONObject? {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", "SocialOsintTool-Android/2.1")
            .header("Accept", "application/json")
        extraHeaders.forEach { (k, v) -> builder.header(k, v) }
        val request = builder.build()
        return try {
            client.newCall(request).execute().use { resp ->
                if (resp.code != 200) return null
                val raw = resp.body?.string() ?: return null
                JSONObject(raw)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchJsonArray(url: String, extraHeaders: Map<String, String> = emptyMap()): JSONArray? {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", "SocialOsintTool-Android/2.1")
            .header("Accept", "application/json")
        extraHeaders.forEach { (k, v) -> builder.header(k, v) }
        val request = builder.build()
        return try {
            client.newCall(request).execute().use { resp ->
                if (resp.code != 200) return null
                val raw = resp.body?.string() ?: return null
                JSONArray(raw)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun dohLookup(domain: String, rtype: String): List<String> {
        val encoded = URLEncoder.encode(domain, "UTF-8")
        val json = fetchJson("https://dns.google/resolve?name=$encoded&type=$rtype") ?: return emptyList()
        val arr = json.optJSONArray("Answer") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            arr.optJSONObject(i)?.optString("data")?.trim()?.takeIf { it.isNotEmpty() }
        }
    }

    suspend fun runDomainRecon(rawDomain: String): DomainReconResult = withContext(Dispatchers.IO) {
        val clean = rawDomain.trim().lowercase(Locale.US)
            .removePrefix("https://").removePrefix("http://").substringBefore("/")
        val aRecs = dohLookup(clean, "A")
        val mxRecs = dohLookup(clean, "MX")

        val rdapSummary = linkedMapOf<String, String>()
        fetchJson("https://rdap.org/domain/${URLEncoder.encode(clean, "UTF-8")}")?.let { rdap ->
            val handle = rdap.optString("handle")
            if (handle.isNotEmpty() && handle != "null") rdapSummary["handle"] = handle
            rdap.optJSONArray("events")?.let { events ->
                for (i in 0 until events.length()) {
                    val ev = events.optJSONObject(i) ?: continue
                    val action = ev.optString("eventAction")
                    val date = ev.optString("eventDate")
                    if (action in listOf("registration", "expiration") && date.isNotEmpty()) {
                        rdapSummary[action] = date
                    }
                }
            }
        }

        val subs = sortedSetOf<String>()
        try {
            val req = Request.Builder()
                .url("https://crt.sh/?q=%.${URLEncoder.encode(clean, "UTF-8")}&output=json")
                .header("User-Agent", "SocialOsintTool-Android/2.1")
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.code == 200) {
                    val arr = JSONArray(resp.body?.string().orEmpty())
                    for (i in 0 until arr.length()) {
                        val nv = arr.optJSONObject(i)?.optString("name_value").orEmpty()
                        nv.lines().forEach { line ->
                            val n = line.trim().lowercase(Locale.US).removePrefix("*.")
                            if (n.endsWith(clean) && n != clean) subs.add(n)
                        }
                    }
                }
            }
        } catch (_: Exception) {
        }

        DomainReconResult(clean, aRecs, mxRecs, rdapSummary, subs.take(20))
    }

    suspend fun runEmailRecon(rawEmail: String, hibpApiKey: String = ""): EmailReconResult = withContext(Dispatchers.IO) {
        val clean = rawEmail.trim().lowercase(Locale.US)
        if (!android.util.Patterns.EMAIL_ADDRESS.matcher(clean).matches()) {
            return@withContext EmailReconResult(error = "Invalid email format.")
        }
        val domain = clean.substringAfter("@")
        val mx = dohLookup(domain, "MX")
        val provider = detectMailProvider(mx)

        val sha256 = MessageDigest.getInstance("SHA-256")
            .digest(clean.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

        var gName: String? = null
        var gBio: String? = null
        var gLoc: String? = null
        var gUrl: String? = null

        fetchJson("https://en.gravatar.com/$sha256.json")?.optJSONArray("entry")?.optJSONObject(0)?.let { entry ->
            gName = entry.optString("displayName").takeIf { it.isNotEmpty() && it != "null" }
            gBio = entry.optString("aboutMe").takeIf { it.isNotEmpty() && it != "null" }
            gLoc = entry.optString("currentLocation").takeIf { it.isNotEmpty() && it != "null" }
            gUrl = entry.optString("profileUrl").takeIf { it.isNotEmpty() && it != "null" }
        }

        var hibpBreaches: List<String>? = null
        if (hibpApiKey.isNotBlank()) {
            try {
                val req = Request.Builder()
                    .url("https://haveibeenpwned.com/api/v3/breachedaccount/${URLEncoder.encode(clean, "UTF-8")}?truncateResponse=true")
                    .header("hibp-api-key", hibpApiKey.trim())
                    .header("user-agent", "SocialOsintTool-Android")
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (resp.code == 200) {
                        val arr = JSONArray(resp.body?.string().orEmpty())
                        hibpBreaches = (0 until arr.length()).mapNotNull { i ->
                            arr.optJSONObject(i)?.optString("Name")?.takeIf { it.isNotEmpty() }
                        }
                    } else if (resp.code == 404) {
                        hibpBreaches = emptyList()
                    }
                }
            } catch (_: Exception) {
            }
        }

        EmailReconResult(
            email = clean,
            mailProvider = provider,
            gravatarName = gName,
            gravatarBio = gBio,
            gravatarLocation = gLoc,
            gravatarUrl = gUrl,
            hibpBreaches = hibpBreaches
        )
    }

    private fun detectMailProvider(mx: List<String>): String {
        val joined = mx.joinToString(" ").lowercase(Locale.US)
        return when {
            joined.isEmpty() -> "None / Unknown"
            "google" in joined || "gmail" in joined -> "Google Workspace / Gmail"
            "outlook" in joined -> "Microsoft 365 / Outlook"
            "proton" in joined -> "Proton Mail"
            "zoho" in joined -> "Zoho Mail"
            "icloud" in joined || "me.com" in joined -> "Apple iCloud Mail"
            "yahoo" in joined -> "Yahoo Mail"
            else -> mx.first()
        }
    }

    fun analyzePhone(rawPhone: String): PhoneMetadata {
        val util = PhoneNumberUtil.getInstance()
        return try {
            val parsed = util.parse(rawPhone.trim(), null)
            if (!util.isValidNumber(parsed)) {
                return PhoneMetadata(error = "Invalid number. Include country code (e.g., +919876543210).")
            }
            val regionCode = util.getRegionCodeForNumber(parsed) ?: "Unknown"
            val country = if (regionCode != "Unknown") Locale("", regionCode).displayCountry.ifEmpty { regionCode } else "Unknown"
            val lineType = when (util.getNumberType(parsed)) {
                PhoneNumberUtil.PhoneNumberType.MOBILE -> "Mobile"
                PhoneNumberUtil.PhoneNumberType.FIXED_LINE -> "Fixed Line"
                PhoneNumberUtil.PhoneNumberType.FIXED_LINE_OR_MOBILE -> "Fixed Line or Mobile"
                PhoneNumberUtil.PhoneNumberType.VOIP -> "VoIP"
                PhoneNumberUtil.PhoneNumberType.TOLL_FREE -> "Toll-Free"
                else -> "Other / Unknown"
            }
            PhoneMetadata(
                e164 = util.format(parsed, PhoneNumberUtil.PhoneNumberFormat.E164),
                international = util.format(parsed, PhoneNumberUtil.PhoneNumberFormat.INTERNATIONAL),
                country = country,
                regionCode = regionCode,
                lineType = lineType
            )
        } catch (e: NumberParseException) {
            PhoneMetadata(error = e.message ?: "Unable to parse phone number.")
        }
    }

    private val ipv4Regex = Regex("""\b(?:(?:25[0-5]|2[0-4]\d|1?\d?\d)\.){3}(?:25[0-5]|2[0-4]\d|1?\d?\d)\b""")

    private fun isPrivateIp(ip: String): Boolean {
        val parts = ip.split(".").mapNotNull { it.toIntOrNull() }
        if (parts.size != 4) return false
        return parts[0] == 10 ||
            parts[0] == 127 ||
            (parts[0] == 192 && parts[1] == 168) ||
            (parts[0] == 172 && parts[1] in 16..31)
    }

    suspend fun lookupIpLocation(rawIp: String): IpGeoResult = withContext(Dispatchers.IO) {
        val clean = rawIp.trim()
        if (!ipv4Regex.matches(clean)) {
            return@withContext IpGeoResult(clean, error = "Invalid IPv4 address")
        }
        if (isPrivateIp(clean)) {
            return@withContext IpGeoResult(clean, isPrivate = true, org = "Private / Local Network IP")
        }
        val json = fetchJson("https://ipwho.is/${URLEncoder.encode(clean, "UTF-8")}")
            ?: return@withContext IpGeoResult(clean, error = "Unable to reach IP geolocation API")
        if (!json.optBoolean("success", true)) {
            return@withContext IpGeoResult(clean, error = json.optString("message", "Lookup failed"))
        }
        val conn = json.optJSONObject("connection")
        val lat = json.optDouble("latitude", Double.NaN)
        val lon = json.optDouble("longitude", Double.NaN)
        IpGeoResult(
            ip = json.optString("ip", clean),
            country = json.optString("country").takeIf { it.isNotEmpty() },
            region = json.optString("region").takeIf { it.isNotEmpty() },
            city = json.optString("city").takeIf { it.isNotEmpty() },
            isp = conn?.optString("isp")?.takeIf { it.isNotEmpty() },
            org = conn?.optString("org")?.takeIf { it.isNotEmpty() },
            asn = conn?.optInt("asn", 0)?.takeIf { it > 0 }?.toString(),
            latLon = if (!lat.isNaN() && !lon.isNaN()) "%.4f, %.4f".format(lat, lon) else null
        )
    }

    private suspend fun reverseGeocode(lat: Double, lon: Double): String? = withContext(Dispatchers.IO) {
        val url = "https://nominatim.openstreetmap.org/reverse?lat=$lat&lon=$lon&format=json"
        fetchJson(url)?.optString("display_name")?.takeIf { it.isNotEmpty() && it != "null" }
    }

    private suspend fun recognizeTextOnDevice(image: InputImage): String = suspendCancellableCoroutine { cont ->
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        recognizer.process(image)
            .addOnSuccessListener { result ->
                if (cont.isActive) cont.resume(result.text.trim())
            }
            .addOnFailureListener {
                if (cont.isActive) cont.resume("")
            }
    }

    private suspend fun labelImageOnDevice(image: InputImage): List<String> = suspendCancellableCoroutine { cont ->
        val labeler = ImageLabeling.getClient(ImageLabelerOptions.DEFAULT_OPTIONS)
        labeler.process(image)
            .addOnSuccessListener { labels ->
                val formatted = labels.take(8).map { lbl ->
                    val pct = (lbl.confidence * 100).toInt()
                    "${lbl.text} ($pct%)"
                }
                if (cont.isActive) cont.resume(formatted)
            }
            .addOnFailureListener {
                if (cont.isActive) cont.resume(emptyList())
            }
    }

    suspend fun analyzeUploadedImage(context: Context, uri: Uri): ImageAnalysisResult = withContext(Dispatchers.IO) {
        try {
            val exifTags = linkedMapOf<String, String>()
            var gpsLocation: String? = null

            context.contentResolver.openInputStream(uri)?.use { input ->
                val exif = ExifInterface(input)
                listOf(
                    ExifInterface.TAG_MAKE to "Camera Make",
                    ExifInterface.TAG_MODEL to "Camera Model",
                    ExifInterface.TAG_SOFTWARE to "Software",
                    ExifInterface.TAG_DATETIME_ORIGINAL to "Date Taken",
                    ExifInterface.TAG_IMAGE_WIDTH to "Width",
                    ExifInterface.TAG_IMAGE_LENGTH to "Height"
                ).forEach { (tag, label) ->
                    exif.getAttribute(tag)?.takeIf { it.isNotEmpty() }?.let { exifTags[label] = it }
                }
                val latLong = exif.latLong
                if (latLong != null) {
                    exifTags["GPS Coordinates"] = "%.5f, %.5f".format(latLong[0], latLong[1])
                    gpsLocation = reverseGeocode(latLong[0], latLong[1])
                }
            }

            val inputImage = InputImage.fromFilePath(context, uri)
            val labelsDeferred = async { labelImageOnDevice(inputImage) }
            val textDeferred = async { recognizeTextOnDevice(inputImage) }

            val labels = labelsDeferred.await()
            val ocrText = textDeferred.await()
            val ips = ipv4Regex.findAll(ocrText).map { it.value }.distinct().take(10).toList()
            val ipLocations = ips.map { lookupIpLocation(it) }

            ImageAnalysisResult(
                fileName = uri.lastPathSegment ?: "Uploaded Image",
                exifTags = exifTags,
                gpsLocation = gpsLocation,
                detectedLabels = labels,
                extractedText = ocrText.take(600),
                detectedIps = ips,
                ipLocations = ipLocations
            )
        } catch (e: Exception) {
            ImageAnalysisResult("Uploaded Image", error = e.message ?: "Failed to analyze image.")
        }
    }

    fun computeCorrelations(
        matches: List<UsernameMatch>,
        enrichments: List<PublicEnrichmentItem>
    ): List<CorrelationFinding> {
        val findings = mutableListOf<CorrelationFinding>()
        val gh = enrichments.firstOrNull { it.source == "GitHub" }?.fields.orEmpty()
        val kb = enrichments.firstOrNull { it.source == "Keybase" }?.fields.orEmpty()
        val devto = enrichments.firstOrNull { it.source == "Dev.to" }?.fields.orEmpty()

        kb["verified_proofs"]?.let {
            findings.add(CorrelationFinding("HIGH", "Keybase verified public proofs: $it"))
        }
        val ghBlog = gh["blog"]?.trim()?.lowercase(Locale.US)?.trimEnd('/')
        val devBlog = devto["website_url"]?.trim()?.lowercase(Locale.US)?.trimEnd('/')
        if (!ghBlog.isNullOrEmpty() && ghBlog == devBlog) {
            findings.add(CorrelationFinding("HIGH", "GitHub and Dev.to share the same website: ${gh["blog"]}"))
        }
        gh["twitter_username"]?.let {
            findings.add(CorrelationFinding("MEDIUM", "GitHub profile links to X/Twitter @$it"))
        }
        val foundMatches = matches.filter { it.isFound }
        val foundUrls = foundMatches.map { it.finalUrl.lowercase(Locale.US) }
        foundMatches.forEach { m ->
            val links = ((m.metadata["public_links"] ?: "") + " " + (m.metadata["ld_sameAs"] ?: "")).lowercase(Locale.US)
            foundUrls.filter { it != m.finalUrl.lowercase(Locale.US) && links.contains(it) }
                .forEach { target ->
                    findings.add(CorrelationFinding("HIGH", "${m.platform} links directly to $target."))
                }
        }
        for (i in foundMatches.indices) {
            val b1 = foundMatches[i].metadata["bio"]?.trim()?.lowercase(Locale.US).orEmpty()
            if (b1.length >= 18) {
                for (j in i + 1 until foundMatches.size) {
                    val b2 = foundMatches[j].metadata["bio"]?.trim()?.lowercase(Locale.US).orEmpty()
                    if (b2.length >= 18 && (b1 == b2 || b1.take(32) in b2 || b2.take(32) in b1)) {
                        findings.add(
                            CorrelationFinding("HIGH", "Matching bio text on ${foundMatches[i].platform} and ${foundMatches[j].platform}")
                        )
                    }
                }
            }
            val h1 = foundMatches[i].metadata["avatar_ahash"]
            if (h1 != null) {
                for (j in i + 1 until foundMatches.size) {
                    val h2 = foundMatches[j].metadata["avatar_ahash"]
                    if (h2 != null && hammingDistanceHex(h1, h2) <= 4) {
                        findings.add(
                            CorrelationFinding("HIGH", "Identical/matching avatar perceptual hash on ${foundMatches[i].platform} and ${foundMatches[j].platform}")
                        )
                    }
                }
            }
        }
        return findings.distinctBy { it.detail }
    }

    fun toJsonReport(report: OsintReport): String {
        val root = JSONObject()
        root.put("target", report.targetLabel)
        root.put("username_recon", JSONArray().apply {
            report.usernameMatches.forEach { m ->
                put(JSONObject().apply {
                    put("handle", m.handle)
                    put("category", m.category)
                    put("platform", m.platform)
                    put("status", m.status)
                    put("confidence", m.confidence)
                    put("final_url", m.finalUrl)
                    put("is_found", m.isFound)
                    put("is_unverified", m.isUnverified)
                    m.reason?.let { put("reason", it) }
                    put("metadata", JSONObject(m.metadata))
                })
            }
        })
        root.put("public_enrichments", JSONArray().apply {
            report.enrichments.forEach { e ->
                put(JSONObject().apply {
                    put("source", e.source)
                    put("fields", JSONObject(e.fields))
                })
            }
        })
        root.put("profile_dossiers", JSONArray().apply {
            report.dossiers.forEach { d ->
                put(JSONObject().apply {
                    put("platform", d.platform)
                    put("handle", d.handle)
                    put("status", d.status)
                    put("confidence", d.confidence)
                    put("profile_url", d.profileUrl)
                    put("display_name", d.displayName)
                    put("is_verified", d.isVerified)
                    put("bio", d.bio)
                    put("avatar_url", d.avatarUrl)
                    d.avatarAHash?.let { put("avatar_ahash", it) }
                    put("external_links", JSONArray(d.externalLinks))
                    put("followers_count", d.followersCount)
                    put("following_count", d.followingCount)
                    put("posts_or_karma_count", d.postsOrKarmaCount)
                    put("posts_count_label", d.postsCountLabel)
                    put("posts", JSONArray().apply {
                        d.posts.forEach { p ->
                            put(JSONObject().apply {
                                put("platform", p.platform)
                                put("title", p.title)
                                put("caption", p.caption)
                                put("timestamp", p.timestamp)
                                put("likes_count", p.likesCount)
                                put("comments_count", p.commentsCount)
                                put("shares_count", p.sharesCount)
                                put("media_thumbnail_url", p.mediaThumbnailUrl)
                                put("post_url", p.postUrl)
                                put("is_pinned", p.isPinned)
                            })
                        }
                    })
                    put("highlights", JSONArray().apply {
                        d.highlights.forEach { h ->
                            put(JSONObject().apply {
                                put("platform", h.platform)
                                put("title", h.title)
                                put("kind", h.kind)
                                put("media_url", h.mediaUrl)
                                put("url", h.url)
                            })
                        }
                    })
                    put("raw_fields", JSONObject(d.rawFields))
                })
            }
        })
        root.put("network_signals", JSONObject().apply {
            put("top_mentioned_handles", JSONArray().apply {
                report.networkSignals.topMentionedHandles.forEach { m ->
                    put(JSONObject().put("handle", m.handle).put("count", m.count))
                }
            })
            put("extracted_emails", JSONArray(report.networkSignals.extractedEmails))
            put("extracted_domains", JSONArray(report.networkSignals.extractedDomains))
        })
        root.put("correlations", JSONArray().apply {
            report.correlations.forEach { c ->
                put(JSONObject().apply {
                    put("confidence", c.confidence)
                    put("detail", c.detail)
                })
            }
        })
        report.domainRecon?.let { d ->
            root.put("domain_recon", JSONObject().apply {
                put("domain", d.domain)
                put("dns_a", JSONArray(d.dnsA))
                put("dns_mx", JSONArray(d.dnsMx))
                put("rdap", JSONObject(d.rdapSummary))
                put("subdomains", JSONArray(d.subdomains))
            })
        }
        report.emailRecon?.let { em ->
            root.put("email_recon", JSONObject().apply {
                put("email", em.email)
                put("mail_provider", em.mailProvider)
                put("gravatar_name", em.gravatarName)
                put("gravatar_bio", em.gravatarBio)
                put("gravatar_location", em.gravatarLocation)
                put("gravatar_url", em.gravatarUrl)
                em.hibpBreaches?.let { put("hibp_breaches", JSONArray(it)) }
                put("error", em.error)
            })
        }
        if (report.googleDorks.isNotEmpty()) {
            root.put("google_dorks", JSONArray().apply {
                report.googleDorks.forEach { d ->
                    put(JSONObject().apply {
                        put("category", d.category)
                        put("title", d.title)
                        put("link", d.link)
                        put("snippet", d.snippet)
                    })
                }
            })
        }
        report.phoneMetadata?.let { ph ->
            root.put("phone_recon", JSONObject().apply {
                put("e164", ph.e164)
                put("international", ph.international)
                put("country", ph.country)
                put("region_code", ph.regionCode)
                put("line_type", ph.lineType)
                put("error", ph.error)
            })
        }
        report.ipRecon?.let { ip ->
            root.put("ip_recon", JSONObject().apply {
                put("ip", ip.ip)
                put("country", ip.country)
                put("region", ip.region)
                put("city", ip.city)
                put("isp", ip.isp)
                put("org", ip.org)
                put("asn", ip.asn)
                put("lat_lon", ip.latLon)
                put("is_private", ip.isPrivate)
                put("error", ip.error)
            })
        }
        report.imageAnalysis?.let { img ->
            root.put("image_analysis", JSONObject().apply {
                put("file", img.fileName)
                put("gps_location", img.gpsLocation)
                put("labels", JSONArray(img.detectedLabels))
                put("extracted_text", img.extractedText)
                put("detected_ips", JSONArray(img.detectedIps))
                put("exif", JSONObject(img.exifTags))
                put("error", img.error)
            })
        }
        return root.toString(2)
    }

    private fun jsonToStringMap(obj: JSONObject?): Map<String, String> {
        if (obj == null) return emptyMap()
        val out = linkedMapOf<String, String>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            out[k] = obj.optString(k)
        }
        return out
    }

    private fun jsonArrayToStringList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotEmpty() }
    }

    fun fromJsonReport(rawJson: String): OsintReport? {
        return try {
            val root = JSONObject(rawJson)
            val target = root.optString("target", "Saved OSINT Scan")

            val matches = mutableListOf<UsernameMatch>()
            root.optJSONArray("username_recon")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val status = o.optString("status")
                    matches.add(
                        UsernameMatch(
                            handle = o.optString("handle"),
                            platform = o.optString("platform"),
                            category = o.optString("category"),
                            status = status,
                            confidence = o.optString("confidence"),
                            finalUrl = o.optString("final_url"),
                            isFound = o.optBoolean("is_found", status == "FOUND"),
                            isUnverified = o.optBoolean("is_unverified", status == "UNVERIFIED"),
                            reason = o.optString("reason").takeIf { it.isNotEmpty() && it != "null" },
                            metadata = jsonToStringMap(o.optJSONObject("metadata"))
                        )
                    )
                }
            }

            val enrichments = mutableListOf<PublicEnrichmentItem>()
            root.optJSONArray("public_enrichments")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    enrichments.add(PublicEnrichmentItem(o.optString("source"), jsonToStringMap(o.optJSONObject("fields"))))
                }
            }

            val dossiers = mutableListOf<ProfileDossier>()
            root.optJSONArray("profile_dossiers")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val d = arr.optJSONObject(i) ?: continue
                    val posts = mutableListOf<ProfilePost>()
                    d.optJSONArray("posts")?.let { pArr ->
                        for (j in 0 until pArr.length()) {
                            val p = pArr.optJSONObject(j) ?: continue
                            posts.add(
                                ProfilePost(
                                    platform = p.optString("platform"),
                                    title = p.optString("title"),
                                    caption = p.optString("caption"),
                                    timestamp = p.optString("timestamp"),
                                    likesCount = p.optInt("likes_count", 0),
                                    commentsCount = p.optInt("comments_count", 0),
                                    sharesCount = p.optInt("shares_count", 0),
                                    mediaThumbnailUrl = p.optString("media_thumbnail_url"),
                                    postUrl = p.optString("post_url"),
                                    isPinned = p.optBoolean("is_pinned", false)
                                )
                            )
                        }
                    }
                    val highlights = mutableListOf<ProfileHighlight>()
                    d.optJSONArray("highlights")?.let { hArr ->
                        for (j in 0 until hArr.length()) {
                            val h = hArr.optJSONObject(j) ?: continue
                            highlights.add(
                                ProfileHighlight(
                                    platform = h.optString("platform"),
                                    title = h.optString("title"),
                                    kind = h.optString("kind"),
                                    mediaUrl = h.optString("media_url"),
                                    url = h.optString("url")
                                )
                            )
                        }
                    }
                    dossiers.add(
                        ProfileDossier(
                            platform = d.optString("platform"),
                            handle = d.optString("handle"),
                            status = d.optString("status"),
                            confidence = d.optString("confidence"),
                            profileUrl = d.optString("profile_url"),
                            displayName = d.optString("display_name"),
                            isVerified = d.optBoolean("is_verified", false),
                            bio = d.optString("bio"),
                            avatarUrl = d.optString("avatar_url"),
                            avatarAHash = d.optString("avatar_ahash").takeIf { it.isNotEmpty() && it != "null" },
                            externalLinks = jsonArrayToStringList(d.optJSONArray("external_links")),
                            followersCount = d.optString("followers_count"),
                            followingCount = d.optString("following_count"),
                            postsOrKarmaCount = d.optString("posts_or_karma_count"),
                            postsCountLabel = d.optString("posts_count_label", "Posts"),
                            posts = posts,
                            highlights = highlights,
                            rawFields = jsonToStringMap(d.optJSONObject("raw_fields"))
                        )
                    )
                }
            }

            val signalsObj = root.optJSONObject("network_signals")
            val topHandles = mutableListOf<NetworkSignalHandle>()
            signalsObj?.optJSONArray("top_mentioned_handles")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    topHandles.add(NetworkSignalHandle(o.optString("handle"), o.optInt("count", 1)))
                }
            }
            val signals = NetworkSignals(
                topMentionedHandles = topHandles,
                extractedEmails = jsonArrayToStringList(signalsObj?.optJSONArray("extracted_emails")),
                extractedDomains = jsonArrayToStringList(signalsObj?.optJSONArray("extracted_domains"))
            )

            val correlations = mutableListOf<CorrelationFinding>()
            root.optJSONArray("correlations")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    correlations.add(CorrelationFinding(o.optString("confidence"), o.optString("detail")))
                }
            }

            val domainRecon = root.optJSONObject("domain_recon")?.let { d ->
                DomainReconResult(
                    domain = d.optString("domain"),
                    dnsA = jsonArrayToStringList(d.optJSONArray("dns_a")),
                    dnsMx = jsonArrayToStringList(d.optJSONArray("dns_mx")),
                    rdapSummary = jsonToStringMap(d.optJSONObject("rdap")),
                    subdomains = jsonArrayToStringList(d.optJSONArray("subdomains"))
                )
            }

            val emailRecon = root.optJSONObject("email_recon")?.let { em ->
                EmailReconResult(
                    email = em.optString("email").takeIf { it.isNotEmpty() && it != "null" },
                    mailProvider = em.optString("mail_provider").takeIf { it.isNotEmpty() && it != "null" },
                    gravatarName = em.optString("gravatar_name").takeIf { it.isNotEmpty() && it != "null" },
                    gravatarBio = em.optString("gravatar_bio").takeIf { it.isNotEmpty() && it != "null" },
                    gravatarLocation = em.optString("gravatar_location").takeIf { it.isNotEmpty() && it != "null" },
                    gravatarUrl = em.optString("gravatar_url").takeIf { it.isNotEmpty() && it != "null" },
                    hibpBreaches = em.optJSONArray("hibp_breaches")?.let { jsonArrayToStringList(it) },
                    error = em.optString("error").takeIf { it.isNotEmpty() && it != "null" }
                )
            }

            val dorks = mutableListOf<GoogleDorkResult>()
            root.optJSONArray("google_dorks")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    dorks.add(GoogleDorkResult(o.optString("category"), o.optString("title"), o.optString("link"), o.optString("snippet")))
                }
            }

            val phone = root.optJSONObject("phone_recon")?.let { ph ->
                PhoneMetadata(
                    e164 = ph.optString("e164").takeIf { it.isNotEmpty() && it != "null" },
                    international = ph.optString("international").takeIf { it.isNotEmpty() && it != "null" },
                    country = ph.optString("country").takeIf { it.isNotEmpty() && it != "null" },
                    regionCode = ph.optString("region_code").takeIf { it.isNotEmpty() && it != "null" },
                    lineType = ph.optString("line_type").takeIf { it.isNotEmpty() && it != "null" },
                    error = ph.optString("error").takeIf { it.isNotEmpty() && it != "null" }
                )
            }

            val ipRecon = root.optJSONObject("ip_recon")?.let { ip ->
                IpGeoResult(
                    ip = ip.optString("ip"),
                    country = ip.optString("country").takeIf { it.isNotEmpty() && it != "null" },
                    region = ip.optString("region").takeIf { it.isNotEmpty() && it != "null" },
                    city = ip.optString("city").takeIf { it.isNotEmpty() && it != "null" },
                    isp = ip.optString("isp").takeIf { it.isNotEmpty() && it != "null" },
                    org = ip.optString("org").takeIf { it.isNotEmpty() && it != "null" },
                    asn = ip.optString("asn").takeIf { it.isNotEmpty() && it != "null" },
                    latLon = ip.optString("lat_lon").takeIf { it.isNotEmpty() && it != "null" },
                    isPrivate = ip.optBoolean("is_private", false),
                    error = ip.optString("error").takeIf { it.isNotEmpty() && it != "null" }
                )
            }

            val imgAnalysis = root.optJSONObject("image_analysis")?.let { img ->
                ImageAnalysisResult(
                    fileName = img.optString("file"),
                    exifTags = jsonToStringMap(img.optJSONObject("exif")),
                    gpsLocation = img.optString("gps_location").takeIf { it.isNotEmpty() && it != "null" },
                    detectedLabels = jsonArrayToStringList(img.optJSONArray("labels")),
                    extractedText = img.optString("extracted_text"),
                    detectedIps = jsonArrayToStringList(img.optJSONArray("detected_ips")),
                    error = img.optString("error").takeIf { it.isNotEmpty() && it != "null" }
                )
            }

            OsintReport(
                targetLabel = target,
                usernameMatches = matches,
                enrichments = enrichments,
                dossiers = dossiers,
                networkSignals = signals,
                correlations = correlations,
                domainRecon = domainRecon,
                emailRecon = emailRecon,
                ipRecon = ipRecon,
                phoneMetadata = phone,
                googleDorks = dorks,
                imageAnalysis = imgAnalysis
            )
        } catch (_: Exception) {
            null
        }
    }

    fun toHtmlSummary(report: OsintReport): String {
        val foundRows = report.usernameMatches.filter { it.isFound }.joinToString("") {
            "<li><b>${it.platform}</b> (${it.handle}): <a href='${it.finalUrl}'>${it.finalUrl}</a></li>"
        }
        return """
            <html><body style="font-family:sans-serif;background:#0b1120;color:#e2e8f0;padding:16px;">
            <h2 style="color:#38bdf8;">Social OSINT Report: ${report.targetLabel}</h2>
            <h3>Found Profiles</h3><ul>$foundRows</ul>
            <h3>Raw JSON</h3><pre>${toJsonReport(report)}</pre>
            </body></html>
        """.trimIndent()
    }

    private const val GITHUB_LATEST_RELEASE_API =
        "https://api.github.com/repos/omranjeet2007-design/SocialOSINT/releases/latest"

    fun getCurrentVersionName(context: Context): String {
        return try {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            info.versionName ?: "1.0.0"
        } catch (_: Exception) {
            "1.0.0"
        }
    }

    fun getCurrentVersionCode(context: Context): Long {
        return try {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            PackageInfoCompat.getLongVersionCode(info)
        } catch (_: Exception) {
            1L
        }
    }

    private fun parseTagVersionCode(tag: String): Long? {
        val lastSeg = tag.removePrefix("v").substringAfterLast(".").toLongOrNull()
        return lastSeg
    }

    private fun isNewerVersionName(latest: String, current: String): Boolean {
        val lParts = latest.removePrefix("v").split(".").mapNotNull { it.toIntOrNull() }
        val cParts = current.removePrefix("v").split(".").mapNotNull { it.toIntOrNull() }
        val maxLen = maxOf(lParts.size, cParts.size)
        for (i in 0 until maxLen) {
            val l = lParts.getOrElse(i) { 0 }
            val c = cParts.getOrElse(i) { 0 }
            if (l > c) return true
            if (l < c) return false
        }
        return false
    }

    suspend fun checkForAppUpdate(context: Context): AppUpdateInfo? = withContext(Dispatchers.IO) {
        val currentName = getCurrentVersionName(context)
        val currentCode = getCurrentVersionCode(context)
        val release = fetchJson(GITHUB_LATEST_RELEASE_API) ?: return@withContext null
        val tag = release.optString("tag_name").removePrefix("v").trim()
        val assets = release.optJSONArray("assets") ?: return@withContext null

        var apkUrl: String? = null
        var versionJsonUrl: String? = null
        for (i in 0 until assets.length()) {
            val asset = assets.optJSONObject(i) ?: continue
            val name = asset.optString("name")
            if (name.endsWith(".apk")) apkUrl = asset.optString("browser_download_url")
            if (name == "version.json") versionJsonUrl = asset.optString("browser_download_url")
        }
        if (apkUrl.isNullOrEmpty()) return@withContext null

        var latestCode = parseTagVersionCode(tag) ?: 0L
        var latestName = tag.ifEmpty { "1.0.0" }
        if (!versionJsonUrl.isNullOrEmpty()) {
            fetchJson(versionJsonUrl)?.let { vJson ->
                val vc = vJson.optLong("versionCode", 0L)
                if (vc > 0L) latestCode = vc
                val vn = vJson.optString("versionName")
                if (vn.isNotEmpty()) latestName = vn
            }
        }

        val hasNewerCode = latestCode > currentCode
        val hasNewerName = latestCode == 0L && isNewerVersionName(latestName, currentName)
        if (!hasNewerCode && !hasNewerName) return@withContext null

        AppUpdateInfo(
            currentVersionName = currentName,
            currentVersionCode = currentCode,
            latestVersionName = latestName,
            latestVersionCode = latestCode,
            releaseNotes = release.optString("body").ifBlank { "New build v$latestName (build $latestCode) available on GitHub Releases." },
            apkDownloadUrl = apkUrl
        )
    }

    suspend fun downloadAndInstallApk(
        context: Context,
        apkUrl: String,
        onProgress: (Int) -> Unit
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            updatesDir.listFiles()?.forEach { it.delete() }
            val apkFile = File(updatesDir, "social-osint-update.apk")
            val request = Request.Builder().url(apkUrl).build()

            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("Download failed: HTTP ${resp.code}"))
                }
                val body = resp.body ?: return@withContext Result.failure(IllegalStateException("Empty response"))
                val total = body.contentLength().coerceAtLeast(1L)
                body.byteStream().use { input ->
                    apkFile.outputStream().use { output ->
                        val buffer = ByteArray(8192)
                        var downloaded = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            onProgress(((downloaded * 100) / total).toInt().coerceIn(0, 100))
                        }
                    }
                }
            }

            val apkUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            withContext(Dispatchers.Main) {
                context.startActivity(installIntent)
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private const val LEGACY_VAULT_PREFS = "osint_target_vault"

    suspend fun migrateLegacyVaultIfNeeded(context: Context) = withContext(Dispatchers.IO) {
        val prefs = context.getSharedPreferences(LEGACY_VAULT_PREFS, Context.MODE_PRIVATE)
        val raw = prefs.getString("dossiers", null) ?: return@withContext
        try {
            val arr = JSONArray(raw)
            val dao = OsintDatabase.getInstance(context).savedScanDao()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                dao.insertScan(
                    SavedScanEntity(
                        targetLabel = obj.optString("label", "OSINT Scan"),
                        savedAtTimestamp = obj.optString("id").toLongOrNull() ?: System.currentTimeMillis(),
                        savedAtDisplay = obj.optString("savedAt", ""),
                        summary = obj.optString("summary", ""),
                        profilesFoundCount = 0,
                        reportJson = obj.optString("jsonReport", "{}")
                    )
                )
            }
            prefs.edit().remove("dossiers").apply()
        } catch (_: Exception) {
        }
    }

    suspend fun saveScanToRoom(context: Context, report: OsintReport): Long = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val ts = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(now))
        val foundCount = report.usernameMatches.count { it.isFound }
        val summary = buildString {
            append("$foundCount profiles")
            if (report.dossiers.any { it.posts.isNotEmpty() }) append(", posts")
            if (report.enrichments.isNotEmpty()) append(", ${report.enrichments.size} APIs")
            if (report.domainRecon != null) append(", domain")
            if (report.emailRecon != null) append(", email")
            if (report.ipRecon != null) append(", IP")
            if (report.phoneMetadata != null) append(", phone")
            if (report.imageAnalysis != null) append(", photo AI")
        }
        val entity = SavedScanEntity(
            targetLabel = report.targetLabel.ifBlank { "OSINT Scan" },
            savedAtTimestamp = now,
            savedAtDisplay = ts,
            summary = summary,
            profilesFoundCount = foundCount,
            reportJson = toJsonReport(report)
        )
        OsintDatabase.getInstance(context).savedScanDao().insertScan(entity)
    }

    suspend fun deleteScanFromRoom(context: Context, id: Long) = withContext(Dispatchers.IO) {
        OsintDatabase.getInstance(context).savedScanDao().deleteScanById(id)
    }

    suspend fun clearAllScansFromRoom(context: Context) = withContext(Dispatchers.IO) {
        OsintDatabase.getInstance(context).savedScanDao().clearAllScans()
    }

    private const val API_KEYS_PREFS = "osint_api_keys_encrypted"

    private fun getSecurePrefs(context: Context): SharedPreferences {
        return try {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context,
                API_KEYS_PREFS,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (_: Exception) {
            context.getSharedPreferences("osint_api_keys", Context.MODE_PRIVATE)
        }
    }

    fun saveApiKeys(context: Context, config: ApiKeysConfig) {
        getSecurePrefs(context).edit()
            .putString("githubToken", config.githubToken.trim())
            .putString("googleApiKey", config.googleApiKey.trim())
            .putString("googleCx", config.googleCx.trim())
            .putString("hibpApiKey", config.hibpApiKey.trim())
            .putString("igAccessToken", config.igAccessToken.trim())
            .putString("igBusinessId", config.igBusinessId.trim())
            .putString("apifyApiToken", config.apifyApiToken.trim())
            .putString("scraperApiKey", config.scraperApiKey.trim())
            .putString("redditClientId", config.redditClientId.trim())
            .putString("redditClientSecret", config.redditClientSecret.trim())
            .apply()
    }

    fun loadApiKeys(context: Context): ApiKeysConfig {
        val prefs = getSecurePrefs(context)
        return ApiKeysConfig(
            githubToken = prefs.getString("githubToken", "") ?: "",
            googleApiKey = prefs.getString("googleApiKey", "") ?: "",
            googleCx = prefs.getString("googleCx", "") ?: "",
            hibpApiKey = prefs.getString("hibpApiKey", "") ?: "",
            igAccessToken = prefs.getString("igAccessToken", "") ?: "",
            igBusinessId = prefs.getString("igBusinessId", "") ?: "",
            apifyApiToken = prefs.getString("apifyApiToken", "") ?: "",
            scraperApiKey = prefs.getString("scraperApiKey", "") ?: "",
            redditClientId = prefs.getString("redditClientId", "") ?: "",
            redditClientSecret = prefs.getString("redditClientSecret", "") ?: ""
        )
    }

    suspend fun runGoogleDorks(
        target: String,
        isPhone: Boolean,
        apiKey: String,
        cx: String
    ): List<GoogleDorkResult> = withContext(Dispatchers.IO) {
        if (apiKey.isBlank() || cx.isBlank()) return@withContext emptyList()
        val queries = if (isPhone) {
            listOf(
                "Exact Phone Match" to "\"$target\"",
                "Social & Paste Mentions" to "\"$target\" (site:pastebin.com OR site:instagram.com OR site:x.com OR site:linkedin.com)"
            )
        } else {
            listOf(
                "LinkedIn Indexed" to "site:linkedin.com/in/ \"$target\"",
                "X / Twitter Indexed" to "(site:x.com OR site:twitter.com) \"$target\"",
                "Instagram / Social Indexed" to "(site:instagram.com OR site:snapchat.com OR site:reddit.com) \"$target\""
            )
        }

        val results = mutableListOf<GoogleDorkResult>()
        queries.forEach { (category, query) ->
            val url = "https://www.googleapis.com/customsearch/v1" +
                "?key=${URLEncoder.encode(apiKey.trim(), "UTF-8")}" +
                "&cx=${URLEncoder.encode(cx.trim(), "UTF-8")}" +
                "&q=${URLEncoder.encode(query, "UTF-8")}&num=5"
            fetchJson(url)?.optJSONArray("items")?.let { items ->
                for (i in 0 until items.length()) {
                    val item = items.optJSONObject(i) ?: continue
                    results.add(
                        GoogleDorkResult(
                            category = category,
                            title = item.optString("title"),
                            link = item.optString("link"),
                            snippet = item.optString("snippet").replace("\n", " ").trim()
                        )
                    )
                }
            }
        }
        results
    }

    fun exportTextToPdfUri(context: Context, title: String, contentText: String): Uri {
        val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safeName = title.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(32).ifEmpty { "osint_report" }
        val pdfFile = File(exportsDir, "${safeName}_${System.currentTimeMillis()}.pdf")

        val doc = PdfDocument()
        val pageWidth = 595
        val pageHeight = 842
        val margin = 40f
        val maxLineWidth = pageWidth - (margin * 2)

        val titlePaint = Paint().apply {
            color = Color.rgb(3, 105, 161)
            textSize = 16f
            isFakeBoldText = true
            isAntiAlias = true
        }
        val bodyPaint = Paint().apply {
            color = Color.rgb(15, 23, 42)
            textSize = 10f
            isAntiAlias = true
        }

        var pageNum = 1
        var page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
        var canvas = page.canvas
        var y = margin + 16f

        canvas.drawText("Social OSINT Report: $title", margin, y, titlePaint)
        y += 24f

        val rawLines = contentText.lines()
        for (raw in rawLines) {
            var remaining = raw
            do {
                val count = bodyPaint.breakText(remaining, true, maxLineWidth, null)
                val chunk = if (count > 0) remaining.substring(0, count) else ""
                remaining = if (count > 0) remaining.substring(count) else ""

                if (y > pageHeight - margin) {
                    doc.finishPage(page)
                    pageNum++
                    page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
                    canvas = page.canvas
                    y = margin + 12f
                }
                canvas.drawText(chunk, margin, y, bodyPaint)
                y += 14f
            } while (remaining.isNotEmpty())
        }

        doc.finishPage(page)
        pdfFile.outputStream().use { out -> doc.writeTo(out) }
        doc.close()

        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", pdfFile)
    }
}
