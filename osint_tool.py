import argparse
import asyncio
import hashlib
import html
import json
import os
import random
import re
from collections import Counter
from datetime import datetime, timezone as dt_timezone
from urllib.parse import quote_plus, urlparse

import aiohttp
from bs4 import BeautifulSoup
import phonenumbers
from phonenumbers import carrier, geocoder, timezone as pn_timezone
from PIL import ExifTags, Image
from rich.console import Console
from rich.table import Table

console = Console()

# Optional API keys via environment variables
GOOGLE_API_KEY = os.getenv("GOOGLE_API_KEY", "")
GOOGLE_CX = os.getenv("GOOGLE_CX", "")
HIBP_API_KEY = os.getenv("HIBP_API_KEY", "")
GITHUB_TOKEN = os.getenv("GITHUB_TOKEN", "")
IG_ACCESS_TOKEN = os.getenv("IG_ACCESS_TOKEN", "")
IG_BUSINESS_ID = os.getenv("IG_BUSINESS_ID", "")
APIFY_API_TOKEN = os.getenv("APIFY_API_TOKEN", "")
SCRAPERAPI_KEY = os.getenv("SCRAPERAPI_KEY", "")
REDDIT_CLIENT_ID = os.getenv("REDDIT_CLIENT_ID", "")
REDDIT_CLIENT_SECRET = os.getenv("REDDIT_CLIENT_SECRET", "")

USER_AGENTS = [
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36",
    "Mozilla/5.0 (Macintosh; Intel Mac OS X 14_4_1) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.4.1 Safari/605.1.15",
    "Mozilla/5.0 (X11; Linux x86_64; rv:125.0) Gecko/20100101 Firefox/125.0",
]

BUILTIN_SITES = {
    "Instagram": {
        "url": "https://www.instagram.com/{}/",
        "category": "Social",
        "error_type": "status_code",
        "error_code": 404,
        "redirect_contains": "/accounts/login",
    },
    "Snapchat": {
        "url": "https://www.snapchat.com/add/{}",
        "category": "Social",
        "error_type": "status_code",
        "error_code": 404,
        "redirect_contains": None,
    },
    "Reddit": {
        "url": "https://www.reddit.com/user/{}",
        "category": "Social",
        "error_type": "text",
        "error_text": "Sorry, nobody on Reddit goes by that name.",
        "redirect_contains": "/login",
    },
    "X (Twitter)": {
        "url": "https://x.com/{}",
        "category": "Social",
        "error_type": "text",
        "error_text": "This account doesn't exist",
        "redirect_contains": "/i/flow/login",
    },
    "LinkedIn": {
        "url": "https://www.linkedin.com/in/{}",
        "category": "Social",
        "error_type": "status_code",
        "error_code": 404,
        "redirect_contains": "/authwall",
    },
    "Bluesky": {
        "url": "https://bsky.app/profile/{}.bsky.social",
        "category": "Social",
        "error_type": "status_code",
        "error_code": 404,
        "redirect_contains": None,
    },
    "Pinterest": {
        "url": "https://www.pinterest.com/{}/",
        "category": "Social",
        "error_type": "status_code",
        "error_code": 404,
        "redirect_contains": None,
    },
    "GitHub": {
        "url": "https://github.com/{}",
        "category": "Developer",
        "error_type": "status_code",
        "error_code": 404,
        "redirect_contains": None,
    },
    "GitLab": {
        "url": "https://gitlab.com/{}",
        "category": "Developer",
        "error_type": "status_code",
        "error_code": 404,
        "redirect_contains": "/users/sign_in",
    },
    "Dev.to": {
        "url": "https://dev.to/{}",
        "category": "Developer",
        "error_type": "status_code",
        "error_code": 404,
        "redirect_contains": None,
    },
    "Keybase": {
        "url": "https://keybase.io/{}",
        "category": "Developer",
        "error_type": "status_code",
        "error_code": 404,
        "redirect_contains": None,
    },
    "PyPI": {
        "url": "https://pypi.org/user/{}/",
        "category": "Developer",
        "error_type": "status_code",
        "error_code": 404,
        "redirect_contains": None,
    },
    "npm": {
        "url": "https://www.npmjs.com/~{}",
        "category": "Developer",
        "error_type": "status_code",
        "error_code": 404,
        "redirect_contains": None,
    },
    "DockerHub": {
        "url": "https://hub.docker.com/u/{}",
        "category": "Developer",
        "error_type": "status_code",
        "error_code": 404,
        "redirect_contains": None,
    },
    "CodePen": {
        "url": "https://codepen.io/{}",
        "category": "Developer",
        "error_type": "status_code",
        "error_code": 404,
        "redirect_contains": None,
    },
    "Kaggle": {
        "url": "https://www.kaggle.com/{}",
        "category": "Developer",
        "error_type": "status_code",
        "error_code": 404,
        "redirect_contains": None,
    },
    "HuggingFace": {
        "url": "https://huggingface.co/{}",
        "category": "Developer",
        "error_type": "status_code",
        "error_code": 404,
        "redirect_contains": None,
    },
    "HackerNews": {
        "url": "https://news.ycombinator.com/user?id={}",
        "category": "Developer",
        "error_type": "text",
        "error_text": "No such user.",
        "redirect_contains": None,
    },
    "Medium": {
        "url": "https://medium.com/@{}",
        "category": "Creator",
        "error_type": "status_code",
        "error_code": 404,
        "redirect_contains": None,
    },
    "Linktree": {
        "url": "https://linktr.ee/{}",
        "category": "Creator",
        "error_type": "status_code",
        "error_code": 404,
        "redirect_contains": None,
    },
    "Behance": {
        "url": "https://www.behance.net/{}",
        "category": "Creator",
        "error_type": "status_code",
        "error_code": 404,
        "redirect_contains": None,
    },
    "Dribbble": {
        "url": "https://dribbble.com/{}",
        "category": "Creator",
        "error_type": "status_code",
        "error_code": 404,
        "redirect_contains": None,
    },
    "SoundCloud": {
        "url": "https://soundcloud.com/{}",
        "category": "Creator",
        "error_type": "status_code",
        "error_code": 404,
        "redirect_contains": None,
    },
    "Patreon": {
        "url": "https://www.patreon.com/{}",
        "category": "Creator",
        "error_type": "status_code",
        "error_code": 404,
        "redirect_contains": None,
    },
    "Steam": {
        "url": "https://steamcommunity.com/id/{}",
        "category": "Gaming",
        "error_type": "text",
        "error_text": "The specified profile could not be found.",
        "redirect_contains": None,
    },
    "Twitch": {
        "url": "https://www.twitch.tv/{}",
        "category": "Gaming",
        "error_type": "status_code",
        "error_code": 404,
        "redirect_contains": None,
    },
}

EMAIL_RE = re.compile(r"[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}")
MENTION_RE = re.compile(r"(?<![a-zA-Z0-9._-])@([a-zA-Z0-9._-]{2,32})")
URL_RE = re.compile(r"https?://[^\s\"'<>)\]]+", re.IGNORECASE)
IPV4_RE = re.compile(r"\b(?:(?:25[0-5]|2[0-4]\d|1?\d?\d)\.){3}(?:25[0-5]|2[0-4]\d|1?\d?\d)\b")
IG_STATS_RE = re.compile(
    r"([\d.,]+[KMBkmb]?)\s+Followers?,\s*([\d.,]+[KMBkmb]?)\s+Following,\s*([\d.,]+[KMBkmb]?)\s+Posts?",
    re.IGNORECASE,
)
SOFT_404_PHRASES = (
    "isn't available",
    "is not available",
    "doesn't exist",
    "does not exist",
    "doesn’t exist",
    "not found",
    "page not found",
    "user not found",
    "profile not found",
    "profile could not be found",
    "nobody on reddit",
    "nobody on reddit goes by that name",
    "no such user",
    "this account doesn't exist",
    "this account doesn’t exist",
    "account suspended",
    "sorry, this page isn't available",
    "couldn't find this account",
)
LOGIN_WALL_MARKERS = (
    "/accounts/login",
    "/login",
    "/users/sign_in",
    "/challenge",
    "/checkpoint",
    "/authwall",
    "/uas/login",
    "/i/flow/login",
    "servicelogin",
)
LOGIN_WALL_TITLES = (
    "log in",
    "sign in",
    "join linkedin",
    "login • instagram",
    "sign up for twitter",
    "log in to x",
)


def load_sites(sites_path: str | None, category: str | None = None) -> dict:
    """Load site definitions from external JSON or built-in sites, optionally filtered by category."""
    sites = BUILTIN_SITES
    if sites_path and os.path.exists(sites_path):
        with open(sites_path, "r", encoding="utf-8") as f:
            data = json.load(f)
            if isinstance(data, dict) and data:
                sites = data

    if category:
        cat_low = category.strip().lower()
        filtered = {
            name: cfg
            for name, cfg in sites.items()
            if cfg.get("category", "").lower() == cat_low
        }
        return filtered or sites
    return sites


def generate_username_variants(username: str) -> list[str]:
    """Generate common public handle permutations for broader correlation."""
    base = username.strip()
    candidates = [base, f"{base}_", f"_{base}", f"{base}.dev", f"the{base}"]
    seen = set()
    variants = []
    for item in candidates:
        low = item.lower()
        if item and low not in seen:
            seen.add(low)
            variants.append(item)
    return variants


def _handle_matches_exact(handle: str, candidate: str) -> bool:
    """Return True if candidate contains the exact handle as a bounded token/segment (not a partial prefix)."""
    h = handle.strip().lower()
    c = (candidate or "").strip().lower()
    if not h or not c:
        return False
    pattern = rf"(?:^|[^a-z0-9._-]){re.escape(h)}(?:$|[^a-z0-9._-])"
    return bool(re.search(pattern, c))


def _contains_soft_404(text: str, extra_error_text: str = "") -> bool:
    low = (text or "").lower()
    if extra_error_text and extra_error_text.lower() in low:
        return True
    return any(phrase in low for phrase in SOFT_404_PHRASES)


