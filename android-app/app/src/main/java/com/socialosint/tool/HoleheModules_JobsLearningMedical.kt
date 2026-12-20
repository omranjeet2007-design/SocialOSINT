// Derived from holehe (https://github.com/megadose/holehe) by megadose, GPL-3.0. Modified for SocialOsintTool.
package com.socialosint.tool

fun holeheModulesJobs(): List<HoleheModule> = listOf(
    HoleheModule("coroflot", "coroflot.com", "jobs", "register") { email, http ->
        val headers = mapOf(
            "User-Agent" to HoleheHttp.randomFirefox(),
            "X-Requested-With" to "XMLHttpRequest",
            "Origin" to "https://www.coroflot.com",
            "Referer" to "https://www.coroflot.com/signup"
        )
        val resp = http.postForm("https://www.coroflot.com/home/signup_email_check", headers, mapOf("email" to email))
        val json = resp.jsonOrNull()
            ?: return@HoleheModule AccountCheckResult("coroflot", "coroflot.com", "jobs", "register", "RATE_LIMITED")
        val status = if (json.optInt("data", 0) == -2) "FOUND" else "NOT_FOUND"
        AccountCheckResult("coroflot", "coroflot.com", "jobs", "register", status)
    },
    HoleheModule("freelancer", "freelancer.com", "jobs", "register") { email, http ->
        val headers = mapOf(
            "User-Agent" to HoleheHttp.randomFirefox(),
            "Accept" to "application/json, text/plain, */*",
            "Origin" to "https://www.freelancer.com"
        )
        val resp = http.postJson(
            "https://www.freelancer.com/api/users/0.1/users/check?compact=true&new_errors=true",
            headers,
            "{\"user\":{\"email\":\"$email\"}}"
        )
        val status = when {
            resp.code == 409 && resp.body.contains("EMAIL_ALREADY_IN_USE") -> "FOUND"
            resp.code == 200 -> "NOT_FOUND"
            else -> "RATE_LIMITED"
        }
        AccountCheckResult("freelancer", "freelancer.com", "jobs", "register", status)
    },
    HoleheModule("seoclerks", "seoclerks.com", "jobs", "register") { email, http ->
        val headers = mapOf(
            "User-Agent" to HoleheHttp.randomFirefox(),
            "X-Requested-With" to "XMLHttpRequest",
            "Origin" to "https://www.seoclerks.com"
        )
        val r = http.get("https://www.seoclerks.com", headers)
        val token = HoleheHttp.substringBetween(r.body, "token\" value=\"", "\"")
        val cr = HoleheHttp.substringBetween(r.body, "__cr\" value=\"", "\"")
        if (token == null || cr == null) {
            return@HoleheModule AccountCheckResult("seoclerks", "seoclerks.com", "jobs", "register", "RATE_LIMITED")
        }
        val pwd = HoleheHttp.randomLetters(6)
        val resp = http.postForm(
            "https://www.seoclerks.com/signup/check",
            headers,
            mapOf(
                "token" to token,
                "__cr" to cr,
                "fsub" to "1",
                "droplet" to "",
                "user_username" to HoleheHttp.randomLetters(6),
                "user_email" to email,
                "user_password" to pwd,
                "confirm_password" to pwd
            )
        )
        val msg = resp.jsonOrNull()?.optString("message").orEmpty()
        val status = if ("The email address you entered is already taken." in msg) "FOUND" else "NOT_FOUND"
        AccountCheckResult("seoclerks", "seoclerks.com", "jobs", "register", status)
    }
)

