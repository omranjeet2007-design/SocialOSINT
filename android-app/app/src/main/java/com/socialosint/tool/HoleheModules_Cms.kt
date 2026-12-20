// Derived from holehe (https://github.com/megadose/holehe) by megadose, GPL-3.0. Modified for SocialOsintTool.
package com.socialosint.tool

import org.jsoup.Jsoup

fun holeheModulesCms(): List<HoleheModule> = listOf(
    HoleheModule("atlassian", "atlassian.com", "cms", "register") { email, http ->
        val headers = mapOf(
            "User-Agent" to HoleheHttp.randomChrome(),
            "Accept" to "*/*",
            "Accept-Language" to "en,en-US;q=0.5",
            "Referer" to "https://id.atlassian.com/",
            "Origin" to "https://id.atlassian.com",
            "DNT" to "1"
        )
        val r = http.get("https://id.atlassian.com/login", headers)
        val csrf = HoleheHttp.substringBetween(r.body, "{&quot;csrfToken&quot;:&quot;", "&quot")
            ?: return@HoleheModule AccountCheckResult("atlassian", "atlassian.com", "cms", "register", "RATE_LIMITED")
        val resp = http.postForm(
            "https://id.atlassian.com/rest/check-username",
            headers,
            mapOf("csrfToken" to csrf, "username" to email)
        )
        val action = resp.jsonOrNull()?.optString("action")
            ?: return@HoleheModule AccountCheckResult("atlassian", "atlassian.com", "cms", "register", "RATE_LIMITED")
        val status = if (action == "signup") "NOT_FOUND" else "FOUND"
        AccountCheckResult("atlassian", "atlassian.com", "cms", "register", status)
    },
    HoleheModule("gravatar", "en.gravatar.com", "cms", "other") { email, http ->
        val hash = HoleheHttp.md5(email)
        val r = http.get("https://en.gravatar.com/$hash.json")
        if (r.code != 200) {
            return@HoleheModule AccountCheckResult("gravatar", "en.gravatar.com", "cms", "other", "NOT_FOUND")
        }
        val entry = r.jsonOrNull()?.optJSONArray("entry")?.optJSONObject(0)
            ?: return@HoleheModule AccountCheckResult("gravatar", "en.gravatar.com", "cms", "other", "RATE_LIMITED")
        val fullName = entry.optString("displayName")
        val profileUrl = entry.optString("profileUrl")
        AccountCheckResult(
            "gravatar", "en.gravatar.com", "cms", "other", "FOUND",
            others = mapOf("FullName" to "$fullName / $profileUrl")
        )
    },
    HoleheModule("voxmedia", "voxmedia.com", "cms", "register") { email, http ->
        val headers = mapOf(
            "User-Agent" to HoleheHttp.randomChrome(),
            "Accept" to "application/json, text/javascript, */*; q=0.01",
            "Referer" to "https://auth.voxmedia.com/login",
            "X-Requested-With" to "XMLHttpRequest",
            "Origin" to "https://auth.voxmedia.com"
        )
        val resp = http.postForm("https://auth.voxmedia.com/chorus_auth/email_valid.json", headers, mapOf("email" to email))
        val json = resp.jsonOrNull()
            ?: return@HoleheModule AccountCheckResult("voxmedia", "voxmedia.com", "cms", "register", "RATE_LIMITED")
        val status = when {
            json.optBoolean("available", false) -> "NOT_FOUND"
            json.optString("message") == "You cannot use this email address." -> "NOT_FOUND"
            else -> "FOUND"
        }
        AccountCheckResult("voxmedia", "voxmedia.com", "cms", "register", status)
    },
    HoleheModule("wordpress", "wordpress.com", "cms", "login") { email, http ->
        val headers = mapOf(
            "User-Agent" to HoleheHttp.randomFirefox(),
            "Accept" to "*/*",
            "Cookie" to "G_ENABLED_IDPS=google; ccpa_applies=true; usprivacy=1YNN; landingpage_currency=EUR; wordpress_test_cookie=WP+Cookie+check"
        )
        val url = "https://public-api.wordpress.com/rest/v1.1/users/${HoleheHttp.urlEncode(email)}/auth-options?http_envelope=1&locale=fr"
        val resp = http.get(url, headers)
        val info = resp.jsonOrNull()
            ?: return@HoleheModule AccountCheckResult("wordpress", "wordpress.com", "cms", "login", "RATE_LIMITED")
        val bodyObj = info.optJSONObject("body")
        val status = when {
            bodyObj != null && bodyObj.has("email_verified") -> if (bodyObj.optBoolean("email_verified")) "FOUND" else "NOT_FOUND"
            resp.body.contains("unknown_user") || resp.body.contains("email_login_not_allowed") -> "NOT_FOUND"
            else -> "RATE_LIMITED"
        }
        AccountCheckResult("wordpress", "wordpress.com", "cms", "login", status)
    }
)