def _extract_snapchat_next_data(soup: BeautifulSoup) -> dict:
    """Extract public profile, subscriber count, and story highlights from Snapchat __NEXT_DATA__."""
    script = soup.find("script", id="__NEXT_DATA__")
    if not script or not script.string:
        return {}
    try:
        data = json.loads(script.string)
        props = (data.get("props") or {}).get("pageProps") or {}
        user_profile = props.get("userProfile") or {}
        pub = user_profile.get("publicProfileInfo") or user_profile.get("userInfo") or {}
        if not isinstance(pub, dict) or not pub:
            return {}
        out: dict = {}
        if pub.get("username"):
            out["json_username"] = str(pub["username"])[:80]
        if pub.get("title"):
            out["display_name"] = str(pub["title"])[:120]
        if pub.get("bio"):
            out["bio"] = str(pub["bio"])[:280]
        if pub.get("subscriberCount"):
            out["public_followers"] = str(pub["subscriberCount"])
        if pub.get("badge") is not None:
            out["is_verified"] = bool(pub.get("badge"))
        if pub.get("websiteUrl"):
            out["external_website"] = str(pub["websiteUrl"])[:240]
        avatar = pub.get("squareHeroImageUrl") or pub.get("snapcodeImageUrl") or pub.get("bitmoji3d", {}).get("avatarId")
        if isinstance(avatar, str) and avatar.startswith("http"):
            out["avatar_url"] = avatar
        highlights = []
        for key in ("curatedHighlights", "spotlightHighlights"):
            arr = props.get(key) or []
            if isinstance(arr, list):
                for item in arr[:6]:
                    if isinstance(item, dict):
                        title = item.get("storyTitle", {}).get("value") if isinstance(item.get("storyTitle"), dict) else item.get("title")
                        thumb = item.get("thumbnailUrl", {}).get("value") if isinstance(item.get("thumbnailUrl"), dict) else item.get("thumbnailUrl")
                        highlights.append({
                            "title": title or key.replace("Highlights", " Highlight"),
                            "media_url": thumb or "",
                            "kind": "Story Highlight",
                        })
        if highlights:
            out["highlights"] = highlights
        return out
    except Exception:
        return {}


def extract_metadata(raw_html: str, platform: str = "") -> dict:
    """Extract structured OpenGraph, Twitter Card, JSON-LD, canonical URL, and platform JSON metadata."""
    soup = BeautifulSoup(raw_html, "html.parser")
    meta: dict = {}

    for prop in ("og:title", "og:url", "og:description", "og:site_name", "og:image", "twitter:title", "twitter:description", "twitter:image"):
        tag = soup.find("meta", attrs={"property": prop}) or soup.find("meta", attrs={"name": prop})
        if tag and tag.get("content"):
            meta[prop] = tag["content"].strip()[:320]

    if meta.get("og:image") or meta.get("twitter:image"):
        meta["avatar_url"] = meta.get("og:image") or meta.get("twitter:image")

    canonical_tag = soup.find("link", attrs={"rel": lambda v: v and "canonical" in v})
    if canonical_tag and canonical_tag.get("href"):
        meta["canonical_url"] = canonical_tag["href"].strip()[:320]

    desc_tag = soup.find("meta", attrs={"name": "description"})
    if desc_tag and desc_tag.get("content") and "og:description" not in meta:
        meta["description"] = desc_tag["content"].strip()[:320]

    if soup.title and soup.title.string:
        meta["page_title"] = soup.title.string.strip()[:160]

    if meta.get("og:title") or meta.get("twitter:title"):
        raw_title = meta.get("og:title") or meta.get("twitter:title") or ""
        meta["display_name"] = raw_title.split("(")[0].split("|")[0].strip()[:120]
    if meta.get("og:description") or meta.get("description") or meta.get("twitter:description"):
        meta["bio"] = (meta.get("og:description") or meta.get("description") or meta.get("twitter:description"))[:280]

    for script in soup.find_all("script", attrs={"type": "application/ld+json"}):
        raw_json = (script.string or "").strip()
        if not raw_json:
            continue
        try:
            ld = json.loads(raw_json)
            if isinstance(ld, list) and ld:
                ld = ld[0]
            if isinstance(ld, dict):
                entity = ld.get("mainEntity") if isinstance(ld.get("mainEntity"), dict) else ld
                if entity.get("name") and "ld_name" not in meta:
                    meta["ld_name"] = str(entity["name"])[:160]
                if entity.get("alternateName") and "ld_alternateName" not in meta:
                    meta["ld_alternateName"] = str(entity["alternateName"])[:120]
                if entity.get("identifier") and "ld_identifier" not in meta:
                    meta["ld_identifier"] = str(entity["identifier"])[:120]
                if entity.get("url") and "ld_url" not in meta:
                    meta["ld_url"] = str(entity["url"])[:240]
                if entity.get("description") and "ld_description" not in meta:
                    meta["ld_description"] = str(entity["description"])[:240]
                same_as = entity.get("sameAs")
                if isinstance(same_as, list) and same_as:
                    meta["ld_sameAs"] = ", ".join(str(x) for x in same_as[:6])
        except Exception:
            pass

    if platform.lower() == "snapchat" or "__NEXT_DATA__" in raw_html:
        snap_data = _extract_snapchat_next_data(soup)
        for k, v in snap_data.items():
            if v not in (None, "", []):
                meta[k] = v

    desc_text = meta.get("og:description") or meta.get("description") or ""
    ig_match = IG_STATS_RE.search(desc_text)
    if ig_match:
        meta["public_followers"] = ig_match.group(1)
        meta["public_following"] = ig_match.group(2)
        meta["public_posts"] = ig_match.group(3)

    rel_me_links = []
    for link in soup.find_all("a", rel=lambda v: v and "me" in v):
        href = link.get("href", "").strip()
        if href.startswith(("http://", "https://")) and href not in rel_me_links:
            rel_me_links.append(href)
    if rel_me_links:
        meta["public_links"] = ", ".join(rel_me_links[:6])

    public_emails = []
    for link in soup.find_all("a", href=lambda h: h and h.startswith("mailto:")):
        addr = link["href"][7:].split("?")[0].strip()
        if EMAIL_RE.fullmatch(addr) and addr not in public_emails:
            public_emails.append(addr)
    if public_emails:
        meta["public_mailto"] = ", ".join(public_emails[:3])

    return meta


async def fetch_with_retry(
    session: aiohttp.ClientSession,
    url: str,
    timeout: int,
    proxy: str | None = None,
    retries: int = 2,
    use_scraperapi: bool = False,
):
    """Fetch a public URL with randomized user-agent, jitter, optional proxy/ScraperAPI, and Retry-After backoff."""
    last_exc = None
    client_timeout = aiohttp.ClientTimeout(total=max(timeout, 25) if use_scraperapi else timeout)
    target = (
        f"https://api.scraperapi.com/?api_key={quote_plus(SCRAPERAPI_KEY)}&url={quote_plus(url)}"
        if (use_scraperapi and SCRAPERAPI_KEY)
        else url
    )

    for attempt in range(retries + 1):
        headers = {
            "User-Agent": random.choice(USER_AGENTS),
            "Accept": "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
            "Accept-Language": "en-US,en;q=0.9",
        }
        try:
            await asyncio.sleep(random.uniform(0.15, 0.45))
            async with session.get(
                target,
                headers=headers,
                timeout=client_timeout,
                proxy=proxy,
                allow_redirects=True,
            ) as resp:
                status = resp.status
                final_url = url if (use_scraperapi and SCRAPERAPI_KEY) else str(resp.url)
                if status in (429, 503) and attempt < retries:
                    retry_after = resp.headers.get("Retry-After", "")
                    delay = min(int(retry_after), 10) if retry_after.isdigit() else 1.5 * (attempt + 1)
                    await asyncio.sleep(delay)
                    continue
                body = await resp.text(errors="ignore")
                return status, final_url, body
        except Exception as exc:
            last_exc = exc
            if attempt < retries:
                await asyncio.sleep(0.8 * (attempt + 1))
            else:
                raise last_exc


async def compute_avatar_ahash(
    session: aiohttp.ClientSession,
    avatar_url: str,
    timeout: int,
    proxy: str | None = None,
) -> str | None:
    """Compute an 8x8 average perceptual hash (aHash) for a public avatar image."""
    if not avatar_url or not avatar_url.startswith(("http://", "https://")):
        return None
    try:
        from io import BytesIO
        async with session.get(
            avatar_url,
            timeout=aiohttp.ClientTimeout(total=min(timeout, 8)),
            proxy=proxy,
        ) as resp:
            if resp.status != 200:
                return None
            raw = await resp.read()
        with Image.open(BytesIO(raw)) as img:
            gray = img.convert("L").resize((8, 8), Image.Resampling.LANCZOS)
            pixels = list(gray.getdata())
            avg = sum(pixels) / len(pixels)
            bits = "".join("1" if p >= avg else "0" for p in pixels)
            return f"{int(bits, 2):016x}"
    except Exception:
        return None


def hamming_distance_hex(h1: str, h2: str) -> int:
    try:
        return (int(h1, 16) ^ int(h2, 16)).bit_count()
    except Exception:
        return 64