fun holeheModulesLearning(): List<HoleheModule> = listOf(
    HoleheModule("diigo", "diigo.com", "learning", "register") { email, http ->
        val headers = mapOf(
            "User-Agent" to HoleheHttp.randomFirefox(),
            "Referer" to "https://www.diigo.com/sign-up?plan=free",
            "X-Requested-With" to "XMLHttpRequest"
        )
        val resp = http.get("https://www.diigo.com/user_mana2/check_email?email=${HoleheHttp.urlEncode(email)}", headers)
        val status = when {
            resp.code == 200 && resp.body == "0" -> "FOUND"
            resp.code == 200 -> "NOT_FOUND"
            else -> "RATE_LIMITED"
        }
        AccountCheckResult("diigo", "diigo.com", "learning", "register", status)
    },
    HoleheModule("duolingo", "duolingo.com", "learning", "other") { email, http ->
        val resp = http.get("https://www.duolingo.com/2017-06-30/users?email=${HoleheHttp.urlEncode(email)}")
        val users = resp.jsonOrNull()?.optJSONArray("users")
            ?: return@HoleheModule AccountCheckResult("duolingo", "duolingo.com", "learning", "other", "RATE_LIMITED")
        val status = if (users.length() > 0) "FOUND" else "NOT_FOUND"
        AccountCheckResult("duolingo", "duolingo.com", "learning", "other", status)
    },
    HoleheModule("quora", "quora.com", "learning", "register") { email, http ->
        val headers = mapOf(
            "User-Agent" to HoleheHttp.randomFirefox(),
            "X-Requested-With" to "XMLHttpRequest",
            "Origin" to "https://fr.quora.com"
        )
        val r = http.get("https://fr.quora.com", headers)
        val formkey = HoleheHttp.substringBetween(r.body, "formkey\": \"", "\"")
            ?: return@HoleheModule AccountCheckResult("quora", "quora.com", "learning", "register", "RATE_LIMITED")
        val resp = http.postForm(
            "https://fr.quora.com/webnode2/server_call_POST",
            headers,
            mapOf(
                "json" to "{\"args\":[],\"kwargs\":{\"value\":\"$email\"}}",
                "formkey" to formkey,
                "__hmac" to "0XXXXXXxxXDxX",
                "__method" to "validate"
            )
        )
        val status = if ("Un compte a" in resp.body) "FOUND" else "NOT_FOUND"
        AccountCheckResult("quora", "quora.com", "learning", "register", status)
    }
)

fun holeheModulesMedical(): List<HoleheModule> = listOf(
    HoleheModule("caringbridge", "caringbridge.org", "medical", "register") { email, http ->
        val headers = mapOf(
            "User-Agent" to HoleheHttp.randomChrome(),
            "Origin" to "https://www.caringbridge.org",
            "Referer" to "https://www.caringbridge.org/signin",
            "Cookie" to "lang=en_US; showSurvey=true; cookiesEnabled=true"
        )
        val resp = http.postForm(
            "https://www.caringbridge.org/signin",
            headers,
            mapOf("csrf" to "", "email" to email, "password_placeholder" to "", "submit-btn" to "Continue")
        )
        val status = if ("Welcome Back," in resp.body) "FOUND" else "NOT_FOUND"
        AccountCheckResult("caringbridge", "caringbridge.org", "medical", "register", status)
    },
    HoleheModule("sevencups", "7cups.com", "medical", "register") { email, http ->
        val headers = mapOf(
            "User-Agent" to HoleheHttp.randomChrome(),
            "X-Requested-With" to "XMLHttpRequest",
            "Origin" to "https://www.7cups.com",
            "Referer" to "https://www.7cups.com/listener/CreateAccount.php"
        )
        val resp = http.postMultipart(
            "https://www.7cups.com/listener/CreateAccount.php",
            headers,
            mapOf(
                "email" to email,
                "passwd" to "",
                "dobMonth" to "12",
                "dobDay" to "11",
                "dobYear" to "2010",
                "orgPass" to "",
                "data-request-datatype" to "json",
                "submit-value" to "null"
            )
        )
        val status = when {
            resp.code != 200 -> "RATE_LIMITED"
            "Account already exists with this email address" in resp.body -> "FOUND"
            else -> "NOT_FOUND"
        }
        AccountCheckResult("sevencups", "7cups.com", "medical", "register", status, frequentRateLimit = true)
    }
)
