// Derived from holehe (https://github.com/megadose/holehe) by megadose, GPL-3.0. Modified for SocialOsintTool.
package com.socialosint.tool

import org.jsoup.Jsoup

fun holeheModulesPrograming(): List<HoleheModule> = listOf(
    HoleheModule("codecademy", "codecademy.com", "programing", "register") { email, http ->
        val headers = mapOf("User-Agent" to HoleheHttp.randomChrome(), "Accept" to "application/json", "Origin" to "https://www.codecademy.com")
        val req = http.get("https://www.codecademy.com/register?redirect=%2F", headers)
        val csrf = Jsoup.parse(req.body).selectFirst("[name=csrf-token]")?.attr("content")
            ?: return@HoleheModule AccountCheckResult("codecademy", "codecademy.com", "programing", "register", "RATE_LIMITED", frequentRateLimit = true)
        val resp = http.postJson("https://www.codecademy.com/register/validate", headers + ("X-CSRF-Token" to csrf), "{\"user\":{\"email\":\"$email\"}}")
        AccountCheckResult("codecademy", "codecademy.com", "programing", "register", if ("is already taken" in resp.body) "FOUND" else "NOT_FOUND", frequentRateLimit = true)
    },
    HoleheModule("codepen", "codepen.io", "programing", "register") { email, http ->
        val headers = mapOf("User-Agent" to HoleheHttp.randomChrome(), "X-Requested-With" to "XMLHttpRequest", "Origin" to "https://codepen.io", "Referer" to "https://codepen.io/accounts/signup/user/free")
        val req = http.get("https://codepen.io/accounts/signup/user/free", headers)
        val csrf = Jsoup.parse(req.body).selectFirst("[name=csrf-token]")?.attr("content")
            ?: return@HoleheModule AccountCheckResult("codepen", "codepen.io", "programing", "register", "RATE_LIMITED")
        val resp = http.postForm("https://codepen.io/accounts/duplicate_check", headers + ("X-CSRF-Token" to csrf), mapOf("attribute" to "email", "value" to email, "context" to "user"))
        AccountCheckResult("codepen", "codepen.io", "programing", "register", if ("That Email is already taken." in resp.body) "FOUND" else "NOT_FOUND")
    },
    HoleheModule("devrant", "devrant.com", "programing", "register") { email, http ->
        val headers = mapOf("User-Agent" to HoleheHttp.randomChrome(), "X-Requested-With" to "XMLHttpRequest", "Origin" to "https://devrant.com", "Referer" to "https://devrant.com/feed/top/month?login=1")
        val resp = http.postForm(
            "https://devrant.com/api/users",
            headers,
            mapOf("app" to "3", "type" to "1", "email" to email, "username" to "", "password" to "", "guid" to "", "plat" to "3", "sid" to "", "seid" to "")
        )
        val err = resp.jsonOrNull()?.optString("error")
            ?: return@HoleheModule AccountCheckResult("devrant", "devrant.com", "programing", "register", "RATE_LIMITED")
        AccountCheckResult("devrant", "devrant.com", "programing", "register", if (err == "The email specified is already registered to an account.") "FOUND" else "NOT_FOUND")
    },
    HoleheModule("github", "github.com", "programing", "register") { email, http ->
        val freq = http.get("https://github.com/join")
        val match = Regex("<auto-check src=\"/signup_check/username[\\s\\S]*?value=\"([\\S]+)\"[\\s\\S]*<auto-check src=\"/signup_check/email[\\s\\S]*?value=\"([\\S]+)\"").find(freq.body)
        val token = match?.groupValues?.getOrNull(2) ?: match?.groupValues?.getOrNull(1)
            ?: return@HoleheModule AccountCheckResult("github", "github.com", "programing", "register", "RATE_LIMITED")
        val req = http.postForm("https://github.com/signup_check/email", emptyMap(), mapOf("value" to email, "authenticity_token" to token))
        val status = when {
            "Your browser did something unexpected." in req.body -> "RATE_LIMITED"
            req.code == 422 -> "FOUND"
            req.code == 200 -> "NOT_FOUND"
            else -> "RATE_LIMITED"
        }
        AccountCheckResult("github", "github.com", "programing", "register", status)
    },
    HoleheModule("replit", "replit.com", "programing", "register") { email, http ->
        val headers = mapOf("User-Agent" to HoleheHttp.randomFirefox(), "Accept" to "application/json", "x-requested-with" to "XMLHttpRequest", "Origin" to "https://replit.com")
        val resp = http.postJson("https://replit.com/data/user/exists", headers, "{\"email\":\"$email\"}")
        val exists = resp.jsonOrNull()?.optBoolean("exists")
            ?: return@HoleheModule AccountCheckResult("replit", "replit.com", "programing", "register", "RATE_LIMITED", frequentRateLimit = true)
        AccountCheckResult("replit", "replit.com", "programing", "register", if (exists) "FOUND" else "NOT_FOUND", frequentRateLimit = true)
    },
    HoleheModule("teamtreehouse", "teamtreehouse.com", "programing", "register") { email, http ->
        val headers = mapOf("User-Agent" to HoleheHttp.randomFirefox(), "X-Requested-With" to "XMLHttpRequest", "Origin" to "https://teamtreehouse.com", "Referer" to "https://teamtreehouse.com/subscribe/new?trial=yes")
        val req = http.get("https://teamtreehouse.com/subscribe/new?trial=yes", headers)
        val token = Jsoup.parse(req.body).selectFirst("[name=csrf-token]")?.attr("content")
            ?: return@HoleheModule AccountCheckResult("teamtreehouse", "teamtreehouse.com", "programing", "register", "RATE_LIMITED")
        val resp = http.postForm("https://teamtreehouse.com/account/email_address", headers + ("X-CSRF-Token" to token), mapOf("email" to email))
        val status = when {
            "that email address is taken." in resp.body -> "FOUND"
            resp.body == "{\"success\":true}" -> "NOT_FOUND"
            else -> "RATE_LIMITED"
        }
        AccountCheckResult("teamtreehouse", "teamtreehouse.com", "programing", "register", status)
    }
)