fun holeheModulesCompany(): List<HoleheModule> = listOf(
    HoleheModule("aboutme", "about.me", "company", "register") { email, http ->
        val reqToken = http.get("https://about.me/signup", mapOf("User-Agent" to HoleheHttp.randomFirefox()))
        val authToken = HoleheHttp.substringBetween(reqToken.body, ",\"AUTH_TOKEN\":\"", "\"")
            ?: return@HoleheModule AccountCheckResult("aboutme", "about.me", "company", "register", "RATE_LIMITED")
        val headers = mapOf(
            "User-Agent" to HoleheHttp.randomFirefox(),
            "Accept" to "application/json, text/javascript, */*; q=0.01",
            "X-Auth-Token" to authToken,
            "X-Requested-With" to "XMLHttpRequest",
            "Origin" to "https://about.me"
        )
        val payload = "{\"user_name\":\"\",\"first_name\":\"\",\"last_name\":\"\",\"allowed_features\":[],\"email_address\":\"$email\",\"honeypot\":\"\",\"signup\":{\"id\":\"signup\",\"step\":\"email\",\"method\":\"email\"}}"
        val resp = http.postJson("https://about.me/n/signup", headers, payload)
        val status = when (resp.code) {
            409 -> "FOUND"
            200 -> "NOT_FOUND"
            else -> "RATE_LIMITED"
        }
        AccountCheckResult("aboutme", "about.me", "company", "register", status)
    }
)

fun holeheModulesCrowfunding(): List<HoleheModule> = listOf(
    HoleheModule("buymeacoffee", "buymeacoffee.com", "crowfunding", "register") { email, http ->
        val headers = mapOf(
            "User-Agent" to HoleheHttp.randomChrome(),
            "Accept" to "application/json, text/javascript, */*; q=0.01",
            "X-Requested-With" to "XMLHttpRequest",
            "Origin" to "https://www.buymeacoffee.com"
        )
        val r = http.get("https://www.buymeacoffee.com/", headers)
        if (r.code != 200) {
            return@HoleheModule AccountCheckResult("buymeacoffee", "buymeacoffee.com", "crowfunding", "register", "RATE_LIMITED", frequentRateLimit = true)
        }
        val csrf = Jsoup.parse(r.body).selectFirst("[name=bmc_csrf_token]")?.attr("value")
            ?: return@HoleheModule AccountCheckResult("buymeacoffee", "buymeacoffee.com", "crowfunding", "register", "RATE_LIMITED", frequentRateLimit = true)
        val postHeaders = headers + ("Cookie" to "bmccsrftoken=$csrf")
        val resp = http.postForm(
            "https://www.buymeacoffee.com/auth/validate_email_and_password",
            postHeaders,
            mapOf("email" to email, "password" to HoleheHttp.randomLetters(20), "bmc_csrf_token" to csrf)
        )
        val json = resp.jsonOrNull()
            ?: return@HoleheModule AccountCheckResult("buymeacoffee", "buymeacoffee.com", "crowfunding", "register", "RATE_LIMITED", frequentRateLimit = true)
        val status = when {
            json.optString("status") == "SUCCESS" -> "NOT_FOUND"
            json.optString("status") == "FAIL" && resp.body.contains("email") -> "FOUND"
            else -> "RATE_LIMITED"
        }
        AccountCheckResult("buymeacoffee", "buymeacoffee.com", "crowfunding", "register", status, frequentRateLimit = true)
    }
)
