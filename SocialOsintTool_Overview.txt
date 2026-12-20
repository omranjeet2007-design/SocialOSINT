# SocialOsintTool (v2.0.0)

A **public data only** authorised OSINT reconnaissance toolkit with a **Python CLI**, a **Flask backend API**, and a **native Android (Kotlin + Jetpack Compose) app**.

> **Authorised Use Only:** Designed strictly for authorised cybersecurity assessments (with explicit target consent) or self-reconnaissance. First launch in the Android app displays a consent screen, and the CLI displays an authorised-use banner on every run.

---

## Project Structure

- `osint_tool.py` — Python CLI with interactive candidate selection, `--lock` Target-Lock fingerprint pivot, depth-2 pivoting, optional 123-site registered-account checks (`--accounts`), evidence-based confidence scoring, Rich console output/entity tree, and JSON/HTML/CSV reports (`reports/`).
- `backend_api.py` — Flask API (`/health`, `/api/recon`, `/api/pivot`, `/api/email-accounts`, `/api/email-accounts/modules`) synced with the CLI pipeline.
- `holehe_engine/` — GPL-3.0-licensed port of all 123 `megadose/holehe` email registration modules across 23 categories.
- `sites.json` — Data-driven platform detection rules in a **WhatsMyName-compatible** schema (`uri_check`, `e_code`, `e_string`, `m_code`, `m_string`, `cat`, `valid`, plus `login_redirect_contains` and `scrape_disabled`).
- `requirements.txt` — Python dependencies (`aiohttp`, `beautifulsoup4`, `Flask`, `httpx`, `phonenumbers`, `pillow`, `rich`).
- `tests/` — Unit tests covering classification rules, scoring/evidence, seed generation, candidate selection, pivoting, API sync, and the 123-module `holehe_engine` port.
- `android-app/` — Native Android (Kotlin + Jetpack Compose, Material 3) app project:
  - `app/src/main/assets/sites.json` — Bundled WhatsMyName-compatible platform rules.
  - `OsintEngine.kt` — Coroutines + OkHttp + Jsoup + `libphonenumber` + `ExifInterface` + ML Kit + EncryptedSharedPreferences + PDF export.
  - `HoleheEngine.kt` & `HoleheModules_*.kt` — Native Kotlin port of all 123 `holehe` modules.
  - `MainActivity.kt` — Authorised-use consent screen, candidate review cards, Target-Lock pivot, Entity Graph, Scan Timeline, Room history, API Keys settings, and registered-account checks.
- `.github/workflows/build-apk.yml` — GitHub Actions workflow compiling `social-osint.apk` using JDK 17 and Gradle 8.7.

---

## Supported Username Platforms (26 Built-In)

| Category | Platforms |
| --- | --- |
| **Social (6)** | Instagram, Snapchat, Reddit, Bluesky, Pinterest, X (Twitter) |
| **Developer (12)** | GitHub, GitLab, Dev.to, Keybase, PyPI, npm, DockerHub, CodePen, Kaggle, HuggingFace, HackerNews, LinkedIn |
| **Creator (6)** | Medium, Linktree, Behance, Dribbble, SoundCloud, Patreon |
| **Gaming (2)** | Steam, Twitch |

---

## Registered Account Discovery (holehe-derived, 123 Sites)

Integrated from [megadose/holehe](https://github.com/megadose/holehe) (GPL-3.0) across **23 categories** (`cms`, `company`, `crm`, `crowfunding`, `forum`, `jobs`, `learning`, `mails`, `medias`, `medical`, `music`, `osint`, `payment`, `porn`, `productivity`, `products`, `programing`, `real_estate`, `shopping`, `social_media`, `software`, `sport`, `transport` — **123 modules total**).

- **Detection methods**: Uses each site's public `register`, `login`, `password recovery`, or `other` endpoints.
- **Python CLI flags (opt-in)**:
  - `--accounts` — Enable registered-account checks for `-e <email>`
  - `--accounts-only-used` — Hide `NOT_FOUND` and `ERROR` rows
  - `--no-password-recovery` — Skip password-recovery checks (`adobe`, `mail_ru`, `odnoklassniki`, `samsung`)
  - `--account-categories forum,social_media` — Filter by category
  - `--accounts-csv` — Export `<report>_accounts.csv`
- **Android app toggle**: Under the Email field, enable **"Check registered accounts (123 sites)"** (off by default; requires acknowledging the authorisation notice on first use) and optionally **"Skip password-recovery checks"**.

> [!IMPORTANT]
> Registered-account checks **only run when explicitly enabled** (`--accounts` in the CLI or the toggle in the Android app). They contact each site's sign-up, login, or password-reset endpoints; some sites may send a notification to the target email address, and results can be rate-limited or inaccurate as sites change. **Use only on email addresses you own or are explicitly authorised to test.**

---

## What It Can Do

- **Public Username Recon & Pivoting**: Concurrently checks handles across 26 platforms with `Retry-After` backoff, signature validation, Target-Lock fingerprinting (`--lock`), and depth-2 pivoting.
- **Registered Account Discovery**: Checks 123 sites for an email address (opt-in) in the CLI, Flask backend, and Android app.
- **Public API Enrichments**: Queries unauthenticated/official public APIs for **GitHub**, **Keybase**, **Reddit**, **Bluesky**, **Dev.to**, **YouTube Data API v3**, and **Instagram Business Discovery**.
- **Cross-Link Correlations**: Flags `HIGH` / `MEDIUM` confidence links across discovered profiles, bios, `rel="me"` / `sameAs` links, avatar perceptual hashes, and email-to-username platform matches.
- **Domain, Email, IP & Phone Recon**: DNS/RDAP/`crt.sh` subdomains, Gravatar + MX provider + optional HIBP, IPv4 geolocation/ASN, and E.164 phone metadata.
- **Photo Intelligence / EXIF**: Local EXIF inspection + GPS reverse-geocoding (and on-device ML Kit image labeling + OCR IP geolocation in Android).

---

## What It Cannot Do

- **No Private Data / Login-Wall Bypass**: Cannot view private profiles, scrape behind login walls using session cookies (`sessionid`), or bypass CAPTCHAs.
- **No Device / Hardware Tracking**: Cannot determine what phone, OS, or device another user's account is running on.
- **No Illicit Breach Dumps**: Does not query leaked credential databases.

---

## Usage

### Python CLI
```powershell
pip install -r requirements.txt
python osint_tool.py -u octocat --permutations
python osint_tool.py -e you@example.com --accounts --accounts-only-used
python osint_tool.py -d example.com -i 8.8.8.8 -p +919876543210 --image photo.jpg
```

### Building the Android APK (GitHub Actions)
1. Push this repository to GitHub (`main` or `master` branch).
2. Open the **Actions** tab on GitHub and run/wait for **Build Android APK**.
3. Download the APK artifact or install from GitHub Releases.
