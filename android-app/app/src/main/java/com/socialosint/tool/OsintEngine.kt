package com.socialosint.tool

import com.google.i18n.phonenumbers.NumberParseException
import com.google.i18n.phonenumbers.PhoneNumberUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

data class SiteRule(
    val name: String,
    val urlTemplate: String,
    val errorText: String? = null,
    val redirectContains: String? = null
)

data class UsernameMatch(
    val handle: String,
    val platform: String,
    val status: String,
    val finalUrl: String,
    val isFound: Boolean,
    val metadata: Map<String, String> = emptyMap()
)

data class GitHubPublicProfile(
    val login: String,
    val name: String?,
    val bio: String?,
    val company: String?,
    val location: String?,
    val blog: String?,
    val twitterUsername: String?,
    val email: String?,
    val publicRepos: Int,
    val followers: Int,
    val htmlUrl: String
)

data class PhoneMetadata(
    val e164: String? = null,
    val international: String? = null,
    val country: String? = null,
    val regionCode: String? = null,
    val lineType: String? = null,
    val error: String? = null
)

data class OsintReport(
    val usernameMatches: List<UsernameMatch> = emptyList(),
    val githubProfile: GitHubPublicProfile? = null,
    val phoneMetadata: PhoneMetadata? = null
)

object OsintEngine {
    private val userAgents = listOf(
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36",
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36",
        "Mozilla/5.0 (X11; Linux x86_64; rv:125.0) Gecko/20100101 Firefox/125.0"
    )

