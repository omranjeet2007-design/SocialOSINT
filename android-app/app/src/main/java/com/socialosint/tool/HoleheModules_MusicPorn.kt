// Derived from holehe (https://github.com/megadose/holehe) by megadose, GPL-3.0. Modified for SocialOsintTool.
package com.socialosint.tool

import org.json.JSONObject
import org.jsoup.Jsoup

fun holeheModulesMusic(): List<HoleheModule> = listOf(
    HoleheModule("blip", "blip.fm", "music", "register") { email, http ->
        val headers = mapOf("User-Agent" to HoleheHttp.randomChrome(), "Origin" to "https://blip.fm", "Referer" to "https://blip.fm/")
        val resp = http.postForm(
            "https://blip.fm/signup/save",
            headers,
            mapOf("referringUrl" to "", "genpass" to "1", "signup[urlName]" to "test", "signup[emailAddress]" to email, "g-recaptcha-response" to "", "tos" to "0")
        )
        val status = when {
            "That email address is already in use." in resp.body -> "FOUND"
            "cloudfront.net/images/blip/spinner.gif\" alt=\"loading...\"" in resp.body -> "RATE_LIMITED"
            else -> "NOT_FOUND"
        }
        AccountCheckResult("blip", "blip.fm", "music", "register", status, frequentRateLimit = true)
    },
    HoleheModule("lastfm", "last.fm", "music", "register") { email, http ->
        http.get("https://www.last.fm/join")
        val token = http.getCookie("last.fm", "csrftoken")
            ?: return@HoleheModule AccountCheckResult("lastfm", "last.fm", "music", "register", "RATE_LIMITED")
        val headers = mapOf("Accept" to "*/*", "Referer" to "https://www.last.fm/join", "X-Requested-With" to "XMLHttpRequest", "Cookie" to "csrftoken=$token")
        val check = http.postForm(
            "https://www.last.fm/join/partial/validate",
            headers,
            mapOf("csrfmiddlewaretoken" to token, "userName" to "", "email" to email)
        )
        val err = check.jsonOrNull()?.optJSONObject("email")?.optJSONArray("error_messages")?.optString(0)
        val status = if (err == "Sorry, that email address is already registered to another account.") "FOUND" else "NOT_FOUND"
        AccountCheckResult("lastfm", "last.fm", "music", "register", status)
    },
    HoleheModule("smule", "smule.com", "music", "register") { email, http ->
        val headers = mapOf("User-Agent" to HoleheHttp.randomFirefox(), "Accept" to "application/json, text/plain, */*", "Origin" to "https://www.smule.com")
        val r = http.get("https://www.smule.com/user/check_email", headers)
        val csrf = HoleheHttp.substringBetween(r.body, "authenticity_token\" name=\"csrf-param\" />\n<meta content=\"", "\"")
            ?: return@HoleheModule AccountCheckResult("smule", "smule.com", "music", "register", "RATE_LIMITED", frequentRateLimit = true)
        val resp = http.postForm("https://www.smule.com/user/check_email", headers + ("X-CSRF-Token" to csrf), mapOf("email" to email))
        val exists = resp.jsonOrNull()?.opt("email")?.toString()?.equals("true", ignoreCase = true) ?: false
        AccountCheckResult("smule", "smule.com", "music", "register", if (exists) "FOUND" else "NOT_FOUND", frequentRateLimit = true)
    },
    HoleheModule("soundcloud", "soundcloud.com", "music", "register") { email, http ->
        val headers = mapOf("User-Agent" to HoleheHttp.randomChrome())
        val auth = http.get("https://soundcloud.com/octobersveryown", headers)
        val scripts = Jsoup.parse(auth.body).select("script")
        val clientId = scripts.getOrNull(4)?.data()?.let {
            try { JSONObject(it).optJSONObject("runtimeConfig")?.optString("clientId") } catch (_: Exception) { null }
        } ?: return@HoleheModule AccountCheckResult("soundcloud", "soundcloud.com", "music", "register", "RATE_LIMITED")
        val api = http.get("https://api-auth.soundcloud.com/web-auth/identifier?q=${HoleheHttp.urlEncode(email)}&client_id=$clientId", headers)
        val st = api.jsonOrNull()?.optString("status")
        val status = when (st) {
            "in_use" -> "FOUND"
            "available" -> "NOT_FOUND"
            else -> "RATE_LIMITED"
        }
        AccountCheckResult("soundcloud", "soundcloud.com", "music", "register", status)
    },
    HoleheModule("spotify", "spotify.com", "music", "register") { email, http ->
        val headers = mapOf("User-Agent" to HoleheHttp.randomChrome(), "Accept" to "application/json, text/plain, */*")
        val req = http.get("https://spclient.wg.spotify.com/signup/public/v1/account?validate=1&email=${HoleheHttp.urlEncode(email)}", headers)
        val code = req.jsonOrNull()?.optInt("status", -1)
        val status = when (code) {
            20 -> "FOUND"
            1 -> "NOT_FOUND"
            else -> "RATE_LIMITED"
        }
        AccountCheckResult("spotify", "spotify.com", "music", "register", status, frequentRateLimit = true)
    },
    HoleheModule("tunefind", "tunefind.com", "music", "register") { email, http ->
        val headers = mapOf("User-Agent" to HoleheHttp.randomFirefox(), "Referer" to "https://www.tunefind.com/", "x-tf-react" to "true", "Origin" to "https://www.tunefind.com")
        val r = http.get("https://www.tunefind.com/user/join", headers)
        HoleheHttp.substringBetween(r.body, "\"csrf-token\" content=\"", "\"")
            ?: return@HoleheModule AccountCheckResult("tunefind", "tunefind.com", "music", "register", "RATE_LIMITED", frequentRateLimit = true)
        val resp = http.postMultipart("https://www.tunefind.com/user/join", headers, mapOf("username" to "", "email" to email, "password" to ""))
        val errEmail = resp.jsonOrNull()?.optJSONObject("errors")?.opt("email")?.toString().orEmpty()
        val status = if ("Someone is already registered with that email address" in errEmail) "FOUND" else "NOT_FOUND"
        AccountCheckResult("tunefind", "tunefind.com", "music", "register", status, frequentRateLimit = true)
    }
)

