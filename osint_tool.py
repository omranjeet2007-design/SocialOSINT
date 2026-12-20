import argparse
import asyncio
import csv
import hashlib
import html
import json
import os
import random
import re
import time
from datetime import datetime, timezone as dt_timezone
from urllib.parse import quote_plus

from holehe_engine.runner import run_account_checks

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
    "page not found",
    "user not found",
    "profile could not be found",
    "nobody on reddit goes by that name",
    "no such user",
    "this account doesn't exist",
    "sorry, this page isn't available",
)
LOGIN_WALL_MARKERS = ("/accounts/login", "/login", "/users/sign_in", "/challenge")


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


def extract_metadata(raw_html: str) -> dict:
    """Extract structured OpenGraph, JSON-LD, canonical URL, and public profile metadata."""
    soup = BeautifulSoup(raw_html, "html.parser")
    meta = {}

    for prop in ("og:title", "og:description", "og:site_name", "og:image"):
        tag = soup.find("meta", attrs={"property": prop}) or soup.find("meta", attrs={"name": prop})
        if tag and tag.get("content"):
            meta[prop] = tag["content"].strip()[:300]

    if "og:image" in meta:
        meta["avatar_url"] = meta["og:image"]

    canonical_tag = soup.find("link", attrs={"rel": lambda v: v and "canonical" in v})
    if canonical_tag and canonical_tag.get("href"):
        meta["canonical_url"] = canonical_tag["href"].strip()[:300]

    desc_tag = soup.find("meta", attrs={"name": "description"})
    if desc_tag and desc_tag.get("content") and "og:description" not in meta:
        meta["description"] = desc_tag["content"].strip()[:300]

    if soup.title and soup.title.string:
        meta["page_title"] = soup.title.string.strip()[:160]

    if meta.get("og:title"):
        meta["display_name"] = meta["og:title"].split("(")[0].strip()[:120]
    if meta.get("og:description") or meta.get("description"):
        meta["bio"] = (meta.get("og:description") or meta.get("description"))[:240]

    for script in soup.find_all("script", attrs={"type": "application/ld+json"}):
        raw_json = (script.string or "").strip()
        if not raw_json:
            continue
        try:
            ld = json.loads(raw_json)
            if isinstance(ld, list) and ld:
                ld = ld[0]
            if isinstance(ld, dict):
                if ld.get("name") and "ld_name" not in meta:
                    meta["ld_name"] = str(ld["name"])[:160]
                if ld.get("description") and "ld_description" not in meta:
                    meta["ld_description"] = str(ld["description"])[:240]
                same_as = ld.get("sameAs")
                if isinstance(same_as, list) and same_as:
                    meta["ld_sameAs"] = ", ".join(str(x) for x in same_as[:5])
        except Exception:
            pass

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
        meta["public_links"] = ", ".join(rel_me_links[:5])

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
):
    """Fetch a URL with randomized user-agent, jitter, optional proxy, and Retry-After backoff."""
    last_exc = None
    client_timeout = aiohttp.ClientTimeout(total=timeout)

    for attempt in range(retries + 1):
        headers = {
            "User-Agent": random.choice(USER_AGENTS),
            "Accept": "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
            "Accept-Language": "en-US,en;q=0.9",
        }
        try:
            await asyncio.sleep(random.uniform(0.15, 0.5))
            async with session.get(
                url,
                headers=headers,
                timeout=client_timeout,
                proxy=proxy,
                allow_redirects=True,
            ) as resp:
                status = resp.status
                final_url = str(resp.url)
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
    """Validate public profile existence using signature checks, soft-404 filtering, and login-wall detection."""
    target_url = config["url"].format(quote_plus(username))
    category = config.get("category", "General")
    error_type = config.get("error_type", "status_code")
    error_code = config.get("error_code", 404)
    error_text = config.get("error_text", "")
    redirect_guard = config.get("redirect_contains")
    handle_low = username.strip().lower()

    async with semaphore:
        try:
            status, final_url, body = await fetch_with_retry(
                session, target_url, timeout=timeout, proxy=proxy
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

            if status in (401, 403, 429):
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

            body_low = body.lower()
            soft_404 = (
                status != 200
                or status == error_code
                or (error_type == "text" and error_text and error_text.lower() in body_low)
                or any(phrase in body_low for phrase in SOFT_404_PHRASES)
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

            metadata = extract_metadata(body) if extract_meta else {}
            og_title_low = metadata.get("og:title", "").lower()
            canonical_low = metadata.get("canonical_url", "").lower()
            page_title_low = metadata.get("page_title", "").lower()

            signature_match = (
                handle_low in og_title_low
                or handle_low in canonical_low
            )
            url_or_title_match = (
                handle_low in final_low
                or handle_low in page_title_low
            )

            if signature_match:
                confidence = "HIGH"
                res_status = "FOUND"
            elif url_or_title_match:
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
                    "reason": "Username absent from og:title, canonical URL, and final URL",
                    "http_status": status,
                    "metadata": {},
                }

            if extract_meta and metadata.get("avatar_url"):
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


async def fetch_public_enrichments(
    username: str,
    timeout: int,
    proxy: str | None = None,
) -> dict:
    """Query unauthenticated public JSON APIs (GitHub, Keybase, Reddit, Bluesky, Dev.to)."""
    client_timeout = aiohttp.ClientTimeout(total=timeout)
    encoded = quote_plus(username.strip())
    headers = {"User-Agent": "SocialOsintTool-PublicRecon/2.0"}
    enrichments: dict = {}

    async with aiohttp.ClientSession() as session:
        # 1. GitHub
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
                    enrichments["github"] = {
                        k: d.get(k)
                        for k in (
                            "login", "name", "bio", "company", "location",
                            "blog", "twitter_username", "email",
                            "public_repos", "followers", "created_at", "html_url",
                        )
                        if d.get(k) not in (None, "")
                    }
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

        # 3. Reddit public about.json
        try:
            async with session.get(
                f"https://www.reddit.com/user/{encoded}/about.json",
                headers=headers,
                timeout=client_timeout,
                proxy=proxy,
            ) as resp:
                if resp.status == 200:
                    d = (await resp.json()).get("data", {})
                    if d.get("name"):
                        created = d.get("created_utc")
                        enrichments["reddit"] = {
                            "name": d.get("name"),
                            "total_karma": d.get("total_karma"),
                            "created_utc": datetime.fromtimestamp(created, dt_timezone.utc).strftime("%Y-%m-%d") if created else None,
                            "public_description": (d.get("subreddit") or {}).get("public_description") or None,
                        }
        except Exception:
            pass

        # 4. Bluesky public actor API
        actor = username.strip() if "." in username else f"{username.strip()}.bsky.social"
        try:
            async with session.get(
                f"https://public.api.bsky.app/xrpc/app.bsky.actor.getProfile?actor={quote_plus(actor)}",
                headers=headers,
                timeout=client_timeout,
                proxy=proxy,
            ) as resp:
                if resp.status == 200:
                    d = await resp.json()
                    enrichments["bluesky"] = {
                        "handle": d.get("handle"),
                        "displayName": d.get("displayName"),
                        "description": d.get("description"),
                        "followersCount": d.get("followersCount"),
                        "postsCount": d.get("postsCount"),
                    }
        except Exception:
            pass

        # 5. Dev.to public user API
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
                        enrichments["devto"] = {
                            "username": d.get("username"),
                            "name": d.get("name"),
                            "summary": d.get("summary"),
                            "location": d.get("location"),
                            "website_url": d.get("website_url"),
                            "joined_at": d.get("joined_at"),
                        }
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
                                "subscribers": stats.get("subscriberCount"),
                                "videos": stats.get("videoCount"),
                                "views": stats.get("viewCount"),
                            }
            except Exception:
                pass

        # 7. Official Instagram Graph API (Business Discovery for public Business/Creator accounts)
        if IG_ACCESS_TOKEN and IG_BUSINESS_ID:
            try:
                fields = f"business_discovery.username({username.strip()}){{username,name,biography,followers_count,follows_count,media_count,website}}"
                ig_url = (
                    f"https://graph.facebook.com/v19.0/{quote_plus(IG_BUSINESS_ID)}"
                    f"?fields={quote_plus(fields)}&access_token={quote_plus(IG_ACCESS_TOKEN)}"
                )
                async with session.get(ig_url, headers=headers, timeout=client_timeout, proxy=proxy) as resp:
                    if resp.status == 200:
                        bd = (await resp.json()).get("business_discovery") or {}
                        if bd.get("username"):
                            enrichments["instagram_business_discovery"] = {
                                "username": bd.get("username"),
                                "name": bd.get("name"),
                                "biography": bd.get("biography"),
                                "followers_count": bd.get("followers_count"),
                                "follows_count": bd.get("follows_count"),
                                "media_count": bd.get("media_count"),
                                "website": bd.get("website"),
                            }
            except Exception:
                pass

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

    # Correlate FOUND email-registered accounts with FOUND username profiles
    reg_accounts = (report.get("email_recon") or {}).get("registered_accounts") or []
    found_user_platforms = {item["platform"].strip().lower(): item["platform"] for item in found_items}
    for acc in reg_accounts:
        if acc.get("status") == "FOUND":
            acc_name = str(acc.get("name", "")).strip()
            if acc_name.lower() in found_user_platforms:
                plat = found_user_platforms[acc_name.lower()]
                correlations.append({
                    "confidence": "MEDIUM",
                    "detail": f"Email registered on {plat} and username profile found on {plat}.",
                })

    return correlations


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


