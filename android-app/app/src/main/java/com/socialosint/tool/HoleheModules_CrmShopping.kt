// Derived from holehe (https://github.com/megadose/holehe) by megadose, GPL-3.0. Modified for SocialOsintTool.
package com.socialosint.tool

import org.jsoup.Jsoup

fun holeheModulesCrm(): List<HoleheModule> = listOf(
    HoleheModule("amocrm", "amocrm.com", "crm", "register") { email, http ->
        val headers = mapOf("X-Requested-With" to "XMLHttpRequest", "User-Agent" to HoleheHttp.randomChrome(), "Origin" to "https://www.amocrm.com", "Referer" to "https://www.amocrm.com/")
        val resp = http.postForm("https://www.amocrm.com/account/check_login.php", headers, mapOf("LOGIN" to email))
        val st = if (resp.code == 200) resp.jsonOrNull()?.optString("status") else null
        val status = when (st) {
            "used" -> "FOUND"
            "free" -> "NOT_FOUND"
            else -> "RATE_LIMITED"
        }
        AccountCheckResult("amocrm", "amocrm.com", "crm", "register", status)
    },
    HoleheModule("axonaut", "axonaut.com", "crm", "register") { email, http ->
        val headers = mapOf("User-Agent" to HoleheHttp.randomChrome(), "referer" to "https://axonaut.com/en")
        val resp = http.get("https://axonaut.com/onboarding/?email=${HoleheHttp.urlEncode(email)}", headers)
        val loc = resp.headers["location"].orEmpty()
        val status = when {
            resp.code == 302 && "/login?email" in loc -> "FOUND"
            resp.code == 200 -> "NOT_FOUND"
            else -> "RATE_LIMITED"
        }
        AccountCheckResult("axonaut", "axonaut.com", "crm", "register", status)
    },
    HoleheModule("hubspot", "hubspot.com", "crm", "login") { email, http ->
        val headers = mapOf("User-Agent" to HoleheHttp.randomChrome(), "origin" to "https://app.hubspot.com", "referer" to "https://app.hubspot.com/")
        val resp = http.postJson("https://api.hubspot.com/login-api/v1/login", headers, "{\"email\":\"$email\",\"password\":\"\",\"rememberLogin\":false}")
        val st = if (resp.code == 400) resp.jsonOrNull()?.optString("status") else null
        val status = when (st) {
            "INVALID_PASSWORD" -> "FOUND"
            "INVALID_USER" -> "NOT_FOUND"
            else -> "RATE_LIMITED"
        }
        AccountCheckResult("hubspot", "hubspot.com", "crm", "login", status)
    },
    HoleheModule("insightly", "insightly.com", "crm", "register") { email, http ->
        val headers = mapOf("x-requested-with" to "XMLHttpRequest", "User-Agent" to HoleheHttp.randomChrome(), "origin" to "https://accounts.insightly.com", "referer" to "https://accounts.insightly.com/?plan=trial")
        val resp = http.postForm("https://accounts.insightly.com/signup/isemailvalid", headers, mapOf("emailaddress" to email))
        val status = when {
            "An account exists for this address. Use another address or" in resp.body -> "FOUND"
            resp.body == "true" -> "NOT_FOUND"
            else -> "RATE_LIMITED"
        }
        AccountCheckResult("insightly", "insightly.com", "crm", "register", status)
    },
    HoleheModule("nimble", "nimble.com", "crm", "register") { email, http ->
        val headers = mapOf("X-Requested-With" to "XMLHttpRequest", "User-Agent" to HoleheHttp.randomChrome(), "Referer" to "https://www.nimble.com/")
        val resp = http.get("https://www.nimble.com/lib/register.php?email=${HoleheHttp.urlEncode(email)}", headers)
        val status = when (resp.body) {
            "\"I thought you looked familiar! This email is already registered.\"" -> "FOUND"
            "true" -> "NOT_FOUND"
            else -> "RATE_LIMITED"
        }
        AccountCheckResult("nimble", "nimble.com", "crm", "register", status)
    },
    HoleheModule("nocrm", "nocrm.io", "crm", "register") { email, http ->
        val headers = mapOf("User-Agent" to HoleheHttp.randomChrome(), "x-requested-with" to "XMLHttpRequest", "referer" to "https://register.nocrm.io/")
        val resp = http.get("https://register.nocrm.io/register/check_trial_duplicate?email=${HoleheHttp.urlEncode(email)}", headers)
        val status = when {
            "{\"account\":1,\"url\":\"" in resp.body -> "FOUND"
            resp.body == "{\"account\":0}" -> "NOT_FOUND"
            else -> "RATE_LIMITED"
        }
        AccountCheckResult("nocrm", "nocrm.io", "crm", "register", status)
    },
    HoleheModule("nutshell", "nutshell.com", "crm", "register") { email, http ->
        val headers = mapOf("User-Agent" to HoleheHttp.randomChrome(), "origin" to "https://app.nutshell.com", "referer" to "https://app.nutshell.com/auth")
        val resp = http.postForm(
            "https://app.nutshell.com/auth",
            headers,
            mapOf("via" to "database", "timezone_offset" to "1", "remember_me" to "true", "username" to email, "invalidToken" to "false", "password" to "a")
        )
        val status = when {
            "Sorry, your password is incorrect" in resp.body -> "FOUND"
            "find a Nutshell account for that email address." in resp.body -> "NOT_FOUND"
            else -> "RATE_LIMITED"
        }
        AccountCheckResult("nutshell", "nutshell.com", "crm", "register", status)
    },
    HoleheModule("pipedrive", "pipedrive.com", "crm", "register") { email, http ->
        val headers = mapOf("User-Agent" to HoleheHttp.randomChrome(), "origin" to "https://www.pipedrive.com", "referer" to "https://www.pipedrive.com/")
        val resp = http.postJson("https://app.pipedrive.com/signup-service/start", headers, "{\"email\":\"$email\",\"language\":\"fr\",\"country_code\":\"fr\",\"selectedTier\":null,\"packages\":[]}")
        if (resp.code != 200) {
            return@HoleheModule AccountCheckResult("pipedrive", "pipedrive.com", "crm", "register", "RATE_LIMITED")
        }
        val json = resp.jsonOrNull()
        val userErr = json?.optJSONObject("errors")?.optString("user_email").orEmpty()
        val redir = json?.optJSONObject("data")?.optString("redirectUrl").orEmpty()
        val status = when {
            "Email is not available" in userErr -> "FOUND"
            redir == "https://app.pipedrive.com/signup-service" -> "NOT_FOUND"
            else -> "RATE_LIMITED"
        }
        AccountCheckResult("pipedrive", "pipedrive.com", "crm", "register", status)
    },
    HoleheModule("teamleader", "teamleader.eu", "crm", "register") { email, http ->
        val headers = mapOf("User-Agent" to HoleheHttp.randomChrome(), "origin" to "https://signup.focus.teamleader.fr", "referer" to "https://signup.focus.teamleader.fr/")
        val resp = http.postJson("https://focus.teamleader.eu/app/emails/availability", headers, "{\"email\":\"$email\"}")
        val status = when (resp.body) {
            "{\"available\":false}" -> "FOUND"
            "{\"available\":true}" -> "NOT_FOUND"
            else -> "RATE_LIMITED"
        }
        AccountCheckResult("teamleader", "teamleader.eu", "crm", "register", status)
    },
    HoleheModule("zoho", "zoho.com", "crm", "register") { email, http ->
        val headers = mapOf("User-Agent" to HoleheHttp.randomChrome(), "Origin" to "https://accounts.zoho.com")
        http.get("https://accounts.zoho.com/register", headers)
        val iamcsr = http.getCookie("zoho", "iamcsr")
            ?: return@HoleheModule AccountCheckResult("zoho", "zoho.com", "crm", "register", "RATE_LIMITED")
        val resp = http.postForm(
            "https://accounts.zoho.com/signin/v2/lookup/${HoleheHttp.urlEncode(email)}",
            headers + ("X-ZCSRF-TOKEN" to "iamcsrcoo=$iamcsr"),
            mapOf("mode" to "primary", "servicename" to "ZohoCRM", "serviceurl" to "https://crm.zoho.com/crm/ShowHomePage.do", "service_language" to "fr")
        )
        val json = resp.jsonOrNull()
        val msg = json?.optString("message").orEmpty()
        val code = json?.optInt("status_code", 0) ?: 0
        val status = when {
            resp.code == 200 && msg == "User exists" && code == 201 -> "FOUND"
            resp.code == 200 && json?.has("message") == true && code == 400 -> "NOT_FOUND"
            else -> "RATE_LIMITED"
        }
        AccountCheckResult("zoho", "zoho.com", "crm", "register", status)
    }
)