fun holeheModulesPorn(): List<HoleheModule> = listOf(
    HoleheModule("pornhub", "pornhub.com", "porn", "register") { email, http ->
        val headers = mapOf("User-Agent" to HoleheHttp.randomChrome())
        val req = http.get("https://www.pornhub.com/signup", headers)
        val token = Jsoup.parse(req.body).selectFirst("[name=token]")?.attr("value")
            ?: return@HoleheModule AccountCheckResult("pornhub", "pornhub.com", "porn", "register", "RATE_LIMITED")
        val resp = http.postForm(
            "https://www.pornhub.com/user/create_account_check?token=${HoleheHttp.urlEncode(token)}",
            headers,
            mapOf("check_what" to "email", "email" to email)
        )
        val err = resp.jsonOrNull()?.optString("error_message")
            ?: return@HoleheModule AccountCheckResult("pornhub", "pornhub.com", "porn", "register", "RATE_LIMITED")
        AccountCheckResult("pornhub", "pornhub.com", "porn", "register", if (err == "Email has been taken.") "FOUND" else "NOT_FOUND")
    },
    HoleheModule("redtube", "redtube.com", "porn", "register") { email, http ->
        val headers = mapOf("User-Agent" to HoleheHttp.randomChrome(), "Origin" to "https://redtube.com")
        val r = http.get("https://redtube.com/register", headers)
        val token = Jsoup.parse(r.body).selectFirst("#token")?.attr("value")?.takeIf { it.isNotEmpty() }
            ?: return@HoleheModule AccountCheckResult("redtube", "redtube.com", "porn", "register", "RATE_LIMITED")
        val resp = http.postForm(
            "https://www.redtube.com/user/create_account_check?token=${HoleheHttp.urlEncode(token)}",
            headers + ("X-Requested-With" to "XMLHttpRequest"),
            mapOf("token" to token, "redirect" to "", "check_what" to "email", "email" to email)
        )
        AccountCheckResult("redtube", "redtube.com", "porn", "register", if ("Email has been taken." in resp.body) "FOUND" else "NOT_FOUND")
    },
    HoleheModule("xnxx", "xnxx.com", "porn", "register") { email, http ->
        val headers = mapOf("User-Agent" to HoleheHttp.randomChrome(), "Referer" to "https://www.google.com/")
        val home = http.get("https://www.xnxx.com", headers)
        if (home.code != 200) {
            return@HoleheModule AccountCheckResult("xnxx", "xnxx.com", "porn", "register", "RATE_LIMITED", frequentRateLimit = true)
        }
        val api = http.get(
            "https://www.xnxx.com/account/checkemail?email=${HoleheHttp.urlEncode(email)}",
            headers + mapOf("Referer" to "https://www.xnxx.com/video-holehe/palenath_fucks_xnxx_with_holehe", "X-Requested-With" to "XMLHttpRequest")
        )
        val json = api.jsonOrNull()
            ?: return@HoleheModule AccountCheckResult("xnxx", "xnxx.com", "porn", "register", "RATE_LIMITED", frequentRateLimit = true)
        val res = json.optBoolean("result", false)
        val code = json.optInt("code", -1)
        val msg = json.optString("message")
        val status = when {
            !res && code == 1 && "Cet email est" in msg -> "FOUND"
            !res && code == 1 -> "NOT_FOUND"
            res && code == 0 -> "NOT_FOUND"
            else -> "RATE_LIMITED"
        }
        AccountCheckResult("xnxx", "xnxx.com", "porn", "register", status, frequentRateLimit = true)
    },
    HoleheModule("xvideos", "xvideos.com", "porn", "register") { email, http ->
        val headers = mapOf("User-Agent" to HoleheHttp.randomFirefox(), "X-Requested-With" to "XMLHttpRequest", "Referer" to "https://www.xvideos.com/")
        val resp = http.get("https://www.xvideos.com/account/checkemail?email=${HoleheHttp.urlEncode(email)}", headers)
        val json = resp.jsonOrNull()
            ?: return@HoleheModule AccountCheckResult("xvideos", "xvideos.com", "porn", "register", "RATE_LIMITED")
        val status = if (!json.optBoolean("result", true) && "This email is already in use or its owner has excluded it from our website" in resp.body) "FOUND" else "NOT_FOUND"
        AccountCheckResult("xvideos", "xvideos.com", "porn", "register", status)
    }
)