def render_console_report(report: dict, accounts_only_used: bool = False) -> None:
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

        reg_accounts = email_r.get("registered_accounts")
        if reg_accounts is not None:
            acc_table = Table(title="Registered Accounts (holehe-derived)")
            acc_table.add_column("Site", style="bold")
            acc_table.add_column("Category", style="cyan")
            acc_table.add_column("Method")
            acc_table.add_column("Status")
            acc_table.add_column("Details")
            for acc in reg_accounts:
                st = acc.get("status", "ERROR")
                if accounts_only_used and st != "FOUND":
                    continue
                style = {
                    "FOUND": "green",
                    "NOT_FOUND": "dim",
                    "RATE_LIMITED": "yellow",
                    "ERROR": "red",
                }.get(st, "white")
                details = []
                if acc.get("emailrecovery"):
                    details.append(f"Recovery: {acc['emailrecovery']}")
                if acc.get("phoneNumber"):
                    details.append(f"Phone: {acc['phoneNumber']}")
                others = acc.get("others") or {}
                if isinstance(others, dict):
                    if others.get("FullName"):
                        details.append(f"Name: {others['FullName']}")
                    if others.get("Date, time of the creation"):
                        details.append(f"Created: {others['Date, time of the creation']}")
                    if st == "ERROR" and others.get("errorMessage"):
                        details.append(str(others["errorMessage"])[:80])
                acc_table.add_row(
                    f"{acc.get('name', '')} ({acc.get('domain', '')})",
                    acc.get("category", ""),
                    acc.get("method", "other"),
                    f"[{style}]{st}[/{style}]",
                    " | ".join(details),
                )
            console.print(acc_table)
            summary = email_r.get("registered_accounts_summary") or {}
            if summary:
                console.print(
                    f"[cyan]{summary.get('checked', len(reg_accounts))} websites checked in {summary.get('seconds', 0)} seconds "
                    f"(FOUND: {summary.get('found', 0)}, NOT_FOUND: {summary.get('not_found', 0)}, "
                    f"RATE_LIMITED: {summary.get('rate_limited', 0)}, ERROR: {summary.get('errors', 0)})[/cyan]"
                )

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