async def check_username_site(
    session: aiohttp.ClientSession,
    semaphore: asyncio.Semaphore,
    platform: str,
    config: dict,
    username: str,
    timeout: int,
    extract_meta: bool,
    proxy: str | None,
) -> dict:
    """Validate public profile existence using strict per-platform signature checks, soft-404 filtering, and login-wall detection."""
    target_url = config["url"].format(quote_plus(username))
    category = config.get("category", "General")
    error_type = config.get("error_type", "status_code")
    error_code = config.get("error_code", 404)
    error_text = config.get("error_text", "")
    redirect_guard = config.get("redirect_contains")

    async with semaphore:
        try:
            status, final_url, body = await fetch_with_retry(
                session, target_url, timeout=timeout, proxy=proxy
            )
            final_low = final_url.lower()

            if SCRAPERAPI_KEY and (
                status in (401, 403, 429, 999)
                or (redirect_guard and redirect_guard in final_url)
                or any(m in final_low for m in LOGIN_WALL_MARKERS)
            ):
                status, final_url, body = await fetch_with_retry(
                    session, target_url, timeout=timeout, proxy=proxy, use_scraperapi=True
                )
                final_low = final_url.lower()

            if (redirect_guard and redirect_guard in final_url) or any(m in final_low for m in LOGIN_WALL_MARKERS):
                return {
                    "username": username,
                    "platform": platform,
                    "category": category,
                    "url": target_url,
                    "final_url": final_url,
                    "status": "UNVERIFIED",
                    "confidence": "LOW",
                    "reason": "Login or challenge redirect",
                    "http_status": status,
                    "metadata": {},
                }

            if status in (401, 403, 429, 999):
                return {
                    "username": username,
                    "platform": platform,
                    "category": category,
                    "url": target_url,
                    "final_url": final_url,
                    "status": "UNVERIFIED",
                    "confidence": "LOW",
                    "reason": f"HTTP {status} rate-limit or auth gate",
                    "http_status": status,
                    "metadata": {},
                }

            metadata = extract_metadata(body, platform=platform)
            page_title_low = metadata.get("page_title", "").lower()
            og_title_low = metadata.get("og:title", "").lower()
            if any(t in page_title_low for t in LOGIN_WALL_TITLES) or any(t in og_title_low for t in LOGIN_WALL_TITLES):
                return {
                    "username": username,
                    "platform": platform,
                    "category": category,
                    "url": target_url,
                    "final_url": final_url,
                    "status": "UNVERIFIED",
                    "confidence": "LOW",
                    "reason": "Login-wall title detected",
                    "http_status": status,
                    "metadata": {},
                }

            soft_404 = (
                status != 200
                or status == error_code
                or _contains_soft_404(body, error_text if error_type == "text" else "")
                or _contains_soft_404(metadata.get("og:title", ""))
                or _contains_soft_404(metadata.get("page_title", ""))
            )
            if soft_404:
                return {
                    "username": username,
                    "platform": platform,
                    "category": category,
                    "url": target_url,
                    "final_url": final_url,
                    "status": "NOT_FOUND",
                    "confidence": "LOW",
                    "reason": f"HTTP {status} or soft-404 signature",
                    "http_status": status,
                    "metadata": {},
                }

            strict_candidates = [
                metadata.get("og:title", ""),
                metadata.get("og:url", ""),
                metadata.get("canonical_url", ""),
                metadata.get("json_username", ""),
                metadata.get("ld_identifier", ""),
                metadata.get("ld_alternateName", ""),
                metadata.get("ld_url", ""),
            ]
            secondary_candidates = [
                metadata.get("twitter:title", ""),
                metadata.get("page_title", ""),
                metadata.get("ld_name", ""),
            ]

            signature_match = any(_handle_matches_exact(username, c) for c in strict_candidates)
            secondary_match = any(_handle_matches_exact(username, c) for c in secondary_candidates)

            if signature_match:
                confidence = "HIGH"
                res_status = "FOUND"
            elif secondary_match:
                confidence = "MEDIUM"
                res_status = "FOUND"
            else:
                return {
                    "username": username,
                    "platform": platform,
                    "category": category,
                    "url": target_url,
                    "final_url": final_url,
                    "status": "NOT_FOUND",
                    "confidence": "LOW",
                    "reason": "Exact target handle absent from og:title, og:url, canonical URL, and profile JSON",
                    "http_status": status,
                    "metadata": {},
                }

            if not extract_meta:
                metadata = {}
            elif metadata.get("avatar_url"):
                ahash = await compute_avatar_ahash(session, metadata["avatar_url"], timeout, proxy)
                if ahash:
                    metadata["avatar_ahash"] = ahash

            return {
                "username": username,
                "platform": platform,
                "category": category,
                "url": target_url,
                "final_url": final_url,
                "status": res_status,
                "confidence": confidence,
                "http_status": status,
                "metadata": metadata,
            }
        except Exception as exc:
            return {
                "username": username,
                "platform": platform,
                "category": category,
                "url": target_url,
                "final_url": target_url,
                "status": f"ERROR ({type(exc).__name__})",
                "confidence": "LOW",
                "http_status": None,
                "metadata": {},
            }


async def run_username_recon(
    usernames: list[str],
    sites: dict,
    concurrency: int,
    timeout: int,
    extract_meta: bool,
    proxy: str | None = None,
) -> list:
    """Run concurrent username checks across all configured sites and username variants."""
    semaphore = asyncio.Semaphore(concurrency)
    connector = aiohttp.TCPConnector(limit=concurrency * 2)
    async with aiohttp.ClientSession(connector=connector) as session:
        tasks = [
            check_username_site(
                session=session,
                semaphore=semaphore,
                platform=platform,
                config=cfg,
                username=handle,
                timeout=timeout,
                extract_meta=extract_meta,
                proxy=proxy,
            )
            for handle in usernames
            for platform, cfg in sites.items()
        ]
        return await asyncio.gather(*tasks)


async def _get_reddit_oauth_headers(
    session: aiohttp.ClientSession,
    timeout: int,
    proxy: str | None = None,
) -> dict:
    """Optionally obtain an application-only Reddit OAuth bearer token when REDDIT_CLIENT_ID/SECRET are set."""
    base_headers = {"User-Agent": "SocialOsintTool-PublicRecon/2.1"}
    if not REDDIT_CLIENT_ID or not REDDIT_CLIENT_SECRET:
        return base_headers
    try:
        auth = aiohttp.BasicAuth(REDDIT_CLIENT_ID, REDDIT_CLIENT_SECRET)
        async with session.post(
            "https://www.reddit.com/api/v1/access_token",
            data={"grant_type": "client_credentials"},
            auth=auth,
            headers=base_headers,
            timeout=aiohttp.ClientTimeout(total=timeout),
            proxy=proxy,
        ) as resp:
            if resp.status == 200:
                token = (await resp.json()).get("access_token")
                if token:
                    return {**base_headers, "Authorization": f"Bearer {token}"}
    except Exception:
        pass
    return base_headers


async def _run_apify_actor_sync(
    session: aiohttp.ClientSession,
    actor_id: str,
    input_payload: dict,
    timeout: int,
    proxy: str | None = None,
) -> list[dict]:
    """Run an Apify public-data actor synchronously and return dataset items when APIFY_API_TOKEN is set."""
    if not APIFY_API_TOKEN:
        return []
    url = (
        f"https://api.apify.com/v2/acts/{actor_id}/run-sync-get-dataset-items"
        f"?token={quote_plus(APIFY_API_TOKEN)}"
    )
    try:
        async with session.post(
            url,
            json=input_payload,
            timeout=aiohttp.ClientTimeout(total=max(timeout, 35)),
            proxy=proxy,
        ) as resp:
            if resp.status in (200, 201):
                data = await resp.json()
                return data if isinstance(data, list) else []
    except Exception:
        pass
    return []


