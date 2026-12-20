// Derived from holehe (https://github.com/megadose/holehe) by megadose, GPL-3.0. Modified for SocialOsintTool.
package com.socialosint.tool

fun holeheModulesOsint(): List<HoleheModule> = listOf(
    HoleheModule("rocketreach", "rocketreach.co", "osint", "register") { email, http ->
        val r = http.get("https://rocketreach.co/signup")
        val token = Regex("name=\"csrfmiddlewaretoken\" value=\"([^\"]+)\"").find(r.body)?.groupValues?.get(1)
            ?: return@HoleheModule AccountCheckResult("rocketreach", "rocketreach.co", "osint", "register", "RATE_LIMITED")
        val headers = mapOf(
            "User-Agent" to HoleheHttp.randomFirefox(),
            "Accept" to "application/json, text/plain, */*",
            "Referer" to "https://rocketreach.co/signup",
            "x-csrftoken" to token
        )
        val resp = http.get("https://rocketreach.co/v1/validateEmail?email_address=${HoleheHttp.urlEncode(email)}", headers)
        val json = resp.jsonOrNull()
            ?: return@HoleheModule AccountCheckResult("rocketreach", "rocketreach.co", "osint", "register", "RATE_LIMITED")
        val status = if (json.optBoolean("found", false)) "FOUND" else "NOT_FOUND"
        AccountCheckResult("rocketreach", "rocketreach.co", "osint", "register", status)
    }
)

fun holeheModulesPayment(): List<HoleheModule> = listOf(
    HoleheModule("venmo", "venmo.com", "payment", "register") { email, http ->
        val headers = mapOf(
            "User-Agent" to HoleheHttp.randomFirefox(),
            "Accept" to "application/json",
            "Referer" to "https://venmo.com/",
            "Origin" to "https://venmo.com"
        )
        http.get("https://venmo.com/signup/email", headers)
        val vid = http.getCookie("venmo", "v_id")
            ?: return@HoleheModule AccountCheckResult("venmo", "venmo.com", "payment", "register", "RATE_LIMITED", frequentRateLimit = true)
        val postHeaders = headers + ("device-id" to vid)
        val resp = http.postJson(
            "https://venmo.com/api/v5/users",
            postHeaders,
            "{\"last_name\":\"e\",\"first_name\":\"z\",\"email\":\"$email\",\"password\":\"\",\"phone\":\"1\",\"client_id\":10}"
        )
        val status = when {
            "Not acceptable" in resp.body -> "RATE_LIMITED"
            "That email is already registered in our system." in resp.body -> "FOUND"
            else -> "NOT_FOUND"
        }
        AccountCheckResult("venmo", "venmo.com", "payment", "register", status, frequentRateLimit = true)
    }
)

fun holeheModulesProductivity(): List<HoleheModule> = listOf(
    HoleheModule("anydo", "any.do", "productivity", "login") { email, http ->
        val headers = mapOf(
            "User-Agent" to HoleheHttp.randomChrome(),
            "Referer" to "https://desktop.any.do/",
            "X-Platform" to "3",
            "Origin" to "https://desktop.any.do"
        )
        val resp = http.postJson("https://sm-prod2.any.do/check_email", headers, "{\"email\":\"$email\"}")
        if (resp.code != 200) {
            return@HoleheModule AccountCheckResult("anydo", "any.do", "productivity", "login", "RATE_LIMITED", frequentRateLimit = true)
        }
        val exists = resp.jsonOrNull()?.optBoolean("user_exists", false) ?: false
        AccountCheckResult("anydo", "any.do", "productivity", "login", if (exists) "FOUND" else "NOT_FOUND", frequentRateLimit = true)
    },
    HoleheModule("evernote", "evernote.com", "productivity", "login") { email, http ->
        val headers = mapOf(
            "User-Agent" to HoleheHttp.randomFirefox(),
            "X-Requested-With" to "XMLHttpRequest",
            "Origin" to "https://www.evernote.com",
            "Referer" to "https://www.evernote.com/Login.action"
        )
        val r = http.get("https://www.evernote.com/Login.action", headers)
        val hpts = HoleheHttp.substringBetween(r.body, "document.getElementById(\"hpts\").value = \"", "\"")
        val hptsh = HoleheHttp.substringBetween(r.body, "document.getElementById(\"hptsh\").value = \"", "\"")
        val sourcePage = HoleheHttp.substringBetween(r.body, "<input type=\"hidden\" name=\"_sourcePage\" value=\"", "\"")
        val fp = HoleheHttp.substringBetween(r.body, "<input type=\"hidden\" name=\"__fp\" value=\"", "\"")
        if (hpts == null || hptsh == null || sourcePage == null || fp == null) {
            return@HoleheModule AccountCheckResult("evernote", "evernote.com", "productivity", "login", "RATE_LIMITED")
        }
        val resp = http.postForm(
            "https://www.evernote.com/Login.action",
            headers,
            mapOf(
                "username" to email,
                "evaluateUsername" to "",
                "hpts" to hpts,
                "hptsh" to hptsh,
                "analyticsLoginOrigin" to "login_action",
                "clipperFlow" to "false",
                "showSwitchService" to "true",
                "usernameImmutable" to "false",
                "_sourcePage" to sourcePage,
                "__fp" to fp
            )
        )
        val status = when {
            "usePasswordAuth" in resp.body -> "FOUND"
            "displayMessage" in resp.body -> "NOT_FOUND"
            else -> "RATE_LIMITED"
        }
        AccountCheckResult("evernote", "evernote.com", "productivity", "login", status)
    }
)

