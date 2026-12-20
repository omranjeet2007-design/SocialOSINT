# SocialOsintTool

A **public-data-only** OSINT reconnaissance project with a **Python CLI**, a **Flask backend**, and a **native Android (Kotlin + Jetpack Compose) app**.

---

## Project Structure

- `osint_tool.py` — Python CLI for username, domain, email (including optional 123-site registered-account discovery), IP, phone, and local image EXIF recon, plus Rich tables and JSON/HTML/CSV report generation (`reports/`).
- `backend_api.py` — Flask backend (`GET /health`, `POST /api/recon`, `POST /api/email-accounts`, `GET /api/email-accounts/modules`).
- `holehe_engine/` — GPL-3.0-licensed port of all 123 `megadose/holehe` email registration modules across 23 categories.
- `requirements.txt` — Python dependencies (`aiohttp`, `beautifulsoup4`, `Flask`, `httpx`, `phonenumbers`, `pillow`, `rich`).
- `android-app/` — Native Android (Kotlin + Jetpack Compose, Material 3) app project:
  - `OsintEngine.kt` — Coroutines + OkHttp + Jsoup + `libphonenumber` + `ExifInterface` + ML Kit + EncryptedSharedPreferences + PDF export.
  - `HoleheEngine.kt` & `HoleheModules_*.kt` — Native Kotlin port of all 123 `holehe` modules.
  - `MainActivity.kt` — Mobile UI with category chips, isolated private browser preview, target vault, PDF export, API keys settings, and registered-account checks.
- `.github/workflows/build-apk.yml` — GitHub Actions workflow that compiles the APK and publishes a GitHub Release.

---

## Supported Username Platforms (24 Built-In)

| Category | Platforms |
| --- | --- |
| **Social (5)** | Instagram, Snapchat, Reddit, Bluesky, Pinterest |
| **Developer (11)** | GitHub, GitLab, Dev.to, Keybase, PyPI, npm, DockerHub, CodePen, Kaggle, HuggingFace, HackerNews |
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

- **Public Username Recon**: Concurrently checks handles across 24 platforms with `Retry-After` backoff and signature validation (`og:title` / canonical URL).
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