async def fetch_public_enrichments(
    username: str,
    timeout: int,
    proxy: str | None = None,
) -> dict:
    """Query official public JSON/REST APIs (GitHub, Keybase, Reddit, Bluesky, Dev.to, IG Graph, YouTube, optional Apify)."""
    client_timeout = aiohttp.ClientTimeout(total=timeout)
    clean_user = username.strip()
    encoded = quote_plus(clean_user)
    headers = {"User-Agent": "SocialOsintTool-PublicRecon/2.1"}
    enrichments: dict = {}

    async with aiohttp.ClientSession() as session:
        # 1. GitHub REST API (profile + recent/starred repos)
        gh_headers = {**headers, "Accept": "application/vnd.github+json"}
        if GITHUB_TOKEN:
            gh_headers["Authorization"] = f"Bearer {GITHUB_TOKEN}"
        try:
            async with session.get(
                f"https://api.github.com/users/{encoded}",
                headers=gh_headers,
                timeout=client_timeout,
                proxy=proxy,
            ) as resp:
                if resp.status == 200:
                    d = await resp.json()
                    gh_data = {
                        k: d.get(k)
                        for k in (
                            "login", "name", "bio", "company", "location",
                            "blog", "twitter_username", "email", "avatar_url",
                            "public_repos", "followers", "following", "created_at", "html_url",
                        )
                        if d.get(k) not in (None, "")
                    }
                    async with session.get(
                        f"https://api.github.com/users/{encoded}/repos?sort=updated&per_page=8",
                        headers=gh_headers,
                        timeout=client_timeout,
                        proxy=proxy,
                    ) as r_resp:
                        if r_resp.status == 200:
                            repos = await r_resp.json()
                            gh_data["recent_posts"] = [
                                {
                                    "title": r.get("name", ""),
                                    "caption": (r.get("description") or "").strip(),
                                    "timestamp": (r.get("updated_at") or "")[:10],
                                    "likes": r.get("stargazers_count", 0),
                                    "comments": r.get("open_issues_count", 0),
                                    "shares": r.get("forks_count", 0),
                                    "url": r.get("html_url", ""),
                                    "language": r.get("language") or "",
                                }
                                for r in repos[:6]
                            ]
                    enrichments["github"] = gh_data
        except Exception:
            pass

        # 2. Keybase (verified public proofs)
        try:
            async with session.get(
                f"https://keybase.io/_/api/1.0/user/lookup.json?usernames={encoded}",
                headers=headers,
                timeout=client_timeout,
                proxy=proxy,
            ) as resp:
                if resp.status == 200:
                    d = await resp.json()
                    them = (d.get("them") or [None])[0]
                    if them:
                        proofs = [
                            f"{p.get('proof_type')}: {p.get('nametag')} ({p.get('service_url')})"
                            for p in them.get("proofs_summary", {}).get("all", [])
                        ]
                        profile = them.get("profile", {})
                        enrichments["keybase"] = {
                            "username": them.get("basics", {}).get("username"),
                            "full_name": profile.get("full_name"),
                            "bio": profile.get("bio"),
                            "location": profile.get("location"),
                            "verified_proofs": proofs[:10],
                        }
        except Exception:
            pass

        # 3. Reddit public JSON / OAuth (about.json + submitted.json)
        try:
            rd_headers = await _get_reddit_oauth_headers(session, timeout, proxy)
            rd_base = "https://oauth.reddit.com" if "Authorization" in rd_headers else "https://www.reddit.com"
            async with session.get(
                f"{rd_base}/user/{encoded}/about.json",
                headers=rd_headers,
                timeout=client_timeout,
                proxy=proxy,
            ) as resp:
                if resp.status == 200:
                    d = (await resp.json()).get("data", {})
                    if d.get("name"):
                        created = d.get("created_utc")
                        sub = d.get("subreddit") or {}
                        rd_data: dict = {
                            "name": d.get("name"),
                            "title": sub.get("title") or d.get("name"),
                            "total_karma": d.get("total_karma"),
                            "link_karma": d.get("link_karma"),
                            "comment_karma": d.get("comment_karma"),
                            "followers": sub.get("subscribers"),
                            "verified": bool(d.get("verified")),
                            "avatar_url": (d.get("snoovatar_img") or d.get("icon_img") or "").split("?")[0] or None,
                            "created_utc": datetime.fromtimestamp(created, dt_timezone.utc).strftime("%Y-%m-%d") if created else None,
                            "public_description": sub.get("public_description") or None,
                        }
                        async with session.get(
                            f"{rd_base}/user/{encoded}/submitted.json?limit=8",
                            headers=rd_headers,
                            timeout=client_timeout,
                            proxy=proxy,
                        ) as p_resp:
                            if p_resp.status == 200:
                                children = ((await p_resp.json()).get("data") or {}).get("children") or []
                                posts = []
                                for ch in children[:6]:
                                    pd = ch.get("data") or {}
                                    thumb = pd.get("thumbnail") or ""
                                    if not thumb.startswith("http"):
                                        thumb = ""
                                    ts = pd.get("created_utc")
                                    posts.append({
                                        "title": pd.get("title", ""),
                                        "caption": (pd.get("selftext") or f"r/{pd.get('subreddit', '')}")[:240],
                                        "timestamp": datetime.fromtimestamp(ts, dt_timezone.utc).strftime("%Y-%m-%d") if ts else "",
                                        "likes": pd.get("score", 0),
                                        "comments": pd.get("num_comments", 0),
                                        "media_url": thumb,
                                        "url": f"https://www.reddit.com{pd.get('permalink', '')}",
                                        "is_pinned": bool(pd.get("stickied")),
                                    })
                                rd_data["recent_posts"] = posts
                        enrichments["reddit"] = rd_data
        except Exception:
            pass

        # 4. Bluesky public actor API + feed
        actor = clean_user if "." in clean_user else f"{clean_user}.bsky.social"
        try:
            async with session.get(
                f"https://public.api.bsky.app/xrpc/app.bsky.actor.getProfile?actor={quote_plus(actor)}",
                headers=headers,
                timeout=client_timeout,
                proxy=proxy,
            ) as resp:
                if resp.status == 200:
                    d = await resp.json()
                    bsky_data: dict = {
                        "handle": d.get("handle"),
                        "displayName": d.get("displayName"),
                        "description": d.get("description"),
                        "avatar_url": d.get("avatar"),
                        "followersCount": d.get("followersCount"),
                        "followsCount": d.get("followsCount"),
                        "postsCount": d.get("postsCount"),
                    }
                    async with session.get(
                        f"https://public.api.bsky.app/xrpc/app.bsky.feed.getAuthorFeed?actor={quote_plus(actor)}&limit=6",
                        headers=headers,
                        timeout=client_timeout,
                        proxy=proxy,
                    ) as f_resp:
                        if f_resp.status == 200:
                            feed = (await f_resp.json()).get("feed") or []
                            posts = []
                            for item in feed[:6]:
                                post = item.get("post") or {}
                                rec = post.get("record") or {}
                                embed_imgs = (post.get("embed") or {}).get("images") or []
                                thumb = embed_imgs[0].get("thumb", "") if embed_imgs else ""
                                posts.append({
                                    "title": "",
                                    "caption": (rec.get("text") or "")[:280],
                                    "timestamp": (rec.get("createdAt") or "")[:10],
                                    "likes": post.get("likeCount", 0),
                                    "comments": post.get("replyCount", 0),
                                    "shares": post.get("repostCount", 0),
                                    "media_url": thumb,
                                })
                            bsky_data["recent_posts"] = posts
                    enrichments["bluesky"] = bsky_data
        except Exception:
            pass

        # 5. Dev.to public user API + articles
        try:
            async with session.get(
                f"https://dev.to/api/users/by_username?url={encoded}",
                headers=headers,
                timeout=client_timeout,
                proxy=proxy,
            ) as resp:
                if resp.status == 200:
                    d = await resp.json()
                    if d.get("username"):
                        dev_data: dict = {
                            "username": d.get("username"),
                            "name": d.get("name"),
                            "summary": d.get("summary"),
                            "location": d.get("location"),
                            "website_url": d.get("website_url"),
                            "avatar_url": d.get("profile_image"),
                            "joined_at": d.get("joined_at"),
                        }
                        async with session.get(
                            f"https://dev.to/api/articles?username={encoded}&per_page=6",
                            headers=headers,
                            timeout=client_timeout,
                            proxy=proxy,
                        ) as a_resp:
                            if a_resp.status == 200:
                                arts = await a_resp.json()
                                dev_data["recent_posts"] = [
                                    {
                                        "title": a.get("title", ""),
                                        "caption": (a.get("description") or "")[:200],
                                        "timestamp": (a.get("published_at") or "")[:10],
                                        "likes": a.get("positive_reactions_count", 0),
                                        "comments": a.get("comments_count", 0),
                                        "media_url": a.get("cover_image") or "",
                                        "url": a.get("url") or "",
                                    }
                                    for a in arts[:6]
                                ]
                        enrichments["devto"] = dev_data
        except Exception:
            pass

        # 6. YouTube Data API v3 (uses GOOGLE_API_KEY if configured)
        if GOOGLE_API_KEY:
            try:
                yt_url = (
                    "https://www.googleapis.com/youtube/v3/channels"
                    f"?part=snippet,statistics&forHandle=@{encoded}&key={quote_plus(GOOGLE_API_KEY)}"
                )
                async with session.get(yt_url, headers=headers, timeout=client_timeout, proxy=proxy) as resp:
                    if resp.status == 200:
                        items = (await resp.json()).get("items") or []
                        if items:
                            snip = items[0].get("snippet", {})
                            stats = items[0].get("statistics", {})
                            enrichments["youtube"] = {
                                "title": snip.get("title"),
                                "customUrl": snip.get("customUrl"),
                                "description": snip.get("description"),
                                "avatar_url": ((snip.get("thumbnails") or {}).get("high") or {}).get("url"),
                                "subscribers": stats.get("subscriberCount"),
                                "videos": stats.get("videoCount"),
                                "views": stats.get("viewCount"),
                            }
            except Exception:
                pass

        # 7. Official Instagram Graph API (Business Discovery for public Business/Creator accounts)
        if IG_ACCESS_TOKEN and IG_BUSINESS_ID:
            try:
                fields = (
                    f"business_discovery.username({clean_user})"
                    "{username,name,biography,profile_picture_url,followers_count,follows_count,media_count,website,"
                    "media.limit(6){caption,media_type,media_url,thumbnail_url,timestamp,like_count,comments_count,permalink}}"
                )
                ig_url = (
                    f"https://graph.facebook.com/v19.0/{quote_plus(IG_BUSINESS_ID)}"
                    f"?fields={quote_plus(fields)}&access_token={quote_plus(IG_ACCESS_TOKEN)}"
                )
                async with session.get(ig_url, headers=headers, timeout=client_timeout, proxy=proxy) as resp:
                    if resp.status == 200:
                        bd = (await resp.json()).get("business_discovery") or {}
                        if bd.get("username"):
                            media_items = (bd.get("media") or {}).get("data") or []
                            enrichments["instagram_business_discovery"] = {
                                "username": bd.get("username"),
                                "name": bd.get("name"),
                                "biography": bd.get("biography"),
                                "avatar_url": bd.get("profile_picture_url"),
                                "followers_count": bd.get("followers_count"),
                                "follows_count": bd.get("follows_count"),
                                "media_count": bd.get("media_count"),
                                "website": bd.get("website"),
                                "recent_posts": [
                                    {
                                        "title": m.get("media_type", "POST"),
                                        "caption": (m.get("caption") or "")[:240],
                                        "timestamp": (m.get("timestamp") or "")[:10],
                                        "likes": m.get("like_count", 0),
                                        "comments": m.get("comments_count", 0),
                                        "media_url": m.get("thumbnail_url") or m.get("media_url") or "",
                                        "url": m.get("permalink") or "",
                                    }
                                    for m in media_items[:6]
                                ],
                            }
            except Exception:
                pass

        # 8. Optional Apify public-data connectors (when APIFY_API_TOKEN is configured)
        if APIFY_API_TOKEN:
            if "instagram_business_discovery" not in enrichments:
                ig_items = await _run_apify_actor_sync(
                    session,
                    "apify~instagram-profile-scraper",
                    {"usernames": [clean_user]},
                    timeout,
                    proxy,
                )
                if ig_items:
                    ig = ig_items[0]
                    enrichments["instagram_apify"] = {
                        "username": ig.get("username"),
                        "fullName": ig.get("fullName"),
                        "biography": ig.get("biography"),
                        "verified": bool(ig.get("verified")),
                        "avatar_url": ig.get("profilePicUrlHD") or ig.get("profilePicUrl"),
                        "followersCount": ig.get("followersCount"),
                        "followsCount": ig.get("followsCount"),
                        "postsCount": ig.get("postsCount"),
                        "externalUrl": ig.get("externalUrl"),
                        "recent_posts": [
                            {
                                "title": p.get("type", "Post"),
                                "caption": (p.get("caption") or "")[:240],
                                "timestamp": str(p.get("timestamp") or "")[:10],
                                "likes": p.get("likesCount", 0),
                                "comments": p.get("commentsCount", 0),
                                "media_url": p.get("displayUrl") or "",
                                "url": p.get("url") or "",
                            }
                            for p in (ig.get("latestPosts") or [])[:6]
                        ],
                    }

            x_items = await _run_apify_actor_sync(
                session,
                "apidojo~twitter-user-scraper",
                {"twitterHandles": [clean_user], "maxItems": 6},
                timeout,
                proxy,
            )
            if x_items:
                xu = x_items[0]
                enrichments["x_apify"] = {
                    "username": xu.get("userName") or clean_user,
                    "name": xu.get("name"),
                    "description": xu.get("description"),
                    "verified": bool(xu.get("isBlueVerified") or xu.get("isVerified")),
                    "avatar_url": xu.get("profilePicture"),
                    "followers": xu.get("followers"),
                    "following": xu.get("following"),
                    "statusesCount": xu.get("statusesCount"),
                    "url": xu.get("url"),
                }

    return enrichments