def export_accounts_csv(accounts: list[dict], base_json_path: str) -> str:
    """Write registered account results to <report>_accounts.csv."""
    csv_path = base_json_path.rsplit(".", 1)[0] + "_accounts.csv"
    fieldnames = [
        "name",
        "domain",
        "category",
        "method",
        "status",
        "frequent_rate_limit",
        "rateLimit",
        "exists",
        "emailrecovery",
        "phoneNumber",
        "others",
    ]
    with open(csv_path, "w", encoding="utf-8", newline="") as f:
        writer = csv.DictWriter(f, fieldnames=fieldnames)
        writer.writeheader()
        for row in accounts:
            writer.writerow({k: row.get(k) for k in fieldnames})
    return csv_path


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

    reg_accounts = (report.get("email_recon") or {}).get("registered_accounts") or []
    reg_sorted = sorted(
        reg_accounts,
        key=lambda a: (a.get("category", ""), 0 if a.get("status") == "FOUND" else 1, str(a.get("name", "")).lower()),
    )
    acc_rows = []
    for acc in reg_sorted:
        st = acc.get("status", "ERROR")
        cls = "found" if st == "FOUND" else ("err" if st == "ERROR" else "muted")
        acc_rows.append(
            f"<tr>"
            f"<td>{esc(str(acc.get('category', '')))}</td>"
            f"<td>{esc(str(acc.get('name', '')))} ({esc(str(acc.get('domain', '')))})</td>"
            f"<td>{esc(str(acc.get('method', 'other')))}</td>"
            f"<td class='{cls}'>{esc(st)}</td>"
            f"<td>{esc(str(acc.get('emailrecovery') or ''))} {esc(str(acc.get('phoneNumber') or ''))}</td>"
            f"</tr>"
        )
    acc_section = (
        "<section><h2>Registered Accounts (holehe-derived)</h2>"
        "<table><thead><tr><th>Category</th><th>Site</th><th>Method</th><th>Status</th><th>Details</th></tr></thead>"
        f"<tbody>{''.join(acc_rows) or '<tr><td colspan=\"5\" class=\"muted\">No registered-account checks run.</td></tr>'}</tbody>"
        "</table></section>"
    )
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
  {acc_section}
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
    parser.add_argument("--accounts", action="store_true", help="Run holehe-derived registered-account checks for -e email")
    parser.add_argument("--accounts-only-used", action="store_true", help="Hide NOT_FOUND and ERROR rows in registered-account output")
    parser.add_argument("--no-password-recovery", action="store_true", help="Skip password-recovery-based account checks")
    parser.add_argument("--account-categories", default="", help="Comma-separated account check categories (e.g. forum,social_media)")
    parser.add_argument("--accounts-csv", action="store_true", help="Export registered-account results to <report>_accounts.csv")
    parser.add_argument("--permutations", action="store_true", help="Also check common handle variations")
    parser.add_argument("--no-meta", action="store_true", help="Skip HTML metadata and public link extraction")
    parser.add_argument("--no-dorks", action="store_true", help="Skip Google Custom Search API dorks")
    parser.add_argument("--no-export", action="store_true", help="Do not write JSON/HTML report files")
    return parser.parse_args()


