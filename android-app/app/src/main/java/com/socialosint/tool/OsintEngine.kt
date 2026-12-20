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
import android.os.Build
import androidx.core.content.FileProvider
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
import kotlin.coroutines.resume
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit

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

data class SavedTargetDossier(
    val id: String,
    val label: String,
    val savedAt: String,
    val summary: String,
    val jsonReport: String
)

data class ApiKeysConfig(
    val githubToken: String = "",
    val googleApiKey: String = "",
    val googleCx: String = "",
    val hibpApiKey: String = "",
    val igAccessToken: String = "",
    val igBusinessId: String = ""
)

data class GoogleDorkResult(
    val category: String,
    val title: String,
    val link: String,
    val snippet: String
)

data class AppUpdateInfo(
    val currentVersion: String,
    val latestVersion: String,
    val releaseNotes: String,
    val apkDownloadUrl: String
)

data class OsintReport(
    val targetLabel: String,
    val usernameMatches: List<UsernameMatch> = emptyList(),
    val enrichments: List<PublicEnrichmentItem> = emptyList(),
    val correlations: List<CorrelationFinding> = emptyList(),
    val domainRecon: DomainReconResult? = null,
    val emailRecon: EmailReconResult? = null,
    val accountChecks: List<AccountCheckResult> = emptyList(),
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
        SiteRule("Snapchat", "https://www.snapchat.com/add/{}", "Social"),
        SiteRule("Reddit", "https://www.reddit.com/user/{}", "Social", errorText = "Sorry, nobody on Reddit goes by that name.", redirectContains = "/login"),
        SiteRule("Bluesky", "https://bsky.app/profile/{}.bsky.social", "Social"),
        SiteRule("Pinterest", "https://www.pinterest.com/{}/", "Social"),
        SiteRule("GitHub", "https://github.com/{}", "Developer"),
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
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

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
        concurrency: Int = 6
    ): List<UsernameMatch> = coroutineScope {
        val activeSites = if (selectedCategory == "All") sites else sites.filter { it.category == selectedCategory }
        val semaphore = Semaphore(concurrency)
        handles.flatMap { handle ->
            val encoded = withContext(Dispatchers.IO) { URLEncoder.encode(handle, "UTF-8") }
            activeSites.map { site ->
                async(Dispatchers.IO) {
                    semaphore.withPermit {
                        checkSite(handle, encoded, site, extractMeta)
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
        "page not found",
        "user not found",
        "profile could not be found",
        "nobody on reddit goes by that name",
        "no such user",
        "this account doesn't exist",
        "sorry, this page isn't available"
    )
    private val loginWallMarkers = listOf("/accounts/login", "/login", "/users/sign_in", "/challenge")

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

    private suspend fun checkSite(
        handle: String,
        encodedHandle: String,
        site: SiteRule,
        extractMeta: Boolean
    ): UsernameMatch {
        val targetUrl = site.urlTemplate.replace("{}", encodedHandle)
        val handleLow = handle.trim().lowercase(Locale.US)
        var lastError = "Request failed"

        for (attempt in 0..1) {
            try {
                val request = Request.Builder()
                    .url(targetUrl)
                    .header("User-Agent", userAgents.random())
                    .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                    .header("Accept-Language", "en-US,en;q=0.9")
                    .build()

                client.newCall(request).execute().use { resp ->
                    val code = resp.code
                    val finalUrl = resp.request.url.toString()
                    val finalLow = finalUrl.lowercase(Locale.US)

                    if ((code == 429 || code == 503) && attempt == 0) {
                        val retryAfter = resp.header("Retry-After")?.toLongOrNull()?.coerceAtMost(8L) ?: 2L
                        delay(retryAfter * 1000L)
                        return@use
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

                    if (code in listOf(401, 403, 429)) {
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

                    val body = resp.body?.string().orEmpty()
                    val bodyLow = body.lowercase(Locale.US)
                    val isSoft404 = code != 200 ||
                        (site.errorText != null && bodyLow.contains(site.errorText.lowercase(Locale.US))) ||
                        soft404Phrases.any { it in bodyLow }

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

                    val metadata = if (extractMeta) extractMetadata(body) else emptyMap()
                    val ogTitleLow = metadata["og:title"]?.lowercase(Locale.US).orEmpty()
                    val canonicalLow = metadata["canonical_url"]?.lowercase(Locale.US).orEmpty()
                    val titleLow = metadata["title"]?.lowercase(Locale.US).orEmpty()

                    val signatureMatch = handleLow in ogTitleLow || handleLow in canonicalLow
                    val urlOrTitleMatch = handleLow in finalLow || handleLow in titleLow

                    if (!signatureMatch && !urlOrTitleMatch) {
                        return UsernameMatch(
                            handle, site.name, site.category,
                            status = "NOT_FOUND",
                            confidence = "LOW",
                            finalUrl = finalUrl,
                            isFound = false,
                            reason = "Username absent from og:title, canonical URL, and final URL"
                        )
                    }

                    val enrichedMeta = metadata.toMutableMap()
                    enrichedMeta["avatar_url"]?.let { avatarUrl ->
                        computeAvatarAHash(avatarUrl)?.let { ahash ->
                            enrichedMeta["avatar_ahash"] = ahash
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
                }
            } catch (e: Exception) {
                lastError = e.javaClass.simpleName
                if (attempt == 0) delay(600L)
            }
        }

        return UsernameMatch(handle, site.name, site.category, "ERROR ($lastError)", "LOW", targetUrl, false)
    }

    private fun extractMetadata(html: String): Map<String, String> {
        val doc = Jsoup.parse(html)
        val meta = linkedMapOf<String, String>()

        for (prop in listOf("og:title", "og:description", "og:image", "description")) {
            val el = doc.selectFirst("meta[property=$prop]") ?: doc.selectFirst("meta[name=$prop]")
            val content = el?.attr("content")?.trim()
            if (!content.isNullOrEmpty() && (prop != "description" || !meta.containsKey("og:description"))) {
                meta[prop] = content.take(240)
            }
        }

        meta["og:image"]?.let { meta["avatar_url"] = it }
        doc.selectFirst("link[rel~=\\bcanonical\\b]")?.attr("href")?.trim()?.takeIf { it.isNotEmpty() }?.let {
            meta["canonical_url"] = it.take(240)
        }
        meta["og:title"]?.let { meta["display_name"] = it.substringBefore("(").trim().take(120) }
        (meta["og:description"] ?: meta["description"])?.let { meta["bio"] = it }

        val descText = meta["og:description"] ?: meta["description"] ?: ""
        val igStatsRegex = Regex("""([\d.,]+[KMBkmb]?)\s+Followers?,\s*([\d.,]+[KMBkmb]?)\s+Following,\s*([\d.,]+[KMBkmb]?)\s+Posts?""", RegexOption.IGNORE_CASE)
        igStatsRegex.find(descText)?.let { m ->
            meta["public_followers"] = m.groupValues[1]
            meta["public_following"] = m.groupValues[2]
            meta["public_posts"] = m.groupValues[3]
        }

        val title = doc.title().trim()
        if (title.isNotEmpty() && !meta.containsKey("og:title")) meta["title"] = title.take(120)

        doc.select("script[type=application/ld+json]").forEach { script ->
            val raw = script.data().trim()
            if (raw.isNotEmpty()) {
                try {
                    val obj = if (raw.startsWith("[")) JSONArray(raw).optJSONObject(0) else JSONObject(raw)
                    if (obj != null) {
                        obj.optString("name").takeIf { it.isNotEmpty() && !meta.containsKey("ld_name") }?.let {
                            meta["ld_name"] = it.take(160)
                        }
                        obj.optString("description").takeIf { it.isNotEmpty() && !meta.containsKey("ld_description") }?.let {
                            meta["ld_description"] = it.take(240)
                        }
                        obj.optJSONArray("sameAs")?.let { arr ->
                            val same = (0 until arr.length().coerceAtMost(5)).mapNotNull { i ->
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

        val relMe = doc.select("a[rel~=\\bme\\b][href^=http]")
            .mapNotNull { it.attr("href").trim().takeIf { h -> h.isNotEmpty() } }
            .distinct().take(4)
        if (relMe.isNotEmpty()) meta["public_links"] = relMe.joinToString(", ")

        val mailto = doc.select("a[href^=mailto:]")
            .mapNotNull { it.attr("href").removePrefix("mailto:").substringBefore("?").trim().takeIf { e -> e.contains("@") } }
            .distinct().take(3)
        if (mailto.isNotEmpty()) meta["public_mailto"] = mailto.joinToString(", ")

        return meta
    }

    suspend fun fetchPublicEnrichments(
        username: String,
        keys: ApiKeysConfig = ApiKeysConfig()
    ): List<PublicEnrichmentItem> = withContext(Dispatchers.IO) {
        val clean = username.trim()
        val encoded = URLEncoder.encode(clean, "UTF-8")
        val items = mutableListOf<PublicEnrichmentItem>()

        // 1. GitHub (with optional Personal Access Token for higher rate limits)
        val ghHeaders = if (keys.githubToken.isNotBlank()) {
            mapOf("Authorization" to "Bearer ${keys.githubToken.trim()}")
        } else {
            emptyMap()
        }
        fetchJson("https://api.github.com/users/$encoded", ghHeaders)?.let { json ->
            val fields = linkedMapOf<String, String>()
            listOf("login", "name", "bio", "company", "location", "blog", "twitter_username", "email", "public_repos", "followers")
                .forEach { k ->
                    val v = json.optString(k)
                    if (v.isNotEmpty() && v != "null") fields[k] = v
                }
            if (fields.isNotEmpty()) items.add(PublicEnrichmentItem("GitHub", fields))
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

        // 3. Reddit
        fetchJson("https://www.reddit.com/user/$encoded/about.json")?.optJSONObject("data")?.let { d ->
            val fields = linkedMapOf<String, String>()
            if (d.has("name")) fields["name"] = d.optString("name")
            if (d.has("total_karma")) fields["total_karma"] = d.optInt("total_karma").toString()
            val desc = d.optJSONObject("subreddit")?.optString("public_description")
            if (!desc.isNullOrEmpty() && desc != "null") fields["bio"] = desc.take(180)
            if (fields.isNotEmpty()) items.add(PublicEnrichmentItem("Reddit", fields))
        }

        // 4. Bluesky
        val actor = if (clean.contains(".")) clean else "$clean.bsky.social"
        fetchJson("https://public.api.bsky.app/xrpc/app.bsky.actor.getProfile?actor=${URLEncoder.encode(actor, "UTF-8")}")?.let { d ->
            val fields = linkedMapOf<String, String>()
            listOf("handle", "displayName", "description", "followersCount", "postsCount").forEach { k ->
                val v = d.optString(k)
                if (v.isNotEmpty() && v != "null") fields[k] = v.take(180)
            }
            if (fields.isNotEmpty()) items.add(PublicEnrichmentItem("Bluesky", fields))
        }

        // 5. Dev.to
        fetchJson("https://dev.to/api/users/by_username?url=$encoded")?.let { d ->
            val fields = linkedMapOf<String, String>()
            listOf("username", "name", "summary", "location", "website_url", "joined_at").forEach { k ->
                val v = d.optString(k)
                if (v.isNotEmpty() && v != "null") fields[k] = v.take(180)
            }
            if (fields.isNotEmpty()) items.add(PublicEnrichmentItem("Dev.to", fields))
        }

        // 6. YouTube Data API v3 (uses Google API Key)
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

        // 7. Official Instagram Graph API (Business Discovery for public Business/Creator accounts)
        if (keys.igAccessToken.isNotBlank() && keys.igBusinessId.isNotBlank()) {
            val bdFields = "business_discovery.username($clean){username,name,biography,followers_count,follows_count,media_count,website}"
            val igUrl = "https://graph.facebook.com/v19.0/${URLEncoder.encode(keys.igBusinessId.trim(), "UTF-8")}" +
                "?fields=${URLEncoder.encode(bdFields, "UTF-8")}&access_token=${URLEncoder.encode(keys.igAccessToken.trim(), "UTF-8")}"
            fetchJson(igUrl)?.optJSONObject("business_discovery")?.let { bd ->
                val fields = linkedMapOf<String, String>()
                listOf("username", "name", "biography", "followers_count", "follows_count", "media_count", "website").forEach { k ->
                    val v = bd.optString(k)
                    if (v.isNotEmpty() && v != "null") fields[k] = v.take(200)
                }
                if (fields.isNotEmpty()) items.add(PublicEnrichmentItem("Instagram Business Discovery", fields))
            }
        }

        items
    }

    private fun fetchJson(url: String, extraHeaders: Map<String, String> = emptyMap()): JSONObject? {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", "SocialOsintTool-Android/2.0")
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
                .header("User-Agent", "SocialOsintTool-Android/2.0")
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
        return findings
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
                put("gravatar_url", em.gravatarUrl)
                em.hibpBreaches?.let { put("hibp_breaches", JSONArray(it)) }
                put("error", em.error)
            })
        }
        if (report.accountChecks.isNotEmpty()) {
            root.put("registered_accounts", JSONArray().apply {
                report.accountChecks.forEach { acc ->
                    put(JSONObject().apply {
                        put("name", acc.name)
                        put("domain", acc.domain)
                        put("category", acc.category)
                        put("method", acc.method)
                        put("status", acc.status)
                        put("emailRecovery", acc.emailRecovery)
                        put("phoneNumber", acc.phoneNumber)
                        acc.others?.let { put("others", JSONObject(it)) }
                        put("errorMessage", acc.errorMessage)
                    })
                }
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
                put("error", ip.error)
            })
        }
        report.imageAnalysis?.let { img ->
            root.put("image_analysis", JSONObject().apply {
                put("file", img.fileName)
                put("gps_location", img.gpsLocation)
                put("labels", JSONArray(img.detectedLabels))
                put("detected_ips", JSONArray(img.detectedIps))
                put("exif", JSONObject(img.exifTags))
                put("error", img.error)
            })
        }
        return root.toString(2)
    }

    fun toHtmlSummary(report: OsintReport): String {
        val foundRows = report.usernameMatches.filter { it.isFound }.joinToString("") {
            "<li><b>${it.platform}</b> (${it.handle}): <a href='${it.finalUrl}'>${it.finalUrl}</a></li>"
        }
        val accountRows = report.accountChecks.filter { it.status == "FOUND" }.joinToString("") { acc ->
            val extras = listOfNotNull(acc.emailRecovery, acc.phoneNumber, acc.others?.values?.joinToString(" | "))
                .joinToString(" • ")
            "<li><b>${acc.name}</b> (${acc.domain}, ${acc.category}) ${if (extras.isNotEmpty()) "- $extras" else ""}</li>"
        }
        return """
            <html><body style="font-family:sans-serif;background:#0b1120;color:#e2e8f0;padding:16px;">
            <h2 style="color:#38bdf8;">Social OSINT Report: ${report.targetLabel}</h2>
            <h3>Found Profiles</h3><ul>$foundRows</ul>
            <h3>Registered Accounts (${report.accountChecks.count { it.status == "FOUND" }} found / ${report.accountChecks.size} checked)</h3><ul>$accountRows</ul>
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

    private fun isNewerVersion(latest: String, current: String): Boolean {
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
        val current = getCurrentVersionName(context)
        val release = fetchJson(GITHUB_LATEST_RELEASE_API) ?: return@withContext null
        val tag = release.optString("tag_name").removePrefix("v").trim()
        if (tag.isEmpty() || !isNewerVersion(tag, current)) return@withContext null

        val assets = release.optJSONArray("assets") ?: return@withContext null
        var apkUrl: String? = null
        for (i in 0 until assets.length()) {
            val asset = assets.optJSONObject(i) ?: continue
            val name = asset.optString("name")
            if (name.endsWith(".apk")) {
                apkUrl = asset.optString("browser_download_url")
                break
            }
        }
        if (apkUrl.isNullOrEmpty()) return@withContext null

        AppUpdateInfo(
            currentVersion = current,
            latestVersion = tag,
            releaseNotes = release.optString("body").ifBlank { "New update available on GitHub." },
            apkDownloadUrl = apkUrl
        )
    }

    suspend fun downloadAndInstallApk(
        context: Context,
        apkUrl: String,
        onProgress: (Int) -> Unit
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val updatesDir = java.io.File(context.cacheDir, "updates").apply { mkdirs() }
            val apkFile = java.io.File(updatesDir, "app-debug.apk")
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

    private const val VAULT_PREFS = "osint_target_vault"

    fun saveDossier(context: Context, report: OsintReport) {
        val prefs = context.getSharedPreferences(VAULT_PREFS, Context.MODE_PRIVATE)
        val arr = try {
            JSONArray(prefs.getString("dossiers", "[]") ?: "[]")
        } catch (_: Exception) {
            JSONArray()
        }
        val id = System.currentTimeMillis().toString()
        val ts = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(java.util.Date())
        val summary = buildString {
            append("${report.usernameMatches.count { it.isFound }} profiles")
            if (report.enrichments.isNotEmpty()) append(", ${report.enrichments.size} APIs")
            if (report.domainRecon != null) append(", domain")
            if (report.emailRecon != null) append(", email")
            if (report.accountChecks.isNotEmpty()) append(", ${report.accountChecks.count { it.status == "FOUND" }}/${report.accountChecks.size} accounts")
            if (report.ipRecon != null) append(", IP")
            if (report.phoneMetadata != null) append(", phone")
            if (report.imageAnalysis != null) append(", photo AI")
        }
        val entry = JSONObject().apply {
            put("id", id)
            put("label", report.targetLabel.ifBlank { "OSINT Scan" })
            put("savedAt", ts)
            put("summary", summary)
            put("jsonReport", toJsonReport(report))
        }
        val updated = JSONArray()
        updated.put(entry)
        for (i in 0 until arr.length().coerceAtMost(29)) {
            updated.put(arr.getJSONObject(i))
        }
        prefs.edit().putString("dossiers", updated.toString()).apply()
    }

    fun loadDossiers(context: Context): List<SavedTargetDossier> {
        val prefs = context.getSharedPreferences(VAULT_PREFS, Context.MODE_PRIVATE)
        return try {
            val arr = JSONArray(prefs.getString("dossiers", "[]") ?: "[]")
            (0 until arr.length()).map { i ->
                val obj = arr.getJSONObject(i)
                SavedTargetDossier(
                    id = obj.optString("id"),
                    label = obj.optString("label"),
                    savedAt = obj.optString("savedAt"),
                    summary = obj.optString("summary"),
                    jsonReport = obj.optString("jsonReport")
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun deleteDossier(context: Context, id: String) {
        val prefs = context.getSharedPreferences(VAULT_PREFS, Context.MODE_PRIVATE)
        val arr = try {
            JSONArray(prefs.getString("dossiers", "[]") ?: "[]")
        } catch (_: Exception) {
            return
        }
        val updated = JSONArray()
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            if (obj.optString("id") != id) updated.put(obj)
        }
        prefs.edit().putString("dossiers", updated.toString()).apply()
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
            igBusinessId = prefs.getString("igBusinessId", "") ?: ""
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

    fun hasAcceptedAccountCheckNotice(context: Context): Boolean =
        getSecurePrefs(context).getBoolean("acceptedAccountNotice", false)

    fun setAcceptedAccountCheckNotice(context: Context) {
        getSecurePrefs(context).edit().putBoolean("acceptedAccountNotice", true).apply()
    }

    fun clearDossiers(context: Context) {
        context.getSharedPreferences(VAULT_PREFS, Context.MODE_PRIVATE)
            .edit().putString("dossiers", "[]").apply()
    }

    fun exportTextToPdfUri(context: Context, title: String, contentText: String): Uri {
        val exportsDir = java.io.File(context.cacheDir, "exports").apply { mkdirs() }
        val safeName = title.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(32).ifEmpty { "osint_report" }
        val pdfFile = java.io.File(exportsDir, "${safeName}_${System.currentTimeMillis()}.pdf")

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
