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
import com.google.i18n.phonenumbers.PhoneNumberToCarrierMapper
import com.google.i18n.phonenumbers.PhoneNumberToTimeZonesMapper
import com.google.i18n.phonenumbers.PhoneNumberUtil
import com.google.i18n.phonenumbers.geocoding.PhoneNumberOfflineGeocoder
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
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
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

data class SiteRule(
    val name: String,
    val urlTemplate: String,
    val category: String,
    val prettyUrlTemplate: String = urlTemplate,
    val eCode: Int = 200,
    val eStrings: List<String> = emptyList(),
    val mCode: Int = 404,
    val mStrings: List<String> = emptyList(),
    val loginRedirectContains: List<String> = emptyList(),
    val redirectNotFoundContains: List<String> = emptyList(),
    val scrapeDisabled: Boolean = false
)

data class EvidenceItem(
    val kind: String,
    val description: String,
    val sourceUrl: String,
    val timestampUtc: String,
    val weight: Int = 1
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
    val isInconclusive: Boolean = false,
    val verificationState: String = if (isFound) "UNVERIFIED" else status,
    val reason: String? = null,
    val httpStatus: Int? = null,
    val checkedAtUtc: String = "",
    val seedSource: String = "seed",
    val depth: Int = 0,
    val evidence: List<EvidenceItem> = emptyList(),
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

data class PgpKeyRecord(
    val source: String,
    val keyId: String,
    val uid: String = "",
    val created: String = "",
    val url: String = ""
)

data class GitHubEmailMatch(
    val kind: String,
    val login: String,
    val repo: String = "",
    val url: String = ""
)

data class EmailReconResult(
    val email: String? = null,
    val mailProvider: String? = null,
    val gravatarName: String? = null,
    val gravatarPreferredUsername: String? = null,
    val gravatarBio: String? = null,
    val gravatarLocation: String? = null,
    val gravatarUrl: String? = null,
    val gravatarAccounts: List<String> = emptyList(),
    val gravatarUrls: List<String> = emptyList(),
    val pgpKeys: List<PgpKeyRecord> = emptyList(),
    val githubMatches: List<GitHubEmailMatch> = emptyList(),
    val generatedSeeds: List<String> = emptyList(),
    val hibpBreaches: List<String>? = null,
    val error: String? = null
)

data class PhoneManualDork(
    val label: String,
    val query: String,
    val url: String
)

data class PhoneMetadata(
    val e164: String? = null,
    val international: String? = null,
    val national: String? = null,
    val valid: Boolean = false,
    val possible: Boolean = false,
    val country: String? = null,
    val regionCode: String? = null,
    val regionGeocoder: String? = null,
    val carrier: String? = null,
    val timezones: List<String> = emptyList(),
    val lineType: String? = null,
    val manualReviewDorks: List<PhoneManualDork> = emptyList(),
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

enum class CandidateDecision { PENDING, CONFIRMED, REJECTED }

data class TargetState(
    val confirmedProfiles: List<UsernameMatch> = emptyList(),
    val rejectedKeys: Set<String> = emptySet(),
    val knownUsernames: List<String> = emptyList(),
    val emails: List<String> = emptyList(),
    val domains: List<String> = emptyList(),
    val names: List<String> = emptyList(),
    val avatarHashes: List<String> = emptyList(),
    val phones: List<String> = emptyList()
)

data class ScanTimelineEvent(
    val timestampUtc: String,
    val stage: String,
    val detail: String
)

data class EntityGraphAccount(
    val platform: String,
    val username: String,
    val sourceUrl: String,
    val timestampUtc: String,
    val confidence: String,
    val verificationState: String,
    val confirmed: Boolean,
    val evidence: List<EvidenceItem> = emptyList()
)

data class EntityGraphNode(
    val value: String,
    val sourceUrl: String,
    val timestampUtc: String,
    val confidence: String,
    val evidence: List<String> = emptyList()
)

data class EntityGraph(
    val personLabel: String = "Target",
    val accounts: List<EntityGraphAccount> = emptyList(),
    val emails: List<EntityGraphNode> = emptyList(),
    val domains: List<EntityGraphNode> = emptyList(),
    val phones: List<EntityGraphNode> = emptyList()
)

data class TargetFingerprints(
    val anchorPlatform: String,
    val anchorHandle: String,
    val anchorUrl: String,
    val displayName: String = "",
    val bioSnippet: String = "",
    val avatarAHash: String = "",
    val avatarUrl: String = "",
    val links: List<String> = emptyList(),
    val emails: List<String> = emptyList(),
    val mentionedHandles: List<String> = emptyList()
)

data class ScoredPivotMatch(
    val platform: String,
    val username: String,
    val finalUrl: String,
    val status: String,
    val matchScore: Int,
    val matchReasons: List<String> = emptyList(),
    val isAnchor: Boolean = false,
    val checkedAtUtc: String = "",
    val metadata: Map<String, String> = emptyMap()
)

data class TargetPivotResult(
    val fingerprints: TargetFingerprints,
    val scoredMatches: List<ScoredPivotMatch> = emptyList(),
    val secondaryHandleRecon: List<UsernameMatch> = emptyList(),
    val fingerprintDorks: List<GoogleDorkResult> = emptyList()
)

data class OsintReport(
    val targetLabel: String,
    val generatedAtUtc: String = "",
    val disclaimer: String = "AUTHORISED USE ONLY — Public Data OSINT Reconnaissance. Use only with target consent or on your own accounts.",
    val scanScope: Map<String, String> = emptyMap(),
    val usernameMatches: List<UsernameMatch> = emptyList(),
    val candidateDecisions: Map<String, CandidateDecision> = emptyMap(),
    val targetState: TargetState = TargetState(),
    val timeline: List<ScanTimelineEvent> = emptyList(),
    val entityGraph: EntityGraph = EntityGraph(),
    val targetPivot: TargetPivotResult? = null,
    val enrichments: List<PublicEnrichmentItem> = emptyList(),
    val dossiers: List<ProfileDossier> = emptyList(),
    val networkSignals: NetworkSignals = NetworkSignals(),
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
    const val DISCLAIMER_TEXT =
        "AUTHORISED USE ONLY — Public Data OSINT Reconnaissance. Use only on targets who have given explicit consent or on your own accounts. Public data only; no login-wall, CAPTCHA, or anti-bot bypass."

    fun buildEntityGraph(report: OsintReport): EntityGraph {
        val ts = report.generatedAtUtc.ifBlank { utcTimestampNow() }
        val personLabel = report.targetState.names.firstOrNull()
            ?: report.targetState.knownUsernames.firstOrNull()
            ?: report.targetLabel.ifBlank { "Target" }

        val accounts = report.usernameMatches
            .filter { it.status == "FOUND" }
            .map { m ->
                EntityGraphAccount(
                    platform = m.platform,
                    username = m.handle,
                    sourceUrl = m.finalUrl,
                    timestampUtc = m.checkedAtUtc.ifBlank { ts },
                    confidence = m.confidence,
                    verificationState = m.verificationState,
                    confirmed = report.candidateDecisions[candidateKey(m)] == CandidateDecision.CONFIRMED,
                    evidence = m.evidence
                )
            }

        val emails = linkedMapOf<String, EntityGraphNode>()
        report.emailRecon?.email?.let { em ->
            val low = em.lowercase(Locale.US)
            emails[low] = EntityGraphNode(
                value = low,
                sourceUrl = report.emailRecon.gravatarUrl ?: "mailto:$low",
                timestampUtc = ts,
                confidence = "HIGH",
                evidence = listOf("Direct email recon (provider: ${report.emailRecon.mailProvider ?: "Unknown"})")
            )
        }
        report.targetState.emails.forEach { em ->
            val low = em.lowercase(Locale.US)
            if (low !in emails) {
                emails[low] = EntityGraphNode(
                    value = low,
                    sourceUrl = "mailto:$low",
                    timestampUtc = ts,
                    confidence = "MEDIUM",
                    evidence = listOf("Extracted from confirmed target profile or GitHub commits")
                )
            }
        }

        val domains = linkedMapOf<String, EntityGraphNode>()
        report.domainRecon?.domain?.let { dom ->
            val low = dom.lowercase(Locale.US)
            domains[low] = EntityGraphNode(
                value = low,
                sourceUrl = "https://$low",
                timestampUtc = ts,
                confidence = "HIGH",
                evidence = listOf("Direct domain recon (DNS/RDAP/crt.sh)")
            )
        }
        report.targetState.domains.forEach { dom ->
            val low = dom.lowercase(Locale.US)
            if (low !in domains) {
                domains[low] = EntityGraphNode(
                    value = low,
                    sourceUrl = "https://$low",
                    timestampUtc = ts,
                    confidence = "MEDIUM",
                    evidence = listOf("Extracted from confirmed target profile links/website")
                )
            }
        }

        val phones = mutableListOf<EntityGraphNode>()
        report.phoneMetadata?.e164?.let { e164 ->
            phones.add(
                EntityGraphNode(
                    value = e164,
                    sourceUrl = "tel:$e164",
                    timestampUtc = ts,
                    confidence = if (report.phoneMetadata.valid) "HIGH" else "LOW",
                    evidence = listOf(
                        "libphonenumber (region=${report.phoneMetadata.regionGeocoder ?: report.phoneMetadata.country}, carrier=${report.phoneMetadata.carrier}, type=${report.phoneMetadata.lineType})"
                    )
                )
            )
        }

        return EntityGraph(
            personLabel = personLabel,
            accounts = accounts,
            emails = emails.values.toList(),
            domains = domains.values.toList(),
            phones = phones
        )
    }

    const val APP_VERSION = "2.0.0"
    private const val APP_USER_AGENT = "SocialOsintTool/2.0.0 (+public-osint-recon)"
    private const val HOST_RATE_LIMIT_MS = 1000L

    private const val CONSENT_PREFS = "osint_consent_prefs"
    private const val KEY_CONSENT_ACCEPTED = "authorised_consent_accepted"
    private const val KEY_CONSENT_TIMESTAMP = "authorised_consent_timestamp"

    fun hasAcceptedConsent(context: Context): Boolean {
        return context.getSharedPreferences(CONSENT_PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_CONSENT_ACCEPTED, false)
    }

    fun acceptConsent(context: Context) {
        context.getSharedPreferences(CONSENT_PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_CONSENT_ACCEPTED, true)
            .putString(KEY_CONSENT_TIMESTAMP, utcTimestampNow())
            .apply()
    }

    fun candidateKey(match: UsernameMatch): String {
        return "${match.platform.trim().lowercase(Locale.US)}|${match.handle.trim().lowercase(Locale.US)}|${match.finalUrl.trim().lowercase(Locale.US)}"
    }

    private val emailRegexGlobal = Regex("""[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}""")
    private val urlRegexGlobal = Regex("""https?://[^\s"'<>)\]]+""", RegexOption.IGNORE_CASE)

    fun buildTargetState(
        matches: List<UsernameMatch>,
        decisions: Map<String, CandidateDecision>,
        seedUsername: String = "",
        seedEmail: String = "",
        seedDomain: String = "",
        seedPhone: String = ""
    ): TargetState {
        val confirmed = matches.filter { it.status == "FOUND" && decisions[candidateKey(it)] == CandidateDecision.CONFIRMED }
        val rejected = decisions.filterValues { it == CandidateDecision.REJECTED }.keys

        val usernames = linkedSetOf<String>()
        val emails = linkedSetOf<String>()
        val domains = linkedSetOf<String>()
        val names = linkedSetOf<String>()
        val hashes = linkedSetOf<String>()
        val phones = linkedSetOf<String>()

        if (seedUsername.isNotBlank()) usernames.add(seedUsername.trim().lowercase(Locale.US))
        if (seedEmail.isNotBlank()) emails.add(seedEmail.trim().lowercase(Locale.US))
        if (seedDomain.isNotBlank()) domains.add(seedDomain.trim().lowercase(Locale.US))
        if (seedPhone.isNotBlank()) phones.add(seedPhone.trim())

        confirmed.forEach { m ->
            usernames.add(m.handle.trim().lowercase(Locale.US))
            val meta = m.metadata
            (meta["display_name"] ?: meta["ld_name"])?.trim()?.takeIf { it.isNotEmpty() }?.let { names.add(it) }
            meta["avatar_ahash"]?.trim()?.takeIf { it.isNotEmpty() }?.let { hashes.add(it.lowercase(Locale.US)) }
            listOf("public_mailto", "bio", "ld_description", "external_website", "public_links", "ld_sameAs").forEach { key ->
                val v = meta[key].orEmpty()
                emailRegexGlobal.findAll(v).forEach { emails.add(it.value.lowercase(Locale.US)) }
                urlRegexGlobal.findAll(v).forEach { u ->
                    try {
                        val h = URI(u.value).host?.lowercase(Locale.US)?.removePrefix("www.")
                        if (!h.isNullOrBlank() && "." in h) domains.add(h)
                    } catch (_: Exception) {
                    }
                }
            }
        }

        return TargetState(
            confirmedProfiles = confirmed,
            rejectedKeys = rejected,
            knownUsernames = usernames.toList(),
            emails = emails.toList(),
            domains = domains.toList(),
            names = names.toList(),
            avatarHashes = hashes.toList(),
            phones = phones.toList()
        )
    }

    fun utcTimestampNow(): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date())
    }

    private val hostMutexes = ConcurrentHashMap<String, Mutex>()
    private val hostLastRequestMs = ConcurrentHashMap<String, Long>()

    private suspend fun waitForHostRateLimit(url: String) {
        val host = try {
            URI(url).host?.lowercase(Locale.US)
        } catch (_: Exception) {
            null
        } ?: return
        val mutex = hostMutexes.getOrPut(host) { Mutex() }
        mutex.withLock {
            val now = System.currentTimeMillis()
            val last = hostLastRequestMs[host] ?: 0L
            val waitMs = HOST_RATE_LIMIT_MS - (now - last)
            if (waitMs > 0L) delay(waitMs)
            hostLastRequestMs[host] = System.currentTimeMillis()
        }
    }

    private fun parseRetryAfterMs(headerVal: String?, attempt: Int): Long {
        if (!headerVal.isNullOrBlank()) {
            val trimmed = headerVal.trim()
            trimmed.toLongOrNull()?.let { sec ->
                return (sec.coerceIn(1L, 30L)) * 1000L
            }
            try {
                val fmt = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.US)
                val targetDate = fmt.parse(trimmed)
                if (targetDate != null) {
                    val deltaMs = targetDate.time - System.currentTimeMillis()
                    if (deltaMs > 0L) return deltaMs.coerceAtMost(30_000L)
                }
            } catch (_: Exception) {
            }
        }
        return (2000L shl attempt).coerceAtMost(30_000L)
    }

    val categories = listOf("All", "Social", "Developer", "Creator", "Gaming")

    private val categoryAliases = mapOf(
        "coding" to "developer",
        "tech" to "developer",
        "programming" to "developer",
        "art" to "creator",
        "music" to "creator",
        "video" to "creator",
        "blog" to "creator"
    )

    private val builtinSites = listOf(
        SiteRule("Instagram", "https://www.instagram.com/{account}/", "Social", loginRedirectContains = listOf("/accounts/login", "/challenge"), scrapeDisabled = true),
        SiteRule("Reddit", "https://www.reddit.com/user/{account}", "Social", mStrings = listOf("Sorry, nobody on Reddit goes by that name.", "nobody on reddit goes by that name"), loginRedirectContains = listOf("/login")),
        SiteRule("X (Twitter)", "https://x.com/{account}", "Social", mStrings = listOf("This account doesn't exist", "This account doesn’t exist", "Account suspended"), loginRedirectContains = listOf("/i/flow/login", "/login")),
        SiteRule("Snapchat", "https://www.snapchat.com/add/{account}", "Social", mStrings = listOf("Sorry, we couldn't find", "couldn't find"), loginRedirectContains = listOf("/accounts/login")),
        SiteRule("LinkedIn", "https://www.linkedin.com/in/{account}", "Social", loginRedirectContains = listOf("/authwall", "/uas/login", "/login", "/checkpoint")),
        SiteRule("GitHub", "https://github.com/{account}", "Developer", eStrings = listOf("github.com/"), mStrings = listOf("Not Found")),
        SiteRule("Bluesky", "https://bsky.app/profile/{account}.bsky.social", "Social", mStrings = listOf("Profile not found", "Account has been suspended")),
        SiteRule("Pinterest", "https://www.pinterest.com/{account}/", "Social", mStrings = listOf("User not found", "Sorry, we couldn't find that page"), loginRedirectContains = listOf("/login")),
        SiteRule("GitLab", "https://gitlab.com/{account}", "Developer", mStrings = listOf("The page could not be found"), loginRedirectContains = listOf("/users/sign_in")),
        SiteRule("Dev.to", "https://dev.to/{account}", "Developer", mStrings = listOf("This page does not exist")),
        SiteRule("Keybase", "https://keybase.io/{account}", "Developer", mStrings = listOf("Not a valid Keybase username")),
        SiteRule("PyPI", "https://pypi.org/user/{account}/", "Developer", mStrings = listOf("We looked everywhere but couldn't find this page")),
        SiteRule("npm", "https://www.npmjs.com/~{account}", "Developer", mStrings = listOf("Cannot find package")),
        SiteRule("DockerHub", "https://hub.docker.com/u/{account}", "Developer", mStrings = listOf("Page Not Found")),
        SiteRule("CodePen", "https://codepen.io/{account}", "Developer", mStrings = listOf("This page doesn't exist")),
        SiteRule("Kaggle", "https://www.kaggle.com/{account}", "Developer", mStrings = listOf("We can't find that page")),
        SiteRule("HuggingFace", "https://huggingface.co/{account}", "Developer", mStrings = listOf("Sorry, we can't find the page you are looking for")),
        SiteRule("HackerNews", "https://news.ycombinator.com/user?id={account}", "Developer", mStrings = listOf("No such user.")),
        SiteRule("Medium", "https://medium.com/@{account}", "Creator", mStrings = listOf("PAGE NOT FOUND", "Out of nothing, something.")),
        SiteRule("Linktree", "https://linktr.ee/{account}", "Creator", mStrings = listOf("The page you’re looking for doesn’t exist", "The page you're looking for doesn't exist")),
        SiteRule("Behance", "https://www.behance.net/{account}", "Creator", mStrings = listOf("Oops! We can’t find that page", "Oops! We can't find that page")),
        SiteRule("Dribbble", "https://dribbble.com/{account}", "Creator", mStrings = listOf("Whoops, that page is gone.")),
        SiteRule("SoundCloud", "https://soundcloud.com/{account}", "Creator", mStrings = listOf("We can't find that user.")),
        SiteRule("Patreon", "https://www.patreon.com/{account}", "Creator", mStrings = listOf("Page not found")),
        SiteRule("Steam", "https://steamcommunity.com/id/{account}", "Gaming", mStrings = listOf("The specified profile could not be found.")),
        SiteRule("Twitch", "https://www.twitch.tv/{account}", "Gaming", mStrings = listOf("Sorry. Unless you've got a time machine, that content is unavailable."))
    )

    private fun parseSiteRuleObject(name: String, obj: JSONObject): SiteRule? {
        val rawUrl = obj.optString("uri_check").ifBlank { obj.optString("url") }.trim()
        if (name.isBlank() || rawUrl.isBlank()) return null
        val urlTemplate = rawUrl.replace("{}", "{account}")
        val pretty = obj.optString("uri_pretty").ifBlank { urlTemplate }
        val cat = obj.optString("cat").ifBlank { obj.optString("category").ifBlank { "General" } }
        val eCode = obj.optInt("e_code", 200)
        val mCode = if (obj.has("m_code")) obj.optInt("m_code", 404) else obj.optInt("error_code", 404)

        val mStrings = buildList {
            obj.optString("m_string").takeIf { it.isNotBlank() }?.let { add(it.trim()) }
            obj.optString("error_text").takeIf { it.isNotBlank() }?.let { add(it.trim()) }
            obj.optJSONArray("m_strings")?.let { arr ->
                for (i in 0 until arr.length()) arr.optString(i).takeIf { it.isNotBlank() }?.let { add(it.trim()) }
            }
        }.distinct()

        val eStrings = buildList {
            obj.optString("e_string").takeIf { it.isNotBlank() }?.let { add(it.trim()) }
            obj.optJSONArray("e_strings")?.let { arr ->
                for (i in 0 until arr.length()) arr.optString(i).takeIf { it.isNotBlank() }?.let { add(it.trim()) }
            }
        }.distinct()

        val loginRedirects = buildList {
            listOf("login_redirect_contains", "redirect_contains").forEach { key ->
                val arr = obj.optJSONArray(key)
                if (arr != null) {
                    for (i in 0 until arr.length()) arr.optString(i).takeIf { it.isNotBlank() }?.let { add(it.trim()) }
                } else {
                    obj.optString(key).takeIf { it.isNotBlank() && it != "null" }?.let { add(it.trim()) }
                }
            }
        }.distinct()

        val nfRedirects = buildList {
            val arr = obj.optJSONArray("redirect_not_found_contains")
            if (arr != null) {
                for (i in 0 until arr.length()) arr.optString(i).takeIf { it.isNotBlank() }?.let { add(it.trim()) }
            } else {
                obj.optString("redirect_not_found_contains").takeIf { it.isNotBlank() && it != "null" }?.let { add(it.trim()) }
            }
        }.distinct()

        val scrapeDisabled = obj.optBoolean("scrape_disabled", name.equals("Instagram", ignoreCase = true))
        return SiteRule(
            name = name,
            urlTemplate = urlTemplate,
            category = cat,
            prettyUrlTemplate = pretty,
            eCode = eCode,
            eStrings = eStrings,
            mCode = mCode,
            mStrings = mStrings,
            loginRedirectContains = loginRedirects,
            redirectNotFoundContains = nfRedirects,
            scrapeDisabled = scrapeDisabled
        )
    }

    fun loadSitesFromJson(rawJson: String): List<SiteRule> {
        return try {
            val trimmed = rawJson.trim()
            val out = mutableListOf<SiteRule>()
            if (trimmed.startsWith("[")) {
                val arr = JSONArray(trimmed)
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    if (obj.has("valid") && !obj.optBoolean("valid", true)) continue
                    parseSiteRuleObject(obj.optString("name").trim(), obj)?.let { out.add(it) }
                }
            } else {
                val root = JSONObject(trimmed)
                val sitesArr = root.optJSONArray("sites")
                if (sitesArr != null) {
                    for (i in 0 until sitesArr.length()) {
                        val obj = sitesArr.optJSONObject(i) ?: continue
                        if (obj.has("valid") && !obj.optBoolean("valid", true)) continue
                        parseSiteRuleObject(obj.optString("name").trim(), obj)?.let { out.add(it) }
                    }
                } else {
                    val keys = root.keys()
                    while (keys.hasNext()) {
                        val name = keys.next()
                        val obj = root.optJSONObject(name) ?: continue
                        parseSiteRuleObject(name, obj)?.let { out.add(it) }
                    }
                }
            }
            out.ifEmpty { builtinSites }
        } catch (_: Exception) {
            builtinSites
        }
    }

    fun loadSites(context: Context?): List<SiteRule> {
        if (context == null) return builtinSites
        return try {
            val raw = context.assets.open("sites.json").bufferedReader().use { it.readText() }
            loadSitesFromJson(raw)
        } catch (_: Exception) {
            builtinSites
        }
    }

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
            val req = Request.Builder().url(url).header("User-Agent", APP_USER_AGENT).build()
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

    const val MAX_PIVOT_DEPTH = 2

    private val socialPlatformDomains = setOf(
        "github.com", "gitlab.com", "x.com", "twitter.com", "instagram.com", "facebook.com",
        "linkedin.com", "reddit.com", "bsky.app", "linktr.ee", "medium.com", "dev.to",
        "keybase.io", "youtube.com", "youtu.be", "twitch.tv", "soundcloud.com", "patreon.com",
        "behance.net", "dribbble.com", "codepen.io", "kaggle.com", "huggingface.co",
        "pypi.org", "npmjs.com", "hub.docker.com", "steamcommunity.com", "snapchat.com", "pinterest.com"
    )

    private val reservedSocialSlugs = setOf(
        "about", "explore", "home", "login", "signup", "settings", "privacy", "terms",
        "help", "support", "search", "share", "intent", "i", "p", "reel", "stories", "watch"
    )

    private val socialUrlPatterns = listOf(
        "GitHub" to Regex("""https?://(?:www\.)?github\.com/([a-zA-Z0-9-]{1,39})(?:[/?#]|$)""", RegexOption.IGNORE_CASE),
        "GitLab" to Regex("""https?://(?:www\.)?gitlab\.com/([a-zA-Z0-9_.-]{2,40})(?:[/?#]|$)""", RegexOption.IGNORE_CASE),
        "X (Twitter)" to Regex("""https?://(?:www\.)?(?:x\.com|twitter\.com)/([a-zA-Z0-9_]{1,15})(?:[/?#]|$)""", RegexOption.IGNORE_CASE),
        "Instagram" to Regex("""https?://(?:www\.)?instagram\.com/([a-zA-Z0-9_.]{1,30})(?:[/?#]|$)""", RegexOption.IGNORE_CASE),
        "LinkedIn" to Regex("""https?://(?:www\.)?linkedin\.com/in/([a-zA-Z0-9_.-]{2,60})(?:[/?#]|$)""", RegexOption.IGNORE_CASE),
        "Reddit" to Regex("""https?://(?:www\.)?reddit\.com/(?:u|user)/([a-zA-Z0-9_-]{2,30})(?:[/?#]|$)""", RegexOption.IGNORE_CASE),
        "Bluesky" to Regex("""https?://bsky\.app/profile/([a-zA-Z0-9.-]+)(?:[/?#]|$)""", RegexOption.IGNORE_CASE),
        "Dev.to" to Regex("""https?://(?:www\.)?dev\.to/([a-zA-Z0-9_]{2,30})(?:[/?#]|$)""", RegexOption.IGNORE_CASE),
        "Keybase" to Regex("""https?://(?:www\.)?keybase\.io/([a-zA-Z0-9_]{2,30})(?:[/?#]|$)""", RegexOption.IGNORE_CASE),
        "Medium" to Regex("""https?://(?:www\.)?medium\.com/@([a-zA-Z0-9_.-]{2,40})(?:[/?#]|$)""", RegexOption.IGNORE_CASE),
        "Linktree" to Regex("""https?://linktr\.ee/([a-zA-Z0-9_.-]{2,40})(?:[/?#]|$)""", RegexOption.IGNORE_CASE),
        "Twitch" to Regex("""https?://(?:www\.)?twitch\.tv/([a-zA-Z0-9_]{2,30})(?:[/?#]|$)""", RegexOption.IGNORE_CASE),
        "SoundCloud" to Regex("""https?://(?:www\.)?soundcloud\.com/([a-zA-Z0-9_-]{2,40})(?:[/?#]|$)""", RegexOption.IGNORE_CASE),
        "Patreon" to Regex("""https?://(?:www\.)?patreon\.com/([a-zA-Z0-9_-]{2,40})(?:[/?#]|$)""", RegexOption.IGNORE_CASE),
        "CodePen" to Regex("""https?://(?:www\.)?codepen\.io/([a-zA-Z0-9_-]{2,40})(?:[/?#]|$)""", RegexOption.IGNORE_CASE),
        "Kaggle" to Regex("""https?://(?:www\.)?kaggle\.com/([a-zA-Z0-9_-]{2,40})(?:[/?#]|$)""", RegexOption.IGNORE_CASE),
        "HuggingFace" to Regex("""https?://(?:www\.)?huggingface\.co/([a-zA-Z0-9_-]{2,40})(?:[/?#]|$)""", RegexOption.IGNORE_CASE)
    )

    fun generateVariants(username: String): List<String> {
        val base = username.trim()
        if (base.isEmpty()) return emptyList()
        val raw = mutableListOf(
            base,
            "${base}_",
            "_$base",
            "$base.",
            "${base}1",
            "${base}01",
            "${base}2",
            "${base}99",
            "$base.dev",
            "the$base"
        )
        if ("." in base) {
            raw.add(base.replace(".", "_"))
            raw.add(base.replace(".", ""))
        }
        if ("_" in base) {
            raw.add(base.replace("_", "."))
            raw.add(base.replace("_", ""))
        }
        return raw.distinctBy { it.lowercase(Locale.US) }
    }

    fun deriveSeedsFromEmail(email: String): List<String> {
        val clean = email.trim().lowercase(Locale.US)
        if ("@" !in clean) return emptyList()
        val local = clean.substringBefore("@").substringBefore("+")
        if (local.length < 2) return emptyList()
        return listOf(
            local,
            local.replace(".", "_"),
            local.replace("_", "."),
            local.replace(Regex("[._-]+"), "")
        )
            .map { it.trim('.', '_', '-') }
            .filter { it.length >= 2 }
            .distinct()
    }

    fun deriveSeedsFromDisplayName(displayName: String): List<String> {
        val parts = displayName.trim().lowercase(Locale.US)
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .split(Regex("\\s+"))
            .filter { it.length >= 2 }
        if (parts.size < 2) return emptyList()
        val first = parts.first()
        val last = parts.last()
        return listOf(
            "$first$last",
            "$first.$last",
            "${first}_$last",
            "$first-$last",
            "${first.first()}$last"
        ).filter { it.length >= 3 }.distinct()
    }

    fun generateCandidateSeeds(
        usernames: List<String> = emptyList(),
        emails: List<String> = emptyList(),
        names: List<String> = emptyList(),
        includeVariants: Boolean = true,
        primarySource: String = "seed",
        maxGenerated: Int = 12
    ): List<Pair<String, String>> {
        val out = mutableListOf<Pair<String, String>>()
        val seen = linkedSetOf<String>()

        fun push(handle: String, source: String) {
            val h = handle.trim()
            val low = h.lowercase(Locale.US)
            if (h.length < 2 || low in seen || low in reservedSocialSlugs) return
            seen.add(low)
            out.add(h to source)
        }

        usernames.forEach { push(it, primarySource) }

        var genCount = 0
        emails.forEach { em ->
            deriveSeedsFromEmail(em).forEach { h ->
                if (genCount < maxGenerated && h.lowercase(Locale.US) !in seen) {
                    push(h, "generated")
                    genCount++
                }
            }
        }
        names.forEach { nm ->
            deriveSeedsFromDisplayName(nm).forEach { h ->
                if (genCount < maxGenerated && h.lowercase(Locale.US) !in seen) {
                    push(h, "generated")
                    genCount++
                }
            }
        }
        if (includeVariants) {
            usernames.forEach { u ->
                generateVariants(u).forEach { v ->
                    if (!v.equals(u.trim(), ignoreCase = true) && genCount < maxGenerated && v.lowercase(Locale.US) !in seen) {
                        push(v, "generated")
                        genCount++
                    }
                }
            }
        }
        return out
    }

    fun extractPivotSeeds(
        confirmedProfiles: List<UsernameMatch>,
        enrichments: List<PublicEnrichmentItem>
    ): Map<String, List<String>> {
        val usernames = linkedSetOf<String>()
        val emails = linkedSetOf<String>()
        val domains = linkedSetOf<String>()
        val names = linkedSetOf<String>()
        val corpus = mutableListOf<String>()
        val mentionRegex = Regex("""(?<![a-zA-Z0-9._-])@([a-zA-Z0-9._-]{2,32})""")

        confirmedProfiles.forEach { p ->
            val meta = p.metadata
            (meta["display_name"] ?: meta["ld_name"])?.trim()?.takeIf { it.isNotEmpty() }?.let { names.add(it) }
            listOf("bio", "ld_description", "public_links", "ld_sameAs", "public_mailto", "external_website")
                .mapNotNull { meta[it] }
                .filter { it.isNotBlank() }
                .forEach { corpus.add(it) }
        }

        enrichments.forEach { en ->
            en.fields["name"]?.takeIf { it.isNotBlank() }?.let { names.add(it) }
            en.fields["full_name"]?.takeIf { it.isNotBlank() }?.let { names.add(it) }
            en.fields["displayName"]?.takeIf { it.isNotBlank() }?.let { names.add(it) }
            en.fields["twitter_username"]?.removePrefix("@")?.takeIf { it.isNotBlank() }?.let { usernames.add(it) }
            en.fields["commit_emails"]?.split(",")?.map { it.trim().lowercase(Locale.US) }
                ?.filter { it.isNotEmpty() && !it.endsWith("users.noreply.github.com") }
                ?.let { emails.addAll(it) }
            listOf("bio", "summary", "description", "public_description", "biography", "blog", "website", "website_url", "email", "verified_proofs")
                .mapNotNull { en.fields[it] }
                .filter { it.isNotBlank() }
                .forEach { corpus.add(it) }
        }

        val blob = corpus.joinToString("\n")
        mentionRegex.findAll(blob).forEach { m ->
            val h = m.groupValues[1]
            if (h.lowercase(Locale.US) !in reservedSocialSlugs) usernames.add(h)
        }
        emailRegexGlobal.findAll(blob).forEach { m ->
            val em = m.value.lowercase(Locale.US)
            if (!em.endsWith("users.noreply.github.com")) emails.add(em)
        }
        urlRegexGlobal.findAll(blob).forEach { m ->
            val rawUrl = m.value
            try {
                val host = URI(rawUrl).host?.lowercase(Locale.US)?.removePrefix("www.")
                if (!host.isNullOrBlank() && "." in host && host !in socialPlatformDomains) {
                    domains.add(host)
                }
            } catch (_: Exception) {
            }
            socialUrlPatterns.forEach { (_, pat) ->
                pat.find(rawUrl)?.groupValues?.getOrNull(1)?.removeSuffix(".bsky.social")?.let { h ->
                    if (h.lowercase(Locale.US) !in reservedSocialSlugs) usernames.add(h)
                }
            }
        }

        return mapOf(
            "usernames" to usernames.toList(),
            "emails" to emails.toList(),
            "domains" to domains.toList(),
            "names" to names.toList()
        )
    }

    suspend fun runPivotStep(
        context: Context?,
        currentReport: OsintReport,
        selectedCategory: String,
        usePermutations: Boolean,
        keys: ApiKeysConfig
    ): OsintReport = withContext(Dispatchers.IO) {
        val confirmed = currentReport.targetState.confirmedProfiles
        if (confirmed.isEmpty()) return@withContext currentReport

        val maxCurrentDepth = confirmed.maxOfOrNull { it.depth } ?: 0
        val nextDepth = maxCurrentDepth + 1
        if (nextDepth > MAX_PIVOT_DEPTH) return@withContext currentReport

        val visitedHandles = currentReport.usernameMatches.map { it.handle.trim().lowercase(Locale.US) }.toMutableSet()
        val confirmedEnrichments = mutableListOf<PublicEnrichmentItem>()
        confirmedEnrichments.addAll(currentReport.enrichments)
        val extraDossiers = mutableListOf<ProfileDossier>()

        confirmed.map { it.handle.trim() }.distinctBy { it.lowercase(Locale.US) }.forEach { h ->
            val alreadyEnriched = confirmedEnrichments.any {
                it.fields["login"]?.equals(h, ignoreCase = true) == true ||
                    it.fields["username"]?.equals(h, ignoreCase = true) == true ||
                    it.fields["name"]?.equals(h, ignoreCase = true) == true
            }
            if (!alreadyEnriched) {
                val (en, dos) = fetchPublicEnrichmentsAndDossiers(h, confirmed, keys)
                confirmedEnrichments.addAll(en)
                extraDossiers.addAll(dos)
            }
        }

        val pivot = extractPivotSeeds(confirmed, confirmedEnrichments)
        val candidateSeeds = generateCandidateSeeds(
            usernames = pivot["usernames"].orEmpty(),
            emails = pivot["emails"].orEmpty(),
            names = pivot["names"].orEmpty(),
            includeVariants = usePermutations,
            primarySource = "pivoted",
            maxGenerated = 8
        ).filter { (h, _) -> h.lowercase(Locale.US) !in visitedHandles }

        if (candidateSeeds.isEmpty()) {
            return@withContext currentReport.copy(
                enrichments = confirmedEnrichments.distinctBy { "${it.source}:${it.fields["login"] ?: it.fields["username"] ?: it.fields["name"]}" }
            )
        }

        val handles = candidateSeeds.map { it.first }
        val sourceMap = candidateSeeds.associate { (h, s) -> h.lowercase(Locale.US) to s }
        val newMatches = runUsernameRecon(
            handles = handles,
            selectedCategory = selectedCategory,
            extractMeta = true,
            keys = keys,
            context = context,
            seedSources = sourceMap,
            depth = nextDepth
        )

        val mergedMatches = scoreFindingsWithEvidence(
            (currentReport.usernameMatches + newMatches).distinctBy { candidateKey(it) },
            confirmedEnrichments
        )
        val mergedDossiers = (currentReport.dossiers + extraDossiers)
            .distinctBy { "${it.platform.lowercase(Locale.US)}|${it.handle.lowercase(Locale.US)}" }
        val mergedSignals = extractNetworkSignals(mergedMatches, confirmedEnrichments, mergedDossiers)
        val mergedCorrs = computeCorrelations(mergedMatches, confirmedEnrichments)
        val updatedTarget = buildTargetState(
            matches = mergedMatches,
            decisions = currentReport.candidateDecisions
        )

        val newTimeline = currentReport.timeline + listOf(
            ScanTimelineEvent(utcTimestampNow(), "depth_${nextDepth}_pivot", "Pivoted ${handles.size} handle(s) at depth $nextDepth: found ${newMatches.count { it.status == "FOUND" }}")
        )
        val provisional = currentReport.copy(
            usernameMatches = mergedMatches,
            targetState = updatedTarget,
            timeline = newTimeline,
            enrichments = confirmedEnrichments.distinctBy { "${it.source}:${it.fields["login"] ?: it.fields["username"] ?: it.fields["name"]}" },
            dossiers = mergedDossiers,
            networkSignals = mergedSignals,
            correlations = mergedCorrs
        )
        provisional.copy(entityGraph = buildEntityGraph(provisional))
    }

    suspend fun runUsernameRecon(
        handles: List<String>,
        selectedCategory: String = "All",
        extractMeta: Boolean = true,
        keys: ApiKeysConfig = ApiKeysConfig(),
        concurrency: Int = 6,
        context: Context? = null,
        seedSources: Map<String, String> = emptyMap(),
        depth: Int = 0
    ): List<UsernameMatch> = coroutineScope {
        val loadedSites = loadSites(context)
        val catLow = selectedCategory.trim().lowercase(Locale.US)
        val activeSites = if (selectedCategory == "All") {
            loadedSites
        } else {
            loadedSites.filter { s ->
                val raw = s.category.trim().lowercase(Locale.US)
                raw == catLow || categoryAliases[raw] == catLow
            }.ifEmpty { loadedSites }
        }
        val semaphore = Semaphore(concurrency)
        handles.flatMap { handle ->
            val encoded = withContext(Dispatchers.IO) { URLEncoder.encode(handle, "UTF-8") }
            val source = seedSources[handle.lowercase(Locale.US)] ?: "seed"
            activeSites.map { site ->
                async(Dispatchers.IO) {
                    semaphore.withPermit {
                        checkSite(handle, encoded, site, extractMeta, keys, source, depth)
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

    private val captchaMarkers = listOf(
        "cf-challenge",
        "challenges.cloudflare.com",
        "/cdn-cgi/challenge-platform",
        "g-recaptcha",
        "hcaptcha.com",
        "cf-turnstile",
        "just a moment...",
        "verify you are human",
        "attention required! | cloudflare",
        "are you a robot",
        "bot detection",
        "/captcha"
    )

    private fun substituteAccount(pattern: String, account: String): String {
        return pattern.replace("{account}", account).replace("{}", account)
    }

    private fun containsCaptchaMarker(finalUrl: String, body: String, meta: Map<String, String>): Boolean {
        val urlLow = finalUrl.lowercase(Locale.US)
        val bodyLow = body.lowercase(Locale.US)
        val titleLow = meta["title"]?.lowercase(Locale.US).orEmpty()
        val ogLow = meta["og:title"]?.lowercase(Locale.US).orEmpty()
        return captchaMarkers.any { it in urlLow || it in bodyLow || it in titleLow || it in ogLow }
    }

    private fun computeAvatarAHash(avatarUrl: String): String? {
        if (!avatarUrl.startsWith("http://") && !avatarUrl.startsWith("https://")) return null
        return try {
            val req = Request.Builder().url(avatarUrl).header("User-Agent", APP_USER_AGENT).build()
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

    private fun executePageFetch(url: String): Triple<Int, String, String>? {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", APP_USER_AGENT)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "en-US,en;q=0.9")
            .build()
        client.newCall(request).execute().use { resp ->
            val code = resp.code
            val finalUrl = resp.request.url.toString()
            val body = resp.body?.string().orEmpty()
            return Triple(code, finalUrl, body)
        }
    }

    private fun executePageFetchWithMeta(url: String): Pair<Triple<Int, String, String>, String?>? {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", APP_USER_AGENT)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "en-US,en;q=0.9")
            .build()
        client.newCall(request).execute().use { resp ->
            val code = resp.code
            val finalUrl = resp.request.url.toString()
            val retryAfter = resp.header("Retry-After")
            val body = resp.body?.string().orEmpty()
            return Triple(code, finalUrl, body) to retryAfter
        }
    }

    fun classifySiteResponse(
        handle: String,
        site: SiteRule,
        targetUrl: String,
        code: Int?,
        finalUrl: String,
        body: String,
        extractMeta: Boolean = true,
        seedSource: String = "seed",
        depth: Int = 0
    ): UsernameMatch {
        val checkedAt = utcTimestampNow()
        val resolvedUrl = finalUrl.ifBlank { targetUrl }

        fun makeResult(
            status: String,
            reason: String? = null,
            confidence: String = "LOW",
            meta: Map<String, String> = emptyMap()
        ): UsernameMatch {
            val isFound = status == "FOUND"
            val isInconclusive = status == "INCONCLUSIVE"
            return UsernameMatch(
                handle = handle,
                platform = site.name,
                category = site.category,
                status = status,
                confidence = confidence,
                finalUrl = resolvedUrl,
                isFound = isFound,
                isUnverified = isFound,
                isInconclusive = isInconclusive,
                verificationState = if (isFound) "UNVERIFIED" else status,
                reason = reason,
                httpStatus = code,
                checkedAtUtc = checkedAt,
                seedSource = seedSource,
                depth = depth,
                metadata = meta
            )
        }

        if (site.scrapeDisabled) {
            return makeResult(
                status = "INCONCLUSIVE",
                reason = "Manual review (scraping disabled; configure official Graph API token if available)"
            )
        }

        if (code == null) {
            return makeResult("ERROR", reason = "No HTTP response received")
        }

        if (code in listOf(401, 403, 429, 999)) {
            return makeResult("INCONCLUSIVE", reason = "HTTP $code auth gate or rate limit")
        }

        val finalLow = resolvedUrl.lowercase(Locale.US)
        if (site.loginRedirectContains.any { it.lowercase(Locale.US) in finalLow } ||
            loginWallMarkers.any { it in finalLow }
        ) {
            return makeResult("INCONCLUSIVE", reason = "Redirected to login or auth wall")
        }

        val metadata = if (body.isNotBlank()) extractMetadata(body, site.name) else emptyMap()
        if (containsCaptchaMarker(finalLow, body, metadata)) {
            return makeResult("INCONCLUSIVE", reason = "CAPTCHA or anti-bot challenge detected")
        }

        val pageTitleLow = metadata["title"]?.lowercase(Locale.US).orEmpty()
        val ogTitleLow = metadata["og:title"]?.lowercase(Locale.US).orEmpty()
        if (loginWallTitles.any { it in pageTitleLow || it in ogTitleLow }) {
            return makeResult("INCONCLUSIVE", reason = "Login-wall title detected")
        }

        if (site.redirectNotFoundContains.any { it.lowercase(Locale.US) in finalLow }) {
            return makeResult("NOT_FOUND", reason = "Redirected to not-found URL")
        }

        if (code in listOf(404, 410) || code == site.mCode) {
            return makeResult("NOT_FOUND", reason = "HTTP $code not-found status")
        }

        val bodyLow = body.lowercase(Locale.US)
        val siteMStrings = site.mStrings.map { substituteAccount(it, handle).lowercase(Locale.US) }
        if (siteMStrings.any { it.isNotBlank() && (it in bodyLow || it in ogTitleLow || it in pageTitleLow) }) {
            return makeResult("NOT_FOUND", reason = "Site not-found body marker matched")
        }

        if (containsSoft404(body) || containsSoft404(metadata["og:title"]) || containsSoft404(metadata["title"])) {
            return makeResult("NOT_FOUND", reason = "Soft-404 signature matched")
        }

        if (code >= 500) {
            return makeResult("ERROR", reason = "HTTP $code server error")
        }

        if (code != site.eCode) {
            return if (code in 300..399) {
                makeResult("INCONCLUSIVE", reason = "Unhandled HTTP $code redirect")
            } else {
                makeResult("NOT_FOUND", reason = "HTTP $code != expected ${site.eCode}")
            }
        }

        val siteEStrings = site.eStrings.map { substituteAccount(it, handle) }.filter { it.isNotBlank() }
        var eStringMatched = false
        if (siteEStrings.isNotEmpty()) {
            eStringMatched = siteEStrings.any { it.lowercase(Locale.US) in bodyLow }
            if (!eStringMatched) {
                return makeResult("NOT_FOUND", reason = "Expected site profile marker absent")
            }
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
        val urlMarkerMatch = eStringMatched && handleMatchesExact(handle, resolvedUrl)

        if (!signatureMatch && !secondaryMatch && !urlMarkerMatch) {
            return makeResult("NOT_FOUND", reason = "Exact target handle absent from metadata and site markers")
        }

        return makeResult(
            status = "FOUND",
            reason = "Matched site rules and public profile metadata",
            confidence = "LOW",
            meta = if (extractMeta) metadata else emptyMap()
        )
    }

    private suspend fun checkSite(
        handle: String,
        encodedHandle: String,
        site: SiteRule,
        extractMeta: Boolean,
        keys: ApiKeysConfig,
        seedSource: String = "seed",
        depth: Int = 0
    ): UsernameMatch {
        val targetUrl = substituteAccount(site.urlTemplate, encodedHandle)

        if (site.scrapeDisabled) {
            if (site.name.equals("Instagram", ignoreCase = true) &&
                keys.igAccessToken.isNotBlank() && keys.igBusinessId.isNotBlank()
            ) {
                fetchInstagramBusinessDiscovery(handle, keys)?.let { ig ->
                    val meta = linkedMapOf<String, String>()
                    ig["name"]?.let { meta["display_name"] = it }
                    ig["biography"]?.let { meta["bio"] = it }
                    ig["avatar_url"]?.let { meta["avatar_url"] = it }
                    ig["website"]?.let { meta["external_website"] = it }
                    ig["followers_count"]?.let { meta["public_followers"] = it }
                    ig["follows_count"]?.let { meta["public_following"] = it }
                    ig["media_count"]?.let { meta["public_posts"] = it }
                    val un = ig["username"] ?: handle
                    meta["json_username"] = un
                    return UsernameMatch(
                        handle = handle,
                        platform = site.name,
                        category = site.category,
                        status = "FOUND",
                        confidence = "MEDIUM",
                        finalUrl = "https://www.instagram.com/${URLEncoder.encode(un, "UTF-8")}/",
                        isFound = true,
                        isUnverified = false,
                        isInconclusive = false,
                        verificationState = "CORROBORATED",
                        reason = "Verified via official Instagram Graph API Business Discovery",
                        httpStatus = 200,
                        checkedAtUtc = utcTimestampNow(),
                        seedSource = seedSource,
                        depth = depth,
                        metadata = if (extractMeta) meta else emptyMap()
                    )
                }
            }
            return classifySiteResponse(
                handle = handle,
                site = site,
                targetUrl = targetUrl,
                code = null,
                finalUrl = targetUrl,
                body = "",
                extractMeta = extractMeta,
                seedSource = seedSource,
                depth = depth
            )
        }

        var lastError = "Request failed"
        for (attempt in 0..2) {
            try {
                waitForHostRateLimit(targetUrl)
                val fetched = executePageFetchWithMeta(targetUrl) ?: continue
                val (code, finalUrl, body) = fetched.first
                val retryAfter = fetched.second

                if ((code == 429 || code == 503) && attempt < 2) {
                    delay(parseRetryAfterMs(retryAfter, attempt))
                    continue
                }

                val match = classifySiteResponse(
                    handle = handle,
                    site = site,
                    targetUrl = targetUrl,
                    code = code,
                    finalUrl = finalUrl,
                    body = body,
                    extractMeta = extractMeta,
                    seedSource = seedSource,
                    depth = depth
                )

                if (match.isFound && extractMeta && match.metadata["avatar_url"] != null) {
                    val enrichedMeta = match.metadata.toMutableMap()
                    enrichedMeta["avatar_url"]?.let { avatarUrl ->
                        computeAvatarAHash(avatarUrl)?.let { ahash ->
                            enrichedMeta["avatar_ahash"] = ahash
                        }
                    }
                    return match.copy(metadata = enrichedMeta)
                }
                return match
            } catch (e: Exception) {
                lastError = "${e.javaClass.simpleName}: ${e.message ?: "network error"}"
                if (attempt < 2) delay((1000L shl attempt).coerceAtMost(8000L))
            }
        }

        return UsernameMatch(
            handle = handle,
            platform = site.name,
            category = site.category,
            status = "ERROR",
            confidence = "LOW",
            finalUrl = targetUrl,
            isFound = false,
            isUnverified = false,
            isInconclusive = false,
            verificationState = "ERROR",
            reason = lastError,
            httpStatus = null,
            checkedAtUtc = utcTimestampNow(),
            seedSource = seedSource,
            depth = depth
        )
    }

    private fun fetchInstagramBusinessDiscovery(username: String, keys: ApiKeysConfig): Map<String, String>? {
        val clean = username.trim()
        val bdFields = "business_discovery.username($clean){username,name,biography,profile_picture_url,followers_count,follows_count,media_count,website}"
        val igUrl = "https://graph.facebook.com/v19.0/${URLEncoder.encode(keys.igBusinessId.trim(), "UTF-8")}" +
            "?fields=${URLEncoder.encode(bdFields, "UTF-8")}&access_token=${URLEncoder.encode(keys.igAccessToken.trim(), "UTF-8")}"
        val bd = fetchJson(igUrl)?.optJSONObject("business_discovery") ?: return null
        val out = linkedMapOf<String, String>()
        listOf("username", "name", "biography", "followers_count", "follows_count", "media_count", "website").forEach { k ->
            val v = bd.optString(k)
            if (v.isNotEmpty() && v != "null") out[k] = v.take(240)
        }
        bd.optString("profile_picture_url").takeIf { it.isNotEmpty() && it != "null" }?.let { out["avatar_url"] = it }
        return if (out["username"].isNullOrBlank()) null else out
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

        // 1. GitHub REST API (overview + repos + public commit emails; note 60/hr unauthenticated limit)
        val ghHeaders = if (keys.githubToken.isNotBlank()) {
            mapOf("Authorization" to "Bearer ${keys.githubToken.trim()}", "Accept" to "application/vnd.github+json")
        } else {
            mapOf("Accept" to "application/vnd.github+json")
        }
        fetchJsonWithHeaders("https://api.github.com/users/$encoded", ghHeaders)?.let { (json, respHeaders) ->
            val fields = linkedMapOf<String, String>()
            listOf("login", "name", "bio", "company", "location", "blog", "twitter_username", "email", "public_repos", "followers", "following", "avatar_url", "html_url")
                .forEach { k ->
                    val v = json.optString(k)
                    if (v.isNotEmpty() && v != "null") fields[k] = v
                }
            val rem = respHeaders["x-ratelimit-remaining"].orEmpty()
            val lim = respHeaders["x-ratelimit-limit"] ?: if (keys.githubToken.isNotBlank()) "5000" else "60"
            fields["rate_limit_note"] = if (keys.githubToken.isNotBlank()) {
                "Authenticated ($rem/$lim per hr)"
            } else {
                "Unauthenticated ($rem/$lim per hr limit)"
            }

            val posts = mutableListOf<ProfilePost>()
            val highlights = mutableListOf<ProfileHighlight>()
            val nonForkRepos = mutableListOf<String>()
            fetchJsonArray("https://api.github.com/users/$encoded/repos?sort=updated&per_page=8", ghHeaders)?.let { repos ->
                for (i in 0 until repos.length().coerceAtMost(6)) {
                    val r = repos.optJSONObject(i) ?: continue
                    val name = r.optString("name")
                    val fullName = r.optString("full_name")
                    if (!r.optBoolean("fork", false) && fullName.isNotEmpty() && nonForkRepos.size < 2) {
                        nonForkRepos.add(fullName)
                    }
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

            // Public commit emails via PushEvents (1 call), fallback to up to 2 repos if rate limit permits
            val commitEmails = linkedSetOf<String>()
            val commitNames = linkedSetOf<String>()
            fetchJsonArray("https://api.github.com/users/$encoded/events/public?per_page=30", ghHeaders)?.let { events ->
                for (i in 0 until events.length()) {
                    val ev = events.optJSONObject(i) ?: continue
                    if (ev.optString("type") != "PushEvent") continue
                    val commits = ev.optJSONObject("payload")?.optJSONArray("commits") ?: continue
                    for (j in 0 until commits.length()) {
                        val author = commits.optJSONObject(j)?.optJSONObject("author") ?: continue
                        val em = author.optString("email").trim().lowercase(Locale.US)
                        val nm = author.optString("name").trim()
                        if (nm.isNotEmpty()) commitNames.add(nm)
                        if (emailRegexGlobal.matches(em) && !em.endsWith("users.noreply.github.com")) {
                            commitEmails.add(em)
                        }
                    }
                }
            }
            val remInt = rem.toIntOrNull() ?: 15
            if (commitEmails.isEmpty() && remInt > 10) {
                nonForkRepos.forEach { repoFullName ->
                    fetchJsonArray("https://api.github.com/repos/$repoFullName/commits?per_page=5", ghHeaders)?.let { commits ->
                        for (i in 0 until commits.length()) {
                            val ca = commits.optJSONObject(i)?.optJSONObject("commit")?.optJSONObject("author") ?: continue
                            val em = ca.optString("email").trim().lowercase(Locale.US)
                            val nm = ca.optString("name").trim()
                            if (nm.isNotEmpty()) commitNames.add(nm)
                            if (emailRegexGlobal.matches(em) && !em.endsWith("users.noreply.github.com")) {
                                commitEmails.add(em)
                            }
                        }
                    }
                }
            }
            if (commitEmails.isNotEmpty()) fields["commit_emails"] = commitEmails.take(10).joinToString(", ")
            if (commitNames.isNotEmpty()) fields["commit_author_names"] = commitNames.take(5).joinToString(", ")
            if (fields.isNotEmpty()) items.add(PublicEnrichmentItem("GitHub", fields))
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

        // 8. Optional Apify public-data connectors (X/Twitter only; Instagram scraping disabled per policy)
        if (keys.apifyApiToken.isNotBlank()) {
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

        // Merge HTML recon matches with deep API dossiers (FOUND only; never INCONCLUSIVE)
        val mergedDossiers = mutableListOf<ProfileDossier>()
        val usedApiKeys = mutableSetOf<String>()

        matches.filter { it.status == "FOUND" }.forEach { m ->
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

    private fun fetchJsonWithHeaders(url: String, extraHeaders: Map<String, String> = emptyMap()): Pair<JSONObject, Map<String, String>>? {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", APP_USER_AGENT)
            .header("Accept", "application/json")
        extraHeaders.forEach { (k, v) -> builder.header(k, v) }
        val request = builder.build()
        return try {
            client.newCall(request).execute().use { resp ->
                if (resp.code != 200) return null
                val raw = resp.body?.string() ?: return null
                val hdrs = linkedMapOf<String, String>()
                resp.headers.names().forEach { name ->
                    resp.header(name)?.let { hdrs[name.lowercase(Locale.US)] = it }
                }
                JSONObject(raw) to hdrs
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchJson(url: String, extraHeaders: Map<String, String> = emptyMap()): JSONObject? {
        return fetchJsonWithHeaders(url, extraHeaders)?.first
    }

    private fun fetchJsonArray(url: String, extraHeaders: Map<String, String> = emptyMap()): JSONArray? {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", APP_USER_AGENT)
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

    suspend fun runEmailRecon(
        rawEmail: String,
        hibpApiKey: String = "",
        githubToken: String = ""
    ): EmailReconResult = withContext(Dispatchers.IO) {
        val clean = rawEmail.trim().lowercase(Locale.US)
        if (!android.util.Patterns.EMAIL_ADDRESS.matcher(clean).matches()) {
            return@withContext EmailReconResult(error = "Invalid email format.")
        }
        val domain = clean.substringAfter("@")
        val mx = dohLookup(domain, "MX")
        val provider = detectMailProvider(mx)
        val generatedSeeds = deriveSeedsFromEmail(clean)

        val sha256 = MessageDigest.getInstance("SHA-256")
            .digest(clean.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

        var gName: String? = null
        var gPref: String? = null
        var gBio: String? = null
        var gLoc: String? = null
        var gUrl: String? = null
        val gAccounts = mutableListOf<String>()
        val gUrls = mutableListOf<String>()

        fetchJson("https://en.gravatar.com/$sha256.json")?.optJSONArray("entry")?.optJSONObject(0)?.let { entry ->
            gName = entry.optString("displayName").takeIf { it.isNotEmpty() && it != "null" }
            gPref = entry.optString("preferredUsername").takeIf { it.isNotEmpty() && it != "null" }
            gBio = entry.optString("aboutMe").takeIf { it.isNotEmpty() && it != "null" }
            gLoc = entry.optString("currentLocation").takeIf { it.isNotEmpty() && it != "null" }
            gUrl = entry.optString("profileUrl").takeIf { it.isNotEmpty() && it != "null" }
            entry.optJSONArray("accounts")?.let { accs ->
                for (i in 0 until accs.length().coerceAtMost(8)) {
                    val a = accs.optJSONObject(i) ?: continue
                    val sn = a.optString("shortname")
                    val u = a.optString("url")
                    if (sn.isNotEmpty() && u.isNotEmpty()) gAccounts.add("$sn: $u")
                }
            }
            entry.optJSONArray("urls")?.let { urls ->
                for (i in 0 until urls.length().coerceAtMost(8)) {
                    val u = urls.optJSONObject(i) ?: continue
                    val v = u.optString("value")
                    val t = u.optString("title").ifEmpty { "Link" }
                    if (v.isNotEmpty()) gUrls.add("$t: $v")
                }
            }
        }

        // Public PGP keyserver lookup (keys.openpgp.org + keyserver.ubuntu.com HKP)
        val pgpKeys = mutableListOf<PgpKeyRecord>()
        try {
            val req = Request.Builder()
                .url("https://keys.openpgp.org/vks/v1/by-email/${URLEncoder.encode(clean, "UTF-8")}")
                .header("User-Agent", APP_USER_AGENT)
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.code == 200) {
                    pgpKeys.add(
                        PgpKeyRecord(
                            source = "keys.openpgp.org",
                            keyId = "Verified public key available",
                            url = "https://keys.openpgp.org/search?q=${URLEncoder.encode(clean, "UTF-8")}"
                        )
                    )
                }
            }
        } catch (_: Exception) {
        }

        try {
            val req = Request.Builder()
                .url("https://keyserver.ubuntu.com/pks/lookup?op=index&options=mr&search=${URLEncoder.encode(clean, "UTF-8")}")
                .header("User-Agent", APP_USER_AGENT)
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.code == 200) {
                    val txt = resp.body?.string().orEmpty()
                    var currentKey: PgpKeyRecord? = null
                    for (line in txt.lines()) {
                        val parts = line.split(":")
                        if (line.startsWith("pub:") && parts.size >= 5) {
                            val ts = parts[4].toLongOrNull() ?: 0L
                            val created = if (ts > 0L) formatEpochDate(ts) else ""
                            currentKey = PgpKeyRecord(
                                source = "keyserver.ubuntu.com",
                                keyId = parts[1],
                                created = created
                            )
                            pgpKeys.add(currentKey)
                        } else if (line.startsWith("uid:") && currentKey != null && currentKey.uid.isEmpty() && parts.size >= 2) {
                            val idx = pgpKeys.lastIndex
                            if (idx >= 0) pgpKeys[idx] = currentKey.copy(uid = parts[1].take(160))
                        }
                        if (pgpKeys.size >= 6) break
                    }
                }
            }
        } catch (_: Exception) {
        }

        // GitHub public user & commit-email search
        val ghHeaders = if (githubToken.isNotBlank()) {
            mapOf("Authorization" to "Bearer ${githubToken.trim()}", "Accept" to "application/vnd.github+json")
        } else {
            mapOf("Accept" to "application/vnd.github+json")
        }
        val ghMatches = mutableListOf<GitHubEmailMatch>()
        fetchJson("https://api.github.com/search/users?q=${URLEncoder.encode(clean, "UTF-8")}+in:email&per_page=5", ghHeaders)
            ?.optJSONArray("items")?.let { items ->
                for (i in 0 until items.length().coerceAtMost(5)) {
                    val it = items.optJSONObject(i) ?: continue
                    ghMatches.add(
                        GitHubEmailMatch(
                            kind = "user_search",
                            login = it.optString("login"),
                            url = it.optString("html_url")
                        )
                    )
                }
            }
        fetchJson("https://api.github.com/search/commits?q=${URLEncoder.encode("author-email:$clean", "UTF-8")}&per_page=5", ghHeaders)
            ?.optJSONArray("items")?.let { items ->
                for (i in 0 until items.length().coerceAtMost(5)) {
                    val it = items.optJSONObject(i) ?: continue
                    val login = it.optJSONObject("author")?.optString("login")
                        ?.takeIf { s -> s.isNotEmpty() && s != "null" }
                        ?: it.optJSONObject("commit")?.optJSONObject("author")?.optString("name").orEmpty()
                    val repo = it.optJSONObject("repository")?.optString("full_name").orEmpty()
                    ghMatches.add(
                        GitHubEmailMatch(
                            kind = "commit_email",
                            login = login,
                            repo = repo,
                            url = it.optString("html_url")
                        )
                    )
                }
            }

        var hibpBreaches: List<String>? = null
        if (hibpApiKey.isNotBlank()) {
            try {
                val req = Request.Builder()
                    .url("https://haveibeenpwned.com/api/v3/breachedaccount/${URLEncoder.encode(clean, "UTF-8")}?truncateResponse=true")
                    .header("hibp-api-key", hibpApiKey.trim())
                    .header("user-agent", APP_USER_AGENT)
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
            gravatarPreferredUsername = gPref,
            gravatarBio = gBio,
            gravatarLocation = gLoc,
            gravatarUrl = gUrl,
            gravatarAccounts = gAccounts,
            gravatarUrls = gUrls,
            pgpKeys = pgpKeys.take(6),
            githubMatches = ghMatches.take(8),
            generatedSeeds = generatedSeeds,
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

    private fun buildPhoneManualDorks(e164: String, intl: String, national: String): List<PhoneManualDork> {
        val digits = national.replace(Regex("\\D"), "").ifEmpty { e164.replace(Regex("\\D"), "") }
        val raw = listOf(
            "E.164 Exact" to "\"$e164\"",
            "International Format" to "\"$intl\"",
            "National Format" to "\"$national\"",
            "Digits Only" to "\"$digits\"",
            "Multi-Format Social & Paste" to "(\"$e164\" OR \"$intl\" OR \"$national\") (site:github.com OR site:linkedin.com OR site:x.com OR site:pastebin.com)"
        )
        return raw.distinctBy { it.second }.map { (label, query) ->
            PhoneManualDork(
                label = label,
                query = query,
                url = "https://www.google.com/search?q=${URLEncoder.encode(query, "UTF-8")}"
            )
        }
    }

    fun analyzePhone(rawPhone: String): PhoneMetadata {
        val util = PhoneNumberUtil.getInstance()
        return try {
            val parsed = util.parse(rawPhone.trim(), null)
            val isValid = util.isValidNumber(parsed)
            val isPossible = util.isPossibleNumber(parsed)
            if (!isValid) {
                return PhoneMetadata(
                    valid = false,
                    possible = isPossible,
                    error = "Invalid number. Include country code (e.g., +919876543210)."
                )
            }
            val e164 = util.format(parsed, PhoneNumberUtil.PhoneNumberFormat.E164)
            val intl = util.format(parsed, PhoneNumberUtil.PhoneNumberFormat.INTERNATIONAL)
            val national = util.format(parsed, PhoneNumberUtil.PhoneNumberFormat.NATIONAL)
            val regionCode = util.getRegionCodeForNumber(parsed) ?: "Unknown"
            val country = if (regionCode != "Unknown") Locale("", regionCode).displayCountry.ifEmpty { regionCode } else "Unknown"
            val regionGeo = runCatching {
                PhoneNumberOfflineGeocoder.getInstance().getDescriptionForNumber(parsed, Locale.ENGLISH)
            }.getOrNull().orEmpty().ifBlank { country }
            val carrierName = runCatching {
                PhoneNumberToCarrierMapper.getInstance().getNameForNumber(parsed, Locale.ENGLISH)
            }.getOrNull().orEmpty().ifBlank { "Unknown / VoIP" }
            val tzList = runCatching {
                PhoneNumberToTimeZonesMapper.getInstance().getTimeZonesForNumber(parsed).toList()
            }.getOrDefault(emptyList())

            val lineType = when (util.getNumberType(parsed)) {
                PhoneNumberUtil.PhoneNumberType.MOBILE -> "Mobile"
                PhoneNumberUtil.PhoneNumberType.FIXED_LINE -> "Fixed Line"
                PhoneNumberUtil.PhoneNumberType.FIXED_LINE_OR_MOBILE -> "Fixed Line or Mobile"
                PhoneNumberUtil.PhoneNumberType.VOIP -> "VoIP"
                PhoneNumberUtil.PhoneNumberType.TOLL_FREE -> "Toll-Free"
                PhoneNumberUtil.PhoneNumberType.PREMIUM_RATE -> "Premium Rate"
                PhoneNumberUtil.PhoneNumberType.SHARED_COST -> "Shared Cost"
                PhoneNumberUtil.PhoneNumberType.PERSONAL_NUMBER -> "Personal Number"
                PhoneNumberUtil.PhoneNumberType.UAN -> "UAN"
                PhoneNumberUtil.PhoneNumberType.PAGER -> "Pager"
                PhoneNumberUtil.PhoneNumberType.VOICEMAIL -> "Voicemail"
                else -> "Other / Unknown"
            }
            PhoneMetadata(
                e164 = e164,
                international = intl,
                national = national,
                valid = isValid,
                possible = isPossible,
                country = country,
                regionCode = regionCode,
                regionGeocoder = regionGeo,
                carrier = carrierName,
                timezones = tzList,
                lineType = lineType,
                manualReviewDorks = buildPhoneManualDorks(e164, intl, national)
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

    private fun normalizeWebsiteUrl(url: String?): String {
        val raw = url?.trim()?.lowercase(Locale.US).orEmpty()
        if (raw.isEmpty()) return ""
        val withScheme = if (!raw.startsWith("http://") && !raw.startsWith("https://") && "." in raw) "https://$raw" else raw
        return try {
            val u = URI(withScheme)
            val host = u.host?.removePrefix("www.").orEmpty()
            val path = u.path?.trimEnd('/').orEmpty()
            if (host.isNotEmpty()) "$host$path" else ""
        } catch (_: Exception) {
            ""
        }
    }

    private fun enrichMetadataFromApis(match: UsernameMatch, enrichments: List<PublicEnrichmentItem>): Map<String, String> {
        val meta = match.metadata.toMutableMap()
        val plat = match.platform.lowercase(Locale.US)
        val handle = match.handle.lowercase(Locale.US)
        when (plat) {
            "github" -> {
                val g = enrichments.firstOrNull {
                    it.source == "GitHub" && (it.fields["login"]?.equals(handle, ignoreCase = true) != false)
                }?.fields.orEmpty()
                g["name"]?.takeIf { it.isNotBlank() && meta["display_name"].isNullOrBlank() }?.let { meta["display_name"] = it }
                g["bio"]?.takeIf { it.isNotBlank() && meta["bio"].isNullOrBlank() }?.let { meta["bio"] = it }
                g["blog"]?.takeIf { it.isNotBlank() && meta["external_website"].isNullOrBlank() }?.let { meta["external_website"] = it }
            }
            "dev.to" -> {
                val d = enrichments.firstOrNull { it.source == "Dev.to" }?.fields.orEmpty()
                d["name"]?.takeIf { it.isNotBlank() && meta["display_name"].isNullOrBlank() }?.let { meta["display_name"] = it }
                d["summary"]?.takeIf { it.isNotBlank() && meta["bio"].isNullOrBlank() }?.let { meta["bio"] = it }
                d["website_url"]?.takeIf { it.isNotBlank() && meta["external_website"].isNullOrBlank() }?.let { meta["external_website"] = it }
            }
            "bluesky" -> {
                val b = enrichments.firstOrNull { it.source == "Bluesky" }?.fields.orEmpty()
                b["displayName"]?.takeIf { it.isNotBlank() && meta["display_name"].isNullOrBlank() }?.let { meta["display_name"] = it }
                b["description"]?.takeIf { it.isNotBlank() && meta["bio"].isNullOrBlank() }?.let { meta["bio"] = it }
            }
            "reddit" -> {
                val r = enrichments.firstOrNull { it.source == "Reddit" }?.fields.orEmpty()
                r["bio"]?.takeIf { it.isNotBlank() && meta["bio"].isNullOrBlank() }?.let { meta["bio"] = it }
            }
        }
        return meta
    }

    fun scoreFindingsWithEvidence(
        matches: List<UsernameMatch>,
        enrichments: List<PublicEnrichmentItem> = emptyList()
    ): List<UsernameMatch> {
        val nowTs = utcTimestampNow()
        val foundIndices = matches.indices.filter { matches[it].status == "FOUND" }
        val effMeta = foundIndices.associateWith { enrichMetadataFromApis(matches[it], enrichments) }
        val evidenceMap = foundIndices.associateWith { mutableListOf<EvidenceItem>() }

        fun addEv(idx: Int, kind: String, description: String, sourceUrl: String, weight: Int) {
            val list = evidenceMap[idx] ?: return
            if (list.any { it.kind == kind && it.description == description }) return
            val ts = matches[idx].checkedAtUtc.ifBlank { nowTs }
            list.add(EvidenceItem(kind, description, sourceUrl, ts, weight))
        }

        // 1. Keybase verified proofs
        val kb = enrichments.firstOrNull { it.source == "Keybase" }?.fields.orEmpty()
        val kbProofs = kb["verified_proofs"]?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
        if (kbProofs.isNotEmpty()) {
            val kbUrl = "https://keybase.io/${kb["username"] ?: matches.firstOrNull { it.platform.equals("Keybase", true) }?.handle.orEmpty()}"
            foundIndices.forEach { idx ->
                val m = matches[idx]
                val pLow = m.platform.lowercase(Locale.US)
                val hLow = m.handle.lowercase(Locale.US)
                if (pLow == "keybase") {
                    addEv(idx, "keybase_proof", "Keybase verified public proof(s): ${kbProofs.size}", kbUrl, 3)
                } else {
                    kbProofs.forEach { proof ->
                        val pStr = proof.lowercase(Locale.US)
                        if ((pLow.substringBefore(" ") in pStr || pLow in pStr) && hLow in pStr) {
                            addEv(idx, "keybase_proof", "Cryptographically verified in Keybase proof ($proof)", kbUrl, 3)
                        }
                    }
                }
            }
        }

        // 2. Pairwise corroboration across FOUND profiles
        for (posA in foundIndices.indices) {
            val i = foundIndices[posA]
            val a = matches[i]
            val ma = effMeta[i].orEmpty()
            val aUrl = a.finalUrl.lowercase(Locale.US).trimEnd('/')
            val aRelMe = ma["public_links"]?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
            val aSameAs = ma["ld_sameAs"]?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
            val aWeb = normalizeWebsiteUrl(ma["external_website"])
            val aBio = ma["bio"]?.trim()?.lowercase(Locale.US).orEmpty()
            val aName = (ma["display_name"] ?: ma["ld_name"])?.trim()?.lowercase(Locale.US).orEmpty()
            val aHash = ma["avatar_ahash"]

            for (posB in posA + 1 until foundIndices.size) {
                val j = foundIndices[posB]
                val b = matches[j]
                val mb = effMeta[j].orEmpty()
                val bUrl = b.finalUrl.lowercase(Locale.US).trimEnd('/')
                val bRelMe = mb["public_links"]?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
                val bSameAs = mb["ld_sameAs"]?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
                val bWeb = normalizeWebsiteUrl(mb["external_website"])
                val bBio = mb["bio"]?.trim()?.lowercase(Locale.US).orEmpty()
                val bName = (mb["display_name"] ?: mb["ld_name"])?.trim()?.lowercase(Locale.US).orEmpty()
                val bHash = mb["avatar_ahash"]

                if (aHash != null && bHash != null && hammingDistanceHex(aHash, bHash) <= 4) {
                    val dist = hammingDistanceHex(aHash, bHash)
                    addEv(i, "avatar_ahash", "Matching avatar perceptual hash with ${b.platform} (aHash distance $dist)", b.finalUrl, 3)
                    addEv(j, "avatar_ahash", "Matching avatar perceptual hash with ${a.platform} (aHash distance $dist)", a.finalUrl, 3)
                }

                if (aBio.length >= 18 && bBio.length >= 18 && (aBio == bBio || aBio.take(32) in bBio || bBio.take(32) in aBio)) {
                    addEv(i, "shared_bio", "Matching bio text with ${b.platform}", b.finalUrl, 2)
                    addEv(j, "shared_bio", "Matching bio text with ${a.platform}", a.finalUrl, 2)
                }

                if (aWeb.isNotEmpty() && aWeb == bWeb) {
                    addEv(i, "shared_website", "Shares linked website '$aWeb' with ${b.platform}", b.finalUrl, 2)
                    addEv(j, "shared_website", "Shares linked website '$bWeb' with ${a.platform}", a.finalUrl, 2)
                }

                if (aName.length >= 3 && aName == bName) {
                    addEv(i, "shared_display_name", "Same display name '$aName' on ${b.platform}", b.finalUrl, 1)
                    addEv(j, "shared_display_name", "Same display name '$bName' on ${a.platform}", a.finalUrl, 1)
                }

                if (bUrl.isNotEmpty() && aRelMe.any { bUrl in it.lowercase(Locale.US) }) {
                    addEv(i, "rel_me", "Links via rel=\"me\" to ${b.platform}", b.finalUrl, 3)
                    addEv(j, "rel_me", "Verified via rel=\"me\" link from ${a.platform}", a.finalUrl, 3)
                }
                if (aUrl.isNotEmpty() && bRelMe.any { aUrl in it.lowercase(Locale.US) }) {
                    addEv(j, "rel_me", "Links via rel=\"me\" to ${a.platform}", a.finalUrl, 3)
                    addEv(i, "rel_me", "Verified via rel=\"me\" link from ${b.platform}", b.finalUrl, 3)
                }

                val aLinksBlob = (aSameAs + listOfNotNull(ma["bio"], ma["external_website"])).joinToString(" ").lowercase(Locale.US)
                val bLinksBlob = (bSameAs + listOfNotNull(mb["bio"], mb["external_website"])).joinToString(" ").lowercase(Locale.US)
                if (bUrl.isNotEmpty() && bUrl in aLinksBlob) {
                    addEv(i, "cross_link", "Cross-links directly to ${b.platform}", b.finalUrl, 3)
                    addEv(j, "cross_link", "Cross-linked from ${a.platform}", a.finalUrl, 3)
                }
                if (aUrl.isNotEmpty() && aUrl in bLinksBlob) {
                    addEv(j, "cross_link", "Cross-links directly to ${a.platform}", a.finalUrl, 3)
                    addEv(i, "cross_link", "Cross-linked from ${b.platform}", b.finalUrl, 3)
                }
            }
        }

        // 3. GitHub twitter_username cross-link
        val gh = enrichments.firstOrNull { it.source == "GitHub" }?.fields.orEmpty()
        val ghTw = gh["twitter_username"]?.trim()?.removePrefix("@")?.lowercase(Locale.US).orEmpty()
        if (ghTw.isNotEmpty()) {
            val ghIdx = foundIndices.firstOrNull { matches[it].platform.equals("GitHub", true) }
            val twIdx = foundIndices.firstOrNull {
                "twitter" in matches[it].platform.lowercase(Locale.US) && matches[it].handle.equals(ghTw, true)
            }
            if (ghIdx != null && twIdx != null) {
                addEv(ghIdx, "cross_link", "GitHub API twitter_username links to @$ghTw", matches[twIdx].finalUrl, 3)
                addEv(twIdx, "cross_link", "Linked from GitHub API twitter_username", matches[ghIdx].finalUrl, 3)
            }
        }

        return matches.mapIndexed { idx, m ->
            if (m.status != "FOUND") {
                m
            } else {
                val evList = evidenceMap[idx].orEmpty()
                val totalWeight = evList.sumOf { it.weight }
                val (conf, vState, unverified) = when {
                    totalWeight == 0 -> Triple("LOW", "UNVERIFIED", true)
                    totalWeight == 1 -> Triple("LOW", "CORROBORATED", false)
                    totalWeight == 2 -> Triple("MEDIUM", "CORROBORATED", false)
                    else -> Triple("HIGH", "CORROBORATED", false)
                }
                m.copy(
                    confidence = conf,
                    verificationState = vState,
                    isUnverified = unverified,
                    evidence = evList
                )
            }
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

    fun extractTargetFingerprints(anchor: UsernameMatch): TargetFingerprints {
        val meta = anchor.metadata
        val displayName = (meta["display_name"] ?: meta["ld_name"]).orEmpty().trim()
        val rawBio = (meta["bio"] ?: meta["ld_description"] ?: meta["og:description"] ?: meta["description"]).orEmpty().trim()
        val bioClean = rawBio.replace(Regex("\\s+"), " ").trim()
        val bioSnippet = if (bioClean.length >= 16) bioClean.take(70).trim() else ""
        val avatarAHash = meta["avatar_ahash"].orEmpty().trim()
        val avatarUrl = meta["avatar_url"].orEmpty().trim()

        val links = linkedSetOf<String>()
        listOf("external_website", "public_links", "ld_sameAs").forEach { key ->
            meta[key]?.split(",")?.map { it.trim() }?.filter { it.startsWith("http://") || it.startsWith("https://") }
                ?.forEach { links.add(it) }
        }
        urlRegexGlobal.findAll(bioClean).forEach { links.add(it.value.trim()) }

        val emails = linkedSetOf<String>()
        meta["public_mailto"]?.split(",")?.map { it.trim().lowercase(Locale.US) }
            ?.filter { emailRegexGlobal.matches(it) }?.forEach { emails.add(it) }
        emailRegexGlobal.findAll(bioClean).forEach { emails.add(it.value.lowercase(Locale.US)) }

        val mentionRegex = Regex("""(?<![a-zA-Z0-9._-])@([a-zA-Z0-9._-]{2,32})""")
        val anchorLow = anchor.handle.trim().lowercase(Locale.US)
        val mentionedHandles = linkedSetOf<String>()
        mentionRegex.findAll(bioClean).forEach { m ->
            val h = m.groupValues[1].trim()
            val hLow = h.lowercase(Locale.US)
            if (hLow.isNotEmpty() && hLow != anchorLow && hLow !in reservedSocialSlugs) {
                mentionedHandles.add(h)
            }
        }

        return TargetFingerprints(
            anchorPlatform = anchor.platform,
            anchorHandle = anchor.handle,
            anchorUrl = anchor.finalUrl,
            displayName = displayName,
            bioSnippet = bioSnippet,
            avatarAHash = avatarAHash,
            avatarUrl = avatarUrl,
            links = links.toList(),
            emails = emails.toList(),
            mentionedHandles = mentionedHandles.toList()
        )
    }

    fun scoreMatchAgainstAnchor(candidate: UsernameMatch, fp: TargetFingerprints): Pair<Int, List<String>> {
        val meta = candidate.metadata
        var score = 0
        val reasons = mutableListOf<String>()

        val anchorUrl = fp.anchorUrl.trim().lowercase(Locale.US).trimEnd('/')
        val candUrl = candidate.finalUrl.trim().lowercase(Locale.US).trimEnd('/')

        val candHash = meta["avatar_ahash"].orEmpty().trim()
        if (fp.avatarAHash.isNotEmpty() && candHash.isNotEmpty()) {
            val dist = hammingDistanceHex(fp.avatarAHash, candHash)
            if (dist <= 4) {
                score += 45
                reasons.add("Matching avatar perceptual hash (aHash distance $dist, +45)")
            } else if (dist <= 10) {
                score += 20
                reasons.add("Similar avatar perceptual hash (aHash distance $dist, +20)")
            }
        }

        val candLinkBlob = listOfNotNull(
            meta["public_links"],
            meta["ld_sameAs"],
            meta["external_website"],
            meta["bio"],
            meta["ld_description"]
        ).joinToString(" ").lowercase(Locale.US)
        if (anchorUrl.isNotEmpty() && candUrl != anchorUrl && anchorUrl in candLinkBlob) {
            score += 35
            reasons.add("Direct backlink to anchor ${fp.anchorUrl} (+35)")
        }

        val fpNormLinks = fp.links.map { normalizeWebsiteUrl(it) }.filter { it.isNotEmpty() }.toMutableSet()
        if (anchorUrl.isNotEmpty()) fpNormLinks.remove(normalizeWebsiteUrl(anchorUrl))
        val candNormLinks = buildSet {
            listOf("public_links", "ld_sameAs", "external_website").forEach { k ->
                meta[k]?.split(",")?.map { normalizeWebsiteUrl(it) }?.filter { it.isNotEmpty() }?.let { addAll(it) }
            }
            urlRegexGlobal.findAll(meta["bio"].orEmpty()).forEach { m ->
                normalizeWebsiteUrl(m.value).takeIf { it.isNotEmpty() }?.let { add(it) }
            }
        }
        val sharedLinks = (fpNormLinks intersect candNormLinks).sorted()
        if (sharedLinks.isNotEmpty()) {
            score += 25
            reasons.add("Shared outbound link: ${sharedLinks.take(2).joinToString(", ")} (+25)")
        }

        val fpEmails = fp.emails.map { it.trim().lowercase(Locale.US) }.filter { it.isNotEmpty() }.toSet()
        val candEmails = buildSet {
            meta["public_mailto"]?.split(",")?.map { it.trim().lowercase(Locale.US) }
                ?.filter { emailRegexGlobal.matches(it) }?.let { addAll(it) }
            emailRegexGlobal.findAll(meta["bio"].orEmpty()).forEach { add(it.value.lowercase(Locale.US)) }
        }
        val sharedEmails = (fpEmails intersect candEmails).sorted()
        if (sharedEmails.isNotEmpty()) {
            score += 40
            reasons.add("Shared public email: ${sharedEmails.take(2).joinToString(", ")} (+40)")
        }

        val fpBio = fp.bioSnippet.trim().lowercase(Locale.US)
        val candBio = (meta["bio"] ?: meta["ld_description"]).orEmpty().replace(Regex("\\s+"), " ").trim().lowercase(Locale.US)
        if (fpBio.length >= 16 && candBio.length >= 16) {
            val wordRegex = Regex("[a-z0-9]{3,}")
            val fpWords = wordRegex.findAll(fpBio).map { it.value }.toSet()
            val candWords = wordRegex.findAll(candBio).map { it.value }.toSet()
            if (fpBio.take(28) in candBio || candBio.take(28) in fpBio || (fpWords intersect candWords).size >= 4) {
                score += 25
                reasons.add("Bio phrase overlap (+25)")
            }
        }

        val fpName = fp.displayName.trim().lowercase(Locale.US)
        val candName = (meta["display_name"] ?: meta["ld_name"]).orEmpty().trim().lowercase(Locale.US)
        if (fpName.length >= 3 && candName == fpName) {
            score += 15
            reasons.add("Exact display name match '${fp.displayName}' (+15)")
        }

        return score.coerceAtMost(100) to reasons
    }

    private suspend fun runFingerprintGoogleDorks(
        fp: TargetFingerprints,
        keys: ApiKeysConfig
    ): List<GoogleDorkResult> = withContext(Dispatchers.IO) {
        if (keys.googleApiKey.isBlank() || keys.googleCx.isBlank()) return@withContext emptyList()
        val queries = mutableListOf<Pair<String, String>>()
        val handle = fp.anchorHandle.trim()
        val displayName = fp.displayName.trim()
        val bioSnippet = fp.bioSnippet.trim()

        if (handle.isNotEmpty()) queries.add("Exact Handle Mention" to "\"$handle\"")
        if (displayName.isNotEmpty() && handle.isNotEmpty() && !displayName.equals(handle, ignoreCase = true)) {
            queries.add("Name + Handle" to "\"$displayName\" \"$handle\"")
        }
        if (bioSnippet.isNotEmpty()) queries.add("Bio Snippet" to "\"$bioSnippet\"")
        fp.emails.take(2).forEach { em -> queries.add("Extracted Email" to "\"$em\"") }
        if (queries.isEmpty()) return@withContext emptyList()

        val results = mutableListOf<GoogleDorkResult>()
        queries.forEach { (cat, query) ->
            val url = "https://www.googleapis.com/customsearch/v1" +
                "?key=${URLEncoder.encode(keys.googleApiKey.trim(), "UTF-8")}" +
                "&cx=${URLEncoder.encode(keys.googleCx.trim(), "UTF-8")}" +
                "&q=${URLEncoder.encode(query, "UTF-8")}&num=5"
            fetchJson(url)?.optJSONArray("items")?.let { items ->
                for (i in 0 until items.length()) {
                    val item = items.optJSONObject(i) ?: continue
                    results.add(
                        GoogleDorkResult(
                            category = cat,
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

    suspend fun pivotOnFingerprints(
        context: Context?,
        fingerprints: TargetFingerprints,
        allCandidates: List<UsernameMatch>,
        selectedCategory: String = "All",
        keys: ApiKeysConfig = ApiKeysConfig()
    ): TargetPivotResult = withContext(Dispatchers.IO) {
        val anchorUrlNorm = fingerprints.anchorUrl.trim().lowercase(Locale.US).trimEnd('/')
        val scoredMatches = allCandidates
            .filter { it.status == "FOUND" }
            .map { cand ->
                val (sc, reasons) = scoreMatchAgainstAnchor(cand, fingerprints)
                val isAnchor = cand.platform.equals(fingerprints.anchorPlatform, ignoreCase = true) &&
                    cand.finalUrl.trim().lowercase(Locale.US).trimEnd('/') == anchorUrlNorm
                ScoredPivotMatch(
                    platform = cand.platform,
                    username = cand.handle,
                    finalUrl = cand.finalUrl,
                    status = cand.status,
                    matchScore = sc,
                    matchReasons = reasons,
                    isAnchor = isAnchor,
                    checkedAtUtc = cand.checkedAtUtc.ifBlank { utcTimestampNow() },
                    metadata = cand.metadata
                )
            }
            .sortedWith(compareByDescending<ScoredPivotMatch> { it.isAnchor }.thenByDescending { it.matchScore })

        val alreadyChecked = allCandidates.map { it.handle.trim().lowercase(Locale.US) }.toMutableSet()
        if (fingerprints.anchorHandle.isNotBlank()) alreadyChecked.add(fingerprints.anchorHandle.trim().lowercase(Locale.US))

        val secondaryHandles = fingerprints.mentionedHandles
            .map { it.trim() }
            .filter { it.isNotEmpty() && it.lowercase(Locale.US) !in alreadyChecked }
            .distinctBy { it.lowercase(Locale.US) }
            .take(3)

        val secondaryRecon = if (secondaryHandles.isNotEmpty()) {
            runUsernameRecon(
                handles = secondaryHandles,
                selectedCategory = selectedCategory,
                extractMeta = true,
                keys = keys,
                context = context,
                seedSources = secondaryHandles.associate { it.lowercase(Locale.US) to "pivoted" },
                depth = 1
            )
        } else {
            emptyList()
        }

        val fpDorks = runFingerprintGoogleDorks(fingerprints, keys)
        TargetPivotResult(
            fingerprints = fingerprints,
            scoredMatches = scoredMatches,
            secondaryHandleRecon = secondaryRecon,
            fingerprintDorks = fpDorks
        )
    }

    fun toJsonReport(report: OsintReport): String {
        val root = JSONObject()
        val graph = if (report.entityGraph.accounts.isEmpty() && report.usernameMatches.any { it.status == "FOUND" }) {
            buildEntityGraph(report)
        } else {
            report.entityGraph
        }
        root.put("target", report.targetLabel)
        root.put("generated_at_utc", report.generatedAtUtc.ifBlank { utcTimestampNow() })
        root.put("disclaimer", report.disclaimer)
        root.put("scan_scope", JSONObject(report.scanScope))
        root.put("timeline", JSONArray().apply {
            report.timeline.forEach { ev ->
                put(JSONObject().apply {
                    put("timestamp_utc", ev.timestampUtc)
                    put("stage", ev.stage)
                    put("detail", ev.detail)
                })
            }
        })
        root.put("entity_graph", JSONObject().apply {
            put("person_label", graph.personLabel)
            put("accounts", JSONArray().apply {
                graph.accounts.forEach { a ->
                    put(JSONObject().apply {
                        put("platform", a.platform)
                        put("username", a.username)
                        put("source_url", a.sourceUrl)
                        put("timestamp_utc", a.timestampUtc)
                        put("confidence", a.confidence)
                        put("verification_state", a.verificationState)
                        put("confirmed", a.confirmed)
                        put("evidence", JSONArray().apply {
                            a.evidence.forEach { ev ->
                                put(JSONObject().apply {
                                    put("kind", ev.kind)
                                    put("description", ev.description)
                                    put("source_url", ev.sourceUrl)
                                    put("timestamp_utc", ev.timestampUtc)
                                })
                            }
                        })
                    })
                }
            })
            put("emails", JSONArray().apply {
                graph.emails.forEach { n ->
                    put(JSONObject().apply {
                        put("value", n.value)
                        put("source_url", n.sourceUrl)
                        put("timestamp_utc", n.timestampUtc)
                        put("confidence", n.confidence)
                        put("evidence", JSONArray(n.evidence))
                    })
                }
            })
            put("domains", JSONArray().apply {
                graph.domains.forEach { n ->
                    put(JSONObject().apply {
                        put("value", n.value)
                        put("source_url", n.sourceUrl)
                        put("timestamp_utc", n.timestampUtc)
                        put("confidence", n.confidence)
                        put("evidence", JSONArray(n.evidence))
                    })
                }
            })
            put("phones", JSONArray().apply {
                graph.phones.forEach { n ->
                    put(JSONObject().apply {
                        put("value", n.value)
                        put("source_url", n.sourceUrl)
                        put("timestamp_utc", n.timestampUtc)
                        put("confidence", n.confidence)
                        put("evidence", JSONArray(n.evidence))
                    })
                }
            })
        })
        root.put("candidate_decisions", JSONObject().apply {
            report.candidateDecisions.forEach { (k, v) -> put(k, v.name) }
        })
        root.put("target_state", JSONObject().apply {
            put("known_usernames", JSONArray(report.targetState.knownUsernames))
            put("emails", JSONArray(report.targetState.emails))
            put("domains", JSONArray(report.targetState.domains))
            put("names", JSONArray(report.targetState.names))
            put("avatar_hashes", JSONArray(report.targetState.avatarHashes))
            put("phones", JSONArray(report.targetState.phones))
            put("rejected_keys", JSONArray(report.targetState.rejectedKeys.toList()))
            put("confirmed_count", report.targetState.confirmedProfiles.size)
        })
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
                    put("is_inconclusive", m.isInconclusive)
                    put("verification_state", m.verificationState)
                    m.httpStatus?.let { put("http_status", it) }
                    put("checked_at_utc", m.checkedAtUtc)
                    put("seed_source", m.seedSource)
                    put("depth", m.depth)
                    put("evidence", JSONArray().apply {
                        m.evidence.forEach { ev ->
                            put(JSONObject().apply {
                                put("kind", ev.kind)
                                put("description", ev.description)
                                put("source_url", ev.sourceUrl)
                                put("timestamp_utc", ev.timestampUtc)
                                put("weight", ev.weight)
                            })
                        }
                    })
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
                put("gravatar_preferred_username", em.gravatarPreferredUsername)
                put("gravatar_bio", em.gravatarBio)
                put("gravatar_location", em.gravatarLocation)
                put("gravatar_url", em.gravatarUrl)
                put("gravatar_accounts", JSONArray(em.gravatarAccounts))
                put("gravatar_urls", JSONArray(em.gravatarUrls))
                put("generated_seeds", JSONArray(em.generatedSeeds))
                put("pgp_keys", JSONArray().apply {
                    em.pgpKeys.forEach { k ->
                        put(JSONObject().apply {
                            put("source", k.source)
                            put("key_id", k.keyId)
                            put("uid", k.uid)
                            put("created", k.created)
                            put("url", k.url)
                        })
                    }
                })
                put("github_matches", JSONArray().apply {
                    em.githubMatches.forEach { g ->
                        put(JSONObject().apply {
                            put("kind", g.kind)
                            put("login", g.login)
                            put("repo", g.repo)
                            put("url", g.url)
                        })
                    }
                })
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
                put("national", ph.national)
                put("valid", ph.valid)
                put("possible", ph.possible)
                put("country", ph.country)
                put("region_code", ph.regionCode)
                put("region_geocoder", ph.regionGeocoder)
                put("carrier", ph.carrier)
                put("timezones", JSONArray(ph.timezones))
                put("line_type", ph.lineType)
                put("manual_review_dorks", JSONArray().apply {
                    ph.manualReviewDorks.forEach { d ->
                        put(JSONObject().apply {
                            put("label", d.label)
                            put("query", d.query)
                            put("url", d.url)
                        })
                    }
                })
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
        report.targetPivot?.let { tp ->
            root.put("target_pivot", JSONObject().apply {
                put("fingerprints", JSONObject().apply {
                    put("anchor_platform", tp.fingerprints.anchorPlatform)
                    put("anchor_handle", tp.fingerprints.anchorHandle)
                    put("anchor_url", tp.fingerprints.anchorUrl)
                    put("display_name", tp.fingerprints.displayName)
                    put("bio_snippet", tp.fingerprints.bioSnippet)
                    put("avatar_ahash", tp.fingerprints.avatarAHash)
                    put("avatar_url", tp.fingerprints.avatarUrl)
                    put("links", JSONArray(tp.fingerprints.links))
                    put("emails", JSONArray(tp.fingerprints.emails))
                    put("mentioned_handles", JSONArray(tp.fingerprints.mentionedHandles))
                })
                put("scored_matches", JSONArray().apply {
                    tp.scoredMatches.forEach { sm ->
                        put(JSONObject().apply {
                            put("platform", sm.platform)
                            put("username", sm.username)
                            put("final_url", sm.finalUrl)
                            put("status", sm.status)
                            put("match_score", sm.matchScore)
                            put("match_reasons", JSONArray(sm.matchReasons))
                            put("is_anchor", sm.isAnchor)
                            put("checked_at_utc", sm.checkedAtUtc)
                            put("metadata", JSONObject(sm.metadata))
                        })
                    }
                })
                put("secondary_handle_recon", JSONArray().apply {
                    tp.secondaryHandleRecon.forEach { s ->
                        put(JSONObject().apply {
                            put("handle", s.handle)
                            put("platform", s.platform)
                            put("category", s.category)
                            put("status", s.status)
                            put("confidence", s.confidence)
                            put("final_url", s.finalUrl)
                            put("checked_at_utc", s.checkedAtUtc)
                            put("metadata", JSONObject(s.metadata))
                        })
                    }
                })
                put("fingerprint_dorks", JSONArray().apply {
                    tp.fingerprintDorks.forEach { d ->
                        put(JSONObject().apply {
                            put("category", d.category)
                            put("title", d.title)
                            put("link", d.link)
                            put("snippet", d.snippet)
                        })
                    }
                })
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
                    val evList = mutableListOf<EvidenceItem>()
                    o.optJSONArray("evidence")?.let { evArr ->
                        for (j in 0 until evArr.length()) {
                            val ev = evArr.optJSONObject(j) ?: continue
                            evList.add(
                                EvidenceItem(
                                    kind = ev.optString("kind"),
                                    description = ev.optString("description"),
                                    sourceUrl = ev.optString("source_url"),
                                    timestampUtc = ev.optString("timestamp_utc"),
                                    weight = ev.optInt("weight", 1)
                                )
                            )
                        }
                    }
                    matches.add(
                        UsernameMatch(
                            handle = o.optString("handle"),
                            platform = o.optString("platform"),
                            category = o.optString("category"),
                            status = status,
                            confidence = o.optString("confidence"),
                            finalUrl = o.optString("final_url"),
                            isFound = o.optBoolean("is_found", status == "FOUND"),
                            isUnverified = o.optBoolean("is_unverified", status == "FOUND" && evList.isEmpty()),
                            isInconclusive = o.optBoolean("is_inconclusive", status == "INCONCLUSIVE" || status == "UNVERIFIED"),
                            verificationState = o.optString("verification_state", if (status == "FOUND") "UNVERIFIED" else status),
                            reason = o.optString("reason").takeIf { it.isNotEmpty() && it != "null" },
                            httpStatus = if (o.has("http_status") && !o.isNull("http_status")) o.optInt("http_status") else null,
                            checkedAtUtc = o.optString("checked_at_utc"),
                            seedSource = o.optString("seed_source", "seed"),
                            depth = o.optInt("depth", 0),
                            evidence = evList,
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
                val pgpList = mutableListOf<PgpKeyRecord>()
                em.optJSONArray("pgp_keys")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        pgpList.add(PgpKeyRecord(o.optString("source"), o.optString("key_id"), o.optString("uid"), o.optString("created"), o.optString("url")))
                    }
                }
                val ghList = mutableListOf<GitHubEmailMatch>()
                em.optJSONArray("github_matches")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        ghList.add(GitHubEmailMatch(o.optString("kind"), o.optString("login"), o.optString("repo"), o.optString("url")))
                    }
                }
                EmailReconResult(
                    email = em.optString("email").takeIf { it.isNotEmpty() && it != "null" },
                    mailProvider = em.optString("mail_provider").takeIf { it.isNotEmpty() && it != "null" },
                    gravatarName = em.optString("gravatar_name").takeIf { it.isNotEmpty() && it != "null" },
                    gravatarPreferredUsername = em.optString("gravatar_preferred_username").takeIf { it.isNotEmpty() && it != "null" },
                    gravatarBio = em.optString("gravatar_bio").takeIf { it.isNotEmpty() && it != "null" },
                    gravatarLocation = em.optString("gravatar_location").takeIf { it.isNotEmpty() && it != "null" },
                    gravatarUrl = em.optString("gravatar_url").takeIf { it.isNotEmpty() && it != "null" },
                    gravatarAccounts = jsonArrayToStringList(em.optJSONArray("gravatar_accounts")),
                    gravatarUrls = jsonArrayToStringList(em.optJSONArray("gravatar_urls")),
                    pgpKeys = pgpList,
                    githubMatches = ghList,
                    generatedSeeds = jsonArrayToStringList(em.optJSONArray("generated_seeds")),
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
                val manualDorks = mutableListOf<PhoneManualDork>()
                ph.optJSONArray("manual_review_dorks")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        manualDorks.add(PhoneManualDork(o.optString("label"), o.optString("query"), o.optString("url")))
                    }
                }
                PhoneMetadata(
                    e164 = ph.optString("e164").takeIf { it.isNotEmpty() && it != "null" },
                    international = ph.optString("international").takeIf { it.isNotEmpty() && it != "null" },
                    national = ph.optString("national").takeIf { it.isNotEmpty() && it != "null" },
                    valid = ph.optBoolean("valid", false),
                    possible = ph.optBoolean("possible", false),
                    country = ph.optString("country").takeIf { it.isNotEmpty() && it != "null" },
                    regionCode = ph.optString("region_code").takeIf { it.isNotEmpty() && it != "null" },
                    regionGeocoder = ph.optString("region_geocoder").takeIf { it.isNotEmpty() && it != "null" },
                    carrier = ph.optString("carrier").takeIf { it.isNotEmpty() && it != "null" },
                    timezones = jsonArrayToStringList(ph.optJSONArray("timezones")),
                    lineType = ph.optString("line_type").takeIf { it.isNotEmpty() && it != "null" },
                    manualReviewDorks = manualDorks,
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

            val decisions = linkedMapOf<String, CandidateDecision>()
            root.optJSONObject("candidate_decisions")?.let { decObj ->
                val keys = decObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = runCatching { CandidateDecision.valueOf(decObj.optString(k)) }.getOrNull()
                    if (v != null) decisions[k] = v
                }
            }
            val targetState = buildTargetState(matches, decisions)

            val timeline = mutableListOf<ScanTimelineEvent>()
            root.optJSONArray("timeline")?.let { tArr ->
                for (i in 0 until tArr.length()) {
                    val o = tArr.optJSONObject(i) ?: continue
                    timeline.add(
                        ScanTimelineEvent(
                            timestampUtc = o.optString("timestamp_utc"),
                            stage = o.optString("stage"),
                            detail = o.optString("detail")
                        )
                    )
                }
            }

            val targetPivot = root.optJSONObject("target_pivot")?.let { tp ->
                val fpObj = tp.optJSONObject("fingerprints")
                val fp = TargetFingerprints(
                    anchorPlatform = fpObj?.optString("anchor_platform").orEmpty(),
                    anchorHandle = fpObj?.optString("anchor_handle").orEmpty(),
                    anchorUrl = fpObj?.optString("anchor_url").orEmpty(),
                    displayName = fpObj?.optString("display_name").orEmpty(),
                    bioSnippet = fpObj?.optString("bio_snippet").orEmpty(),
                    avatarAHash = fpObj?.optString("avatar_ahash").orEmpty(),
                    avatarUrl = fpObj?.optString("avatar_url").orEmpty(),
                    links = jsonArrayToStringList(fpObj?.optJSONArray("links")),
                    emails = jsonArrayToStringList(fpObj?.optJSONArray("emails")),
                    mentionedHandles = jsonArrayToStringList(fpObj?.optJSONArray("mentioned_handles"))
                )
                val scored = mutableListOf<ScoredPivotMatch>()
                tp.optJSONArray("scored_matches")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        scored.add(
                            ScoredPivotMatch(
                                platform = o.optString("platform"),
                                username = o.optString("username"),
                                finalUrl = o.optString("final_url"),
                                status = o.optString("status"),
                                matchScore = o.optInt("match_score", 0),
                                matchReasons = jsonArrayToStringList(o.optJSONArray("match_reasons")),
                                isAnchor = o.optBoolean("is_anchor", false),
                                checkedAtUtc = o.optString("checked_at_utc"),
                                metadata = jsonToStringMap(o.optJSONObject("metadata"))
                            )
                        )
                    }
                }
                val secRecon = mutableListOf<UsernameMatch>()
                tp.optJSONArray("secondary_handle_recon")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val st = o.optString("status")
                        secRecon.add(
                            UsernameMatch(
                                handle = o.optString("handle"),
                                platform = o.optString("platform"),
                                category = o.optString("category"),
                                status = st,
                                confidence = o.optString("confidence"),
                                finalUrl = o.optString("final_url"),
                                isFound = st == "FOUND",
                                checkedAtUtc = o.optString("checked_at_utc"),
                                metadata = jsonToStringMap(o.optJSONObject("metadata"))
                            )
                        )
                    }
                }
                val fpDorks = mutableListOf<GoogleDorkResult>()
                tp.optJSONArray("fingerprint_dorks")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        fpDorks.add(GoogleDorkResult(o.optString("category"), o.optString("title"), o.optString("link"), o.optString("snippet")))
                    }
                }
                TargetPivotResult(fp, scored, secRecon, fpDorks)
            }

            val accountChecks = mutableListOf<AccountCheckResult>()
            root.optJSONArray("registered_accounts")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val othersMap = jsonToStringMap(o.optJSONObject("others")).takeIf { it.isNotEmpty() }
                    accountChecks.add(
                        AccountCheckResult(
                            name = o.optString("name"),
                            domain = o.optString("domain"),
                            category = o.optString("category"),
                            method = o.optString("method", "other"),
                            status = o.optString("status", "ERROR"),
                            emailRecovery = o.optString("emailRecovery").takeIf { it.isNotEmpty() && it != "null" },
                            phoneNumber = o.optString("phoneNumber").takeIf { it.isNotEmpty() && it != "null" },
                            others = othersMap,
                            errorMessage = o.optString("errorMessage").takeIf { it.isNotEmpty() && it != "null" }
                        )
                    )
                }
            }

            val baseReport = OsintReport(
                targetLabel = target,
                generatedAtUtc = root.optString("generated_at_utc"),
                disclaimer = root.optString("disclaimer", DISCLAIMER_TEXT),
                scanScope = jsonToStringMap(root.optJSONObject("scan_scope")),
                usernameMatches = matches,
                candidateDecisions = decisions,
                targetState = targetState,
                timeline = timeline,
                targetPivot = targetPivot,
                enrichments = enrichments,
                dossiers = dossiers,
                networkSignals = signals,
                correlations = correlations,
                domainRecon = domainRecon,
                emailRecon = emailRecon,
                accountChecks = accountChecks,
                ipRecon = ipRecon,
                phoneMetadata = phone,
                googleDorks = dorks,
                imageAnalysis = imgAnalysis
            )
            baseReport.copy(entityGraph = buildEntityGraph(baseReport))
        } catch (_: Exception) {
            null
        }
    }

    private fun htmlEscape(raw: String): String {
        return raw
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
    }

    fun toHtmlSummary(report: OsintReport): String {
        val graph = if (report.entityGraph.accounts.isEmpty() && report.usernameMatches.any { it.status == "FOUND" }) {
            buildEntityGraph(report)
        } else {
            report.entityGraph
        }
        val tsFallback = report.generatedAtUtc.ifBlank { utcTimestampNow() }
        val scopeHtml = report.scanScope.entries
            .filter { it.value.isNotBlank() }
            .joinToString(", ") { "<b>${htmlEscape(it.key)}:</b> ${htmlEscape(it.value)}" }
            .ifBlank { htmlEscape(report.targetLabel) }

        val foundRows = report.usernameMatches.filter { it.status == "FOUND" }.joinToString("") { m ->
            val confLabel = if (m.verificationState == "UNVERIFIED") "UNVERIFIED [LOW]" else m.confidence
            val evHtml = m.evidence.joinToString("<br>") { ev ->
                "• ${htmlEscape(ev.description)} (source: ${htmlEscape(ev.sourceUrl)}, ${htmlEscape(ev.timestampUtc)})"
            }.ifBlank { htmlEscape(m.reason ?: "No corroborating evidence") }
            val checkedAt = m.checkedAtUtc.ifBlank { tsFallback }
            "<tr>" +
                "<td>${htmlEscape(m.platform)}</td>" +
                "<td>@${htmlEscape(m.handle)} (${htmlEscape(m.seedSource)}, d${m.depth})</td>" +
                "<td>${htmlEscape(confLabel)}</td>" +
                "<td><a href='${htmlEscape(m.finalUrl)}'>${htmlEscape(m.finalUrl)}</a></td>" +
                "<td>${htmlEscape(checkedAt)}</td>" +
                "<td>$evHtml</td>" +
                "</tr>"
        }

        val manualRows = report.usernameMatches.filter { it.status == "INCONCLUSIVE" }.joinToString("") { m ->
            "<li><b>${htmlEscape(m.platform)}</b> (@${htmlEscape(m.handle)}): <a href='${htmlEscape(m.finalUrl)}'>${htmlEscape(m.finalUrl)}</a> — ${htmlEscape(m.reason ?: "Manual review")} (${htmlEscape(m.checkedAtUtc.ifBlank { tsFallback })})</li>"
        }

        val timelineRows = report.timeline.joinToString("") { ev ->
            "<tr><td>${htmlEscape(ev.timestampUtc)}</td><td>${htmlEscape(ev.stage)}</td><td>${htmlEscape(ev.detail)}</td></tr>"
        }

        val pivotHtml = report.targetPivot?.let { tp ->
            val rows = tp.scoredMatches.joinToString("") { sm ->
                val badge = if (sm.isAnchor) "ANCHOR" else "${sm.matchScore}%"
                val reasons = sm.matchReasons.joinToString("; ").ifBlank { "No shared fingerprints" }
                "<tr><td>${htmlEscape(sm.platform)}</td><td>@${htmlEscape(sm.username)}</td><td>$badge</td>" +
                    "<td>${htmlEscape(reasons)}</td><td><a href='${htmlEscape(sm.finalUrl)}'>${htmlEscape(sm.finalUrl)}</a></td>" +
                    "<td>${htmlEscape(sm.checkedAtUtc)}</td></tr>"
            }
            """
            <h3>Target-Lock Pivot Dossier (Anchor: ${htmlEscape(tp.fingerprints.anchorPlatform)} @${htmlEscape(tp.fingerprints.anchorHandle)})</h3>
            <table border="1" cellpadding="6" cellspacing="0" style="border-collapse:collapse;width:100%;">
              <tr><th>Platform</th><th>Handle</th><th>Score</th><th>Match Reasons</th><th>Source URL</th><th>Timestamp</th></tr>
              ${rows.ifBlank { "<tr><td colspan='6'>None</td></tr>" }}
            </table>
            """.trimIndent()
        }.orEmpty()

        return """
            <html><body style="font-family:sans-serif;background:#0b1120;color:#e2e8f0;padding:16px;">
            <h2 style="color:#38bdf8;">Social OSINT Report: ${htmlEscape(report.targetLabel)}</h2>
            <p style="color:#94a3b8;">Generated (UTC): ${htmlEscape(tsFallback)}</p>
            <div style="background:#0f172a;border-left:4px solid #38bdf8;padding:10px;margin-bottom:12px;">
              <div><b>Disclaimer:</b> ${htmlEscape(report.disclaimer)}</div>
              <div><b>Scan Scope:</b> $scopeHtml</div>
            </div>
            <h3>Entity Graph</h3>
            <ul>
              <li><b>Person:</b> ${htmlEscape(graph.personLabel)}</li>
              <li><b>Accounts (${graph.accounts.size}):</b> ${graph.accounts.joinToString(", ") { "${htmlEscape(it.platform)} (@${htmlEscape(it.username)}, ${htmlEscape(it.confidence)})" }.ifBlank { "None" }}</li>
              <li><b>Emails (${graph.emails.size}):</b> ${graph.emails.joinToString(", ") { htmlEscape(it.value) }.ifBlank { "None" }}</li>
              <li><b>Domains (${graph.domains.size}):</b> ${graph.domains.joinToString(", ") { htmlEscape(it.value) }.ifBlank { "None" }}</li>
              <li><b>Phones (${graph.phones.size}):</b> ${graph.phones.joinToString(", ") { htmlEscape(it.value) }.ifBlank { "None" }}</li>
            </ul>
            <h3>Found Profiles</h3>
            <table border="1" cellpadding="6" cellspacing="0" style="border-collapse:collapse;width:100%;">
              <tr><th>Platform</th><th>Handle</th><th>Confidence</th><th>Source URL</th><th>Timestamp</th><th>Evidence</th></tr>
              ${foundRows.ifBlank { "<tr><td colspan='6'>None</td></tr>" }}
            </table>
            $pivotHtml
            <h3>Needs Manual Review (INCONCLUSIVE — not counted as findings)</h3>
            <ul>${manualRows.ifBlank { "<li>None</li>" }}</ul>
            <h3>Registered Accounts (${report.accountChecks.count { it.status == "FOUND" }} found / ${report.accountChecks.size} checked)</h3>
            <ul>${report.accountChecks.filter { it.status == "FOUND" }.joinToString("") { acc ->
                val extras = listOfNotNull(acc.emailRecovery, acc.phoneNumber, acc.others?.values?.joinToString(" | ")).joinToString(" • ")
                "<li><b>${htmlEscape(acc.name)}</b> (${htmlEscape(acc.domain)}, ${htmlEscape(acc.category)}) ${if (extras.isNotEmpty()) "- ${htmlEscape(extras)}" else ""}</li>"
            }.ifBlank { "<li>None</li>" }}</ul>
            <h3>Scan Timeline</h3>
            <table border="1" cellpadding="6" cellspacing="0" style="border-collapse:collapse;width:100%;">
              <tr><th>Timestamp</th><th>Stage</th><th>Detail</th></tr>
              ${timelineRows.ifBlank { "<tr><td colspan='3'>No timeline events</td></tr>" }}
            </table>
            <h3>Raw JSON</h3><pre>${htmlEscape(toJsonReport(report))}</pre>
            </body></html>
        """.trimIndent()
    }

    fun toReadablePdfReport(report: OsintReport): String {
        val graph = if (report.entityGraph.accounts.isEmpty() && report.usernameMatches.any { it.status == "FOUND" }) {
            buildEntityGraph(report)
        } else {
            report.entityGraph
        }
        val tsFallback = report.generatedAtUtc.ifBlank { utcTimestampNow() }
        return buildString {
            appendLine("Generated (UTC): $tsFallback")
            appendLine("Disclaimer: ${report.disclaimer}")
            appendLine("Scan Scope: ${report.scanScope.entries.filter { it.value.isNotBlank() }.joinToString(", ") { "${it.key}=${it.value}" }.ifBlank { report.targetLabel }}")
            appendLine()
            appendLine("=== ENTITY GRAPH ===")
            appendLine("Person: ${graph.personLabel}")
            appendLine("  Accounts (${graph.accounts.size}):")
            graph.accounts.forEach { a ->
                appendLine("    - ${a.platform} (@${a.username}) [${a.confidence}/${a.verificationState}]")
                appendLine("      Source URL: ${a.sourceUrl} | Timestamp: ${a.timestampUtc}")
                a.evidence.forEach { ev ->
                    appendLine("      Evidence: ${ev.description} (source: ${ev.sourceUrl}, ${ev.timestampUtc})")
                }
            }
            appendLine("  Emails (${graph.emails.size}):")
            graph.emails.forEach { e ->
                appendLine("    - ${e.value} [${e.confidence}] | Source: ${e.sourceUrl} | Timestamp: ${e.timestampUtc}")
                e.evidence.forEach { ev -> appendLine("      Evidence: $ev") }
            }
            appendLine("  Domains (${graph.domains.size}):")
            graph.domains.forEach { d ->
                appendLine("    - ${d.value} [${d.confidence}] | Source: ${d.sourceUrl} | Timestamp: ${d.timestampUtc}")
                d.evidence.forEach { ev -> appendLine("      Evidence: $ev") }
            }
            appendLine("  Phones (${graph.phones.size}):")
            graph.phones.forEach { p ->
                appendLine("    - ${p.value} [${p.confidence}] | Source: ${p.sourceUrl} | Timestamp: ${p.timestampUtc}")
                p.evidence.forEach { ev -> appendLine("      Evidence: $ev") }
            }
            appendLine()
            appendLine("=== FOUND PROFILES ===")
            report.usernameMatches.filter { it.status == "FOUND" }.forEach { m ->
                val confLabel = if (m.verificationState == "UNVERIFIED") "UNVERIFIED [LOW]" else m.confidence
                appendLine("- ${m.platform} (@${m.handle}) [$confLabel] (seed=${m.seedSource}, depth=${m.depth})")
                appendLine("  Source URL: ${m.finalUrl}")
                appendLine("  Timestamp: ${m.checkedAtUtc.ifBlank { tsFallback }}")
                if (m.evidence.isEmpty()) {
                    appendLine("  Evidence: None (UNVERIFIED)")
                } else {
                    m.evidence.forEach { ev ->
                        appendLine("  Evidence: ${ev.description} (source: ${ev.sourceUrl}, ${ev.timestampUtc})")
                    }
                }
            }
            val manual = report.usernameMatches.filter { it.status == "INCONCLUSIVE" }
            if (manual.isNotEmpty()) {
                appendLine()
                appendLine("=== NEEDS MANUAL REVIEW (NOT COUNTED AS FINDINGS) ===")
                manual.forEach { m ->
                    appendLine("- ${m.platform} (@${m.handle}): ${m.finalUrl} [${m.checkedAtUtc.ifBlank { tsFallback }}] — ${m.reason ?: "Manual review"}")
                }
            }
            if (report.timeline.isNotEmpty()) {
                appendLine()
                appendLine("=== SCAN TIMELINE ===")
                report.timeline.forEach { ev ->
                    appendLine("- [${ev.timestampUtc}] ${ev.stage}: ${ev.detail}")
                }
            }
            report.targetPivot?.let { tp ->
                appendLine()
                appendLine("=== TARGET-LOCK PIVOT DOSSIER ===")
                appendLine("Locked Anchor: ${tp.fingerprints.anchorPlatform} (@${tp.fingerprints.anchorHandle}) - ${tp.fingerprints.anchorUrl}")
                tp.scoredMatches.forEach { sm ->
                    val tag = if (sm.isAnchor) "ANCHOR" else "${sm.matchScore}%"
                    appendLine("- ${sm.platform} (@${sm.username}) [$tag] | Source URL: ${sm.finalUrl} | Timestamp: ${sm.checkedAtUtc}")
                    if (sm.matchReasons.isNotEmpty()) {
                        appendLine("  Reasons: ${sm.matchReasons.joinToString("; ")}")
                    }
                }
                val secFound = tp.secondaryHandleRecon.filter { it.status == "FOUND" }
                if (secFound.isNotEmpty()) {
                    appendLine("  Secondary @Handle Hits:")
                    secFound.forEach { s ->
                        appendLine("    * ${s.platform} (@${s.handle}): ${s.finalUrl}")
                    }
                }
            }
        }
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
        val foundCount = report.usernameMatches.count { it.status == "FOUND" }
        val summary = buildString {
            append("$foundCount profiles")
            if (report.dossiers.any { it.posts.isNotEmpty() }) append(", posts")
            if (report.enrichments.isNotEmpty()) append(", ${report.enrichments.size} APIs")
            if (report.domainRecon != null) append(", domain")
            if (report.emailRecon != null) append(", email")
            if (report.accountChecks.isNotEmpty()) append(", ${report.accountChecks.count { it.status == "FOUND" }}/${report.accountChecks.size} accounts")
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

    fun hasAcceptedAccountCheckNotice(context: Context): Boolean =
        getSecurePrefs(context).getBoolean("acceptedAccountNotice", false)

    fun setAcceptedAccountCheckNotice(context: Context) {
        getSecurePrefs(context).edit().putBoolean("acceptedAccountNotice", true).apply()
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
