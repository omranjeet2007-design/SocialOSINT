// Derived from holehe (https://github.com/megadose/holehe) by megadose, GPL-3.0. Modified for SocialOsintTool.
package com.socialosint.tool

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

data class AccountCheckResult(
    val name: String,
    val domain: String,
    val category: String,
    val method: String,
    val status: String, // FOUND | NOT_FOUND | RATE_LIMITED | ERROR
    val emailRecovery: String? = null,
    val phoneNumber: String? = null,
    val others: Map<String, String>? = null,
    val frequentRateLimit: Boolean = false,
    val errorMessage: String? = null
)

class HoleheModule(
    val name: String,
    val domain: String,
    val category: String,
    val method: String,
    val run: suspend (email: String, http: HoleheHttp) -> AccountCheckResult
)

data class HoleheResponse(
    val code: Int,
    val body: String,
    val headers: Map<String, String>,
    val cookies: Map<String, String>
) {
    fun jsonOrNull(): JSONObject? = try {
        JSONObject(body)
    } catch (_: Exception) {
        null
    }
}

class HoleheHttp(timeoutMs: Long = 10_000L) {
    private val cookieStore = ConcurrentHashMap<String, MutableList<Cookie>>()

    private val cookieJar = object : CookieJar {
        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            val host = url.host
            val existing = cookieStore.getOrPut(host) { mutableListOf() }
            synchronized(existing) {
                for (c in cookies) {
                    existing.removeAll { it.name == c.name }
                    existing.add(c)
                }
            }
        }

        override fun loadForRequest(url: HttpUrl): List<Cookie> {
            val host = url.host
            return cookieStore[host]?.toList() ?: emptyList()
        }
    }

    private val client = OkHttpClient.Builder()
        .cookieJar(cookieJar)
        .followRedirects(false)
        .followSslRedirects(false)
        .connectTimeout(timeoutMs, TimeUnit.MILLISECONDS)
        .readTimeout(timeoutMs, TimeUnit.MILLISECONDS)
        .writeTimeout(timeoutMs, TimeUnit.MILLISECONDS)
        .build()

    fun getCookie(hostContains: String, name: String): String? {
        return cookieStore.entries
            .firstOrNull { it.key.contains(hostContains, ignoreCase = true) }
            ?.value
            ?.firstOrNull { it.name == name }
            ?.value
    }

    fun allCookiesMap(): Map<String, String> {
        val map = linkedMapOf<String, String>()
        cookieStore.values.forEach { list ->
            list.forEach { c -> map[c.name] = c.value }
        }
        return map
    }

    fun get(url: String, headers: Map<String, String> = emptyMap()): HoleheResponse {
        val b = Request.Builder().url(url).get()
        headers.forEach { (k, v) -> b.header(k, v) }
        return execute(b.build())
    }

    fun head(url: String, headers: Map<String, String> = emptyMap()): HoleheResponse {
        val b = Request.Builder().url(url).head()
        headers.forEach { (k, v) -> b.header(k, v) }
        return execute(b.build())
    }

    fun postForm(url: String, headers: Map<String, String> = emptyMap(), form: Map<String, String>): HoleheResponse {
        val fb = FormBody.Builder()
        form.forEach { (k, v) -> fb.add(k, v) }
        val b = Request.Builder().url(url).post(fb.build())
        headers.forEach { (k, v) -> b.header(k, v) }
        return execute(b.build())
    }

    fun postJson(url: String, headers: Map<String, String> = emptyMap(), jsonBody: String): HoleheResponse {
        val body = jsonBody.toRequestBody("application/json; charset=utf-8".toMediaType())
        val b = Request.Builder().url(url).post(body)
        headers.forEach { (k, v) -> b.header(k, v) }
        return execute(b.build())
    }

    fun postRaw(
        url: String,
        headers: Map<String, String> = emptyMap(),
        rawBody: String,
        mediaType: String = "application/x-www-form-urlencoded; charset=utf-8"
    ): HoleheResponse {
        val body = rawBody.toRequestBody(mediaType.toMediaType())
        val b = Request.Builder().url(url).post(body)
        headers.forEach { (k, v) -> b.header(k, v) }
        return execute(b.build())
    }

    fun postMultipart(
        url: String,
        headers: Map<String, String> = emptyMap(),
        parts: Map<String, String>
    ): HoleheResponse {
        val mb = MultipartBody.Builder().setType(MultipartBody.FORM)
        parts.forEach { (k, v) -> mb.addFormDataPart(k, v) }
        val b = Request.Builder().url(url).post(mb.build())
        headers.forEach { (k, v) -> b.header(k, v) }
        return execute(b.build())
    }

    private fun execute(req: Request): HoleheResponse {
        client.newCall(req).execute().use { resp ->
            val hdrs = linkedMapOf<String, String>()
            for (i in 0 until resp.headers.size) {
                hdrs[resp.headers.name(i).lowercase(Locale.US)] = resp.headers.value(i)
            }
            val bodyStr = resp.body?.string().orEmpty()
            return HoleheResponse(resp.code, bodyStr, hdrs, allCookiesMap())
        }
    }

    companion object {
        val firefoxUAs = listOf(
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:80.0) Gecko/20100101 Firefox/80.0",
            "Mozilla/5.0 (X11; Linux x86_64; rv:80.0) Gecko/20100101 Firefox/80.0",
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 10.15; rv:80.0) Gecko/20100101 Firefox/80.0"
        )
        val chromeUAs = listOf(
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36",
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36",
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
        )

        fun randomFirefox(): String = firefoxUAs.random()
        fun randomChrome(): String = chromeUAs.random()

        fun substringBetween(text: String, start: String, end: String): String? {
            val sIdx = text.indexOf(start)
            if (sIdx < 0) return null
            val from = sIdx + start.length
            val eIdx = text.indexOf(end, from)
            if (eIdx < 0) return null
            return text.substring(from, eIdx)
        }

        fun randomAlnum(length: Int): String {
            val chars = "abcdefghijklmnopqrstuvwxyz0123456789"
            return (1..length).map { chars.random() }.joinToString("")
        }

        fun randomLetters(length: Int): String {
            val chars = "abcdefghijklmnopqrstuvwxyz"
            return (1..length).map { chars.random() }.joinToString("")
        }

        fun md5(input: String): String {
            return MessageDigest.getInstance("MD5")
                .digest(input.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
        }

        fun urlEncode(value: String): String = URLEncoder.encode(value, "UTF-8")
    }
}