fun holeheModulesSoftware(): List<HoleheModule> = listOf(
    HoleheModule("adobe", "adobe.com", "software", "password recovery") { email, http ->
        val headers = mapOf("User-Agent" to HoleheHttp.randomChrome(), "X-IMS-CLIENTID" to "adobedotcom2", "Origin" to "https://auth.services.adobe.com")
        val r = http.postJson("https://auth.services.adobe.com/signin/v1/authenticationstate", headers, "{\"username\":\"$email\",\"accountType\":\"individual\"}")
        val j = r.jsonOrNull()
            ?: return@HoleheModule AccountCheckResult("adobe", "adobe.com", "software", "password recovery", "RATE_LIMITED")
        if ("errorCode" in r.body) {
            return@HoleheModule AccountCheckResult("adobe", "adobe.com", "software", "password recovery", "NOT_FOUND")
        }
        val enc = r.headers["x-ims-authentication-state-encrypted"]
            ?: return@HoleheModule AccountCheckResult("adobe", "adobe.com", "software", "password recovery", "FOUND")
        val chal = http.get("https://auth.services.adobe.com/signin/v2/challenges?purpose=passwordRecovery", headers + ("X-IMS-Authentication-State-Encrypted" to enc)).jsonOrNull()
        if (chal == null || chal.has("errorCode")) {
            AccountCheckResult("adobe", "adobe.com", "software", "password recovery", "FOUND")
        } else {
            AccountCheckResult(
                "adobe", "adobe.com", "software", "password recovery", "FOUND",
                emailRecovery = chal.optString("secondaryEmail").takeIf { it.isNotEmpty() && it != "null" },
                phoneNumber = chal.optString("securityPhoneNumber").takeIf { it.isNotEmpty() && it != "null" }
            )
        }
    },
    HoleheModule("archive", "archive.org", "software", "register") { email, http ->
        val headers = mapOf("User-Agent" to HoleheHttp.randomChrome(), "Origin" to "https://archive.org", "Referer" to "https://archive.org/account/signup")
        val resp = http.postMultipart("https://archive.org/account/signup", headers, mapOf("input_name" to "username", "input_value" to email, "input_validator" to "true", "submit_by_js" to "true"))
        AccountCheckResult("archive", "archive.org", "software", "register", if ("is already taken." in resp.body) "FOUND" else "NOT_FOUND")
    },
    HoleheModule("docker", "docker.com", "software", "register") { email, http ->
        val headers = mapOf("User-Agent" to HoleheHttp.randomChrome(), "Accept" to "application/json", "Referer" to "https://hub.docker.com/signup", "X-CSRFToken" to "", "Origin" to "https://hub.docker.com")
        val resp = http.postJson("https://hub.docker.com/v2/users/signup/", headers, "{\"email\":\"$email\",\"password\":\"\",\"recaptcha_response\":\"\",\"redirect_value\":\"\",\"subscribe\":true,\"username\":\"\"}")
        AccountCheckResult("docker", "docker.com", "software", "register", if ("This email is already in use." in resp.body) "FOUND" else "NOT_FOUND")
    },
    HoleheModule("firefox", "firefox.com", "software", "register") { email, http ->
        val req = http.postForm("https://api.accounts.firefox.com/v1/account/status", emptyMap(), mapOf("email" to email))
        val status = when {
            "true" in req.body -> "FOUND"
            "false" in req.body -> "NOT_FOUND"
            else -> "RATE_LIMITED"
        }
        AccountCheckResult("firefox", "firefox.com", "software", "register", status)
    },
    HoleheModule("issuu", "issuu.com", "software", "register") { email, http ->
        val headers = mapOf("User-Agent" to HoleheHttp.randomFirefox(), "Referer" to "https://issuu.com/signup")
        val resp = http.get("https://issuu.com/call/signup/check-email/${HoleheHttp.urlEncode(email)}", headers)
        val st = resp.jsonOrNull()?.optString("status")
            ?: return@HoleheModule AccountCheckResult("issuu", "issuu.com", "software", "register", "RATE_LIMITED")
        AccountCheckResult("issuu", "issuu.com", "software", "register", if (st == "unavailable") "FOUND" else "NOT_FOUND")
    },
    HoleheModule("lastpass", "lastpass.com", "software", "register") { email, http ->
        val headers = mapOf("User-Agent" to HoleheHttp.randomFirefox(), "Referer" to "https://lastpass.com/", "X-Requested-With" to "XMLHttpRequest")
        val resp = http.get("https://lastpass.com/create_account.php?check=avail&skipcontent=1&mistype=1&username=${HoleheHttp.urlEncode(email)}", headers)
        val status = when (resp.body) {
            "no" -> "FOUND"
            "ok", "emailinvalid" -> "NOT_FOUND"
            else -> "RATE_LIMITED"
        }
        AccountCheckResult("lastpass", "lastpass.com", "software", "register", status)
    },
    HoleheModule("office365", "office365.com", "software", "other") { email, http ->
        val headers = mapOf("User-Agent" to "Microsoft Office/16.0 (Windows NT 10.0; Microsoft Outlook 16.0.12026; Pro)", "Accept" to "application/json")
        val dom = email.substringAfter("@")
        val fake = "${(1..30).map { ('0'..'9').random() }.joinToString("")}@$dom"
        val r1 = http.get("https://outlook.office365.com/autodiscover/autodiscover.json/v1.0/$fake?Protocol=Autodiscoverv1", headers)
        if (r1.code == 200) {
            return@HoleheModule AccountCheckResult("office365", "office365.com", "software", "other", "RATE_LIMITED")
        }
        val r2 = http.get("https://outlook.office365.com/autodiscover/autodiscover.json/v1.0/${HoleheHttp.urlEncode(email)}?Protocol=Autodiscoverv1", headers)
        AccountCheckResult("office365", "office365.com", "software", "other", if (r2.code == 200) "FOUND" else "NOT_FOUND")
    }
)
