# SocialOsintTool

A lightweight, **public-data-only** OSINT reconnaissance project with both a **Python CLI** and a **native Android (Kotlin + Jetpack Compose) app**.

---

## Project Structure

- `osint_tool.py` — Python CLI for public username recon, GitHub public profile enrichment, Google Custom Search dorks, phone number metadata, and JSON/HTML report generation (`reports/`).
- `requirements.txt` — Python dependencies (`aiohttp`, `beautifulsoup4`, `phonenumbers`, `rich`).
- `android-app/` — Native Android (Kotlin + Jetpack Compose, Material 3) app project:
  - `app/src/main/java/com/socialosint/tool/OsintEngine.kt` — Coroutines + OkHttp + Jsoup + `libphonenumber` engine.
  - `app/src/main/java/com/socialosint/tool/MainActivity.kt` — Mobile UI with username/phone inputs, `FOUND`-only filter, tap-to-open links, and JSON share sheet.
- `.github/workflows/build-apk.yml` — GitHub Actions workflow that builds `app-debug.apk` in the cloud using JDK 17 and Gradle 8.7.

---

## Supported Platforms (12 Built-In)

Both `BUILTIN_SITES` (`osint_tool.py`) and `sites` (`OsintEngine.kt`) check:

| Platform | URL Pattern | Detection Notes |
| --- | --- | --- |
| **Instagram** | `https://www.instagram.com/{}/` | Flags `/accounts/login` redirects as `NOT_FOUND (Login Redirect)` |
| **Snapchat** | `https://www.snapchat.com/add/{}` | HTTP status check |
| **GitHub** | `https://github.com/{}` | HTTP status check + public REST API enrichment |
| **Reddit** | `https://www.reddit.com/user/{}` | Checks `"Sorry, nobody on Reddit goes by that name."` & `/login` redirect |
| **GitLab** | `https://gitlab.com/{}` | Flags `/users/sign_in` redirects |
| **Steam** | `https://steamcommunity.com/id/{}` | Checks `"The specified profile could not be found."` |
| **Dev.to** | `https://dev.to/{}` | HTTP status check |
| **Keybase** | `https://keybase.io/{}` | HTTP status check |
| **PyPI** | `https://pypi.org/user/{}/` | HTTP status check |
| **HackerNews** | `https://news.ycombinator.com/user?id={}` | Checks `"No such user."` |
| **Medium** | `https://medium.com/@{}` | HTTP status check |
| **Linktree** | `https://linktr.ee/{}` | HTTP status check |

> In the Python CLI, you can pass a custom `sites.json` file with `-s` / `--sites` to override or expand this list.

---

## What It Can Do

- **Public Username Recon**: Concurrently checks if a handle exists across the 12 platforms above, with `Retry-After` backoff on `429`/`503` responses.
- **Handle Permutations** (`--permutations` / Android toggle): Checks `<user>`, `<user>_`, `_<user>`, `<user>.dev`, and `the<user>`.
- **Public Metadata & Link Extraction**: Extracts OpenGraph tags (`og:title`, `og:description`, etc.), page titles, `rel="me"` links, and explicit `mailto:` links from found public pages.
- **GitHub Public Profile Enrichment**: Queries `https://api.github.com/users/{username}` for publicly listed `name`, `bio`, `company`, `location`, `blog`, `twitter_username`, `email`, `public_repos`, and `followers`.
- **Phone Number Metadata**: Validates E.164 phone numbers (e.g., `+919876543210`) and extracts international format, country/region, line type (Mobile, Fixed Line, VoIP, Toll-Free), and—in the Python CLI—carrier and timezones.
- **Google Custom Search Dorks** *(Python CLI only, requires `GOOGLE_API_KEY` and `GOOGLE_CX`)*: Searches publicly indexed mentions across LinkedIn, X/Twitter, Instagram, Snapchat, Reddit, and Pastebin.
- **Report Export**: Saves timestamped `.json` and `.html` reports in `reports/` (CLI) or shares JSON via Android's share sheet (Android app).

---

## What It Cannot Do

- **No Private Contact Discovery**: Cannot uncover private phone numbers or private email addresses from a username (only what is explicitly published on a public page or public GitHub profile).
- **No Device / Hardware / IP Tracking**: Cannot determine what phone, OS, or device an account is running on.
- **No Login-Wall or Private-Account Bypass**: Cannot view private profiles, scrape behind login walls, or bypass CAPTCHAs/anti-bot protections.
- **No Breach Dumps or Account-Recovery Enumeration**: Does not query leaked credential databases or probe password-reset endpoints.

---

## Usage

### Python CLI
```powershell
pip install -r requirements.txt
python osint_tool.py -u example_handle --permutations
python osint_tool.py -p +919876543210
```

Optional environment variables for Google Custom Search dorking:
- `GOOGLE_API_KEY`
- `GOOGLE_CX`

### Building the Android APK (GitHub Actions)
1. Push this repository to GitHub (`main` or `master` branch).
2. Open the **Actions** tab on GitHub and run/wait for **Build Android APK**.
3. Download the **`social-osint-debug-apk`** artifact, extract `app-debug.apk`, and install it on your Android device.
