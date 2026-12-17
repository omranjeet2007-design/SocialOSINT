# SocialOsintTool (v2.0.0)

A **public data only** authorised OSINT reconnaissance toolkit with a **Python CLI**, a **Flask backend API**, and a **native Android (Kotlin + Jetpack Compose) app**.

> **Authorised Use Only:** Designed strictly for authorised cybersecurity assessments (with explicit target consent) or self-reconnaissance. First launch in the Android app displays a consent screen, and the CLI displays an authorised-use banner on every run.

---

## Project Structure

- `osint_tool.py` — Python CLI with interactive candidate selection, `--lock` Target-Lock fingerprint pivot, depth-2 pivoting, evidence-based confidence scoring, Rich console output/entity tree, and JSON/HTML reports (`reports/`).
- `backend_api.py` — Flask API (`/health`, `/api/recon`, `/api/pivot`) synced with the CLI's classification, Target-Lock pivoting, scoring, entity graph, and timeline pipeline.
- `sites.json` — Data-driven platform detection rules in a **WhatsMyName-compatible** schema (`uri_check`, `e_code`, `e_string`, `m_code`, `m_string`, `cat`, `valid`, plus `login_redirect_contains` and `scrape_disabled`).
- `requirements.txt` — Python dependencies (`aiohttp`, `beautifulsoup4`, `Flask`, `phonenumbers`, `pillow`, `rich`).
- `tests/` — Pytest unit tests and saved HTML/HTTP response fixtures (`tests/fixtures/`) covering classification rules, scoring/evidence, seed generation, candidate selection, pivoting, and API sync.
- `android-app/` — Native Android (Kotlin + Jetpack Compose, Material 3) app project:
  - `app/src/main/assets/sites.json` — Bundled WhatsMyName-compatible platform rules.
  - `app/src/main/java/com/socialosint/tool/OsintEngine.kt` — Coroutines + OkHttp + Jsoup + `libphonenumber` (`geocoder`, `carrier`, `timezones`) + `ExifInterface` + ML Kit engine.
  - `app/src/main/java/com/socialosint/tool/MainActivity.kt` — Authorised-use consent screen, candidate review cards ("This is the target" / "Not the target"), pivot controls, "Why this match?" evidence drawers, Entity Graph tree, Scan Timeline, Room history, and JSON/HTML/PDF share actions.
- `.github/workflows/build-apk.yml` — GitHub Actions workflow compiling `social-osint.apk` (`v2.0.<run_number>`) using JDK 17 and Gradle 8.7.

---

## Reconnaissance Workflow (`seed → candidates → confirm → pivot`)

```mermaid
flowchart LR
    S["Seed Inputs\n(username, email local-part, domain, phone)"] --> C["Per-Site Checks\n(sites.json + rate limits)"]
    C --> CL{"Classify Result"}
    CL -->|"FOUND"| CAND["Candidate Cards\n(avatar, name, bio, link)"]
    CL -->|"INCONCLUSIVE"| MR["Needs Manual Review\n(collapsed, not counted)"]
    CL -->|"NOT_FOUND / ERROR"| COL["Collapsed Failed Checks"]
    CAND -->|"User confirms:\nThis is the target"| TGT["Target Object\n(profiles, usernames, emails, domains, hashes)"]
    TGT -->|"Extract links, @handles,\ncommit emails, generated seeds"| PIV["Depth-Limited Pivot\n(max depth 2 + visited set)"]
    PIV --> C
    TGT --> SCORE["Evidence Scoring\n(HIGH / MEDIUM / LOW / UNVERIFIED)"]
    SCORE --> REP["Entity Graph, Timeline & Reports\n(JSON / HTML / PDF with provenance)"]
```

---

## Supported Platforms (26 Built-In)

| Category | Platforms |
| --- | --- |
| **Social (7)** | Instagram *(official Graph API Business Discovery only; otherwise Manual Review)*, Snapchat, Reddit, X (Twitter), LinkedIn, Bluesky, Pinterest |
| **Developer (11)** | GitHub, GitLab, Dev.to, Keybase, PyPI, npm, DockerHub, CodePen, Kaggle, HuggingFace, HackerNews |
| **Creator (6)** | Medium, Linktree, Behance, Dribbble, SoundCloud, Patreon |
| **Gaming (2)** | Steam, Twitch |

> Pass `-s sites.json` (or any WhatsMyName `wmn-data.json` dataset) in the CLI, or `--category` to filter by category.

---

## What It Can Do

