# Holehe Port Plan (123 Modules)

## Architectural Decisions

- **Python HTTP client**: `httpx.AsyncClient` (added to `requirements.txt`), matching holehe's default `follow_redirects=False`.
- **Python concurrency**: `asyncio.gather` with `asyncio.Semaphore(concurrency)` and `asyncio.wait_for` per-module timeout (replaces `trio`).
- **Kotlin structure**: `HoleheEngine.kt` (data models, `HoleheHttp` with per-scan in-memory `CookieJar`, `followRedirects(false)`, `substringBetween`, runner) + per-category files `HoleheModules_<Category>.kt` registering all 123 `HoleheModule` entries.
- **Audit findings**: Confirmed 123 modules across 23 categories in `holehe/` (v1.61). `social_media/facebook.py` uses synchronous `requests`; `sport/bodybuilding.py` uses `client.head`; several modules omit `method` or `frequent_rate_limit` (normalized with `.get()` defaults).

## Master Module Checklist (123/123)

| # | Category | Name | Domain | Method | Cookies/CSRF | Quirks / Notes | Python Target | Kotlin Target | Done |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| 1 | cms | atlassian | ? | other (omitted) | y | standard | `holehe_engine/modules/cms/atlassian.py` | `HoleheModules_Cms.kt` | [x] |
| 2 | cms | gravatar | ? | other (omitted) | n | standard | `holehe_engine/modules/cms/gravatar.py` | `HoleheModules_Cms.kt` | [x] |
| 3 | cms | voxmedia | ? | other (omitted) | n | standard | `holehe_engine/modules/cms/voxmedia.py` | `HoleheModules_Cms.kt` | [x] |
| 4 | cms | wordpress | ? | other (omitted) | y | standard | `holehe_engine/modules/cms/wordpress.py` | `HoleheModules_Cms.kt` | [x] |
| 5 | company | aboutme | ? | email | y | standard | `holehe_engine/modules/company/aboutme.py` | `HoleheModules_Company.kt` | [x] |
| 6 | crm | amocrm | ? | other (omitted) | n | standard | `holehe_engine/modules/crm/amocrm.py` | `HoleheModules_Crm.kt` | [x] |
| 7 | crm | axonaut | ? | other (omitted) | n | standard | `holehe_engine/modules/crm/axonaut.py` | `HoleheModules_Crm.kt` | [x] |
| 8 | crm | hubspot | ? | other (omitted) | n | standard | `holehe_engine/modules/crm/hubspot.py` | `HoleheModules_Crm.kt` | [x] |
| 9 | crm | insightly | ? | other (omitted) | n | standard | `holehe_engine/modules/crm/insightly.py` | `HoleheModules_Crm.kt` | [x] |
| 10 | crm | nimble | ? | other (omitted) | n | standard | `holehe_engine/modules/crm/nimble.py` | `HoleheModules_Crm.kt` | [x] |
| 11 | crm | nocrm | ? | other (omitted) | n | standard | `holehe_engine/modules/crm/nocrm.py` | `HoleheModules_Crm.kt` | [x] |
| 12 | crm | nutshell | ? | other (omitted) | y | standard | `holehe_engine/modules/crm/nutshell.py` | `HoleheModules_Crm.kt` | [x] |
| 13 | crm | pipedrive | ? | other (omitted) | n | standard | `holehe_engine/modules/crm/pipedrive.py` | `HoleheModules_Crm.kt` | [x] |
| 14 | crm | teamleader | ? | other (omitted) | n | standard | `holehe_engine/modules/crm/teamleader.py` | `HoleheModules_Crm.kt` | [x] |
| 15 | crm | zoho | ? | other (omitted) | y | standard | `holehe_engine/modules/crm/zoho.py` | `HoleheModules_Crm.kt` | [x] |
| 16 | crowfunding | buymeacoffee | ? | other (omitted) | y | standard | `holehe_engine/modules/crowfunding/buymeacoffee.py` | `HoleheModules_Crowfunding.kt` | [x] |
| 17 | forum | babeshows | ? | other (omitted) | n | standard | `holehe_engine/modules/forum/babeshows.py` | `HoleheModules_Forum.kt` | [x] |
| 18 | forum | badeggsonline | ? | other (omitted) | n | standard | `holehe_engine/modules/forum/badeggsonline.py` | `HoleheModules_Forum.kt` | [x] |
| 19 | forum | biosmods | ? | other (omitted) | n | standard | `holehe_engine/modules/forum/biosmods.py` | `HoleheModules_Forum.kt` | [x] |
| 20 | forum | biotechnologyforums | ? | other (omitted) | n | standard | `holehe_engine/modules/forum/biotechnologyforums.py` | `HoleheModules_Forum.kt` | [x] |
| 21 | forum | blackworldforum | ? | other (omitted) | n | standard | `holehe_engine/modules/forum/blackworldforum.py` | `HoleheModules_Forum.kt` | [x] |
| 22 | forum | blitzortung | ? | other (omitted) | n | standard | `holehe_engine/modules/forum/blitzortung.py` | `HoleheModules_Forum.kt` | [x] |
| 23 | forum | bluegrassrivals | ? | other (omitted) | n | standard | `holehe_engine/modules/forum/bluegrassrivals.py` | `HoleheModules_Forum.kt` | [x] |
| 24 | forum | cambridgemt | ? | other (omitted) | n | standard | `holehe_engine/modules/forum/cambridgemt.py` | `HoleheModules_Forum.kt` | [x] |
| 25 | forum | chinaphonearena | ? | other (omitted) | n | standard | `holehe_engine/modules/forum/chinaphonearena.py` | `HoleheModules_Forum.kt` | [x] |
| 26 | forum | clashfarmer | ? | other (omitted) | n | standard | `holehe_engine/modules/forum/clashfarmer.py` | `HoleheModules_Forum.kt` | [x] |
| 27 | forum | codeigniter | ? | other (omitted) | n | standard | `holehe_engine/modules/forum/codeigniter.py` | `HoleheModules_Forum.kt` | [x] |
| 28 | forum | cpaelites | ? | other (omitted) | n | standard | `holehe_engine/modules/forum/cpaelites.py` | `HoleheModules_Forum.kt` | [x] |
| 29 | forum | cpahero | ? | other (omitted) | n | standard | `holehe_engine/modules/forum/cpahero.py` | `HoleheModules_Forum.kt` | [x] |
| 30 | forum | cracked_to | ? | other (omitted) | n | standard | `holehe_engine/modules/forum/cracked_to.py` | `HoleheModules_Forum.kt` | [x] |
| 31 | forum | demonforums | ? | other (omitted) | n | standard | `holehe_engine/modules/forum/demonforums.py` | `HoleheModules_Forum.kt` | [x] |
| 32 | forum | freiberg | ? | other (omitted) | n | standard | `holehe_engine/modules/forum/freiberg.py` | `HoleheModules_Forum.kt` | [x] |
| 33 | forum | koditv | ? | other (omitted) | n | standard | `holehe_engine/modules/forum/koditv.py` | `HoleheModules_Forum.kt` | [x] |
| 34 | forum | mybb | ? | other (omitted) | n | standard | `holehe_engine/modules/forum/mybb.py` | `HoleheModules_Forum.kt` | [x] |
| 35 | forum | nattyornot | ? | other (omitted) | n | standard | `holehe_engine/modules/forum/nattyornot.py` | `HoleheModules_Forum.kt` | [x] |
| 36 | forum | ndemiccreations | ? | other (omitted) | n | standard | `holehe_engine/modules/forum/ndemiccreations.py` | `HoleheModules_Forum.kt` | [x] |
| 37 | forum | nextpvr | ? | other (omitted) | n | standard | `holehe_engine/modules/forum/nextpvr.py` | `HoleheModules_Forum.kt` | [x] |
| 38 | forum | onlinesequencer | ? | other (omitted) | n | standard | `holehe_engine/modules/forum/onlinesequencer.py` | `HoleheModules_Forum.kt` | [x] |
| 39 | forum | thecardboard | ? | other (omitted) | n | standard | `holehe_engine/modules/forum/thecardboard.py` | `HoleheModules_Forum.kt` | [x] |
| 40 | forum | therianguide | ? | other (omitted) | n | standard | `holehe_engine/modules/forum/therianguide.py` | `HoleheModules_Forum.kt` | [x] |
| 41 | forum | thevapingforum | ? | other (omitted) | n | standard | `holehe_engine/modules/forum/thevapingforum.py` | `HoleheModules_Forum.kt` | [x] |
| 42 | jobs | coroflot | ? | other (omitted) | n | standard | `holehe_engine/modules/jobs/coroflot.py` | `HoleheModules_Jobs.kt` | [x] |
| 43 | jobs | freelancer | ? | other (omitted) | n | standard | `holehe_engine/modules/jobs/freelancer.py` | `HoleheModules_Jobs.kt` | [x] |
| 44 | jobs | seoclerks | ? | other (omitted) | y | standard | `holehe_engine/modules/jobs/seoclerks.py` | `HoleheModules_Jobs.kt` | [x] |
| 45 | learning | diigo | ? | other (omitted) | n | standard | `holehe_engine/modules/learning/diigo.py` | `HoleheModules_Learning.kt` | [x] |
| 46 | learning | duolingo | ? | other (omitted) | n | standard | `holehe_engine/modules/learning/duolingo.py` | `HoleheModules_Learning.kt` | [x] |
| 47 | learning | quora | ? | other (omitted) | n | standard | `holehe_engine/modules/learning/quora.py` | `HoleheModules_Learning.kt` | [x] |
| 48 | mails | google | ? | other (omitted) | y | standard | `holehe_engine/modules/mails/google.py` | `HoleheModules_Mails.kt` | [x] |
| 49 | mails | laposte | ? | other (omitted) | y | standard | `holehe_engine/modules/mails/laposte.py` | `HoleheModules_Mails.kt` | [x] |
| 50 | mails | mail_ru | ? | other (omitted) | n | -NP skip | `holehe_engine/modules/mails/mail_ru.py` | `HoleheModules_Mails.kt` | [x] |
| 51 | mails | protonmail | ? | other (omitted) | n | datetime | `holehe_engine/modules/mails/protonmail.py` | `HoleheModules_Mails.kt` | [x] |
| 52 | mails | yahoo | ? | other (omitted) | n | standard | `holehe_engine/modules/mails/yahoo.py` | `HoleheModules_Mails.kt` | [x] |
| 53 | medias | ello | ? | other (omitted) | n | standard | `holehe_engine/modules/medias/ello.py` | `HoleheModules_Medias.kt` | [x] |
| 54 | medias | flickr | ? | other (omitted) | n | standard | `holehe_engine/modules/medias/flickr.py` | `HoleheModules_Medias.kt` | [x] |
| 55 | medias | komoot | ? | other (omitted) | n | standard | `holehe_engine/modules/medias/komoot.py` | `HoleheModules_Medias.kt` | [x] |
| 56 | medias | rambler | ? | Rambler::Id::get_email_account_info | n | standard | `holehe_engine/modules/medias/rambler.py` | `HoleheModules_Medias.kt` | [x] |
| 57 | medias | sporcle | ? | other (omitted) | n | standard | `holehe_engine/modules/medias/sporcle.py` | `HoleheModules_Medias.kt` | [x] |
| 58 | medical | caringbridge | ? | other (omitted) | y | standard | `holehe_engine/modules/medical/caringbridge.py` | `HoleheModules_Medical.kt` | [x] |
| 59 | medical | sevencups | ? | other (omitted) | n | standard | `holehe_engine/modules/medical/sevencups.py` | `HoleheModules_Medical.kt` | [x] |
| 60 | music | blip | ? | other (omitted) | n | standard | `holehe_engine/modules/music/blip.py` | `HoleheModules_Music.kt` | [x] |
| 61 | music | lastfm | ? | other (omitted) | y | standard | `holehe_engine/modules/music/lastfm.py` | `HoleheModules_Music.kt` | [x] |
| 62 | music | smule | ? | other (omitted) | y | standard | `holehe_engine/modules/music/smule.py` | `HoleheModules_Music.kt` | [x] |
| 63 | music | soundcloud | ? | other (omitted) | y | standard | `holehe_engine/modules/music/soundcloud.py` | `HoleheModules_Music.kt` | [x] |
| 64 | music | spotify | ? | other (omitted) | n | standard | `holehe_engine/modules/music/spotify.py` | `HoleheModules_Music.kt` | [x] |
| 65 | music | tunefind | ? | other (omitted) | y | standard | `holehe_engine/modules/music/tunefind.py` | `HoleheModules_Music.kt` | [x] |
| 66 | osint | rocketreach | ? | other (omitted) | y | standard | `holehe_engine/modules/osint/rocketreach.py` | `HoleheModules_Osint.kt` | [x] |
| 67 | payment | venmo | ? | other (omitted) | y | standard | `holehe_engine/modules/payment/venmo.py` | `HoleheModules_Payment.kt` | [x] |
| 68 | porn | pornhub | ? | other (omitted) | y | standard | `holehe_engine/modules/porn/pornhub.py` | `HoleheModules_Porn.kt` | [x] |
| 69 | porn | redtube | ? | other (omitted) | y | standard | `holehe_engine/modules/porn/redtube.py` | `HoleheModules_Porn.kt` | [x] |
| 70 | porn | xnxx | ? | other (omitted) | y | standard | `holehe_engine/modules/porn/xnxx.py` | `HoleheModules_Porn.kt` | [x] |
| 71 | porn | xvideos | ? | other (omitted) | n | standard | `holehe_engine/modules/porn/xvideos.py` | `HoleheModules_Porn.kt` | [x] |
| 72 | productivity | anydo | ? | other (omitted) | n | standard | `holehe_engine/modules/productivity/anydo.py` | `HoleheModules_Productivity.kt` | [x] |
| 73 | productivity | evernote | ? | other (omitted) | n | standard | `holehe_engine/modules/productivity/evernote.py` | `HoleheModules_Productivity.kt` | [x] |
| 74 | products | eventbrite | ? | other (omitted) | y | standard | `holehe_engine/modules/products/eventbrite.py` | `HoleheModules_Products.kt` | [x] |
| 75 | products | nike | ? | other (omitted) | n | standard | `holehe_engine/modules/products/nike.py` | `HoleheModules_Products.kt` | [x] |
| 76 | products | samsung | ? | other (omitted) | y | -NP skip | `holehe_engine/modules/products/samsung.py` | `HoleheModules_Products.kt` | [x] |
| 77 | programing | codecademy | ? | other (omitted) | y | standard | `holehe_engine/modules/programing/codecademy.py` | `HoleheModules_Programing.kt` | [x] |
| 78 | programing | codepen | ? | other (omitted) | y | standard | `holehe_engine/modules/programing/codepen.py` | `HoleheModules_Programing.kt` | [x] |
| 79 | programing | devrant | ? | other (omitted) | n | standard | `holehe_engine/modules/programing/devrant.py` | `HoleheModules_Programing.kt` | [x] |
| 80 | programing | github | ? | other (omitted) | y | standard | `holehe_engine/modules/programing/github.py` | `HoleheModules_Programing.kt` | [x] |
| 81 | programing | replit | ? | other (omitted) | n | standard | `holehe_engine/modules/programing/replit.py` | `HoleheModules_Programing.kt` | [x] |
| 82 | programing | teamtreehouse | ? | other (omitted) | y | standard | `holehe_engine/modules/programing/teamtreehouse.py` | `HoleheModules_Programing.kt` | [x] |
| 83 | real_estate | vrbo | ? | other (omitted) | n | standard | `holehe_engine/modules/real_estate/vrbo.py` | `HoleheModules_RealEstate.kt` | [x] |
| 84 | shopping | amazon | ? | other (omitted) | y | standard | `holehe_engine/modules/shopping/amazon.py` | `HoleheModules_Shopping.kt` | [x] |
| 85 | shopping | armurerieauxerre | ? | other (omitted) | n | standard | `holehe_engine/modules/shopping/armurerieauxerre.py` | `HoleheModules_Shopping.kt` | [x] |
| 86 | shopping | deliveroo | ? | other (omitted) | n | standard | `holehe_engine/modules/shopping/deliveroo.py` | `HoleheModules_Shopping.kt` | [x] |
| 87 | shopping | dominosfr | ? | other (omitted) | n | standard | `holehe_engine/modules/shopping/dominosfr.py` | `HoleheModules_Shopping.kt` | [x] |
| 88 | shopping | ebay | ? | other (omitted) | y | standard | `holehe_engine/modules/shopping/ebay.py` | `HoleheModules_Shopping.kt` | [x] |
| 89 | shopping | envato | ? | other (omitted) | n | standard | `holehe_engine/modules/shopping/envato.py` | `HoleheModules_Shopping.kt` | [x] |
| 90 | shopping | garmin | ? | other (omitted) | y | standard | `holehe_engine/modules/shopping/garmin.py` | `HoleheModules_Shopping.kt` | [x] |
| 91 | shopping | naturabuy | ? | other (omitted) | n | standard | `holehe_engine/modules/shopping/naturabuy.py` | `HoleheModules_Shopping.kt` | [x] |
| 92 | shopping | vivino | ? | other (omitted) | y | standard | `holehe_engine/modules/shopping/vivino.py` | `HoleheModules_Shopping.kt` | [x] |
| 93 | social_media | bitmoji | ? | other (omitted) | y | standard | `holehe_engine/modules/social_media/bitmoji.py` | `HoleheModules_SocialMedia.kt` | [x] |
| 94 | social_media | crevado | ? | other (omitted) | y | standard | `holehe_engine/modules/social_media/crevado.py` | `HoleheModules_SocialMedia.kt` | [x] |
| 95 | social_media | discord | ? | other (omitted) | n | standard | `holehe_engine/modules/social_media/discord.py` | `HoleheModules_SocialMedia.kt` | [x] |
| 96 | social_media | facebook | ? | other (omitted) | y | no wildcard import, sync requests | `holehe_engine/modules/social_media/facebook.py` | `HoleheModules_SocialMedia.kt` | [x] |
| 97 | social_media | fanpop | ? | other (omitted) | y | standard | `holehe_engine/modules/social_media/fanpop.py` | `HoleheModules_SocialMedia.kt` | [x] |
| 98 | social_media | imgur | ? | other (omitted) | n | standard | `holehe_engine/modules/social_media/imgur.py` | `HoleheModules_SocialMedia.kt` | [x] |
| 99 | social_media | instagram | ? | other (omitted) | y | standard | `holehe_engine/modules/social_media/instagram.py` | `HoleheModules_SocialMedia.kt` | [x] |
| 100 | social_media | myspace | ? | other (omitted) | y | standard | `holehe_engine/modules/social_media/myspace.py` | `HoleheModules_SocialMedia.kt` | [x] |
| 101 | social_media | odnoklassniki | ? | other (omitted) | y | -NP skip | `holehe_engine/modules/social_media/odnoklassniki.py` | `HoleheModules_SocialMedia.kt` | [x] |
| 102 | social_media | parler | ? | other (omitted) | n | standard | `holehe_engine/modules/social_media/parler.py` | `HoleheModules_SocialMedia.kt` | [x] |
| 103 | social_media | patreon | ? | other (omitted) | n | standard | `holehe_engine/modules/social_media/patreon.py` | `HoleheModules_SocialMedia.kt` | [x] |
| 104 | social_media | pinterest | ? | other (omitted) | n | standard | `holehe_engine/modules/social_media/pinterest.py` | `HoleheModules_SocialMedia.kt` | [x] |
| 105 | social_media | plurk | ? | other (omitted) | n | standard | `holehe_engine/modules/social_media/plurk.py` | `HoleheModules_SocialMedia.kt` | [x] |
| 106 | social_media | snapchat | ? | other (omitted) | y | unquoted JSON email | `holehe_engine/modules/social_media/snapchat.py` | `HoleheModules_SocialMedia.kt` | [x] |
| 107 | social_media | strava | ? | other (omitted) | y | standard | `holehe_engine/modules/social_media/strava.py` | `HoleheModules_SocialMedia.kt` | [x] |
| 108 | social_media | taringa | ? | other (omitted) | y | standard | `holehe_engine/modules/social_media/taringa.py` | `HoleheModules_SocialMedia.kt` | [x] |
| 109 | social_media | tellonym | ? | other (omitted) | n | standard | `holehe_engine/modules/social_media/tellonym.py` | `HoleheModules_SocialMedia.kt` | [x] |
| 110 | social_media | tumblr | ? | other (omitted) | y | uuid | `holehe_engine/modules/social_media/tumblr.py` | `HoleheModules_SocialMedia.kt` | [x] |
| 111 | social_media | twitter | ? | other (omitted) | n | standard | `holehe_engine/modules/social_media/twitter.py` | `HoleheModules_SocialMedia.kt` | [x] |
| 112 | social_media | vsco | ? | other (omitted) | n | standard | `holehe_engine/modules/social_media/vsco.py` | `HoleheModules_SocialMedia.kt` | [x] |
| 113 | social_media | wattpad | ? | other (omitted) | n | standard | `holehe_engine/modules/social_media/wattpad.py` | `HoleheModules_SocialMedia.kt` | [x] |
| 114 | social_media | xing | ? | other (omitted) | y | standard | `holehe_engine/modules/social_media/xing.py` | `HoleheModules_SocialMedia.kt` | [x] |
| 115 | software | adobe | ? | other (omitted) | n | -NP skip | `holehe_engine/modules/software/adobe.py` | `HoleheModules_Software.kt` | [x] |
| 116 | software | archive | ? | other (omitted) | n | standard | `holehe_engine/modules/software/archive.py` | `HoleheModules_Software.kt` | [x] |
| 117 | software | docker | ? | other (omitted) | y | standard | `holehe_engine/modules/software/docker.py` | `HoleheModules_Software.kt` | [x] |
| 118 | software | firefox | ? | other (omitted) | n | standard | `holehe_engine/modules/software/firefox.py` | `HoleheModules_Software.kt` | [x] |
| 119 | software | issuu | ? | other (omitted) | n | standard | `holehe_engine/modules/software/issuu.py` | `HoleheModules_Software.kt` | [x] |
| 120 | software | lastpass | ? | other (omitted) | n | standard | `holehe_engine/modules/software/lastpass.py` | `HoleheModules_Software.kt` | [x] |
| 121 | software | office365 | ? | other (omitted) | n | standard | `holehe_engine/modules/software/office365.py` | `HoleheModules_Software.kt` | [x] |
| 122 | sport | bodybuilding | ? | other (omitted) | n | uses client.head | `holehe_engine/modules/sport/bodybuilding.py` | `HoleheModules_Sport.kt` | [x] |
| 123 | transport | blablacar | ? | other (omitted) | y | standard | `holehe_engine/modules/transport/blablacar.py` | `HoleheModules_Transport.kt` | [x] |
