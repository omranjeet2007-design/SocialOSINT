// Derived from holehe (https://github.com/megadose/holehe) by megadose, GPL-3.0. Modified for SocialOsintTool.
package com.socialosint.tool

import org.jsoup.Jsoup
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun holeheModulesMails(): List<HoleheModule> = listOf(
    HoleheModule("google", "google.com", "mails", "register") { email, http ->
        val headers = mapOf(
            "User-Agent" to HoleheHttp.randomFirefox(),
            "X-Same-Domain" to "1",
            "Google-Accounts-XSRF" to "1",
            "Origin" to "https://accounts.google.com",
            "Referer" to "https://accounts.google.com/signup/v2/webcreateaccount?continue=https%3A%2F%2Faccounts.google.com%2F&gmb=exp&biz=false&flowName=GlifWebSignIn&flowEntry=SignUp"
        )
        val req = http.get(
            "https://accounts.google.com/signup/v2/webcreateaccount?continue=https%3A%2F%2Faccounts.google.com%2FManageAccount%3Fnc%3D1&gmb=exp&biz=false&flowName=GlifWebSignIn&flowEntry=SignUp",
            headers
        )
        val freq = HoleheHttp.substringBetween(req.body, "quot;,null,null,null,&quot;", "&quot")
            ?: return@HoleheModule AccountCheckResult("google", "google.com", "mails", "register", "RATE_LIMITED")
        val resp = http.postForm(
            "https://accounts.google.com/_/signup/webusernameavailability?hl=fr&rt=j",
            headers,
            mapOf(
                "continue" to "https://accounts.google.com/",
                "dsh" to "",
                "hl" to "fr",
                "f.req" to "[\"$freq\",\"\",\"\",\"$email\",false]",
                "azt" to "",
                "cookiesDisabled" to "false",
                "deviceinfo" to "[null,null,null,[],null,\"FR\",null,null,[],\"GlifWebSignIn\",null,[null,null,[],null,null,null,null,null,null,null,null,null,null,null,null,null,null,null,null,null,null,null,null,null,null,[],null,null,null,[],[]],null,null,null,null,0,null,false]",
                "gmscoreversion" to "unined"
            )
        )
        val status = when {
            "\"gf.wuar\",2" in resp.body -> "FOUND"
            "\"gf.wuar\",1" in resp.body || "EmailInvalid" in resp.body -> "NOT_FOUND"
            else -> "RATE_LIMITED"
        }
        AccountCheckResult("google", "google.com", "mails", "register", status)
    },
    HoleheModule("laposte", "laposte.fr", "mails", "register") { email, http ->
        val headers = mapOf(
            "Origin" to "https://www.laposte.fr",
            "User-Agent" to HoleheHttp.randomChrome(),
            "Referer" to "https://www.laposte.fr/authentification"
        )
        val resp = http.postForm(
            "https://www.laposte.fr/authentification",
            headers,
            mapOf("email" to email, "customerId" to "", "tunnelSteps" to "")
        )
        val wrong = Jsoup.parse(resp.body).select("span#wrongEmail")
        AccountCheckResult("laposte", "laposte.fr", "mails", "register", if (wrong.isNotEmpty()) "FOUND" else "NOT_FOUND")
    },
    HoleheModule("mail_ru", "mail.ru", "mails", "password recovery") { email, http ->
        val headers = mapOf(
            "User-Agent" to HoleheHttp.randomChrome(),
            "Accept" to "application/json, text/javascript, */*; q=0.01",
            "x-requested-with" to "XMLHttpRequest",
            "origin" to "https://account.mail.ru",
            "referer" to "https://account.mail.ru/recovery?email=$email"
        )
        val resp = http.postRaw(
            "https://account.mail.ru/api/v1/user/password/restore",
            headers,
            "email=${HoleheHttp.urlEncode(email)}&htmlencoded=false"
        )
        if (resp.code != 200) {
            return@HoleheModule AccountCheckResult("mail_ru", "mail.ru", "mails", "password recovery", "RATE_LIMITED")
        }
        val json = resp.jsonOrNull()
            ?: return@HoleheModule AccountCheckResult("mail_ru", "mail.ru", "mails", "password recovery", "RATE_LIMITED")
        if (json.optInt("status", 0) == 200) {
            val body = json.optJSONObject("body")
            val phonesArr = body?.optJSONArray("phones")
            val emailsArr = body?.optJSONArray("emails")
            val phones = if (phonesArr != null && phonesArr.length() > 0) (0 until phonesArr.length()).joinToString(", ") { phonesArr.optString(it) } else null
            val emails = if (emailsArr != null && emailsArr.length() > 0) (0 until emailsArr.length()).joinToString(", ") { emailsArr.optString(it) } else null
            AccountCheckResult("mail_ru", "mail.ru", "mails", "password recovery", "FOUND", emailRecovery = emails, phoneNumber = phones)
        } else {
            AccountCheckResult("mail_ru", "mail.ru", "mails", "password recovery", "NOT_FOUND")
        }
    },
    HoleheModule("protonmail", "protonmail.ch", "mails", "other") { email, http ->
        val resp = http.get("https://api.protonmail.ch/pks/lookup?op=index&search=${HoleheHttp.urlEncode(email)}")
        when {
            "info:1:0" in resp.body -> AccountCheckResult("protonmail", "protonmail.ch", "mails", "other", "NOT_FOUND")
            "info:1:1" in resp.body -> {
                val ts = Regex("(?:2048|4096|22)::?(\\d+)::").find(resp.body)?.groupValues?.get(1)?.toLongOrNull()
                val others = ts?.let {
                    val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(it * 1000L))
                    mapOf("Date, time of the creation" to fmt)
                }
                AccountCheckResult("protonmail", "protonmail.ch", "mails", "other", "FOUND", others = others)
            }
            else -> AccountCheckResult("protonmail", "protonmail.ch", "mails", "other", "RATE_LIMITED")
        }
    },
    HoleheModule("yahoo", "yahoo.com", "mails", "login") { email, http ->
        val headers = mapOf(
            "User-Agent" to HoleheHttp.randomFirefox(),
            "Origin" to "https://login.yahoo.com"
        )
        val req = http.get("https://login.yahoo.com", headers)
        val acrumb = HoleheHttp.substringBetween(req.body, "<input type=\"hidden\" name=\"acrumb\" value=\"", "\"")
        val sessionIndex = HoleheHttp.substringBetween(req.body, "<input type=\"hidden\" name=\"sessionIndex\" value=\"", "\"")
        if (acrumb == null || sessionIndex == null) {
            return@HoleheModule AccountCheckResult("yahoo", "yahoo.com", "mails", "login", "RATE_LIMITED", frequentRateLimit = true)
        }
        val postHeaders = headers + mapOf("bucket" to "mbr-fe-merge-manage-account", "X-Requested-With" to "XMLHttpRequest")
        val resp = http.postForm(
            "https://login.yahoo.com/?src=fpctx&.intl=ca&.lang=en-CA&.done=https%3A%2F%2Fca.yahoo.com",
            postHeaders,
            mapOf("acrumb" to acrumb, "sessionIndex" to sessionIndex, "username" to email, "passwd" to "", "signin" to "Next", "persistent" to "y")
        )
        val json = resp.jsonOrNull()
            ?: return@HoleheModule AccountCheckResult("yahoo", "yahoo.com", "mails", "login", "RATE_LIMITED", frequentRateLimit = true)
        val status = when {
            json.has("error") -> if (!json.optBoolean("error", true)) "FOUND" else "RATE_LIMITED"
            json.has("render") -> if (json.optJSONObject("render")?.optString("error") == "messages.ERROR_INVALID_USERNAME") "NOT_FOUND" else "RATE_LIMITED"
            json.has("location") -> "NOT_FOUND"
            else -> "RATE_LIMITED"
        }
        AccountCheckResult("yahoo", "yahoo.com", "mails", "login", status, frequentRateLimit = true)
    }
)