async def doh_lookup(session: aiohttp.ClientSession, domain: str, rtype: str, timeout: int, proxy: str | None) -> list[str]:
    """Query Google DNS-over-HTTPS for public DNS records."""
    url = f"https://dns.google/resolve?name={quote_plus(domain)}&type={rtype}"
    try:
        async with session.get(url, timeout=aiohttp.ClientTimeout(total=timeout), proxy=proxy) as resp:
            if resp.status != 200:
                return []
            payload = await resp.json()
            return [ans.get("data", "").strip() for ans in payload.get("Answer", []) if ans.get("data")]
    except Exception:
        return []


async def run_domain_recon(domain: str, timeout: int, proxy: str | None = None) -> dict:
    """Perform public DNS, RDAP registration, and crt.sh subdomain recon for a domain."""
    clean_domain = domain.strip().lower().removeprefix("https://").removeprefix("http://").split("/")[0]
    result: dict = {"domain": clean_domain, "dns": {}, "rdap": {}, "subdomains": []}
    client_timeout = aiohttp.ClientTimeout(total=timeout)

    async with aiohttp.ClientSession() as session:
        a_recs, mx_recs, txt_recs = await asyncio.gather(
            doh_lookup(session, clean_domain, "A", timeout, proxy),
            doh_lookup(session, clean_domain, "MX", timeout, proxy),
            doh_lookup(session, clean_domain, "TXT", timeout, proxy),
        )
        result["dns"] = {"A": a_recs, "MX": mx_recs, "TXT": txt_recs}

        # RDAP lookup
        try:
            async with session.get(
                f"https://rdap.org/domain/{quote_plus(clean_domain)}",
                timeout=client_timeout,
                proxy=proxy,
            ) as resp:
                if resp.status == 200:
                    rdap = await resp.json()
                    events = {ev.get("eventAction"): ev.get("eventDate") for ev in rdap.get("events", [])}
                    nameservers = [ns.get("ldhName") for ns in rdap.get("nameservers", []) if ns.get("ldhName")]
                    result["rdap"] = {
                        "handle": rdap.get("handle"),
                        "status": rdap.get("status", []),
                        "registered": events.get("registration"),
                        "expires": events.get("expiration"),
                        "nameservers": nameservers[:6],
                    }
        except Exception:
            pass

        # crt.sh public Certificate Transparency logs
        try:
            async with session.get(
                f"https://crt.sh/?q=%.{quote_plus(clean_domain)}&output=json",
                timeout=aiohttp.ClientTimeout(total=max(timeout, 15)),
                proxy=proxy,
            ) as resp:
                if resp.status == 200:
                    entries = await resp.json(content_type=None)
                    subs = set()
                    for entry in entries:
                        for name in str(entry.get("name_value", "")).splitlines():
                            n = name.strip().lower().lstrip("*.")
                            if n.endswith(clean_domain) and n != clean_domain:
                                subs.add(n)
                    result["subdomains"] = sorted(subs)[:25]
        except Exception:
            pass

    return result


def detect_mail_provider(mx_records: list[str]) -> str:
    """Identify common mail hosting providers from public MX records."""
    joined = " ".join(mx_records).lower()
    if not joined:
        return "None / Unknown"
    if "google" in joined or "gmail" in joined:
        return "Google Workspace / Gmail"
    if "outlook" in joined or "protection.outlook.com" in joined:
        return "Microsoft 365 / Outlook"
    if "protonmail" in joined or "proton.ch" in joined:
        return "Proton Mail"
    if "zoho" in joined:
        return "Zoho Mail"
    if "icloud" in joined or "me.com" in joined:
        return "Apple iCloud Mail"
    if "yahoodns" in joined:
        return "Yahoo Mail"
    return mx_records[0]


async def run_email_recon(
    email: str,
    timeout: int,
    hibp_key: str = "",
    proxy: str | None = None,
) -> dict:
    """Perform public Gravatar, MX mail-provider, and optional HIBP recon for an email address."""
    clean = email.strip().lower()
    if not EMAIL_RE.fullmatch(clean):
        return {"error": "Invalid email format."}

    domain = clean.split("@", 1)[1]
    sha256_hash = hashlib.sha256(clean.encode("utf-8")).hexdigest()
    md5_hash = hashlib.md5(clean.encode("utf-8")).hexdigest()
    client_timeout = aiohttp.ClientTimeout(total=timeout)

    result: dict = {
        "email": clean,
        "domain": domain,
        "gravatar_avatar_url": f"https://www.gravatar.com/avatar/{md5_hash}?d=404",
        "gravatar_profile": None,
        "mx_records": [],
        "mail_provider": "Unknown",
        "hibp_breaches": None,
    }

    async with aiohttp.ClientSession() as session:
        # Gravatar public JSON
        try:
            async with session.get(
                f"https://en.gravatar.com/{sha256_hash}.json",
                timeout=client_timeout,
                proxy=proxy,
            ) as resp:
                if resp.status == 200:
                    data = await resp.json()
                    entry = (data.get("entry") or [None])[0]
                    if entry:
                        accounts = [
                            f"{acc.get('shortname')}: {acc.get('url')}"
                            for acc in entry.get("accounts", [])
                        ]
                        result["gravatar_profile"] = {
                            "displayName": entry.get("displayName"),
                            "preferredUsername": entry.get("preferredUsername"),
                            "currentLocation": entry.get("currentLocation"),
                            "aboutMe": entry.get("aboutMe"),
                            "profileUrl": entry.get("profileUrl"),
                            "accounts": accounts[:8],
                        }
        except Exception:
            pass

        # Domain MX lookup
        mx = await doh_lookup(session, domain, "MX", timeout, proxy)
        result["mx_records"] = mx
        result["mail_provider"] = detect_mail_provider(mx)

        # Optional HIBP check (only if user supplies an API key)
        key = hibp_key or HIBP_API_KEY
        if key:
            try:
                async with session.get(
                    f"https://haveibeenpwned.com/api/v3/breachedaccount/{quote_plus(clean)}?truncateResponse=true",
                    headers={"hibp-api-key": key, "user-agent": "SocialOsintTool-PublicRecon"},
                    timeout=client_timeout,
                    proxy=proxy,
                ) as resp:
                    if resp.status == 200:
                        breaches = await resp.json()
                        result["hibp_breaches"] = [b.get("Name") for b in breaches]
                    elif resp.status == 404:
                        result["hibp_breaches"] = []
            except Exception:
                pass

    return result


def _dms_to_decimal(dms, ref: str) -> float | None:
    try:
        deg = float(dms[0])
        minutes = float(dms[1])
        sec = float(dms[2])
        val = deg + (minutes / 60.0) + (sec / 3600.0)
        if ref in ("S", "W"):
            val = -val
        return round(val, 6)
    except Exception:
        return None


async def run_ip_recon(ip: str, timeout: int, proxy: str | None = None) -> dict:
    """Query public IP geolocation and ASN metadata via ipwho.is."""
    clean = ip.strip()
    if not IPV4_RE.fullmatch(clean):
        return {"error": f"Invalid IPv4 address: {ip}"}
    url = f"https://ipwho.is/{quote_plus(clean)}"
    try:
        async with aiohttp.ClientSession() as session:
            async with session.get(url, timeout=aiohttp.ClientTimeout(total=timeout), proxy=proxy) as resp:
                if resp.status != 200:
                    return {"error": f"IP lookup failed (HTTP {resp.status})"}
                data = await resp.json()
                if not data.get("success", True):
                    return {"error": data.get("message", "IP lookup failed")}
                conn = data.get("connection") or {}
                return {
                    "ip": data.get("ip"),
                    "country": data.get("country"),
                    "region": data.get("region"),
                    "city": data.get("city"),
                    "latitude": data.get("latitude"),
                    "longitude": data.get("longitude"),
                    "isp": conn.get("isp"),
                    "org": conn.get("org"),
                    "asn": conn.get("asn"),
                }
    except Exception as exc:
        return {"error": str(exc)}


async def reverse_geocode(lat: float, lon: float, timeout: int, proxy: str | None = None) -> str | None:
    """Reverse-geocode GPS coordinates to a human-readable location via OpenStreetMap Nominatim."""
    url = f"https://nominatim.openstreetmap.org/reverse?lat={lat}&lon={lon}&format=json"
    headers = {"User-Agent": "SocialOsintTool-PublicRecon/2.0"}
    try:
        async with aiohttp.ClientSession() as session:
            async with session.get(url, headers=headers, timeout=aiohttp.ClientTimeout(total=timeout), proxy=proxy) as resp:
                if resp.status != 200:
                    return None
                data = await resp.json()
                return data.get("display_name")
    except Exception:
        return None


def inspect_image_exif(image_path: str) -> dict:
    """Inspect local image EXIF metadata (camera, software, timestamps, GPS coordinates)."""
    if not os.path.exists(image_path):
        return {"error": f"File not found: {image_path}"}

    try:
        with Image.open(image_path) as img:
            info: dict = {
                "file": os.path.basename(image_path),
                "format": img.format,
                "size": f"{img.width}x{img.height}",
                "exif": {},
            }
            raw_exif = img.getexif()
            if not raw_exif:
                info["note"] = "No EXIF metadata found in this image."
                return info

            for tag_id, val in raw_exif.items():
                tag_name = ExifTags.TAGS.get(tag_id, str(tag_id))
                if tag_name in ("Make", "Model", "Software", "DateTime", "DateTimeOriginal", "Artist", "Copyright"):
                    info["exif"][tag_name] = str(val)

            gps_ifd = raw_exif.get_ifd(0x8825)
            if gps_ifd:
                lat = _dms_to_decimal(gps_ifd.get(2), str(gps_ifd.get(1, "N")))
                lon = _dms_to_decimal(gps_ifd.get(4), str(gps_ifd.get(3, "E")))
                if lat is not None and lon is not None:
                    info["gps"] = {"lat": lat, "lon": lon}
                    info["exif"]["GPS_Coordinates"] = f"{lat}, {lon}"
                else:
                    info["exif"]["GPS_Present"] = "Yes (embedded GPS tags detected)"
            return info
    except Exception as exc:
        return {"error": f"Unable to read image: {exc}"}


