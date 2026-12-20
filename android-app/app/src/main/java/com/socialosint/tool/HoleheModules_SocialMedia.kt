// Derived from holehe (https://github.com/megadose/holehe) by megadose, GPL-3.0. Modified for SocialOsintTool.
package com.socialosint.tool

import org.jsoup.Jsoup

fun holeheModulesSocialMedia(): List<HoleheModule> = listOf(
    HoleheModule("bitmoji", "bitmoji.com", "social_media", "login") { email, http ->
        val req = http.get("https://accounts.snapchat.com")
        val xsrf = HoleheHttp.substringBetween(req.body, "data-xsrf=\"", "\"")
        val webClientId = HoleheHttp.substringBetween(req.body, "ata-web-client-id=\"", "\"")
        if (xsrf == null || webClientId == null) {
            return@HoleheModule AccountCheckResult("bitmoji", "bitmoji.com", "social_media", "login", "RATE_LIMITED")
        }
        val headers = mapOf(
            "User-Agent" to HoleheHttp.randomFirefox(),
            "X-XSRF-TOKEN" to xsrf,
            "Cookie" to "xsrf_token=$xsrf; web_client_id=$webClientId"
        )
        val resp = http.postJson("https://accounts.snapchat.com/accounts/merlin/login", headers, "{\"email\":$email,\"app\":\"BITMOJI_APP\"}")
        if (resp.code == 204) {
            return@HoleheModule AccountCheckResult("bitmoji", "bitmoji.com", "social_media", "login", "NOT_FOUND")
        }
        val has = resp.jsonOrNull()?.optBoolean("hasBitmoji")
            ?: return@HoleheModule AccountCheckResult("bitmoji", "bitmoji.com", "social_media", "login", "RATE_LIMITED")
        AccountCheckResult("bitmoji", "bitmoji.com", "social_media", "login", if (has) "FOUND" else "NOT_FOUND")
    },
    HoleheModule("crevado", "crevado.com", "social_media", "register") { email, http ->
        val headers = mapOf("User-Agent" to HoleheHttp.randomChrome(), "Origin" to "https://crevado.com")
        val req = http.get("https://crevado.com", headers)
        val token = HoleheHttp.substringBetween(req.body, "<meta name=\"csrf-token\" content=\"", "\"")
            ?: return@HoleheModule AccountCheckResult("crevado", "crevado.com", "social_media", "register", "RATE_LIMITED", frequentRateLimit = true)
        val resp = http.postForm(
            "https://crevado.com/",
            headers,
            mapOf("utf8" to "\u2713", "authenticity_token" to token, "plan" to "basic", "account[full_name]" to "", "account[email]" to email, "account[password]" to "", "account[domain]" to "", "account[confirm_madness]" to "", "account[terms_accepted]" to "1")
        )
        val msgErr = HoleheHttp.substringBetween(resp.body, "showFormErrors({\"", "\"")
            ?: return@HoleheModule AccountCheckResult("crevado", "crevado.com", "social_media", "register", "RATE_LIMITED", frequentRateLimit = true)
        val exists = msgErr == "account_email" &&
            HoleheHttp.substringBetween(resp.body, "showFormErrors({\"account_email\":{\"error_message\":\"", "\"") == "has already been taken"
        AccountCheckResult("crevado", "crevado.com", "social_media", "register", if (exists) "FOUND" else "NOT_FOUND", frequentRateLimit = true)
    },
    HoleheModule("discord", "discord.com", "social_media", "register") { email, http ->
        val headers = mapOf("User-Agent" to HoleheHttp.randomFirefox(), "Origin" to "https://discord.com")
        val payload = "{\"fingerprint\":\"\",\"email\":\"$email\",\"username\":\"${HoleheHttp.randomLetters(20)}\",\"password\":\"${HoleheHttp.randomLetters(20)}\",\"invite\":null,\"consent\":true,\"date_of_birth\":\"\",\"gift_code_sku_id\":null,\"captcha_key\":null}"
        val resp = http.postJson("https://discord.com/api/v8/auth/register", headers, payload)
        val json = resp.jsonOrNull()
            ?: return@HoleheModule AccountCheckResult("discord", "discord.com", "social_media", "register", "RATE_LIMITED")
        val status = when {
            json.has("code") -> {
                val errCode = json.optJSONObject("errors")?.optJSONObject("email")?.optJSONArray("_errors")?.optJSONObject(0)?.optString("code")
                when {
                    errCode == "EMAIL_ALREADY_REGISTERED" -> "FOUND"
                    errCode != null -> "NOT_FOUND"
                    else -> "RATE_LIMITED"
                }
            }
            json.optJSONArray("captcha_key")?.optString(0) == "captcha-required" -> "NOT_FOUND"
            else -> "RATE_LIMITED"
        }
        AccountCheckResult("discord", "discord.com", "social_media", "register", status)
    },
    HoleheModule("Facebook", "facebook.com", "social_media", "register") { email, http ->
        val headers = mapOf("User-Agent" to HoleheHttp.randomChrome(), "Origin" to "https://www.facebook.com")
        val req = http.get("https://www.facebook.com/accounts/emailsignup/", headers)
        val token = HoleheHttp.substringBetween(req.body, "{\"config\":{\"csrf_token\":\"", "\"")
            ?: return@HoleheModule AccountCheckResult("Facebook", "facebook.com", "social_media", "register", "RATE_LIMITED", frequentRateLimit = true)
        val resp = http.postForm(
            "https://www.facebook.com/api/v1/web/accounts/web_create_ajax/attempt/",
            headers + ("x-csrftoken" to token),
            mapOf("email" to email, "username" to HoleheHttp.randomAlnum(12), "first_name" to "", "opt_into_one_tap" to "false")
        )
        val check = resp.jsonOrNull()
            ?: return@HoleheModule AccountCheckResult("Facebook", "facebook.com", "social_media", "register", "RATE_LIMITED", frequentRateLimit = true)
        if (check.optString("status") == "fail") {
            return@HoleheModule AccountCheckResult("Facebook", "facebook.com", "social_media", "register", "RATE_LIMITED", frequentRateLimit = true)
        }
        val errors = check.optJSONObject("errors")
        val exists = errors != null && errors.has("email") && (
            errors.optJSONArray("email")?.optJSONObject(0)?.optString("code") == "email_is_taken" ||
                "email_sharing_limit" in errors.toString()
            )
        AccountCheckResult("Facebook", "facebook.com", "social_media", "register", if (exists) "FOUND" else "NOT_FOUND", frequentRateLimit = true)
    },
    HoleheModule("fanpop", "fanpop.com", "social_media", "register") { email, http ->
        val headers = mapOf("User-Agent" to HoleheHttp.randomFirefox(), "X-Requested-With" to "XMLHttpRequest", "Origin" to "https://www.fanpop.com", "Referer" to "https://www.fanpop.com/register")
        val resp = http.postForm(
            "https://www.fanpop.com/login/superlogin",
            headers,
            mapOf("type" to "register", "user[name]" to "", "user[password]" to "", "user[email]" to email, "agreement" to "", "PersistentCookie" to "PersistentCookie", "redirect_url" to "https://www.fanpop.com/", "submissiontype" to "register")
        )
        AccountCheckResult("fanpop", "fanpop.com", "social_media", "register", if ("already registered" in resp.body) "FOUND" else "NOT_FOUND")
    },
    HoleheModule("imgur", "imgur.com", "social_media", "register") { email, http ->
        val headers = mapOf("User-Agent" to HoleheHttp.randomChrome(), "Origin" to "https://imgur.com")
        http.get("https://imgur.com/register?redirect=%2Fuser", headers)
        val resp = http.postForm("https://imgur.com/signin/ajax_email_available", headers + ("X-Requested-With" to "XMLHttpRequest"), mapOf("email" to email))
        if (resp.code != 200) {
            return@HoleheModule AccountCheckResult("imgur", "imgur.com", "social_media", "register", "RATE_LIMITED", frequentRateLimit = true)
        }
        val avail = resp.jsonOrNull()?.optJSONObject("data")?.optBoolean("available", true) ?: true
        val status = if (avail || "Invalid email domain" in resp.body) "NOT_FOUND" else "FOUND"
        AccountCheckResult("imgur", "imgur.com", "social_media", "register", status, frequentRateLimit = true)
    },
    HoleheModule("instagram", "instagram.com", "social_media", "register") { email, http ->
        val headers = mapOf("User-Agent" to HoleheHttp.randomChrome(), "Origin" to "https://www.instagram.com")
        val freq = http.get("https://www.instagram.com/accounts/emailsignup/", headers)
        val token = HoleheHttp.substringBetween(freq.body, "{\\\"config\\\":{\\\"csrf_token\\\":\\\"", "\\\"")
            ?: return@HoleheModule AccountCheckResult("instagram", "instagram.com", "social_media", "register", "RATE_LIMITED", frequentRateLimit = true)
        val check = http.postForm(
            "https://www.instagram.com/api/v1/web/accounts/web_create_ajax/attempt/",
            headers + ("x-csrftoken" to token),
            mapOf("email" to email, "username" to HoleheHttp.randomAlnum(12), "first_name" to "", "opt_into_one_tap" to "false")
        ).jsonOrNull()
            ?: return@HoleheModule AccountCheckResult("instagram", "instagram.com", "social_media", "register", "RATE_LIMITED", frequentRateLimit = true)
        if (check.optString("status") == "fail") {
            return@HoleheModule AccountCheckResult("instagram", "instagram.com", "social_media", "register", "RATE_LIMITED", frequentRateLimit = true)
        }
        val errors = check.optJSONObject("errors")
        val exists = errors != null && errors.has("email") && (
            errors.optJSONArray("email")?.optJSONObject(0)?.optString("code") == "email_is_taken" ||
                "email_sharing_limit" in errors.toString()
            )
        AccountCheckResult("instagram", "instagram.com", "social_media", "register", if (exists) "FOUND" else "NOT_FOUND", frequentRateLimit = true)
    },
    HoleheModule("myspace", "myspace.com", "social_media", "register") { email, http ->
        val headers = mapOf("User-Agent" to HoleheHttp.randomFirefox(), "Origin" to "https://myspace.com", "Referer" to "https://myspace.com/signup/email")
        val r = http.get("https://myspace.com/signup/email", headers)
        val hash = HoleheHttp.substringBetween(r.body, "<input name=\"csrf\" type=\"hidden\" value=\"", "\"")
            ?: return@HoleheModule AccountCheckResult("myspace", "myspace.com", "social_media", "register", "RATE_LIMITED")
        val resp = http.postForm("https://myspace.com/ajax/account/validateemail", headers + mapOf("Hash" to hash, "X-Requested-With" to "XMLHttpRequest"), mapOf("email" to email))
        val exists = "This email address was already used to create an account." in resp.body
        AccountCheckResult("myspace", "myspace.com", "social_media", "register", if (exists) "FOUND" else "NOT_FOUND")
    },
    HoleheModule("odnoklassniki", "ok.ru", "social_media", "password recovery") { email, http ->
        val headers = mapOf("User-Agent" to HoleheHttp.randomChrome(), "Referer" to "https://ok.ru/")
        http.get("https://www.ok.ru/dk?st.cmd=anonymMain&st.accRecovery=on&st.error=errors.password.wrong&st.email=${HoleheHttp.urlEncode(email)}", headers)
        val req = http.get("https://www.ok.ru/dk?st.cmd=anonymRecoveryAfterFailedLogin&st._aid=LeftColumn_Login_ForgotPassword", headers)
        val root = Jsoup.parse(req.body)
        val soup = root.selectFirst("div[data-l=registrationContainer,offer_contact_rest]")
        if (soup != null) {
            val accInfo = soup.selectFirst("div.ext-registration_tx.taCenter")
                ?: return@HoleheModule AccountCheckResult("odnoklassniki", "ok.ru", "social_media", "password recovery", "NOT_FOUND")
            val maskedEmail = soup.selectFirst("button[data-l=t,email] div.ext-registration_stub_small_header")?.text()
            val maskedPhone = soup.selectFirst("button[data-l=t,phone] div.ext-registration_stub_small_header")?.text()
            val maskedName = accInfo.selectFirst("div.ext-registration_username_header")?.text().orEmpty()
            val lstp = accInfo.select("div.lstp-t").map { it.text() }
            val fullName = (listOf(maskedName) + lstp.take(2)).filter { it.isNotEmpty() }.joinToString("; ")
            return@HoleheModule AccountCheckResult(
                "odnoklassniki", "ok.ru", "social_media", "password recovery", "FOUND",
                emailRecovery = maskedEmail,
                phoneNumber = maskedPhone,
                others = if (fullName.isNotEmpty()) mapOf("FullName" to fullName) else null
            )
        }
        val status = if (root.selectFirst("div[data-l=registrationContainer,home_rest]") != null) "NOT_FOUND" else "RATE_LIMITED"
        AccountCheckResult("odnoklassniki", "ok.ru", "social_media", "password recovery", status)
    },
    HoleheModule("parler", "parler.com", "social_media", "login") { email, http ->
        val headers = mapOf("user-agent" to HoleheHttp.randomChrome(), "origin" to "https://parler.com", "referer" to "https://parler.com/")
        val resp = http.postJson("https://api.parler.com/v2/login/new", headers, "{\"identifier\":\"$email\",\"password\":\"invalidpasswordfortest\",\"deviceId\":\"${HoleheHttp.randomLetters(16)}\"}")
        AccountCheckResult("parler", "parler.com", "social_media", "login", if ("password" in resp.body) "FOUND" else "NOT_FOUND")
    },
    HoleheModule("patreon", "patreon.com", "social_media", "login") { email, http ->
        val headers = mapOf("User-Agent" to HoleheHttp.randomChrome(), "Origin" to "https://www.patreon.com")
        val resp = http.postRaw(
            "https://www.patreon.com/api/email/available?json-api-version=1.0&include=[]",
            headers,
            "{\"data\":{\"attributes\":{\"email\":\"$email\"},\"relationships\":{}}}",
            "application/vnd.api+json"
        )
        val avail = resp.jsonOrNull()?.optJSONObject("data")?.optBoolean("is_available")
            ?: return@HoleheModule AccountCheckResult("patreon", "patreon.com", "social_media", "login", "RATE_LIMITED", frequentRateLimit = true)
        AccountCheckResult("patreon", "patreon.com", "social_media", "login", if (!avail) "FOUND" else "NOT_FOUND", frequentRateLimit = true)
    },
    HoleheModule("pinterest", "pinterest.com", "social_media", "register") { email, http ->
        val dataParam = HoleheHttp.urlEncode("{\"options\": {\"email\": \"$email\"}, \"context\": {}}")
        val req = http.get("https://www.pinterest.com/_ngjs/resource/EmailExistsResource/get/?source_url=%2F&data=$dataParam")
        val resData = req.jsonOrNull()?.optJSONObject("resource_response")?.opt("data")
        val status = when {
            resData == null -> "NOT_FOUND"
            "source_field" in resData.toString() -> "RATE_LIMITED"
            resData.toString() == "true" -> "FOUND"
            else -> "NOT_FOUND"
        }
        AccountCheckResult("pinterest", "pinterest.com", "social_media", "register", status)
    },
    HoleheModule("plurk", "plurk.com", "social_media", "register") { email, http ->
        val headers = mapOf("User-Agent" to HoleheHttp.randomFirefox(), "X-Requested-With" to "XMLHttpRequest", "Origin" to "https://www.plurk.com")
        val resp = http.postForm("https://www.plurk.com/Users/isEmailFound", headers, mapOf("email" to email))
        val status = when (resp.body) {
            "True" -> "FOUND"
            "False" -> "NOT_FOUND"
            else -> "RATE_LIMITED"
        }
        AccountCheckResult("plurk", "plurk.com", "social_media", "register", status)
    },
    HoleheModule("snapchat", "snapchat.com", "social_media", "login") { email, http ->
        val req = http.get("https://accounts.snapchat.com")
        val xsrf = HoleheHttp.substringBetween(req.body, "data-xsrf=\"", "\"")
        val webClientId = HoleheHttp.substringBetween(req.body, "ata-web-client-id=\"", "\"")
        if (xsrf == null || webClientId == null) {
            return@HoleheModule AccountCheckResult("snapchat", "snapchat.com", "social_media", "login", "RATE_LIMITED")
        }
        val headers = mapOf("User-Agent" to HoleheHttp.randomFirefox(), "X-XSRF-TOKEN" to xsrf, "Cookie" to "xsrf_token=$xsrf; web_client_id=$webClientId")
        val resp = http.postJson("https://accounts.snapchat.com/accounts/merlin/login", headers, "{\"email\":$email,\"app\":\"BITMOJI_APP\"}")
        if (resp.code == 204) {
            return@HoleheModule AccountCheckResult("snapchat", "snapchat.com", "social_media", "login", "NOT_FOUND")
        }
        val has = resp.jsonOrNull()?.optBoolean("hasSnapchat")
            ?: return@HoleheModule AccountCheckResult("snapchat", "snapchat.com", "social_media", "login", "RATE_LIMITED")
        AccountCheckResult("snapchat", "snapchat.com", "social_media", "login", if (has) "FOUND" else "NOT_FOUND")
    },
    HoleheModule("strava", "strava.com", "social_media", "register") { email, http ->
        val headers = mapOf("User-Agent" to HoleheHttp.randomChrome(), "Referer" to "https://www.strava.com/register/free?cta=sign-up&element=button&source=website_show")
        val r = http.get("https://www.strava.com/register/free?cta=sign-up&element=button&source=website_show", headers)
        val csrf = HoleheHttp.substringBetween(r.body, "<meta name=\"csrf-token\" content=\"", "\"")
            ?: return@HoleheModule AccountCheckResult("strava", "strava.com", "social_media", "register", "RATE_LIMITED")
        val resp = http.get("https://www.strava.com/athletes/email_unique?email=${HoleheHttp.urlEncode(email)}", headers + mapOf("X-CSRF-Token" to csrf, "X-Requested-With" to "XMLHttpRequest"))
        val status = when (resp.body) {
            "false" -> "FOUND"
            "true" -> "NOT_FOUND"
            else -> "RATE_LIMITED"
        }
        AccountCheckResult("strava", "strava.com", "social_media", "register", status)
    },
    HoleheModule("taringa", "taringa.net", "social_media", "register") { email, http ->
        val headers = mapOf("User-Agent" to HoleheHttp.randomChrome(), "Origin" to "https://www.taringa.net", "Cookie" to "G_ENABLED_IDPS=google")
        val r1 = http.postJson("https://www.taringa.net/api/auth/availability/email", headers, "{\"email\":\"$email\"}")
        if (r1.code == 400) return@HoleheModule AccountCheckResult("taringa", "taringa.net", "social_media", "register", "NOT_FOUND", frequentRateLimit = true)
        if (r1.code != 200) return@HoleheModule AccountCheckResult("taringa", "taringa.net", "social_media", "register", "RATE_LIMITED", frequentRateLimit = true)
        if (r1.body != "{\"available\":false}") return@HoleheModule AccountCheckResult("taringa", "taringa.net", "social_media", "register", "NOT_FOUND", frequentRateLimit = true)
        val fake = "${HoleheHttp.randomLetters(15)}@${email.substringAfter("@")}"
        val r2 = http.postJson("https://www.taringa.net/api/auth/availability/email", headers, "{\"email\":\"$fake\"}")
        val status = when {
            r2.code == 400 -> "NOT_FOUND"
            r2.code == 200 && r2.body == "{\"available\":false}" -> "NOT_FOUND"
            r2.code == 200 -> "FOUND"
            else -> "RATE_LIMITED"
        }
        AccountCheckResult("taringa", "taringa.net", "social_media", "register", status, frequentRateLimit = true)
    },
    HoleheModule("tellonym", "tellonym.me", "social_media", "register") { email, http ->
        val headers = mapOf("User-Agent" to HoleheHttp.randomFirefox(), "Accept" to "application/json", "tellonym-client" to "web:0.51.1", "Origin" to "https://tellonym.me", "Referer" to "https://tellonym.me/register/email")
        val resp = http.get("https://api.tellonym.me/accounts/check?email=${HoleheHttp.urlEncode(email)}&errorMessage=&limit=25", headers)
        AccountCheckResult("tellonym", "tellonym.me", "social_media", "register", if ("EMAIL_ALREADY_IN_USE" in resp.body) "FOUND" else "NOT_FOUND")
    },
    HoleheModule("tumblr", "tumblr.com", "social_media", "register") { email, http ->
        val usrag = HoleheHttp.randomChrome()
        val getBearer = http.get("https://www.tumblr.com/", mapOf("User-Agent" to usrag))
        if (getBearer.code != 200) {
            return@HoleheModule AccountCheckResult("tumblr", "tumblr.com", "social_media", "register", "RATE_LIMITED")
        }
        val bearerToken = HoleheHttp.substringBetween(getBearer.body, "{\"API_TOKEN\":\"", "\",\"extraHeaders\":\"{}\"}")
            ?: return@HoleheModule AccountCheckResult("tumblr", "tumblr.com", "social_media", "register", "RATE_LIMITED")
        val bearer = "Bearer $bearerToken"
        val getCsrf = http.get(
            "https://www.tumblr.com/api/v2/radar?fields%5Bblogs%5D=name%2Cavatar&limit=15",
            mapOf("User-Agent" to usrag, "Authorization" to bearer, "X-Version" to "redpop/3/0//redpop/", "Referer" to "https://www.tumblr.com/")
        )
        val csrf = getCsrf.headers["x-csrf"]
            ?: return@HoleheModule AccountCheckResult("tumblr", "tumblr.com", "social_media", "register", "RATE_LIMITED")
        val post = http.postJson(
            "https://www.tumblr.com/api/v2/register/account/validate",
            mapOf("Authorization" to bearer, "X-CSRF" to csrf, "X-Version" to "redpop/3/0//redpop/", "User-Agent" to usrag, "Origin" to "https://www.tumblr.com", "Cookie" to "palette=trueBlue; tz=Europe%2FParis"),
            "{\"password\":\"${HoleheHttp.randomLetters(4)}\",\"email\":\"$email\",\"tumblelog\":\"${HoleheHttp.randomAlnum(8)}\"}"
        )
        val errCode = post.jsonOrNull()?.optJSONObject("response")?.optInt("code", -1)
        val status = when {
            post.code != 400 -> "RATE_LIMITED"
            errCode == 2 -> "FOUND"
            errCode == 1030 -> "NOT_FOUND"
            else -> "RATE_LIMITED"
        }
        AccountCheckResult("tumblr", "tumblr.com", "social_media", "register", status)
    },
    HoleheModule("twitter", "twitter.com", "social_media", "register") { email, http ->
        val req = http.get("https://api.twitter.com/i/users/email_available.json?email=${HoleheHttp.urlEncode(email)}")
        val taken = req.jsonOrNull()?.optBoolean("taken")
            ?: return@HoleheModule AccountCheckResult("twitter", "twitter.com", "social_media", "register", "RATE_LIMITED")
        AccountCheckResult("twitter", "twitter.com", "social_media", "register", if (taken) "FOUND" else "NOT_FOUND")
    },
    HoleheModule("vsco", "vsco.co", "social_media", "register") { email, http ->
        val r = http.get("https://api.vsco.co/2.0/users/email?email=${HoleheHttp.urlEncode(email)}", mapOf("Authorization" to "Bearer 7356455548d0a1d886db010883388d08be84d0c9"))
        val st = r.jsonOrNull()?.optString("email_status")
        val status = when (st) {
            "has_account" -> "FOUND"
            "no_account" -> "NOT_FOUND"
            else -> "RATE_LIMITED"
        }
        AccountCheckResult("vsco", "vsco.co", "social_media", "register", status)
    },
    HoleheModule("wattpad", "wattpad.com", "social_media", "register") { email, http ->
        val headers = mapOf("User-Agent" to HoleheHttp.randomFirefox(), "Referer" to "https://www.wattpad.com/")
        http.get("https://www.wattpad.com", headers)
        val resp = http.get("https://www.wattpad.com/api/v3/users/validate?email=${HoleheHttp.urlEncode(email)}", headers + ("X-Requested-With" to "XMLHttpRequest"))
        val status = when {
            resp.code != 200 && resp.code != 400 -> "RATE_LIMITED"
            "Cette adresse" !in resp.body || resp.body == "{\"message\":\"OK\",\"code\":200}" -> "NOT_FOUND"
            else -> "FOUND"
        }
        AccountCheckResult("wattpad", "wattpad.com", "social_media", "register", status, frequentRateLimit = true)
    },
    HoleheModule("xing", "xing.com", "social_media", "register") { email, http ->
        val headers = mapOf("User-Agent" to HoleheHttp.randomChrome())
        http.get("https://www.xing.com/start/signup?registration=1", headers)
        val csrf = http.getCookie("xing.com", "xing_csrf_token")
            ?: return@HoleheModule AccountCheckResult("xing", "xing.com", "social_media", "register", "RATE_LIMITED")
        val resp = http.postJson(
            "https://www.xing.com/welcome/api/signup/validate",
            headers + ("x-csrf-token" to csrf),
            "{\"signup_minireg\":{\"email\":\"$email\",\"password\":\"\",\"tandc_check\":\"1\",\"signup_channel\":\"minireg_fullpage\",\"first_name\":\"\",\"last_name\":\"\"}}"
        )
        val errMsg = resp.jsonOrNull()?.optJSONObject("errors")?.optString("signup_minireg[email]").orEmpty()
        val status = if (errMsg.startsWith("We already know this e-mail address.")) "FOUND" else "NOT_FOUND"
        AccountCheckResult("xing", "xing.com", "social_media", "register", status)
    }
)