fun holeheModulesMedias(): List<HoleheModule> = listOf(
    HoleheModule("ello", "ello.co", "medias", "register") { email, http ->
        val headers = mapOf("User-Agent" to HoleheHttp.randomFirefox(), "Accept" to "application/json", "Origin" to "https://ello.co")
        val resp = http.postJson("https://ello.co/api/v2/availability", headers, "{\"email\":\"$email\"}")
        val avail = resp.jsonOrNull()?.optJSONObject("availability")?.optBoolean("email")
            ?: return@HoleheModule AccountCheckResult("ello", "ello.co", "medias", "register", "RATE_LIMITED")
        if (avail) {
            return@HoleheModule AccountCheckResult("ello", "ello.co", "medias", "register", "NOT_FOUND")
        }
        val domainPart = email.substringAfter("@")
        val resp2 = http.postJson("https://ello.co/api/v2/availability", headers, "{\"email\":\"${HoleheHttp.randomLetters(15)}@$domainPart\"}")
        val avail2 = resp2.jsonOrNull()?.optJSONObject("availability")?.optBoolean("email", false) ?: false
        AccountCheckResult("ello", "ello.co", "medias", "register", if (avail2) "FOUND" else "NOT_FOUND")
    },
    HoleheModule("flickr", "flickr.com", "medias", "login") { email, http ->
        val headers = mapOf("User-Agent" to HoleheHttp.randomChrome(), "Referer" to "https://identity.flickr.com/login", "Origin" to "https://identity.flickr.com")
        val resp = http.get("https://identity-api.flickr.com/migration?email=${HoleheHttp.urlEncode(email)}", headers)
        val json = resp.jsonOrNull()
            ?: return@HoleheModule AccountCheckResult("flickr", "flickr.com", "medias", "login", "NOT_FOUND")
        val status = if (json.optString("state_code") == "5") "FOUND" else "NOT_FOUND"
        AccountCheckResult("flickr", "flickr.com", "medias", "login", status)
    },
    HoleheModule("komoot", "komoot.com", "medias", "register") { email, http ->
        val headers = mapOf("User-Agent" to HoleheHttp.randomFirefox(), "Origin" to "https://account.komoot.com", "Referer" to "https://account.komoot.com/signin")
        val resp = http.postJson("https://account.komoot.com/v1/signin", headers, "{\"email\":\"$email\"}")
        val type = resp.jsonOrNull()?.optString("type")
            ?: return@HoleheModule AccountCheckResult("komoot", "komoot.com", "medias", "register", "RATE_LIMITED", frequentRateLimit = true)
        AccountCheckResult("komoot", "komoot.com", "medias", "register", if ("login" in type) "FOUND" else "NOT_FOUND", frequentRateLimit = true)
    },
    HoleheModule("rambler", "rambler.ru", "medias", "register") { email, http ->
        val headers = mapOf("User-Agent" to HoleheHttp.randomFirefox(), "Origin" to "https://id.rambler.ru", "Referer" to "https://id.rambler.ru/champ/registration")
        val resp = http.postJson("https://id.rambler.ru/jsonrpc", headers, "{\"method\":\"Rambler::Id::get_email_account_info\",\"params\":[{\"email\":\"$email\"}],\"rpc\":\"2.0\"}")
        val exists = resp.jsonOrNull()?.optJSONObject("result")?.optInt("exists", -1)
            ?: return@HoleheModule AccountCheckResult("rambler", "rambler.ru", "medias", "register", "RATE_LIMITED")
        val status = if (exists == 0) "NOT_FOUND" else if (exists > 0) "FOUND" else "RATE_LIMITED"
        AccountCheckResult("rambler", "rambler.ru", "medias", "register", status)
    },
    HoleheModule("sporcle", "sporcle.com", "medias", "register") { email, http ->
        val headers = mapOf("User-Agent" to HoleheHttp.randomFirefox(), "X-Requested-With" to "XMLHttpRequest", "Origin" to "https://www.sporcle.com")
        val resp = http.postForm(
            "https://www.sporcle.com/auth/ajax/verify.php",
            headers,
            mapOf("email" to email, "password1" to "", "password2" to "", "handle" to "", "humancheck" to "", "reg_path" to "main_header_join", "ref_page" to "", "querystring" to "")
        )
        AccountCheckResult("sporcle", "sporcle.com", "medias", "register", if ("account already exists with this email" in resp.body) "FOUND" else "NOT_FOUND")
    }
)