object HoleheEngine {
    val passwordRecoveryNames = setOf("adobe", "mail_ru", "odnoklassniki", "samsung")

    val modules: List<HoleheModule> by lazy {
        holeheModulesCms() +
            holeheModulesCompany() +
            holeheModulesCrm() +
            holeheModulesCrowfunding() +
            holeheModulesForum() +
            holeheModulesJobs() +
            holeheModulesLearning() +
            holeheModulesMails() +
            holeheModulesMedias() +
            holeheModulesMedical() +
            holeheModulesMusic() +
            holeheModulesOsint() +
            holeheModulesPayment() +
            holeheModulesPorn() +
            holeheModulesProductivity() +
            holeheModulesProducts() +
            holeheModulesPrograming() +
            holeheModulesRealEstate() +
            holeheModulesShopping() +
            holeheModulesSocialMedia() +
            holeheModulesSoftware() +
            holeheModulesSport() +
            holeheModulesTransport()
    }

    suspend fun runAccountChecks(
        email: String,
        concurrency: Int = 20,
        perModuleTimeoutMs: Long = 12_000L,
        noPasswordRecovery: Boolean = false,
        categories: Set<String>? = null,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): List<AccountCheckResult> = withContext(Dispatchers.IO) {
        val selected = modules.filter { m ->
            (!noPasswordRecovery || m.name.lowercase(Locale.US) !in passwordRecoveryNames) &&
                (categories == null || m.category.lowercase(Locale.US) in categories.map { it.lowercase(Locale.US) })
        }
        val total = selected.size
        val done = AtomicInteger(0)
        val semaphore = Semaphore(concurrency.coerceAtLeast(1))
        val http = HoleheHttp(timeoutMs = perModuleTimeoutMs)

        val results = coroutineScope {
            selected.map { mod ->
                async(Dispatchers.IO) {
                    semaphore.withPermit {
                        try {
                            withTimeout(perModuleTimeoutMs) {
                                mod.run(email.trim(), http)
                            }
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (e: Exception) {
                            AccountCheckResult(
                                name = mod.name,
                                domain = mod.domain,
                                category = mod.category,
                                method = mod.method,
                                status = "ERROR",
                                errorMessage = e.message ?: e.javaClass.simpleName
                            )
                        } finally {
                            onProgress(done.incrementAndGet(), total)
                        }
                    }
                }
            }.awaitAll()
        }

        results.sortedBy { it.name.lowercase(Locale.US) }
    }
}