def compute_correlations(report: dict) -> list[dict]:
    """Identify cross-references between discovered public profiles and links."""
    correlations = []
    enrich = report.get("public_enrichments", {})
    gh = enrich.get("github", {})
    kb = enrich.get("keybase", {})
    devto = enrich.get("devto", {})

    if kb.get("verified_proofs"):
        correlations.append({
            "confidence": "HIGH",
            "detail": f"Keybase has {len(kb['verified_proofs'])} cryptographically verified public proof(s).",
        })

    gh_blog = (gh.get("blog") or "").strip().lower().rstrip("/")
    devto_web = (devto.get("website_url") or "").strip().lower().rstrip("/")
    if gh_blog and devto_web and gh_blog == devto_web:
        correlations.append({
            "confidence": "HIGH",
            "detail": f"GitHub and Dev.to list the exact same website: {gh.get('blog')}",
        })

    found_items = [item for item in report.get("username_recon", []) if item.get("status") == "FOUND"]
    found_urls = [item["final_url"].lower() for item in found_items]

    for item in found_items:
        pub_links = item.get("metadata", {}).get("public_links", "") + " " + item.get("metadata", {}).get("ld_sameAs", "")
        for url in found_urls:
            if url != item["final_url"].lower() and url in pub_links.lower():
                correlations.append({
                    "confidence": "HIGH",
                    "detail": f"{item['platform']} links directly to {url}.",
                })

    for i in range(len(found_items)):
        b1 = (found_items[i].get("metadata", {}).get("bio") or "").strip().lower()
        if len(b1) < 18:
            continue
        for j in range(i + 1, len(found_items)):
            b2 = (found_items[j].get("metadata", {}).get("bio") or "").strip().lower()
            if len(b2) >= 18 and (b1 == b2 or b1[:32] in b2 or b2[:32] in b1):
                correlations.append({
                    "confidence": "HIGH",
                    "detail": f"Matching bio text on {found_items[i]['platform']} and {found_items[j]['platform']}.",
                })

    for i in range(len(found_items)):
        h1 = found_items[i].get("metadata", {}).get("avatar_ahash")
        if not h1:
            continue
        for j in range(i + 1, len(found_items)):
            h2 = found_items[j].get("metadata", {}).get("avatar_ahash")
            if h2 and hamming_distance_hex(h1, h2) <= 4:
                correlations.append({
                    "confidence": "HIGH",
                    "detail": f"Identical/matching avatar perceptual hash between {found_items[i]['platform']} and {found_items[j]['platform']}.",
                })

    if gh.get("twitter_username"):
        correlations.append({
            "confidence": "MEDIUM",
            "detail": f"GitHub profile links to X/Twitter handle @{gh['twitter_username']}.",
        })

    return correlations


def extract_network_signals(report: dict) -> dict:
    """Extract top-mentioned handles, emails, and external domains across bios, links, and posts."""
    mention_counts: Counter = Counter()
    emails: set[str] = set()
    domains: set[str] = set()
    corpus: list[str] = []

    for item in report.get("username_recon", []):
        if item.get("status") != "FOUND":
            continue
        meta = item.get("metadata") or {}
        for key in ("bio", "ld_description", "public_links", "ld_sameAs", "public_mailto", "external_website"):
            val = meta.get(key)
            if isinstance(val, str) and val:
                corpus.append(val)

    for src_data in (report.get("public_enrichments") or {}).values():
        if not isinstance(src_data, dict):
            continue
        for key in ("bio", "summary", "description", "public_description", "biography", "blog", "website", "website_url", "externalUrl", "email"):
            val = src_data.get(key)
            if isinstance(val, str) and val:
                corpus.append(val)
        if src_data.get("twitter_username"):
            mention_counts[src_data["twitter_username"].lstrip("@").lower()] += 1
        for post in src_data.get("recent_posts") or []:
            if isinstance(post, dict):
                corpus.append(f"{post.get('title', '')} {post.get('caption', '')} {post.get('url', '')}")

    text_blob = "\n".join(corpus)
    for m in MENTION_RE.findall(text_blob):
        mention_counts[m.lower()] += 1
    for em in EMAIL_RE.findall(text_blob):
        emails.add(em.lower())
    for raw_url in URL_RE.findall(text_blob):
        try:
            host = urlparse(raw_url).netloc.lower().removeprefix("www.")
            if host and "." in host:
                domains.add(host)
        except Exception:
            pass

    return {
        "top_mentioned_handles": [{"handle": f"@{h}", "count": c} for h, c in mention_counts.most_common(10)],
        "extracted_emails": sorted(emails)[:15],
        "extracted_domains": sorted(domains)[:15],
    }


def build_profile_dossiers(report: dict) -> list[dict]:
    """Assemble structured per-platform Profile Dossiers (overview, posts, highlights) from recon + API data."""
    enrich = report.get("public_enrichments") or {}
    dossiers: list[dict] = []
    seen_platforms: set[str] = set()

    def _collect_links(*vals) -> list[str]:
        out: list[str] = []
        for v in vals:
            if not v:
                continue
            for part in str(v).split(","):
                s = part.strip()
                if s.startswith(("http://", "https://")) and s not in out:
                    out.append(s)
        return out

    for item in report.get("username_recon", []):
        if item.get("status") not in ("FOUND", "UNVERIFIED"):
            continue
        platform = item["platform"]
        seen_platforms.add(platform.lower())
        meta = item.get("metadata") or {}
        posts: list[dict] = []
        highlights: list[dict] = list(meta.get("highlights") or [])
        verified = bool(meta.get("is_verified", False))
        display_name = meta.get("display_name") or meta.get("ld_name") or item["username"]
        bio = meta.get("bio") or meta.get("ld_description") or ""
        avatar_url = meta.get("avatar_url") or ""
        followers = meta.get("public_followers") or ""
        following = meta.get("public_following") or ""
        posts_count = meta.get("public_posts") or ""
        ext_links = _collect_links(meta.get("external_website"), meta.get("public_links"), meta.get("ld_sameAs"))

        p_low = platform.lower()
        if p_low == "github" and enrich.get("github"):
            g = enrich["github"]
            display_name = g.get("name") or g.get("login") or display_name
            bio = g.get("bio") or bio
            avatar_url = g.get("avatar_url") or avatar_url
            followers = str(g.get("followers", followers))
            following = str(g.get("following", following))
            posts_count = str(g.get("public_repos", posts_count))
            ext_links = _collect_links(g.get("blog"), *ext_links)
            posts = g.get("recent_posts") or []
        elif p_low == "reddit" and enrich.get("reddit"):
            r = enrich["reddit"]
            display_name = r.get("title") or r.get("name") or display_name
            bio = r.get("public_description") or bio
            avatar_url = r.get("avatar_url") or avatar_url
            verified = bool(r.get("verified", verified))
            followers = str(r.get("followers", followers or ""))
            posts_count = str(r.get("total_karma", posts_count))
            posts = r.get("recent_posts") or []
        elif p_low == "instagram":
            ig = enrich.get("instagram_business_discovery") or enrich.get("instagram_apify") or {}
            if ig:
                display_name = ig.get("name") or ig.get("fullName") or display_name
                bio = ig.get("biography") or bio
                avatar_url = ig.get("avatar_url") or avatar_url
                verified = bool(ig.get("verified", verified))
                followers = str(ig.get("followers_count") or ig.get("followersCount") or followers)
                following = str(ig.get("follows_count") or ig.get("followsCount") or following)
                posts_count = str(ig.get("media_count") or ig.get("postsCount") or posts_count)
                ext_links = _collect_links(ig.get("website") or ig.get("externalUrl"), *ext_links)
                posts = ig.get("recent_posts") or []
        elif p_low == "x (twitter)" and enrich.get("x_apify"):
            x = enrich["x_apify"]
            display_name = x.get("name") or display_name
            bio = x.get("description") or bio
            avatar_url = x.get("avatar_url") or avatar_url
            verified = bool(x.get("verified", verified))
            followers = str(x.get("followers", followers))
            following = str(x.get("following", following))
            posts_count = str(x.get("statusesCount", posts_count))
        elif p_low == "bluesky" and enrich.get("bluesky"):
            b = enrich["bluesky"]
            display_name = b.get("displayName") or display_name
            bio = b.get("description") or bio
            avatar_url = b.get("avatar_url") or avatar_url
            followers = str(b.get("followersCount", followers))
            following = str(b.get("followsCount", following))
            posts_count = str(b.get("postsCount", posts_count))
            posts = b.get("recent_posts") or []
        elif p_low == "dev.to" and enrich.get("devto"):
            dv = enrich["devto"]
            display_name = dv.get("name") or display_name
            bio = dv.get("summary") or bio
            avatar_url = dv.get("avatar_url") or avatar_url
            ext_links = _collect_links(dv.get("website_url"), *ext_links)
            posts = dv.get("recent_posts") or []

        for p in posts:
            if p.get("is_pinned"):
                highlights.append({
                    "title": p.get("title") or p.get("caption", "")[:60],
                    "media_url": p.get("media_url", ""),
                    "kind": "Pinned Post",
                })

        dossiers.append({
            "platform": platform,
            "handle": item["username"],
            "status": item["status"],
            "confidence": item["confidence"],
            "profile_url": item["final_url"],
            "overview": {
                "display_name": display_name,
                "is_verified": verified,
                "bio": bio,
                "avatar_url": avatar_url,
                "avatar_ahash": meta.get("avatar_ahash"),
                "external_links": ext_links,
                "followers": followers,
                "following": following,
                "posts_or_karma": posts_count,
            },
            "posts": posts,
            "highlights": highlights,
        })

    return dossiers