async def async_main(args: argparse.Namespace) -> None:
    if args.accounts and not args.email:
        console.print("[red]Error: --accounts requires -e / --email to be specified.[/red]")
        return

    if not any([args.username, args.phone, args.domain, args.email, args.ip, args.image]):
        console.print("[red]Provide at least one target (-u, -p, -d, -e, -i, or --image). Use --help for options.[/red]")
        return

    report: dict = {
        "generated_at_utc": datetime.now(dt_timezone.utc).isoformat(),
        "username_recon": [],
        "public_enrichments": {},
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
        email_res = await run_email_recon(args.email, args.timeout, hibp_key=args.hibp_key, proxy=args.proxy)
        if args.accounts and "error" not in email_res:
            console.print(
                "[yellow]Notice: Account checks contact each site's sign-up/login/password-reset endpoints. "
                "Use only on email addresses you own or are explicitly authorised to test.[/yellow]"
            )
            cats = [c.strip() for c in args.account_categories.split(",") if c.strip()] if args.account_categories else None
            t0 = time.monotonic()
            acc_results = await run_account_checks(
                email=args.email,
                timeout=args.timeout,
                concurrency=max(args.concurrency, 20),
                proxy=args.proxy,
                only_categories=cats,
                no_password_recovery=args.no_password_recovery,
            )
            elapsed = round(time.monotonic() - t0, 2)
            email_res["registered_accounts"] = acc_results
            email_res["registered_accounts_summary"] = {
                "checked": len(acc_results),
                "found": sum(1 for r in acc_results if r.get("status") == "FOUND"),
                "not_found": sum(1 for r in acc_results if r.get("status") == "NOT_FOUND"),
                "rate_limited": sum(1 for r in acc_results if r.get("status") == "RATE_LIMITED"),
                "errors": sum(1 for r in acc_results if r.get("status") == "ERROR"),
                "seconds": elapsed,
            }
        report["email_recon"] = email_res
        if args.username:
            report["correlations"] = compute_correlations(report)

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

    render_console_report(report, accounts_only_used=args.accounts_only_used)

    if not args.no_export:
        target_label = "_".join(target_parts)
        json_path, html_path = export_reports(report, target_label, args.output_dir)
        console.print(f"\n[green]Reports saved:[/green]\n  JSON: {json_path}\n  HTML: {html_path}")
        reg_acc = (report.get("email_recon") or {}).get("registered_accounts")
        if args.accounts_csv and reg_acc is not None:
            csv_path = export_accounts_csv(reg_acc, json_path)
            console.print(f"  CSV:  {csv_path}")


def main() -> None:
    if os.name == "nt" and hasattr(asyncio, "WindowsSelectorEventLoopPolicy"):
        asyncio.set_event_loop_policy(asyncio.WindowsSelectorEventLoopPolicy())
    args = parse_args()
    asyncio.run(async_main(args))


if __name__ == "__main__":
    main()
