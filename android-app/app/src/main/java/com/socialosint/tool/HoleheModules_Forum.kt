// Derived from holehe (https://github.com/megadose/holehe) by megadose, GPL-3.0. Modified for SocialOsintTool.
package com.socialosint.tool

private fun mybbForumModule(
    name: String,
    domain: String,
    memberUrl: String,
    xmlUrl: String
): HoleheModule = HoleheModule(name, domain, "forum", "register") { email, http ->
    val origin = memberUrl.substringBefore("/member.php")
    val headers = mapOf(
        "User-Agent" to HoleheHttp.randomChrome(),
        "Accept" to "application/json, text/javascript, */*; q=0.01",
        "Accept-Language" to "en,en-US;q=0.5",
        "Referer" to memberUrl,
        "Origin" to origin
    )
    val r = http.get(memberUrl, headers)
    if ("Your request was blocked" in r.body || r.code != 200) {
        return@HoleheModule AccountCheckResult(name, domain, "forum", "register", "RATE_LIMITED")
    }
    val postKey = HoleheHttp.substringBetween(r.body, "var my_post_key = \"", "\"")
        ?: return@HoleheModule AccountCheckResult(name, domain, "forum", "register", "RATE_LIMITED")
    val resp = http.postForm(
        "$xmlUrl?action=email_availability",
        headers + ("X-Requested-With" to "XMLHttpRequest"),
        mapOf("email" to email, "my_post_key" to postKey)
    )
    val status = when {
        "Your request was blocked" in resp.body || resp.code != 200 -> "RATE_LIMITED"
        "email address that is already in use by another member." in resp.body -> "FOUND"
        else -> "NOT_FOUND"
    }
    AccountCheckResult(name, domain, "forum", "register", status)
}

fun holeheModulesForum(): List<HoleheModule> = listOf(
    mybbForumModule("babeshows", "babeshows.co.uk", "https://www.babeshows.co.uk/member.php", "https://www.babeshows.co.uk/xmlhttp.php"),
    mybbForumModule("badeggsonline", "badeggsonline.com", "https://www.badeggsonline.com/beo2-forum/member.php", "https://www.badeggsonline.com/beo2-forum/xmlhttp.php"),
    mybbForumModule("biosmods", "bios-mods.com", "https://bios-mods.com/forum/member.php", "https://bios-mods.com/forum/xmlhttp.php"),
    mybbForumModule("biotechnologyforums", "biotechnologyforums.com", "https://biotechnologyforums.com/member.php", "https://biotechnologyforums.com/xmlhttp.php"),
    mybbForumModule("blackworldforum", "blackworldforum.com", "http://blackworldforum.com/member.php", "http://blackworldforum.com/xmlhttp.php"),
    mybbForumModule("blitzortung", "forum.blitzortung.org", "https://forum.blitzortung.org/member.php", "https://forum.blitzortung.org/xmlhttp.php"),
    mybbForumModule("bluegrassrivals", "bluegrassrivals.com", "http://bluegrassrivals.com/forum/member.php", "http://bluegrassrivals.com/forum/xmlhttp.php"),
    mybbForumModule("cambridgemt", "discussion.cambridge-mt.com", "https://discussion.cambridge-mt.com/member.php", "https://discussion.cambridge-mt.com/xmlhttp.php"),
    mybbForumModule("chinaphonearena", "chinaphonearena.com", "https://www.chinaphonearena.com/forum/member.php", "https://www.chinaphonearena.com/forum/xmlhttp.php"),
    mybbForumModule("clashfarmer", "clashfarmer.com", "https://www.clashfarmer.com/forum/member.php", "https://www.clashfarmer.com/forum/xmlhttp.php"),
    mybbForumModule("codeigniter", "forum.codeigniter.com", "https://forum.codeigniter.com/member.php", "https://forum.codeigniter.com/xmlhttp.php"),
    mybbForumModule("cpaelites", "cpaelites.com", "https://www.cpaelites.com/member.php", "https://www.cpaelites.com/xmlhttp.php"),
    mybbForumModule("cpahero", "cpahero.com", "https://www.cpahero.com/member.php", "https://www.cpahero.com/xmlhttp.php"),
    mybbForumModule("cracked_to", "cracked.to", "https://cracked.to/member.php", "https://cracked.to/xmlhttp.php"),
    mybbForumModule("demonforums", "demonforums.net", "https://demonforums.net/member.php", "https://demonforums.net/xmlhttp.php"),
    mybbForumModule("freiberg", "drachenhort.user.stunet.tu-freiberg.de", "https://drachenhort.user.stunet.tu-freiberg.de/member.php", "https://drachenhort.user.stunet.tu-freiberg.de/xmlhttp.php"),
    mybbForumModule("koditv", "forum.kodi.tv", "https://forum.kodi.tv/member.php", "https://forum.kodi.tv/xmlhttp.php"),
    mybbForumModule("mybb", "community.mybb.com", "https://community.mybb.com/member.php", "https://community.mybb.com/xmlhttp.php"),
    mybbForumModule("nattyornot", "nattyornotforum.nattyornot.com", "https://nattyornotforum.nattyornot.com/member.php", "https://nattyornotforum.nattyornot.com/xmlhttp.php"),
    mybbForumModule("ndemiccreations", "forum.ndemiccreations.com", "https://forum.ndemiccreations.com/member.php", "https://forum.ndemiccreations.com/xmlhttp.php"),
    mybbForumModule("nextpvr", "forums.nextpvr.com", "https://forums.nextpvr.com/member.php", "https://forums.nextpvr.com/xmlhttp.php"),
    mybbForumModule("onlinesequencer", "onlinesequencer.net", "https://onlinesequencer.net/forum/member.php", "https://onlinesequencer.net/forum/xmlhttp.php"),
    mybbForumModule("thecardboard", "thecardboard.org", "https://thecardboard.org/board/member.php", "https://thecardboard.org/board/xmlhttp.php"),
    mybbForumModule("therianguide", "forums.therian-guide.com", "https://forums.therian-guide.com/member.php", "https://forums.therian-guide.com/xmlhttp.php"),
    mybbForumModule("thevapingforum", "thevapingforum.com", "http://www.thevapingforum.com/member.php", "http://www.thevapingforum.com/xmlhttp.php")
)