async def run_google_dorks(target: str, is_phone: bool, timeout: int, proxy: str | None = None) -> list:
    """Query Google Custom Search API for publicly indexed mentions of the target."""
    if not GOOGLE_API_KEY or not GOOGLE_CX:
        console.print(
            "[yellow]Skipping API dorks: set GOOGLE_API_KEY and GOOGLE_CX environment variables to enable.[/yellow]"
        )
        return []

    if is_phone:
        queries = {
            "Exact Phone Match": f'"{target}"',
            "Social & Paste Mentions": f'"{target}" (site:pastebin.com OR site:instagram.com OR site:x.com OR site:twitter.com OR site:linkedin.com)',
        }
    else:
        queries = {
            "LinkedIn Indexed": f'site:linkedin.com/in/ "{target}"',
            "X / Twitter Indexed": f'(site:x.com OR site:twitter.com) "{target}"',
            "Instagram / Social Indexed": f'(site:instagram.com OR site:snapchat.com OR site:reddit.com) "{target}"',
        }

    results = []
    endpoint = "https://www.googleapis.com/customsearch/v1"
    client_timeout = aiohttp.ClientTimeout(total=timeout)

    async with aiohttp.ClientSession() as session:
        for category, query in queries.items():
            params = {"key": GOOGLE_API_KEY, "cx": GOOGLE_CX, "q": query, "num": 5}
            try:
                async with session.get(endpoint, params=params, timeout=client_timeout, proxy=proxy) as resp:
                    payload = await resp.json()
                    for item in payload.get("items", []):
                        results.append({
                            "category": category,
                            "title": item.get("title", ""),
                            "link": item.get("link", ""),
                            "snippet": item.get("snippet", "").replace("\n", " ").strip(),
                        })
            except Exception as exc:
                console.print(f"[red]Google Dork error ({category}): {exc}[/red]")

    return results


def run_phone_recon(raw_phone: str) -> dict:
    """Parse and inspect public numbering metadata for an E.164 phone number."""
    try:
        parsed = phonenumbers.parse(raw_phone, None)
        if not phonenumbers.is_valid_number(parsed):
            return {"error": "Invalid phone number. Include country code (e.g., +919876543210)."}

        e164 = phonenumbers.format_number(parsed, phonenumbers.PhoneNumberFormat.E164)
        intl = phonenumbers.format_number(parsed, phonenumbers.PhoneNumberFormat.INTERNATIONAL)
        line_type_code = phonenumbers.number_type(parsed)

        line_type_map = {
            phonenumbers.PhoneNumberType.MOBILE: "Mobile",
            phonenumbers.PhoneNumberType.FIXED_LINE: "Fixed Line",
            phonenumbers.PhoneNumberType.FIXED_LINE_OR_MOBILE: "Fixed Line or Mobile",
            phonenumbers.PhoneNumberType.VOIP: "VoIP",
            phonenumbers.PhoneNumberType.TOLL_FREE: "Toll-Free",
        }

        return {
            "raw_input": raw_phone,
            "e164": e164,
            "international": intl,
            "valid": True,
            "possible": phonenumbers.is_possible_number(parsed),
            "region": geocoder.description_for_number(parsed, "en") or "Unknown",
            "carrier": carrier.name_for_number(parsed, "en") or "Unknown / VoIP",
            "line_type": line_type_map.get(line_type_code, "Other / Unknown"),
            "timezones": list(pn_timezone.time_zones_for_number(parsed)),
        }
    except phonenumbers.NumberParseException as exc:
        return {"error": str(exc)}


def render_console_report(report: dict) -> None:
    """Render reconnaissance results to the terminal using Rich tables."""
    user_results = report.get("username_recon", [])
    if user_results:
        table = Table(title="Username Reconnaissance (Public Profiles)")
        table.add_column("Handle", style="cyan")
        table.add_column("Category", style="magenta")
        table.add_column("Platform", style="bold")
        table.add_column("Status")
        table.add_column("URL")
        for item in user_results:
            status = item["status"]
            style = "green" if status == "FOUND" else ("yellow" if status == "UNVERIFIED" else ("red" if status.startswith("ERROR") else "dim"))
            meta = item.get("metadata") or {}
            stats_parts = []
            if meta.get("public_followers"):
                stats_parts.append(
                    f"Followers: {meta['public_followers']} | Following: {meta.get('public_following', '?')} | Posts: {meta.get('public_posts', '?')}"
                )
            elif meta.get("og:description"):
                stats_parts.append(meta["og:description"][:90])
            url_col = item["final_url"] + (f"\n[dim]{' | '.join(stats_parts)}[/dim]" if stats_parts else "")
            table.add_row(
                item.get("username", ""),
                item.get("category", "General"),
                item["platform"],
                f"[{style}]{status}[/{style}]",
                url_col,
            )
        console.print(table)

    enrich = report.get("public_enrichments", {})
    if enrich:
        e_table = Table(title="Public API Enrichments")
        e_table.add_column("Source", style="cyan")
        e_table.add_column("Details")
        for src, data in enrich.items():
            summary = " | ".join(f"{k}: {v}" for k, v in data.items() if v not in (None, "", []))
            e_table.add_row(src.upper(), summary[:300])
        console.print(e_table)

    corrs = report.get("correlations", [])
    if corrs:
        c_table = Table(title="Cross-Link Correlations")
        c_table.add_column("Confidence", style="green")
        c_table.add_column("Finding")
        for c in corrs:
            c_table.add_row(c["confidence"], c["detail"])
        console.print(c_table)

    signals = report.get("network_signals") or {}
    if any(signals.get(k) for k in ("top_mentioned_handles", "extracted_emails", "extracted_domains")):
        sig_table = Table(title="Highlights & Network Signals")
        sig_table.add_column("Signal", style="cyan")
        sig_table.add_column("Values")
        if signals.get("top_mentioned_handles"):
            sig_table.add_row("Top Mentions", ", ".join(f"{m['handle']} ({m['count']})" for m in signals["top_mentioned_handles"]))
        if signals.get("extracted_emails"):
            sig_table.add_row("Emails", ", ".join(signals["extracted_emails"]))
        if signals.get("extracted_domains"):
            sig_table.add_row("Domains", ", ".join(signals["extracted_domains"]))
        console.print(sig_table)

    dom = report.get("domain_recon")
    if dom:
        d_table = Table(title=f"Domain Recon: {dom['domain']}")
        d_table.add_column("Section", style="cyan")
        d_table.add_column("Data")
        d_table.add_row("DNS A", ", ".join(dom["dns"].get("A", [])) or "None")
        d_table.add_row("DNS MX", ", ".join(dom["dns"].get("MX", [])) or "None")
        d_table.add_row("RDAP", json.dumps(dom.get("rdap", {}))[:240])
        d_table.add_row("Subdomains (crt.sh)", ", ".join(dom.get("subdomains", [])[:10]) or "None")
        console.print(d_table)

    email_r = report.get("email_recon")
    if email_r:
        em_table = Table(title="Email Public Recon")
        em_table.add_column("Field", style="cyan")
        em_table.add_column("Value")
        if "error" in email_r:
            em_table.add_row("Error", f"[red]{email_r['error']}[/red]")
        else:
            em_table.add_row("Email", email_r["email"])
            em_table.add_row("Mail Provider", email_r["mail_provider"])
            em_table.add_row("Gravatar", json.dumps(email_r.get("gravatar_profile")) if email_r.get("gravatar_profile") else "No public Gravatar profile")
            if email_r.get("hibp_breaches") is not None:
                em_table.add_row("HIBP Breaches", ", ".join(email_r["hibp_breaches"]) or "None")
        console.print(em_table)

    exif = report.get("image_exif")
    if exif:
        ex_table = Table(title="Local Image EXIF Inspector")
        ex_table.add_column("Tag", style="cyan")
        ex_table.add_column("Value")
        if "error" in exif:
            ex_table.add_row("Error", f"[red]{exif['error']}[/red]")
        else:
            ex_table.add_row("File", f"{exif['file']} ({exif['format']}, {exif['size']})")
            if exif.get("note"):
                ex_table.add_row("Note", exif["note"])
            if exif.get("estimated_location"):
                ex_table.add_row("GPS Location", exif["estimated_location"])
            for k, v in exif.get("exif", {}).items():
                ex_table.add_row(k, str(v))
        console.print(ex_table)

    ip_r = report.get("ip_recon")
    if ip_r:
        ip_table = Table(title="IP Geolocation & ASN Recon")
        ip_table.add_column("Field", style="cyan")
        ip_table.add_column("Value")
        if "error" in ip_r:
            ip_table.add_row("Error", f"[red]{ip_r['error']}[/red]")
        else:
            for k, v in ip_r.items():
                if v not in (None, ""):
                    ip_table.add_row(k, str(v))
        console.print(ip_table)

    dorks = report.get("google_dorks", [])
    if dorks:
        dork_table = Table(title="Google Custom Search Dorks")
        dork_table.add_column("Category", style="cyan")
        dork_table.add_column("Title")
        dork_table.add_column("Link")
        for d in dorks:
            dork_table.add_row(d["category"], d["title"], d["link"])
        console.print(dork_table)

    phone = report.get("phone_recon")
    if phone:
        phone_table = Table(title="Phone Number Metadata")
        phone_table.add_column("Field", style="cyan")
        phone_table.add_column("Value")
        if "error" in phone:
            phone_table.add_row("Error", f"[red]{phone['error']}[/red]")
        else:
            for k in ("e164", "international", "region", "carrier", "line_type"):
                phone_table.add_row(k, str(phone[k]))
            phone_table.add_row("timezones", ", ".join(phone["timezones"]))
        console.print(phone_table)