fun holeheModulesProducts(): List<HoleheModule> = listOf(
    HoleheModule("eventbrite", "eventbrite.com", "products", "login") { email, http ->
        val headers = mapOf(
            "User-Agent" to HoleheHttp.randomFirefox(),
            "Referer" to "https://www.eventbrite.com/",
            "X-Requested-With" to "XMLHttpRequest",
            "Origin" to "https://www.eventbrite.com"
        )
        http.get("https://www.eventbrite.com/signin/?referrer=%2F", headers)
        val csrf = http.getCookie("eventbrite", "csrftoken")
            ?: return@HoleheModule AccountCheckResult("eventbrite", "eventbrite.com", "products", "login", "RATE_LIMITED")
        val resp = http.postJson(
            "https://www.eventbrite.com/api/v3/users/lookup/",
            headers + mapOf("X-CSRFToken" to csrf, "Cookie" to "csrftoken=$csrf"),
            "{\"email\":\"$email\"}"
        )
        if (resp.code != 200) {
            return@HoleheModule AccountCheckResult("eventbrite", "eventbrite.com", "products", "login", "RATE_LIMITED")
        }
        val exists = resp.jsonOrNull()?.optBoolean("exists")
            ?: return@HoleheModule AccountCheckResult("eventbrite", "eventbrite.com", "products", "login", "RATE_LIMITED")
        AccountCheckResult("eventbrite", "eventbrite.com", "products", "login", if (exists) "FOUND" else "NOT_FOUND")
    },
    HoleheModule("nike", "nike.com", "products", "register") { email, http ->
        val headers = mapOf(
            "User-Agent" to HoleheHttp.randomFirefox(),
            "Origin" to "https://www.nike.com",
            "Referer" to "https://www.nike.com/"
        )
        val url = "https://unite.nike.com/account/email/v1?appVersion=831&experienceVersion=831&uxid=com.nike.commerce.nikedotcom.web&locale=fr_FR&backendEnvironment=identity&mobile=false&native=false&visit=1"
        val resp = http.postRaw(url, headers, "{\"emailAddress\":\"$email\"}", "text/plain;charset=UTF-8")
        val status = when (resp.code) {
            409 -> "FOUND"
            204 -> "NOT_FOUND"
            else -> "RATE_LIMITED"
        }
        AccountCheckResult("nike", "nike.com", "products", "register", status)
    },
    HoleheModule("samsung", "samsung.com", "products", "password recovery") { email, http ->
        val req = http.get("https://account.samsung.com/accounts/v1/Samsung_com_FR/signUp")
        val sessionId = HoleheHttp.substringBetween(req.body, "sJSESSIONID", "\"")?.let {
            HoleheHttp.substringBetween(req.body.substringAfter("sJSESSIONID"), "\"", "\"")
        }
        val csrf = HoleheHttp.substringBetween(req.body, "{'token' : '", "'")
        if (sessionId == null || csrf == null) {
            return@HoleheModule AccountCheckResult("samsung", "samsung.com", "products", "password recovery", "RATE_LIMITED")
        }
        val headers = mapOf(
            "User-Agent" to HoleheHttp.randomFirefox(),
            "Accept" to "application/json, text/plain, */*",
            "Referer" to "https://account.samsung.com/accounts/v1/Samsung_com_FR/signUp",
            "X-CSRF-TOKEN" to csrf,
            "Origin" to "https://account.samsung.com",
            "Cookie" to "EUAWSIAMSESSIONID=$sessionId"
        )
        val v = (1000..9999).random()
        val resp = http.postJson(
            "https://account.samsung.com/accounts/v1/Samsung_com_FR/signUpCheckEmailIDProc?v=$v",
            headers,
            "{\"emailID\":\"$email\"}"
        )
        if (resp.code != 200) {
            return@HoleheModule AccountCheckResult("samsung", "samsung.com", "products", "password recovery", "RATE_LIMITED")
        }
        val json = resp.jsonOrNull()
        val exists = json != null && json.has("rtnCd") &&
            "INAPPROPRIATE_CHARACTERS" !in resp.body &&
            "accounts aren't supported." !in resp.body
        if (!exists) {
            return@HoleheModule AccountCheckResult("samsung", "samsung.com", "products", "password recovery", "NOT_FOUND")
        }
        var phoneNumber: String? = null
        val phonePattern = Regex("""\d{4}[*]{2}\d{2}[*]{2}\d{2}""")
        val resetHeaders = headers + ("Referer" to "https://account.samsung.com/accounts/v1/DCGLIT/resetPassword")
        val resetResp = http.postJson(
            "https://account.samsung.com/accounts/v1/DCGLIT/resetPasswordProc?v=${(1500000000000L..1999999999999L).random()}",
            resetHeaders,
            "{\"signUpID\":\"$email\",\"signUpIDType\":\"003\"}"
        ).jsonOrNull()
        if (resetResp?.optString("rtnCd") == "NEXT") {
            val nextPage = http.get("https://account.samsung.com${resetResp.optString("nextURL")}", resetHeaders)
            phoneNumber = phonePattern.find(nextPage.body)?.value
            if (phoneNumber == null && "btnResetPasswordWithRecovery" in nextPage.body) {
                val recResp = http.postJson(
                    "https://account.samsung.com/accounts/v1/DCGLIT/resetPasswordWithRecoveryProc?v=${(1500000000000L..1999999999999L).random()}",
                    resetHeaders,
                    "{}"
                ).jsonOrNull()
                if (recResp?.optString("rtnCd") == "NEXT") {
                    val recPage = http.get("https://account.samsung.com${recResp.optString("nextURL")}", resetHeaders)
                    phoneNumber = phonePattern.find(recPage.body)?.value
                }
            }
        }
        AccountCheckResult("samsung", "samsung.com", "products", "password recovery", "FOUND", phoneNumber = phoneNumber)
    }
)