fun holeheModulesShopping(): List<HoleheModule> = listOf(
    HoleheModule("amazon", "amazon.com", "shopping", "login") { email, http ->
        val headers = mapOf("User-Agent" to HoleheHttp.randomChrome())
        val url = "https://www.amazon.com/ap/signin?openid.pape.max_auth_age=0&openid.return_to=https%3A%2F%2Fwww.amazon.com%2F%3F_encoding%3DUTF8%26ref_%3Dnav_ya_signin&openid.identity=http%3A%2F%2Fspecs.openid.net%2Fauth%2F2.0%2Fidentifier_select&openid.assoc_handle=usflex&openid.mode=checkid_setup&openid.claimed_id=http%3A%2F%2Fspecs.openid.net%2Fauth%2F2.0%2Fidentifier_select&openid.ns=http%3A%2F%2Fspecs.openid.net%2Fauth%2F2.0&"
        val req = http.get(url, headers)
        val doc = Jsoup.parse(req.body)
        val form = linkedMapOf<String, String>()
        doc.select("form input").forEach { el ->
            val n = el.attr("name")
            if (n.isNotEmpty() && el.hasAttr("value")) form[n] = el.attr("value")
        }
        form["email"] = email
        val post = http.postForm("https://www.amazon.com/ap/signin/", headers, form)
        val found = Jsoup.parse(post.body).selectFirst("div#auth-password-missing-alert") != null
        AccountCheckResult("amazon", "amazon.com", "shopping", "login", if (found) "FOUND" else "NOT_FOUND")
    },
    HoleheModule("armurerieauxerre", "armurerie-auxerre.com", "shopping", "register") { email, http ->
        val headers = mapOf("User-Agent" to HoleheHttp.randomChrome(), "X-Requested-With" to "XMLHttpRequest", "Origin" to "https://www.armurerie-auxerre.com")
        val req = http.postForm("https://www.armurerie-auxerre.com/customer/Email/email/", headers, mapOf("mail" to email))
        AccountCheckResult("armurerieauxerre", "armurerie-auxerre.com", "shopping", "register", if (req.body == "exist") "FOUND" else "NOT_FOUND")
    },
    HoleheModule("deliveroo", "deliveroo.com", "shopping", "register") { email, http ->
        val headers = mapOf("User-Agent" to HoleheHttp.randomChrome(), "X-Requested-With" to "XMLHttpRequest", "X-Roo-Client" to "orderweb-client", "X-Roo-Country" to "fr", "Origin" to "https://deliveroo.com")
        val req = http.postJson("https://consumer-ow-api.deliveroo.com/orderapp/v1/check-email", headers, "{\"email_address\":\"$email\"}")
        if (req.code != 200) {
            return@HoleheModule AccountCheckResult("deliveroo", "deliveroo.com", "shopping", "register", "RATE_LIMITED", frequentRateLimit = true)
        }
        val reg = req.jsonOrNull()?.optBoolean("registered", false) ?: false
        AccountCheckResult("deliveroo", "deliveroo.com", "shopping", "register", if (reg) "FOUND" else "NOT_FOUND", frequentRateLimit = true)
    },
    HoleheModule("dominosfr", "dominos.fr", "shopping", "register") { email, http ->
        val headers = mapOf("User-Agent" to HoleheHttp.randomChrome(), "X-Requested-With" to "XMLHttpRequest", "Referer" to "https://commande.dominos.fr/eStore/fr/Signup")
        http.get("https://commande.dominos.fr/eStore/fr/Signup", headers)
        val req = http.get("https://commande.dominos.fr/eStore/fr/Signup/IsEmailAvailable?email=${HoleheHttp.urlEncode(email)}", headers)
        val status = when {
            req.code == 200 && req.body == "false" -> "FOUND"
            req.code == 200 -> "NOT_FOUND"
            else -> "RATE_LIMITED"
        }
        AccountCheckResult("dominosfr", "dominos.fr", "shopping", "register", status, frequentRateLimit = true)
    },
    HoleheModule("ebay", "ebay.com", "shopping", "login") { email, http ->
        val headers = mapOf("User-Agent" to HoleheHttp.randomChrome(), "Origin" to "https://www.ebay.com")
        val req = http.get("https://www.ebay.com/signin/", headers)
        val srt = HoleheHttp.substringBetween(req.body, "\"csrfAjaxToken\":\"", "\"")
            ?: return@HoleheModule AccountCheckResult("ebay", "ebay.com", "shopping", "login", "RATE_LIMITED", frequentRateLimit = true)
        val post = http.postForm("https://signin.ebay.com/signin/srv/identifer", headers, mapOf("identifier" to email, "srt" to srt))
        val json = post.jsonOrNull()
            ?: return@HoleheModule AccountCheckResult("ebay", "ebay.com", "shopping", "login", "RATE_LIMITED", frequentRateLimit = true)
        AccountCheckResult("ebay", "ebay.com", "shopping", "login", if (json.has("err")) "NOT_FOUND" else "FOUND", frequentRateLimit = true)
    },
    HoleheModule("envato", "envato.com", "shopping", "register") { email, http ->
        val headers = mapOf("User-Agent" to HoleheHttp.randomFirefox(), "Accept" to "application/json")
        val req = http.postForm("https://account.envato.com/api/validate_email", headers, mapOf("email" to email))
        val status = when {
            "Email is already in use" in req.body -> "FOUND"
            "Page designed by Kotulsky" in req.body -> "RATE_LIMITED"
            else -> "NOT_FOUND"
        }
        AccountCheckResult("envato", "envato.com", "shopping", "register", status)
    },
    HoleheModule("garmin", "garmin.com", "shopping", "register") { email, http ->
        val headers = mapOf("User-Agent" to HoleheHttp.randomFirefox())
        val req = http.get("https://sso.garmin.com/sso/createNewAccount?service=https://www.garmin.com/fr-FR/account/profile/&webhost=https://www.garmin.com/fr-FR/account/create/&clientId=ACCOUNT_MANAGEMENT_CENTER", headers)
        val token = HoleheHttp.substringBetween(req.body, "\"token\": \"", "\"")
            ?: return@HoleheModule AccountCheckResult("garmin", "garmin.com", "shopping", "register", "RATE_LIMITED", frequentRateLimit = true)
        val post = http.postForm(
            "https://sso.garmin.com/sso/validateNewAccount?clientId=&locale=",
            headers + ("Origin" to "https://sso.garmin.com"),
            mapOf("email" to email, "token" to token)
        )
        val status = when (post.body) {
            "false" -> "FOUND"
            "true" -> "NOT_FOUND"
            else -> "RATE_LIMITED"
        }
        AccountCheckResult("garmin", "garmin.com", "shopping", "register", status, frequentRateLimit = true)
    },
    HoleheModule("naturabuy", "naturabuy.fr", "shopping", "register") { email, http ->
        val headers = mapOf("User-Agent" to HoleheHttp.randomChrome(), "X-Requested-With" to "XMLHttpRequest", "Origin" to "https://www.naturabuy.fr")
        val resp = http.postMultipart("https://www.naturabuy.fr/includes/ajax/register.php", headers, mapOf("jsref" to "email", "jsvalue" to email, "registerMode" to "full"))
        val free = resp.jsonOrNull()?.optBoolean("free", true)
            ?: return@HoleheModule AccountCheckResult("naturabuy", "naturabuy.fr", "shopping", "register", "RATE_LIMITED")
        AccountCheckResult("naturabuy", "naturabuy.fr", "shopping", "register", if (!free) "FOUND" else "NOT_FOUND")
    },
    HoleheModule("vivino", "vivino.com", "shopping", "register") { email, http ->
        val headers = mapOf("User-Agent" to HoleheHttp.randomFirefox(), "Accept" to "application/json", "Referer" to "https://www.vivino.com/", "X-Requested-With" to "XMLHttpRequest")
        val r = http.get("https://www.tunefind.com/user/join", headers)
        val csrf = HoleheHttp.substringBetween(r.body, "\"csrf-token\" content=\"", "\"")
            ?: return@HoleheModule AccountCheckResult("vivino", "vivino.com", "shopping", "register", "RATE_LIMITED")
        val resp = http.postJson("https://www.vivino.com/api/login", headers + ("X-CRSF-Token" to csrf), "{\"email\":\"$email\",\"password\":\"e\"}")
        if (resp.code == 429) {
            return@HoleheModule AccountCheckResult("vivino", "vivino.com", "shopping", "register", "RATE_LIMITED")
        }
        val err = resp.jsonOrNull()?.optString("error")
            ?: return@HoleheModule AccountCheckResult("vivino", "vivino.com", "shopping", "register", "RATE_LIMITED")
        AccountCheckResult("vivino", "vivino.com", "shopping", "register", if (err == "The supplied email does not exist") "NOT_FOUND" else "FOUND")
    }
)