def export_reports(report: dict, target_label: str, out_dir: str) -> tuple[str, str]:
    """Write JSON and HTML reports to the output directory."""
    os.makedirs(out_dir, exist_ok=True)
    ts = datetime.now(dt_timezone.utc).strftime("%Y%m%d_%H%M%S")
    safe = "".join(c if c.isalnum() else "_" for c in target_label).strip("_") or "target"

    json_path = os.path.join(out_dir, f"osint_{safe}_{ts}.json")
    html_path = os.path.join(out_dir, f"osint_{safe}_{ts}.html")

    with open(json_path, "w", encoding="utf-8") as f:
        json.dump(report, f, indent=2)

    esc = html.escape
    user_rows = []
    for item in report.get("username_recon", []):
        status_cls = "found" if item["status"] == "FOUND" else "muted"
        meta_str = ""
        if item.get("metadata"):
            parts = [f"<strong>{esc(k)}:</strong> {esc(str(v))}" for k, v in item["metadata"].items()]
            meta_str = "<br><small>" + " | ".join(parts) + "</small>"
        user_rows.append(
            f"<tr>"
            f"<td>{esc(item.get('username', ''))}</td>"
            f"<td>{esc(item.get('category', ''))}</td>"
            f"<td>{esc(item['platform'])}</td>"
            f"<td class='{status_cls}'>{esc(item['status'])}</td>"
            f"<td><a href='{esc(item['final_url'])}' target='_blank' rel='noopener'>{esc(item['final_url'])}</a>{meta_str}</td>"
            f"</tr>"
        )

    enrich_json = esc(json.dumps(report.get("public_enrichments", {}), indent=2))
    domain_json = esc(json.dumps(report.get("domain_recon") or {}, indent=2))
    email_json = esc(json.dumps(report.get("email_recon") or {}, indent=2))
    exif_json = esc(json.dumps(report.get("image_exif") or {}, indent=2))
    corr_rows = "".join(
        f"<li><strong>[{esc(c['confidence'])}]</strong> {esc(c['detail'])}</li>"
        for c in report.get("correlations", [])
    )

    phone = report.get("phone_recon", {})
    if not phone:
        phone_block = "<p class='muted'>No phone target provided.</p>"
    elif "error" in phone:
        phone_block = f"<p class='err'>{esc(phone['error'])}</p>"
    else:
        phone_block = (
            "<ul>"
            f"<li><strong>E.164:</strong> {esc(phone['e164'])}</li>"
            f"<li><strong>International:</strong> {esc(phone['international'])}</li>"
            f"<li><strong>Region:</strong> {esc(phone['region'])}</li>"
            f"<li><strong>Carrier:</strong> {esc(phone['carrier'])}</li>"
            f"<li><strong>Line Type:</strong> {esc(phone['line_type'])}</li>"
            f"<li><strong>Timezones:</strong> {esc(', '.join(phone['timezones']))}</li>"
            "</ul>"
        )

    html_doc = f"""<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="UTF-8">
  <title>OSINT Report - {esc(target_label)}</title>
  <style>
    body {{ font-family: system-ui, -apple-system, sans-serif; background: #0b1120; color: #e2e8f0; margin: 0; padding: 2rem; }}
    h1, h2 {{ color: #38bdf8; margin-top: 0; }}
    section {{ background: #111827; border: 1px solid #1f2937; border-radius: 8px; padding: 1.25rem; margin-bottom: 1.5rem; }}
    table {{ width: 100%; border-collapse: collapse; }}
    th, td {{ padding: 0.65rem 0.75rem; border-bottom: 1px solid #1f2937; text-align: left; vertical-align: top; }}
    th {{ background: #0f172a; color: #93c5fd; }}
    a {{ color: #7dd3fc; text-decoration: none; }}
    pre {{ background: #0f172a; padding: 0.75rem; border-radius: 6px; overflow-x: auto; font-size: 0.85rem; }}
    .found {{ color: #4ade80; font-weight: 700; }}
    .muted {{ color: #94a3b8; }}
    .err {{ color: #f87171; }}
  </style>
</head>
<body>
  <h1>OSINT Report: {esc(target_label)}</h1>
  <p class="muted">Generated (UTC): {esc(report['generated_at_utc'])}</p>

  <section>
    <h2>Username Reconnaissance</h2>
    <table>
      <thead><tr><th>Handle</th><th>Category</th><th>Platform</th><th>Status</th><th>Resolved URL &amp; Metadata</th></tr></thead>
      <tbody>{''.join(user_rows) or '<tr><td colspan="5" class="muted">No username reconnaissance run.</td></tr>'}</tbody>
    </table>
  </section>

  <section>
    <h2>Cross-Link Correlations</h2>
    <ul>{corr_rows or '<li class="muted">No cross-link correlations detected.</li>'}</ul>
  </section>

  <section><h2>Public API Enrichments</h2><pre>{enrich_json}</pre></section>
  <section><h2>Domain Recon</h2><pre>{domain_json}</pre></section>
  <section><h2>Email Recon</h2><pre>{email_json}</pre></section>
  <section><h2>Local Image EXIF</h2><pre>{exif_json}</pre></section>
  <section><h2>Phone Reconnaissance</h2>{phone_block}</section>
</body>
</html>"""

    with open(html_path, "w", encoding="utf-8") as f:
        f.write(html_doc)

    return json_path, html_path


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description="CLI OSINT Reconnaissance Tool (Public Data Only)")
    parser.add_argument("-u", "--username", help="Target username or handle")
    parser.add_argument("-p", "--phone", help="Target phone number in E.164 format (e.g., +919876543210)")
    parser.add_argument("-d", "--domain", help="Target domain for DNS/RDAP/crt.sh recon (e.g., example.com)")
    parser.add_argument("-e", "--email", help="Target email for Gravatar/MX/optional HIBP recon")
    parser.add_argument("-i", "--ip", help="Target IPv4 address for geolocation and ASN recon")
    parser.add_argument("--image", help="Local image path to inspect EXIF metadata")
    parser.add_argument("--category", choices=["Social", "Developer", "Creator", "Gaming"], help="Filter platforms by category")
    parser.add_argument("-s", "--sites", default=None, help="Optional external sites.json file to override built-in list")
    parser.add_argument("-o", "--output-dir", default="reports", help="Directory for JSON/HTML reports (default: reports)")
    parser.add_argument("-c", "--concurrency", type=int, default=8, help="Max concurrent requests (default: 8)")
    parser.add_argument("-t", "--timeout", type=int, default=12, help="HTTP request timeout in seconds (default: 12)")
    parser.add_argument("--proxy", default=None, help="Optional HTTP/SOCKS proxy URL (e.g., http://127.0.0.1:8080)")
    parser.add_argument("--hibp-key", default="", help="Optional Have I Been Pwned API key for email breach check")
    parser.add_argument("--permutations", action="store_true", help="Also check common handle variations")
    parser.add_argument("--no-meta", action="store_true", help="Skip HTML metadata and public link extraction")
    parser.add_argument("--no-dorks", action="store_true", help="Skip Google Custom Search API dorks")
    parser.add_argument("--no-export", action="store_true", help="Do not write JSON/HTML report files")
    return parser.parse_args()


async def async_main(args: argparse.Namespace) -> None:
    if not any([args.username, args.phone, args.domain, args.email, args.ip, args.image]):
        console.print("[red]Provide at least one target (-u, -p, -d, -e, -i, or --image). Use --help for options.[/red]")
        return

    report: dict = {
        "generated_at_utc": datetime.now(dt_timezone.utc).isoformat(),
        "username_recon": [],
        "public_enrichments": {},
        "profile_dossiers": [],
        "network_signals": {},
        "correlations": [],
        "domain_recon": None,
        "email_recon": None,
        "ip_recon": None,
        "image_exif": None,
        "google_dorks": [],
        "phone_recon": {},
    }

    target_parts = []

    if args.username:
        target_parts.append(args.username)
        sites = load_sites(args.sites, args.category)
        handles = generate_username_variants(args.username) if args.permutations else [args.username]
        console.print(f"[cyan]Running public username recon across {len(sites)} platforms ({len(handles)} handle(s))...[/cyan]")
        report["username_recon"] = await run_username_recon(
            usernames=handles,
            sites=sites,
            concurrency=args.concurrency,
            timeout=args.timeout,
            extract_meta=not args.no_meta,
            proxy=args.proxy,
        )
        report["public_enrichments"] = await fetch_public_enrichments(args.username, args.timeout, proxy=args.proxy)
        report["profile_dossiers"] = build_profile_dossiers(report)
        report["network_signals"] = extract_network_signals(report)
        report["correlations"] = compute_correlations(report)
        if not args.no_dorks:
            report["google_dorks"].extend(await run_google_dorks(args.username, is_phone=False, timeout=args.timeout, proxy=args.proxy))

    if args.domain:
        target_parts.append(args.domain)
        console.print(f"[cyan]Running public domain recon for {args.domain}...[/cyan]")
        report["domain_recon"] = await run_domain_recon(args.domain, args.timeout, proxy=args.proxy)

    if args.email:
        target_parts.append(args.email)
        console.print(f"[cyan]Running public email recon for {args.email}...[/cyan]")
        report["email_recon"] = await run_email_recon(args.email, args.timeout, hibp_key=args.hibp_key, proxy=args.proxy)

    if args.ip:
        target_parts.append(args.ip)
        console.print(f"[cyan]Running public IP geolocation & ASN recon for {args.ip}...[/cyan]")
        report["ip_recon"] = await run_ip_recon(args.ip, args.timeout, proxy=args.proxy)

    if args.image:
        target_parts.append(os.path.basename(args.image))
        console.print(f"[cyan]Inspecting local image EXIF for {args.image}...[/cyan]")
        exif_data = inspect_image_exif(args.image)
        if exif_data.get("gps"):
            loc = await reverse_geocode(exif_data["gps"]["lat"], exif_data["gps"]["lon"], args.timeout, proxy=args.proxy)
            if loc:
                exif_data["estimated_location"] = loc
        report["image_exif"] = exif_data

    if args.phone:
        target_parts.append(args.phone)
        console.print("[cyan]Running phone number metadata recon...[/cyan]")
        report["phone_recon"] = run_phone_recon(args.phone)
        if not args.no_dorks:
            report["google_dorks"].extend(await run_google_dorks(args.phone, is_phone=True, timeout=args.timeout, proxy=args.proxy))

    render_console_report(report)

    if not args.no_export:
        target_label = "_".join(target_parts)
        json_path, html_path = export_reports(report, target_label, args.output_dir)
        console.print(f"\n[green]Reports saved:[/green]\n  JSON: {json_path}\n  HTML: {html_path}")


def main() -> None:
    args = parse_args()
    asyncio.run(async_main(args))


if __name__ == "__main__":
    main()