fun holeheModulesRealEstate(): List<HoleheModule> = listOf(
    HoleheModule("vrbo", "vrbo.com", "real_estate", "register") { email, http ->
        val headers = mapOf(
            "User-Agent" to HoleheHttp.randomFirefox(),
            "x-homeaway-site" to "vrbo",
            "Origin" to "https://www.vrbo.com"
        )
        val resp = http.postJson("https://www.vrbo.com/auth/aam/v3/status", headers, "{\"emailAddress\":\"$email\"}")
        val authType = resp.jsonOrNull()?.optJSONArray("authType")?.optString(0)
            ?: return@HoleheModule AccountCheckResult("vrbo", "vrbo.com", "real_estate", "register", "RATE_LIMITED")
        val status = when (authType) {
            "LOGIN_UMS" -> "FOUND"
            "SIGNUP" -> "NOT_FOUND"
            else -> "RATE_LIMITED"
        }
        AccountCheckResult("vrbo", "vrbo.com", "real_estate", "register", status)
    }
)

fun holeheModulesSport(): List<HoleheModule> = listOf(
    HoleheModule("bodybuilding", "bodybuilding.com", "sport", "register") { email, http ->
        val headers = mapOf(
            "User-Agent" to HoleheHttp.randomFirefox(),
            "Origin" to "https://www.bodybuilding.com",
            "Referer" to "https://www.bodybuilding.com/"
        )
        val resp = http.head("https://api.bodybuilding.com/profile/email/${HoleheHttp.urlEncode(email)}", headers)
        val status = if (resp.code == 200) "FOUND" else "NOT_FOUND"
        AccountCheckResult("bodybuilding", "bodybuilding.com", "sport", "register", status)
    }
)

fun holeheModulesTransport(): List<HoleheModule> = listOf(
    HoleheModule("blablacar", "blablacar.com", "transport", "register") { email, http ->
        val headers = mapOf(
            "User-Agent" to HoleheHttp.randomFirefox(),
            "Accept" to "application/json",
            "Accept-Language" to "fr_FR",
            "Referer" to "https://www.blablacar.fr/",
            "x-locale" to "fr_FR",
            "x-currency" to "EUR",
            "x-client" to "SPA|1.0.0",
            "x-forwarded-proto" to "https",
            "Origin" to "https://www.blablacar.fr"
        )
        val r = http.get("https://www.blablacar.fr/register", headers)
        val appToken = HoleheHttp.substringBetween(r.body, "\"appToken\":\"", "\"")
            ?: return@HoleheModule AccountCheckResult("blablacar", "blablacar.com", "transport", "register", "RATE_LIMITED", frequentRateLimit = true)
        val resp = http.get(
            "https://edge.blablacar.fr/auth/validation/email/${HoleheHttp.urlEncode(email)}",
            headers + mapOf("Authorization" to "Bearer $appToken", "Cookie" to "datadome=")
        )
        val json = resp.jsonOrNull()
            ?: return@HoleheModule AccountCheckResult("blablacar", "blablacar.com", "transport", "register", "RATE_LIMITED", frequentRateLimit = true)
        val status = when {
            json.has("url") -> "RATE_LIMITED"
            json.has("exists") -> if (json.optBoolean("exists")) "FOUND" else "NOT_FOUND"
            else -> "RATE_LIMITED"
        }
        AccountCheckResult("blablacar", "blablacar.com", "transport", "register", status, frequentRateLimit = true)
    }
)
