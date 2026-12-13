# SocialOsintTool

A **public data only** OSINT reconnaissance project with both a **Python CLI** and a **native Android (Kotlin + Jetpack Compose) app**.

---

## Project Structure

- `osint_tool.py` — Python CLI for username, domain, email, phone, and local image EXIF recon, plus Rich tables and JSON/HTML report generation (`reports/`).
- `requirements.txt` — Python dependencies (`aiohttp`, `beautifulsoup4`, `phonenumbers`, `pillow`, `rich`).
- `android-app/` — Native Android (Kotlin + Jetpack Compose, Material 3) app project:
  - `app/src/main/java/com/socialosint/tool/OsintEngine.kt` — Coroutines + OkHttp + Jsoup + `libphonenumber` + `ExifInterface` engine.
  - `app/src/main/java/com/socialosint/tool/MainActivity.kt` — Mobile UI with category chips, scan history, EXIF picker, and JSON/HTML share actions.
- `.github/workflows/build-apk.yml` — GitHub Actions workflow that compiles `app-debug.apk` in the cloud using JDK 17 and Gradle 8.7.

---

## Supported Platforms (24 Built-In)

| Category | Platforms |
| --- | --- |
| **Social (5)** | Instagram, Snapchat, Reddit, Bluesky, Pinterest |
| **Developer (11)** | GitHub, GitLab, Dev.to, Keybase, PyPI, npm, DockerHub, CodePen, Kaggle, HuggingFace, HackerNews |
| **Creator (6)** | Medium, Linktree, Behance, Dribbble, SoundCloud, Patreon |
| **Gaming (2)** | Steam, Twitch |

> In the Python CLI, pass `-s sites.json` to use a custom site list or `--category` to filter by category.

---

## What It Can Do

- **Public Username Recon**: Concurrently checks handles across 24 platforms with `Retry-After` backoff on `429`/`503` and optional handle permutations (`<user>`, `<user>_`, `_<user>`, `<user>.dev`, `the<user>`).
- **Public API Enrichments**: Queries unauthenticated public APIs for **GitHub**, **Keybase** (verified public proofs), **Reddit** (`about.json`), **Bluesky**, and **Dev.to**.
- **Cross-Link Correlations**: Flags `HIGH` / `MEDIUM` confidence links when profiles reference each other (e.g., Keybase verified proofs, shared websites, `rel="me"` backlinks).
- **Domain Recon (`-d` / Android Domain field)**: DNS `A`/`MX`/`TXT` via Google DoH, RDAP registration/expiration dates, and `crt.sh` Certificate Transparency subdomains.
- **Email Public Recon (`-e` / Android Email field)**: Gravatar SHA-256 public profile lookup, MX mail provider detection (Google Workspace, Microsoft 365, Proton, etc.), and optional Have I Been Pwned check in the CLI (`--hibp-key` or `HIBP_API_KEY`).
- **Phone Number Metadata (`-p` / Android Phone field)**: E.164 validation, international format, country/region, line type (Mobile/Fixed/VoIP/Toll-Free), plus carrier and timezones in the Python CLI.
- **Local Image EXIF Inspector (`--image` / Android EXIF button)**: Inspects camera make/model, software, timestamps, and embedded GPS coordinates on local images.
- **Google Custom Search Dorks** *(CLI only, requires `GOOGLE_API_KEY` & `GOOGLE_CX`)* and **Proxy Support** (`--proxy`).
- **Scan History & Exports**: Saves timestamped JSON/HTML reports in `reports/` (CLI) or stores local scan history and shares JSON/HTML summaries (Android).

---

## What It Cannot Do

- **No Private Contact Discovery**: Cannot uncover private phone numbers or private email addresses from a username.
- **No Device / Hardware / IP Tracking**: Cannot determine what phone, OS, or device an account is running on.
- **No Login-Wall or Private-Account Bypass**: Cannot view private profiles, scrape behind login walls, or bypass CAPTCHAs/anti-bot protections.
- **No Breach Dumps or Account-Recovery Enumeration**: Does not query leaked credential databases or probe password-reset endpoints.

---

## Usage

### Python CLI
```powershell
pip install -r requirements.txt
python osint_tool.py -u octocat --permutations
python osint_tool.py -d example.com -e user@example.com
python osint_tool.py -p +919876543210 --image photo.jpg
```

### Building the Android APK (GitHub Actions)
1. Push this repository to GitHub (`main` or `master` branch).
2. Open the **Actions** tab on GitHub and run/wait for **Build Android APK**.
3. Download the **`social-osint-debug-apk`** artifact, extract `app-debug.apk`, and install it on your Android device.