- **Strict 4-State Classification**: Every check is classified strictly as `FOUND`, `NOT_FOUND`, `INCONCLUSIVE` (HTTP `999`/`403`/`401`/`429`, login redirects, CAPTCHA pages, or scraping-disabled sites), or `ERROR`. `INCONCLUSIVE` results live in a separate collapsed **"Needs manual review"** section and are never counted as findings.
- **Data-Driven `sites.json` (WhatsMyName Compatible)**: Combines status codes, expected/missing body markers, and final redirect URLs, with polite per-host rate limiting and `Retry-After` `429`/`503` backoff.
- **Interactive Candidate Selection & `Target` State**: Presents each `FOUND` profile as a candidate card (avatar, display name, bio snippet, link, platform). Only profiles confirmed via **"This is the target"** (Android) or the CLI numbered prompt (or `--yes-all`) populate the `Target` object and feed further pivoting.
- **Depth-Limited Pivoting (Max Depth 2)**: Extracts usernames, emails, domains, and linked social URLs from confirmed profiles and GitHub public APIs (profile, blog, and public PushEvent/repo commit emails with optional `GITHUB_TOKEN`), deduplicating with a visited-set. Also derives `"generated"` candidate handles from email local parts, display names, and separator/digit variants.
- **2-Stage Target-Lock Pivot (`--lock` / Android "Lock & Trace Target" / `POST /api/pivot`)**: Lock one specific `FOUND` profile as the anchor, extract its digital fingerprints (`display_name`, `bio_snippet`, `avatar_ahash`, outbound `links`, `emails`, `@mentioned_handles`), toggle fields in Android before pivoting, score all `FOUND` candidates (`0–100%`) with transparent match reasons (`+45`/`+20` avatar `aHash`, `+35` direct backlink, `+25` shared outbound link, `+40` shared email, `+25` bio overlap, `+15` display name), scan up to 3 bio `@handles`, and run optional Google Custom Search fingerprint dorks.
- **Evidence-Based Confidence Scoring (`HIGH` / `MEDIUM` / `LOW`)**: Computes scores from corroborating evidence — matching avatar perceptual hash (`aHash`), shared bio text, shared website, shared display name, `rel="me"`, Keybase verified proofs, and direct cross-links — storing `(what matched, source URL, timestamp)` and displaying **"Why this match?"** on each card. `UNVERIFIED` is shown only when there is zero corroborating evidence.
- **Enhanced Phone & Email Recon (Public Data Only)**:
  - **Phone**: E.164, international/national format, validity/possibility, region/geocoder, carrier, line type, timezones via `libphonenumber`, plus multi-format Google dork queries generated as **manual-review links** (no search-engine scraping).
  - **Email**: Gravatar public profile fields, MX mail-provider detection, public PGP keyserver lookup (`keys.openpgp.org` & `keyserver.ubuntu.com`), GitHub commit-email/user search, optional HIBP check (with user's key), and local-part username seed generation.
- **Entity Graph, Timeline & Provenance Reporting**: Builds a `Person → Accounts → Emails → Domains → Phone` tree, records a timestamped scan timeline, and includes **source URL, timestamp, confidence, evidence, scan scope, and disclaimer** in JSON, HTML, and Android PDF exports.
- **Domain, IP & Local Image EXIF/Photo AI**: Google DoH DNS, RDAP, `crt.sh` subdomains, `ipwho.is` ASN/geo, local EXIF + Nominatim reverse geocoding, and on-device ML Kit OCR/labeling on Android.

---

## What It Cannot Do

- **No Private Contact Discovery**: Cannot uncover private phone numbers or private email addresses from a username.
- **No Device / Hardware / IP Tracking**: Cannot determine what phone, OS, or device an account is running on.
- **No Instagram Scraping**: Never scrapes Instagram web pages; uses only the official Graph API Business Discovery when user credentials are provided, otherwise generates a profile link marked for Manual Review.
- **No Login-Wall, CAPTCHA, or Anti-Bot Bypass**: Cannot view private profiles, scrape behind login walls, bypass CAPTCHAs, rotate proxies/fingerprints to evade blocks, or scrape search engines.
- **No Breach Dumps or Account-Recovery Enumeration**: Does not scrape leaked credential databases or probe password-reset/recovery endpoints; only queries the official HIBP v3 API when the user provides their own API key.

---

## Engine Differences (`osint_tool.py` vs `backend_api.py` vs Android)

- **Candidate Confirmation**: CLI (`osint_tool.py`) prompts interactively after each depth (or uses `--yes-all`); Android (`MainActivity.kt`) provides interactive Candidate Cards + **"Pivot from Confirmed Targets"** button; `backend_api.py` accepts `"yes_all"` (default `true`) and `"max_depth"` for non-interactive API runs.
- **Image Inspection**: Android includes on-device ML Kit image labeling & OCR IP extraction in addition to EXIF; CLI inspects local EXIF + optional Nominatim reverse geocoding.
- **Exports**: CLI writes timestamped JSON + HTML files to `reports/`; Android shares JSON, HTML, and formatted multi-page PDF reports via `FileProvider`.

---

## Usage

### Python CLI
```powershell
pip install -r requirements.txt
python osint_tool.py -u octocat --permutations --yes-all --lock
python osint_tool.py -d example.com -e user@example.com
python osint_tool.py -p +14155552671 --image photo.jpg
```

### Run Unit Tests
```powershell
pytest -v
```

### Building the Android APK (GitHub Actions)
1. Push this repository to GitHub (`main` or `master` branch).
2. Open the **Actions** tab on GitHub and run/wait for **Build Android APK**.
3. Download `social-osint-apk` (`social-osint.apk`) from the workflow artifacts or GitHub Releases.