    private val sites = listOf(
        SiteRule("Instagram", "https://www.instagram.com/{}/", redirectContains = "/accounts/login"),
        SiteRule("Snapchat", "https://www.snapchat.com/add/{}"),
        SiteRule("GitHub", "https://github.com/{}"),
        SiteRule("Reddit", "https://www.reddit.com/user/{}", errorText = "Sorry, nobody on Reddit goes by that name.", redirectContains = "/login"),
        SiteRule("GitLab", "https://gitlab.com/{}", redirectContains = "/users/sign_in"),
        SiteRule("Steam", "https://steamcommunity.com/id/{}", errorText = "The specified profile could not be found."),
        SiteRule("Dev.to", "https://dev.to/{}"),
        SiteRule("Keybase", "https://keybase.io/{}"),
        SiteRule("PyPI", "https://pypi.org/user/{}/"),
        SiteRule("HackerNews", "https://news.ycombinator.com/user?id={}", errorText = "No such user."),
        SiteRule("Medium", "https://medium.com/@{}"),
        SiteRule("Linktree", "https://linktr.ee/{}")
    )

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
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
        extractMeta: Boolean = true,
        concurrency: Int = 6
    ): List<UsernameMatch> = coroutineScope {
        val semaphore = Semaphore(concurrency)
        handles.flatMap { handle ->
            val encoded = withContext(Dispatchers.IO) {
                URLEncoder.encode(handle, "UTF-8")
            }
            sites.map { site ->
                async(Dispatchers.IO) {
                    semaphore.withPermit {
                        checkSite(handle, encoded, site, extractMeta)
                    }
                }
            }
        }.awaitAll()
    }

    private suspend fun checkSite(
        handle: String,
        encodedHandle: String,
        site: SiteRule,
        extractMeta: Boolean
    ): UsernameMatch {
        val targetUrl = site.urlTemplate.replace("{}", encodedHandle)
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

                    if ((code == 429 || code == 503) && attempt == 0) {
                        val retryAfter = resp.header("Retry-After")?.toLongOrNull()?.coerceAtMost(8L) ?: 2L
                        delay(retryAfter * 1000L)
                        return@use
                    }

                    if (site.redirectContains != null && finalUrl.contains(site.redirectContains)) {
                        return UsernameMatch(
                            handle = handle,
                            platform = site.name,
                            status = "NOT_FOUND (Login Redirect)",
                            finalUrl = finalUrl,
                            isFound = false
                        )
                    }

                    val body = resp.body?.string().orEmpty()
                    val found = code == 200 && (site.errorText == null || !body.contains(site.errorText))
                    val metadata = if (found && extractMeta) extractMetadata(body) else emptyMap()

                    return UsernameMatch(
                        handle = handle,
                        platform = site.name,
                        status = if (found) "FOUND" else "NOT_FOUND ($code)",
                        finalUrl = finalUrl,
                        isFound = found,
                        metadata = metadata
                    )
                }
            } catch (e: Exception) {
                lastError = e.javaClass.simpleName
                if (attempt == 0) delay(700L)
            }
        }

        return UsernameMatch(
            handle = handle,
            platform = site.name,
            status = "ERROR ($lastError)",
            finalUrl = targetUrl,
            isFound = false
        )
    }

    private fun extractMetadata(html: String): Map<String, String> {
        val doc = Jsoup.parse(html)
        val meta = linkedMapOf<String, String>()

        for (prop in listOf("og:title", "og:description")) {
            val el = doc.selectFirst("meta[property=$prop]") ?: doc.selectFirst("meta[name=$prop]")
            val content = el?.attr("content")?.trim()
            if (!content.isNullOrEmpty()) {
                meta[prop] = content.take(200)
            }
        }

        val title = doc.title().trim()
        if (title.isNotEmpty() && !meta.containsKey("og:title")) {
            meta["title"] = title.take(120)
        }

        val relMe = doc.select("a[rel~=\\bme\\b][href^=http]")
            .mapNotNull { it.attr("href").trim().takeIf { h -> h.isNotEmpty() } }
            .distinct()
            .take(4)
        if (relMe.isNotEmpty()) {
            meta["public_links"] = relMe.joinToString(", ")
        }

        val mailto = doc.select("a[href^=mailto:]")
            .mapNotNull { it.attr("href").removePrefix("mailto:").substringBefore("?").trim().takeIf { e -> e.contains("@") } }
            .distinct()
            .take(3)
        if (mailto.isNotEmpty()) {
            meta["public_mailto"] = mailto.joinToString(", ")
        }

        return meta
    }

    suspend fun fetchGitHubPublicProfile(username: String): GitHubPublicProfile? = withContext(Dispatchers.IO) {
        val encoded = URLEncoder.encode(username.trim(), "UTF-8")
        val request = Request.Builder()
            .url("https://api.github.com/users/$encoded")
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "SocialOsintTool-Android")
            .build()

        try {
            client.newCall(request).execute().use { resp ->
                if (resp.code != 200) return@withContext null
                val raw = resp.body?.string() ?: return@withContext null
                val json = JSONObject(raw)
                GitHubPublicProfile(
                    login = json.optString("login"),
                    name = json.optString("name").takeIf { it.isNotEmpty() && it != "null" },
                    bio = json.optString("bio").takeIf { it.isNotEmpty() && it != "null" },
                    company = json.optString("company").takeIf { it.isNotEmpty() && it != "null" },
                    location = json.optString("location").takeIf { it.isNotEmpty() && it != "null" },
                    blog = json.optString("blog").takeIf { it.isNotEmpty() && it != "null" },
                    twitterUsername = json.optString("twitter_username").takeIf { it.isNotEmpty() && it != "null" },
                    email = json.optString("email").takeIf { it.isNotEmpty() && it != "null" },
                    publicRepos = json.optInt("public_repos", 0),
                    followers = json.optInt("followers", 0),
                    htmlUrl = json.optString("html_url")
                )
            }
        } catch (_: Exception) {
            null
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
            val country = if (regionCode != "Unknown") {
                Locale("", regionCode).displayCountry.ifEmpty { regionCode }
            } else {
                "Unknown"
            }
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

    fun toJsonReport(report: OsintReport): String {
        val root = JSONObject()
        val matchesArr = JSONArray()
        for (m in report.usernameMatches) {
            val obj = JSONObject()
            obj.put("handle", m.handle)
            obj.put("platform", m.platform)
            obj.put("status", m.status)
            obj.put("final_url", m.finalUrl)
            obj.put("metadata", JSONObject(m.metadata))
            matchesArr.put(obj)
        }
        root.put("username_recon", matchesArr)

        report.githubProfile?.let { gh ->
            val ghObj = JSONObject()
            ghObj.put("login", gh.login)
            ghObj.put("name", gh.name)
            ghObj.put("bio", gh.bio)
            ghObj.put("company", gh.company)
            ghObj.put("location", gh.location)
            ghObj.put("blog", gh.blog)
            ghObj.put("twitter_username", gh.twitterUsername)
            ghObj.put("email", gh.email)
            ghObj.put("public_repos", gh.publicRepos)
            ghObj.put("followers", gh.followers)
            ghObj.put("html_url", gh.htmlUrl)
            root.put("github_public_profile", ghObj)
        }

        report.phoneMetadata?.let { ph ->
            val phObj = JSONObject()
            if (ph.error != null) {
                phObj.put("error", ph.error)
            } else {
                phObj.put("e164", ph.e164)
                phObj.put("international", ph.international)
                phObj.put("country", ph.country)
                phObj.put("region_code", ph.regionCode)
                phObj.put("line_type", ph.lineType)
            }
            root.put("phone_recon", phObj)
        }

        return root.toString(2)
    }
}
