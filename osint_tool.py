import argparse
import asyncio
import csv
import email.utils
import hashlib
import html
import json
import os
import re
import sys
import time
from collections import Counter
from dataclasses import dataclass, field
from datetime import datetime, timezone as dt_timezone
from urllib.parse import quote_plus, urlparse

from holehe_engine.runner import run_account_checks

import aiohttp
from bs4 import BeautifulSoup
import phonenumbers
from phonenumbers import carrier, geocoder, timezone as pn_timezone
from PIL import ExifTags, Image
from rich.console import Console
from rich.panel import Panel
from rich.table import Table
from rich.tree import Tree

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

APP_VERSION = "2.0.0"
APP_USER_AGENT = f"SocialOsintTool/{APP_VERSION} (+https://github.com/omranjeet2007-design/SocialOSINT; public-osint-recon)"
VALID_STATUSES = ("FOUND", "NOT_FOUND", "INCONCLUSIVE", "ERROR")
DEFAULT_HOST_RATE_LIMIT_SEC = 1.0

DISCLAIMER_TEXT = (
    "AUTHORISED USE ONLY — Public Data OSINT Reconnaissance. "
    "Use only on targets who have provided explicit consent or on your own accounts. "
    "Public data only: no login-wall, CAPTCHA, or anti-bot bypass; no private scraping; no breach-dump scraping."
)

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
CAPTCHA_MARKERS = (
    "cf-challenge",
    "challenges.cloudflare.com",
    "/cdn-cgi/challenge-platform",
    "g-recaptcha",
    "hcaptcha.com",
    "cf-turnstile",
    "just a moment...",
    "verify you are human",
    "attention required! | cloudflare",
    "are you a robot",
    "bot detection",
    "/captcha",
)

CATEGORY_ALIASES = {
    "coding": "developer",
    "tech": "developer",
    "programming": "developer",
    "art": "creator",
    "music": "creator",
    "video": "creator",
    "blog": "creator",
}


def _normalize_site_entry(name: str, cfg: dict) -> dict:
    """Normalize either WhatsMyName or legacy site definitions into a unified rule dictionary."""
    uri_check = cfg.get("uri_check") or cfg.get("url") or ""
    if "{}" in uri_check and "{account}" not in uri_check:
        uri_check = uri_check.replace("{}", "{account}")
    uri_pretty = cfg.get("uri_pretty") or uri_check

    m_strings: list[str] = []
    for key in ("m_string", "error_text"):
        val = cfg.get(key)
        if isinstance(val, str) and val.strip():
            m_strings.append(val.strip())
    if isinstance(cfg.get("m_strings"), list):
        m_strings.extend(str(x).strip() for x in cfg["m_strings"] if str(x).strip())

    e_strings: list[str] = []
    if isinstance(cfg.get("e_string"), str) and cfg["e_string"].strip():
        e_strings.append(cfg["e_string"].strip())
    if isinstance(cfg.get("e_strings"), list):
        e_strings.extend(str(x).strip() for x in cfg["e_strings"] if str(x).strip())

    login_redirects: list[str] = []
    for key in ("login_redirect_contains", "redirect_contains"):
        val = cfg.get(key)
        if isinstance(val, str) and val.strip():
            login_redirects.append(val.strip())
        elif isinstance(val, list):
            login_redirects.extend(str(x).strip() for x in val if str(x).strip())

    not_found_redirects: list[str] = []
    val_nf = cfg.get("redirect_not_found_contains")
    if isinstance(val_nf, str) and val_nf.strip():
        not_found_redirects.append(val_nf.strip())
    elif isinstance(val_nf, list):
        not_found_redirects.extend(str(x).strip() for x in val_nf if str(x).strip())

    m_code = cfg.get("m_code")
    if m_code is None:
        m_code = cfg.get("error_code", 404)
    e_code = cfg.get("e_code", 200)

    return {
        "name": name,
        "url": uri_check,
        "pretty_url": uri_pretty,
        "category": cfg.get("cat") or cfg.get("category") or "General",
        "e_code": int(e_code) if e_code is not None else 200,
        "e_strings": list(dict.fromkeys(e_strings)),
        "m_code": int(m_code) if m_code is not None else 404,
        "m_strings": list(dict.fromkeys(m_strings)),
        "login_redirect_contains": list(dict.fromkeys(login_redirects)),
        "redirect_not_found_contains": list(dict.fromkeys(not_found_redirects)),
        "scrape_disabled": bool(cfg.get("scrape_disabled", name.strip().lower() == "instagram")),
    }


def parse_sites_payload(data) -> dict:
    """Parse site rules from either WhatsMyName JSON ({sites: [...]}) or legacy dict format."""
    parsed: dict = {}
    if isinstance(data, dict) and isinstance(data.get("sites"), list):
        for entry in data["sites"]:
            if not isinstance(entry, dict):
                continue
            if entry.get("valid") is False:
                continue
            name = str(entry.get("name") or "").strip()
            uri_check = str(entry.get("uri_check") or entry.get("url") or "").strip()
            if name and uri_check:
                parsed[name] = _normalize_site_entry(name, entry)
    elif isinstance(data, list):
        for entry in data:
            if not isinstance(entry, dict) or entry.get("valid") is False:
                continue
            name = str(entry.get("name") or "").strip()
            uri_check = str(entry.get("uri_check") or entry.get("url") or "").strip()
            if name and uri_check:
                parsed[name] = _normalize_site_entry(name, entry)
    elif isinstance(data, dict):
        for name, cfg in data.items():
            if isinstance(cfg, dict) and (cfg.get("url") or cfg.get("uri_check")):
                parsed[name] = _normalize_site_entry(name, cfg)
    return parsed


def load_sites(sites_path: str | None = None, category: str | None = None) -> dict:
    """Load site definitions from external/default sites.json or built-in sites, optionally filtered by category."""
    default_json = os.path.join(os.path.dirname(os.path.abspath(__file__)), "sites.json")
    chosen_path = sites_path if (sites_path and os.path.exists(sites_path)) else (default_json if os.path.exists(default_json) else None)

    sites: dict = {}
    if chosen_path:
        with open(chosen_path, "r", encoding="utf-8") as f:
            sites = parse_sites_payload(json.load(f))

    if not sites:
        sites = parse_sites_payload(BUILTIN_SITES)

    if category:
        cat_low = category.strip().lower()
        filtered = {}
        for name, cfg in sites.items():
            raw_cat = cfg.get("category", "").strip().lower()
            mapped = CATEGORY_ALIASES.get(raw_cat, raw_cat)
            if raw_cat == cat_low or mapped == cat_low:
                filtered[name] = cfg
        return filtered or sites
    return sites


MAX_PIVOT_DEPTH = 2
SOCIAL_PLATFORM_DOMAINS = {
    "github.com", "gitlab.com", "x.com", "twitter.com", "instagram.com", "facebook.com",
    "linkedin.com", "reddit.com", "bsky.app", "linktr.ee", "medium.com", "dev.to",
    "keybase.io", "youtube.com", "youtu.be", "twitch.tv", "soundcloud.com", "patreon.com",
    "behance.net", "dribbble.com", "codepen.io", "kaggle.com", "huggingface.co",
    "pypi.org", "npmjs.com", "hub.docker.com", "steamcommunity.com", "snapchat.com", "pinterest.com",
}

SOCIAL_URL_PATTERNS = [
    ("GitHub", re.compile(r"https?://(?:www\.)?github\.com/([a-zA-Z0-9-]{1,39})(?:[/?#]|$)", re.I)),
    ("GitLab", re.compile(r"https?://(?:www\.)?gitlab\.com/([a-zA-Z0-9_.-]{2,40})(?:[/?#]|$)", re.I)),
    ("X (Twitter)", re.compile(r"https?://(?:www\.)?(?:x\.com|twitter\.com)/([a-zA-Z0-9_]{1,15})(?:[/?#]|$)", re.I)),
    ("Instagram", re.compile(r"https?://(?:www\.)?instagram\.com/([a-zA-Z0-9_.]{1,30})(?:[/?#]|$)", re.I)),
    ("LinkedIn", re.compile(r"https?://(?:www\.)?linkedin\.com/in/([a-zA-Z0-9_.-]{2,60})(?:[/?#]|$)", re.I)),
    ("Reddit", re.compile(r"https?://(?:www\.)?reddit\.com/(?:u|user)/([a-zA-Z0-9_-]{2,30})(?:[/?#]|$)", re.I)),
    ("Bluesky", re.compile(r"https?://bsky\.app/profile/([a-zA-Z0-9.-]+)(?:[/?#]|$)", re.I)),
    ("Dev.to", re.compile(r"https?://(?:www\.)?dev\.to/([a-zA-Z0-9_]{2,30})(?:[/?#]|$)", re.I)),
    ("Keybase", re.compile(r"https?://(?:www\.)?keybase\.io/([a-zA-Z0-9_]{2,30})(?:[/?#]|$)", re.I)),
    ("Medium", re.compile(r"https?://(?:www\.)?medium\.com/@([a-zA-Z0-9_.-]{2,40})(?:[/?#]|$)", re.I)),
    ("Linktree", re.compile(r"https?://linktr\.ee/([a-zA-Z0-9_.-]{2,40})(?:[/?#]|$)", re.I)),
    ("Twitch", re.compile(r"https?://(?:www\.)?twitch\.tv/([a-zA-Z0-9_]{2,30})(?:[/?#]|$)", re.I)),
    ("SoundCloud", re.compile(r"https?://(?:www\.)?soundcloud\.com/([a-zA-Z0-9_-]{2,40})(?:[/?#]|$)", re.I)),
    ("Patreon", re.compile(r"https?://(?:www\.)?patreon\.com/([a-zA-Z0-9_-]{2,40})(?:[/?#]|$)", re.I)),
    ("CodePen", re.compile(r"https?://(?:www\.)?codepen\.io/([a-zA-Z0-9_-]{2,40})(?:[/?#]|$)", re.I)),
    ("Kaggle", re.compile(r"https?://(?:www\.)?kaggle\.com/([a-zA-Z0-9_-]{2,40})(?:[/?#]|$)", re.I)),
    ("HuggingFace", re.compile(r"https?://(?:www\.)?huggingface\.co/([a-zA-Z0-9_-]{2,40})(?:[/?#]|$)", re.I)),
]
RESERVED_SOCIAL_SLUGS = {
    "about", "explore", "home", "login", "signup", "settings", "privacy", "terms",
    "help", "support", "search", "share", "intent", "i", "p", "reel", "stories", "watch",
}


def generate_username_variants(username: str) -> list[str]:
    """Generate common public handle permutations (separators _, ., and digits) for broader correlation."""
    base = username.strip()
    if not base:
        return []
    candidates = [
        base,
        f"{base}_",
        f"_{base}",
        f"{base}.",
        f"{base}1",
        f"{base}01",
        f"{base}2",
        f"{base}99",
        f"{base}.dev",
        f"the{base}",
    ]
    if "." in base:
        candidates.append(base.replace(".", "_"))
        candidates.append(base.replace(".", ""))
    if "_" in base:
        candidates.append(base.replace("_", "."))
        candidates.append(base.replace("_", ""))

    seen = set()
    variants = []
    for item in candidates:
        low = item.lower()
        if item and low not in seen:
            seen.add(low)
            variants.append(item)
    return variants


def derive_seeds_from_email(email: str) -> list[str]:
    """Derive candidate usernames from an email address local part (marked 'generated')."""
    clean = (email or "").strip().lower()
    if "@" not in clean:
        return []
    local = clean.split("@", 1)[0].split("+", 1)[0]
    if not local or len(local) < 2:
        return []
    raw = [local, local.replace(".", "_"), local.replace("_", "."), re.sub(r"[._-]+", "", local)]
    out: list[str] = []
    seen: set[str] = set()
    for r in raw:
        r = r.strip("._-")
        if len(r) >= 2 and r not in seen:
            seen.add(r)
            out.append(r)
    return out


def derive_seeds_from_display_name(display_name: str) -> list[str]:
    """Derive candidate usernames from a full/display name (marked 'generated')."""
    cleaned = re.sub(r"[^a-zA-Z0-9\s]", " ", (display_name or "").strip().lower())
    parts = [p for p in cleaned.split() if len(p) >= 2]
    if len(parts) < 2:
        return []
    first, last = parts[0], parts[-1]
    raw = [
        f"{first}{last}",
        f"{first}.{last}",
        f"{first}_{last}",
        f"{first}-{last}",
        f"{first[0]}{last}",
    ]
    out: list[str] = []
    seen: set[str] = set()
    for item in raw:
        if item not in seen and len(item) >= 3:
            seen.add(item)
            out.append(item)
    return out[:5]


def generate_candidate_seeds(
    usernames: list[str] | None = None,
    emails: list[str] | None = None,
    names: list[str] | None = None,
    include_variants: bool = True,
    primary_source: str = "seed",
    max_generated: int = 12,
) -> list[tuple[str, str]]:
    """Build deduplicated (handle, seed_source) pairs from primary handles, emails, and display names."""
    ordered: list[tuple[str, str]] = []
    seen: set[str] = set()

    def _push(handle: str, source: str) -> None:
        h = (handle or "").strip()
        low = h.lower()
        if not h or len(low) < 2 or low in seen or low in RESERVED_SOCIAL_SLUGS:
            return
        seen.add(low)
        ordered.append((h, source))

    for u in usernames or []:
        _push(u, primary_source)

    gen_count = 0
    for em in emails or []:
        for h in derive_seeds_from_email(em):
            if gen_count >= max_generated:
                break
            if h.lower() not in seen:
                _push(h, "generated")
                gen_count += 1

    for nm in names or []:
        for h in derive_seeds_from_display_name(nm):
            if gen_count >= max_generated:
                break
            if h.lower() not in seen:
                _push(h, "generated")
                gen_count += 1

    if include_variants:
        for u in usernames or []:
            for v in generate_username_variants(u):
                if v.lower() == u.strip().lower():
                    continue
                if gen_count >= max_generated:
                    break
                if v.lower() not in seen:
                    _push(v, "generated")
                    gen_count += 1

    return ordered


def extract_pivot_seeds_from_profiles(confirmed_profiles: list[dict], enrichments: dict) -> dict:
    """Extract new usernames, emails, domains, names, and linked social URLs from confirmed profiles only."""
    usernames: list[str] = []
    emails: list[str] = []
    domains: list[str] = []
    names: list[str] = []
    linked_social: list[dict] = []
    corpus: list[str] = []

    def _add_unique(lst: list[str], val: str | None) -> None:
        if not val:
            return
        v = val.strip()
        if v and v.lower() not in {x.lower() for x in lst}:
            lst.append(v)

    for prof in confirmed_profiles:
        meta = prof.get("metadata") or {}
        _add_unique(names, meta.get("display_name") or meta.get("ld_name"))
        for key in ("bio", "ld_description", "public_links", "ld_sameAs", "public_mailto", "external_website"):
            val = meta.get(key)
            if isinstance(val, str) and val:
                corpus.append(val)

    confirmed_handles_low = {str(p.get("username", "")).strip().lower() for p in confirmed_profiles}
    for src_name, src_data in (enrichments or {}).items():
        if not isinstance(src_data, dict):
            continue
        src_handle = str(src_data.get("login") or src_data.get("username") or src_data.get("name") or "").strip().lower()
        if confirmed_handles_low and src_handle and src_handle not in confirmed_handles_low and src_name != "github":
            pass
        for key in ("name", "full_name", "displayName"):
            _add_unique(names, src_data.get(key))
        for key in ("bio", "summary", "description", "public_description", "biography", "blog", "website", "website_url", "externalUrl", "email"):
            val = src_data.get(key)
            if isinstance(val, str) and val:
                corpus.append(val)
        if src_data.get("twitter_username"):
            _add_unique(usernames, str(src_data["twitter_username"]).lstrip("@"))
        for ce in src_data.get("commit_emails") or []:
            _add_unique(emails, ce)
        for vp in src_data.get("verified_proofs") or []:
            corpus.append(str(vp))

    blob = "\n".join(corpus)
    for m in MENTION_RE.findall(blob):
        if m.lower() not in RESERVED_SOCIAL_SLUGS:
            _add_unique(usernames, m)
    for em in EMAIL_RE.findall(blob):
        if not em.lower().endswith("users.noreply.github.com"):
            _add_unique(emails, em.lower())
    for raw_url in URL_RE.findall(blob):
        try:
            host = urlparse(raw_url).netloc.lower().removeprefix("www.")
            if host and "." in host and host not in SOCIAL_PLATFORM_DOMAINS:
                _add_unique(domains, host)
        except Exception:
            pass
        for plat, pat in SOCIAL_URL_PATTERNS:
            match = pat.match(raw_url)
            if match:
                handle = match.group(1).strip().removesuffix(".bsky.social")
                if handle.lower() not in RESERVED_SOCIAL_SLUGS:
                    _add_unique(usernames, handle)
                    linked_social.append({"platform": plat, "username": handle, "url": raw_url})

    return {
        "usernames": usernames,
        "emails": emails,
        "domains": domains,
        "names": names,
        "linked_social": linked_social,
    }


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


class HostRateLimiter:
    """Enforces sensible per-host minimum request intervals for polite public recon."""

    def __init__(self, min_interval: float = DEFAULT_HOST_RATE_LIMIT_SEC):
        self.min_interval = max(0.0, float(min_interval))
        self._locks: dict[str, asyncio.Lock] = {}
        self._last_request: dict[str, float] = {}

    async def wait(self, url: str) -> None:
        if self.min_interval <= 0:
            return
        host = (urlparse(url).netloc or "").lower()
        if not host:
            return
        lock = self._locks.setdefault(host, asyncio.Lock())
        async with lock:
            now = time.monotonic()
            last = self._last_request.get(host, 0.0)
            wait_for = self.min_interval - (now - last)
            if wait_for > 0:
                await asyncio.sleep(wait_for)
            self._last_request[host] = time.monotonic()


def parse_retry_after(header_val: str | None, attempt: int = 0) -> float:
    """Parse Retry-After header (seconds or HTTP-date) with bounded exponential backoff fallback."""
    if header_val:
        raw = header_val.strip()
        if raw.isdigit():
            return float(max(1, min(int(raw), 30)))
        try:
            dt = email.utils.parsedate_to_datetime(raw)
            if dt is not None:
                if dt.tzinfo is None:
                    dt = dt.replace(tzinfo=dt_timezone.utc)
                delta = (dt - datetime.now(dt_timezone.utc)).total_seconds()
                if delta > 0:
                    return float(min(delta, 30.0))
        except Exception:
            pass
    return float(min(2.0 * (2 ** attempt), 30.0))


async def fetch_with_retry(
    session: aiohttp.ClientSession,
    url: str,
    timeout: int,
    proxy: str | None = None,
    retries: int = 2,
    rate_limiter: HostRateLimiter | None = None,
):
    """Fetch a public URL with honest User-Agent, per-host rate limiting, and Retry-After 429/503 backoff."""
    last_exc = None
    client_timeout = aiohttp.ClientTimeout(total=timeout)

    for attempt in range(retries + 1):
        headers = {
            "User-Agent": APP_USER_AGENT,
            "Accept": "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
            "Accept-Language": "en-US,en;q=0.9",
        }
        try:
            if rate_limiter is not None:
                await rate_limiter.wait(url)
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
                    delay = parse_retry_after(resp.headers.get("Retry-After"), attempt)
                    await asyncio.sleep(delay)
                    continue
                body = await resp.text(errors="ignore")
                return status, final_url, body
        except Exception as exc:
            last_exc = exc
            if attempt < retries:
                await asyncio.sleep(min(1.0 * (2 ** attempt), 10.0))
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


def _substitute_account(pattern: str, username: str) -> str:
    return pattern.replace("{account}", username).replace("{}", username)


def _contains_captcha_marker(final_url: str, body: str, metadata: dict | None = None) -> bool:
    url_low = (final_url or "").lower()
    body_low = (body or "").lower()
    title_low = ((metadata or {}).get("page_title") or "").lower()
    og_low = ((metadata or {}).get("og:title") or "").lower()
    return any(
        marker in url_low or marker in body_low or marker in title_low or marker in og_low
        for marker in CAPTCHA_MARKERS
    )


def classify_site_response(
    platform: str,
    config: dict,
    username: str,
    target_url: str,
    status: int | None,
    final_url: str,
    body: str,
    extract_meta: bool = True,
    seed_source: str = "seed",
    depth: int = 0,
) -> dict:
    """Classify an HTTP profile check strictly into FOUND, NOT_FOUND, INCONCLUSIVE, or ERROR."""
    norm = _normalize_site_entry(platform, config) if "e_code" not in config else config
    category = norm.get("category", "General")
    checked_at = datetime.now(dt_timezone.utc).isoformat()

    def _result(res_status: str, reason: str = "", confidence: str = "LOW", metadata: dict | None = None) -> dict:
        return {
            "username": username,
            "platform": platform,
            "category": category,
            "url": target_url,
            "final_url": final_url or target_url,
            "status": res_status,
            "confidence": confidence,
            "verification_state": "UNVERIFIED" if res_status == "FOUND" else res_status,
            "reason": reason,
            "http_status": status,
            "checked_at_utc": checked_at,
            "seed_source": seed_source,
            "depth": depth,
            "evidence": [],
            "metadata": metadata or {},
        }

    if norm.get("scrape_disabled"):
        return _result(
            "INCONCLUSIVE",
            reason="Manual review (scraping disabled; use official Graph API token if available)",
        )

    if status is None:
        return _result("ERROR", reason="No HTTP status received")

    if status in (401, 403, 429, 999):
        return _result("INCONCLUSIVE", reason=f"HTTP {status} auth gate or rate limit")

    final_low = (final_url or target_url).lower()
    login_redirects = norm.get("login_redirect_contains") or []
    if any(m.lower() in final_low for m in login_redirects) or any(m in final_low for m in LOGIN_WALL_MARKERS):
        return _result("INCONCLUSIVE", reason="Redirected to login or auth wall")

    metadata = extract_metadata(body, platform=platform) if body else {}
    if _contains_captcha_marker(final_low, body, metadata):
        return _result("INCONCLUSIVE", reason="CAPTCHA or anti-bot challenge detected")

    page_title_low = metadata.get("page_title", "").lower()
    og_title_low = metadata.get("og:title", "").lower()
    if any(t in page_title_low for t in LOGIN_WALL_TITLES) or any(t in og_title_low for t in LOGIN_WALL_TITLES):
        return _result("INCONCLUSIVE", reason="Login-wall title detected")

    nf_redirects = norm.get("redirect_not_found_contains") or []
    if any(m.lower() in final_low for m in nf_redirects):
        return _result("NOT_FOUND", reason="Redirected to not-found URL")

    m_code = norm.get("m_code", 404)
    if status in (404, 410) or (m_code is not None and status == m_code):
        return _result("NOT_FOUND", reason=f"HTTP {status} not-found status")

    body_low = (body or "").lower()
    m_strings = [_substitute_account(s, username).lower() for s in norm.get("m_strings", [])]
    if any(ms in body_low or ms in og_title_low or ms in page_title_low for ms in m_strings if ms):
        return _result("NOT_FOUND", reason="Site not-found body marker matched")

    if _contains_soft_404(body) or _contains_soft_404(metadata.get("og:title", "")) or _contains_soft_404(metadata.get("page_title", "")):
        return _result("NOT_FOUND", reason="Soft-404 signature matched")

    if status >= 500:
        return _result("ERROR", reason=f"HTTP {status} server error")

    e_code = norm.get("e_code", 200)
    if status != e_code:
        if 300 <= status < 400:
            return _result("INCONCLUSIVE", reason=f"Unhandled HTTP {status} redirect")
        return _result("NOT_FOUND", reason=f"HTTP {status} != expected {e_code}")

    e_strings = [_substitute_account(s, username) for s in norm.get("e_strings", []) if s]
    e_string_matched = False
    if e_strings:
        e_string_matched = any(es.lower() in body_low for es in e_strings)
        if not e_string_matched:
            return _result("NOT_FOUND", reason="Expected site profile marker absent")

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
    url_marker_match = e_string_matched and _handle_matches_exact(username, final_url)

    if not (signature_match or secondary_match or url_marker_match):
        return _result(
            "NOT_FOUND",
            reason="Exact target handle absent from metadata and site profile markers",
        )

    out_meta = metadata if extract_meta else {}
    return _result(
        "FOUND",
        reason="Matched site rules and public profile metadata",
        confidence="LOW",
        metadata=out_meta,
    )


async def check_username_site(
    session: aiohttp.ClientSession,
    semaphore: asyncio.Semaphore,
    platform: str,
    config: dict,
    username: str,
    timeout: int,
    extract_meta: bool,
    proxy: str | None,
    rate_limiter: HostRateLimiter | None = None,
    seed_source: str = "seed",
    depth: int = 0,
) -> dict:
    """Validate public profile existence using data-driven rules, polite rate limiting, and strict classification."""
    norm = _normalize_site_entry(platform, config) if "e_code" not in config else config
    encoded = quote_plus(username)
    target_url = _substitute_account(norm["url"], encoded)
    category = norm.get("category", "General")

    if norm.get("scrape_disabled"):
        if platform.strip().lower() == "instagram" and IG_ACCESS_TOKEN and IG_BUSINESS_ID:
            ig_profile = await fetch_instagram_business_discovery(session, username, timeout, proxy)
            if ig_profile:
                meta = {
                    "display_name": ig_profile.get("name") or ig_profile.get("username") or username,
                    "bio": ig_profile.get("biography") or "",
                    "avatar_url": ig_profile.get("avatar_url") or "",
                    "external_website": ig_profile.get("website") or "",
                    "public_followers": str(ig_profile.get("followers_count") or ""),
                    "public_following": str(ig_profile.get("follows_count") or ""),
                    "public_posts": str(ig_profile.get("media_count") or ""),
                    "json_username": ig_profile.get("username") or username,
                }
                return {
                    "username": username,
                    "platform": platform,
                    "category": category,
                    "url": target_url,
                    "final_url": f"https://www.instagram.com/{quote_plus(ig_profile.get('username') or username)}/",
                    "status": "FOUND",
                    "confidence": "MEDIUM",
                    "verification_state": "CORROBORATED",
                    "reason": "Verified via official Instagram Graph API Business Discovery",
                    "http_status": 200,
                    "checked_at_utc": datetime.now(dt_timezone.utc).isoformat(),
                    "seed_source": seed_source,
                    "depth": depth,
                    "evidence": [],
                    "metadata": meta if extract_meta else {},
                }
        return classify_site_response(
            platform=platform,
            config=norm,
            username=username,
            target_url=target_url,
            status=None,
            final_url=target_url,
            body="",
            extract_meta=extract_meta,
            seed_source=seed_source,
            depth=depth,
        )

    async with semaphore:
        try:
            status, final_url, body = await fetch_with_retry(
                session, target_url, timeout=timeout, proxy=proxy, rate_limiter=rate_limiter
            )
            result = classify_site_response(
                platform=platform,
                config=norm,
                username=username,
                target_url=target_url,
                status=status,
                final_url=final_url,
                body=body,
                extract_meta=extract_meta,
                seed_source=seed_source,
                depth=depth,
            )
            if result["status"] == "FOUND" and extract_meta and result["metadata"].get("avatar_url"):
                ahash = await compute_avatar_ahash(session, result["metadata"]["avatar_url"], timeout, proxy)
                if ahash:
                    result["metadata"]["avatar_ahash"] = ahash
            return result
        except Exception as exc:
            return {
                "username": username,
                "platform": platform,
                "category": category,
                "url": target_url,
                "final_url": target_url,
                "status": "ERROR",
                "confidence": "LOW",
                "verification_state": "ERROR",
                "reason": f"{type(exc).__name__}: {exc}",
                "http_status": None,
                "checked_at_utc": datetime.now(dt_timezone.utc).isoformat(),
                "seed_source": seed_source,
                "depth": depth,
                "evidence": [],
                "metadata": {},
            }


async def fetch_instagram_business_discovery(
    session: aiohttp.ClientSession,
    username: str,
    timeout: int,
    proxy: str | None = None,
) -> dict | None:
    """Query ONLY the official Instagram Graph API Business Discovery endpoint with user-supplied credentials."""
    if not IG_ACCESS_TOKEN or not IG_BUSINESS_ID:
        return None
    clean_user = username.strip()
    fields = (
        f"business_discovery.username({clean_user})"
        "{username,name,biography,profile_picture_url,followers_count,follows_count,media_count,website,"
        "media.limit(6){caption,media_type,media_url,thumbnail_url,timestamp,like_count,comments_count,permalink}}"
    )
    ig_url = (
        f"https://graph.facebook.com/v19.0/{quote_plus(IG_BUSINESS_ID)}"
        f"?fields={quote_plus(fields)}&access_token={quote_plus(IG_ACCESS_TOKEN)}"
    )
    try:
        async with session.get(
            ig_url,
            headers={"User-Agent": APP_USER_AGENT},
            timeout=aiohttp.ClientTimeout(total=timeout),
            proxy=proxy,
        ) as resp:
            if resp.status != 200:
                return None
            bd = (await resp.json()).get("business_discovery") or {}
            if not bd.get("username"):
                return None
            media_items = (bd.get("media") or {}).get("data") or []
            return {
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
        return None


async def run_username_recon(
    usernames: list[str],
    sites: dict,
    concurrency: int,
    timeout: int,
    extract_meta: bool,
    proxy: str | None = None,
    seed_sources: dict[str, str] | None = None,
    depth: int = 0,
    rate_limit_sec: float = DEFAULT_HOST_RATE_LIMIT_SEC,
) -> list:
    """Run concurrent username checks across all configured sites with per-host rate limiting."""
    semaphore = asyncio.Semaphore(concurrency)
    rate_limiter = HostRateLimiter(min_interval=rate_limit_sec)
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
                rate_limiter=rate_limiter,
                seed_source=(seed_sources or {}).get(handle.lower(), "seed"),
                depth=depth,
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
    headers = {"User-Agent": APP_USER_AGENT}
    enrichments: dict = {}

    async with aiohttp.ClientSession() as session:
        # 1. GitHub REST API (profile + repos + public commit emails; note 60/hr unauthenticated limit)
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
                rate_remaining = resp.headers.get("X-RateLimit-Remaining", "")
                rate_limit = resp.headers.get("X-RateLimit-Limit", "60" if not GITHUB_TOKEN else "5000")
                if resp.status == 403 and rate_remaining == "0":
                    enrichments["github"] = {
                        "rate_limited": True,
                        "rate_limit_note": f"GitHub API rate limit exhausted ({rate_limit}/hr). Set GITHUB_TOKEN for 5000/hr.",
                    }
                elif resp.status == 200:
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
                    gh_data["rate_limit_note"] = (
                        f"Authenticated ({rate_remaining or '?'}/{rate_limit}/hr)"
                        if GITHUB_TOKEN
                        else f"Unauthenticated ({rate_remaining or '?'}/{rate_limit}/hr limit)"
                    )
                    async with session.get(
                        f"https://api.github.com/users/{encoded}/repos?sort=updated&per_page=8",
                        headers=gh_headers,
                        timeout=client_timeout,
                        proxy=proxy,
                    ) as r_resp:
                        repos = await r_resp.json() if r_resp.status == 200 else []
                        if isinstance(repos, list):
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
                    # Extract public commit emails from public PushEvents (1 frugal API call)
                    commit_emails: list[str] = []
                    noreply_emails: list[str] = []
                    commit_names: list[str] = []
                    async with session.get(
                        f"https://api.github.com/users/{encoded}/events/public?per_page=30",
                        headers=gh_headers,
                        timeout=client_timeout,
                        proxy=proxy,
                    ) as ev_resp:
                        if ev_resp.status == 200:
                            events = await ev_resp.json()
                            if isinstance(events, list):
                                for ev in events:
                                    if ev.get("type") != "PushEvent":
                                        continue
                                    for c in (ev.get("payload") or {}).get("commits") or []:
                                        author = c.get("author") or {}
                                        em = (author.get("email") or "").strip().lower()
                                        nm = (author.get("name") or "").strip()
                                        if nm and nm not in commit_names:
                                            commit_names.append(nm)
                                        if em and EMAIL_RE.fullmatch(em):
                                            if em.endswith("users.noreply.github.com"):
                                                if em not in noreply_emails:
                                                    noreply_emails.append(em)
                                            elif em not in commit_emails:
                                                commit_emails.append(em)
                    # Fallback: inspect up to 2 non-fork owned repos if PushEvents yielded no public commit emails
                    rem_int = int(rate_remaining) if str(rate_remaining).isdigit() else 15
                    if not commit_emails and isinstance(repos, list) and rem_int > 10:
                        owned = [r for r in repos if isinstance(r, dict) and not r.get("fork")][:2]
                        for repo in owned:
                            full_name = repo.get("full_name")
                            if not full_name:
                                continue
                            async with session.get(
                                f"https://api.github.com/repos/{full_name}/commits?per_page=5",
                                headers=gh_headers,
                                timeout=client_timeout,
                                proxy=proxy,
                            ) as c_resp:
                                if c_resp.status == 200:
                                    commits = await c_resp.json()
                                    if isinstance(commits, list):
                                        for c in commits:
                                            ca = ((c.get("commit") or {}).get("author") or {})
                                            em = (ca.get("email") or "").strip().lower()
                                            nm = (ca.get("name") or "").strip()
                                            if nm and nm not in commit_names:
                                                commit_names.append(nm)
                                            if em and EMAIL_RE.fullmatch(em):
                                                if em.endswith("users.noreply.github.com"):
                                                    if em not in noreply_emails:
                                                        noreply_emails.append(em)
                                                elif em not in commit_emails:
                                                    commit_emails.append(em)
                    if commit_emails:
                        gh_data["commit_emails"] = commit_emails[:10]
                    if noreply_emails:
                        gh_data["noreply_emails"] = noreply_emails[:5]
                    if commit_names:
                        gh_data["commit_author_names"] = commit_names[:5]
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

        # 8. Optional Apify public-data connectors (X/Twitter only; Instagram scraping disabled per policy)
        if APIFY_API_TOKEN:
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
    """Perform public Gravatar, MX, PGP keyserver, GitHub commit-email, and optional HIBP recon."""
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
        "generated_username_seeds": derive_seeds_from_email(clean),
        "gravatar_avatar_url": f"https://www.gravatar.com/avatar/{md5_hash}?d=404",
        "gravatar_profile": None,
        "mx_records": [],
        "mail_provider": "Unknown",
        "pgp_keys": [],
        "github_matches": [],
        "hibp_breaches": None,
    }

    headers = {"User-Agent": APP_USER_AGENT}
    async with aiohttp.ClientSession() as session:
        # 1. Gravatar public JSON
        try:
            async with session.get(
                f"https://en.gravatar.com/{sha256_hash}.json",
                headers=headers,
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
                        urls = [
                            f"{u.get('title', 'Link')}: {u.get('value')}"
                            for u in entry.get("urls", [])
                            if u.get("value")
                        ]
                        result["gravatar_profile"] = {
                            "displayName": entry.get("displayName"),
                            "preferredUsername": entry.get("preferredUsername"),
                            "currentLocation": entry.get("currentLocation"),
                            "aboutMe": entry.get("aboutMe"),
                            "profileUrl": entry.get("profileUrl"),
                            "thumbnailUrl": entry.get("thumbnailUrl"),
                            "accounts": accounts[:8],
                            "urls": urls[:8],
                        }
        except Exception:
            pass

        # 2. Domain MX lookup
        mx = await doh_lookup(session, domain, "MX", timeout, proxy)
        result["mx_records"] = mx
        result["mail_provider"] = detect_mail_provider(mx)

        # 3. Public PGP keyserver lookup (keys.openpgp.org + keyserver.ubuntu.com HKP)
        pgp_keys: list[dict] = []
        try:
            async with session.get(
                f"https://keys.openpgp.org/vks/v1/by-email/{quote_plus(clean)}",
                headers=headers,
                timeout=client_timeout,
                proxy=proxy,
            ) as resp:
                if resp.status == 200:
                    pgp_keys.append({
                        "source": "keys.openpgp.org",
                        "key_id": "Verified public key available",
                        "url": f"https://keys.openpgp.org/search?q={quote_plus(clean)}",
                    })
        except Exception:
            pass

        try:
            async with session.get(
                f"https://keyserver.ubuntu.com/pks/lookup?op=index&options=mr&search={quote_plus(clean)}",
                headers=headers,
                timeout=client_timeout,
                proxy=proxy,
            ) as resp:
                if resp.status == 200:
                    txt = await resp.text(errors="ignore")
                    current_key: dict | None = None
                    for line in txt.splitlines():
                        parts = line.split(":")
                        if line.startswith("pub:") and len(parts) >= 5:
                            created_ts = int(parts[4]) if parts[4].isdigit() else 0
                            created_str = datetime.fromtimestamp(created_ts, dt_timezone.utc).strftime("%Y-%m-%d") if created_ts else ""
                            current_key = {
                                "source": "keyserver.ubuntu.com",
                                "key_id": parts[1],
                                "created": created_str,
                                "uid": "",
                            }
                            pgp_keys.append(current_key)
                        elif line.startswith("uid:") and current_key is not None and not current_key.get("uid") and len(parts) >= 2:
                            current_key["uid"] = parts[1][:160]
                        if len(pgp_keys) >= 6:
                            break
        except Exception:
            pass
        result["pgp_keys"] = pgp_keys[:6]

        # 4. GitHub public commit-email & user search
        gh_headers = {**headers, "Accept": "application/vnd.github+json"}
        if GITHUB_TOKEN:
            gh_headers["Authorization"] = f"Bearer {GITHUB_TOKEN}"
        gh_matches: list[dict] = []
        try:
            async with session.get(
                f"https://api.github.com/search/users?q={quote_plus(clean)}+in:email&per_page=5",
                headers=gh_headers,
                timeout=client_timeout,
                proxy=proxy,
            ) as resp:
                if resp.status == 200:
                    for item in (await resp.json()).get("items", [])[:5]:
                        gh_matches.append({
                            "kind": "user_search",
                            "login": item.get("login", ""),
                            "url": item.get("html_url", ""),
                        })
        except Exception:
            pass

        try:
            async with session.get(
                f"https://api.github.com/search/commits?q={quote_plus(f'author-email:{clean}')}&per_page=5",
                headers=gh_headers,
                timeout=client_timeout,
                proxy=proxy,
            ) as resp:
                if resp.status == 200:
                    for item in (await resp.json()).get("items", [])[:5]:
                        author = item.get("author") or {}
                        repo = item.get("repository") or {}
                        gh_matches.append({
                            "kind": "commit_email",
                            "login": author.get("login") or ((item.get("commit") or {}).get("author") or {}).get("name", ""),
                            "repo": repo.get("full_name", ""),
                            "url": item.get("html_url", ""),
                        })
        except Exception:
            pass
        result["github_matches"] = gh_matches[:8]

        # 5. Optional HIBP check (only if user supplies an API key)
        key = hibp_key or HIBP_API_KEY
        if key:
            try:
                async with session.get(
                    f"https://haveibeenpwned.com/api/v3/breachedaccount/{quote_plus(clean)}?truncateResponse=true",
                    headers={"hibp-api-key": key, "user-agent": APP_USER_AGENT},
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


def _normalize_website_url(url: str | None) -> str:
    if not url:
        return ""
    u = url.strip().lower()
    if not u:
        return ""
    if not u.startswith(("http://", "https://")) and "." in u:
        u = "https://" + u
    try:
        parsed = urlparse(u)
        host = parsed.netloc.removeprefix("www.")
        path = parsed.path.rstrip("/")
        return f"{host}{path}" if host else ""
    except Exception:
        return ""


def _enrich_item_metadata_from_apis(item: dict, enrichments: dict) -> dict:
    """Return effective metadata for a FOUND item, merged with official API enrichment fields."""
    meta = dict(item.get("metadata") or {})
    plat = item.get("platform", "").lower()
    handle = item.get("username", "").lower()
    if plat == "github" and isinstance(enrichments.get("github"), dict):
        g = enrichments["github"]
        if str(g.get("login", "")).lower() == handle or not g.get("login"):
            if g.get("name") and not meta.get("display_name"):
                meta["display_name"] = str(g["name"])
            if g.get("bio") and not meta.get("bio"):
                meta["bio"] = str(g["bio"])
            if g.get("blog") and not meta.get("external_website"):
                meta["external_website"] = str(g["blog"])
    elif plat == "dev.to" and isinstance(enrichments.get("devto"), dict):
        dv = enrichments["devto"]
        if dv.get("name") and not meta.get("display_name"):
            meta["display_name"] = str(dv["name"])
        if dv.get("summary") and not meta.get("bio"):
            meta["bio"] = str(dv["summary"])
        if dv.get("website_url") and not meta.get("external_website"):
            meta["external_website"] = str(dv["website_url"])
    elif plat == "bluesky" and isinstance(enrichments.get("bluesky"), dict):
        b = enrichments["bluesky"]
        if b.get("displayName") and not meta.get("display_name"):
            meta["display_name"] = str(b["displayName"])
        if b.get("description") and not meta.get("bio"):
            meta["bio"] = str(b["description"])
    elif plat == "reddit" and isinstance(enrichments.get("reddit"), dict):
        r = enrichments["reddit"]
        if r.get("title") and not meta.get("display_name"):
            meta["display_name"] = str(r["title"])
        if r.get("public_description") and not meta.get("bio"):
            meta["bio"] = str(r["public_description"])
    return meta


def score_findings_with_evidence(username_recon: list[dict], enrichments: dict | None = None) -> list[dict]:
    """Compute confidence (HIGH/MEDIUM/LOW) and corroborating evidence list for every FOUND finding."""
    enrich = enrichments or {}
    now_ts = datetime.now(dt_timezone.utc).isoformat()
    found_items = [item for item in username_recon if item.get("status") == "FOUND"]

    eff_meta = {id(item): _enrich_item_metadata_from_apis(item, enrich) for item in found_items}
    evidence_map: dict[int, list[dict]] = {id(item): [] for item in found_items}

    def _add_ev(item: dict, kind: str, description: str, source_url: str, weight: int) -> None:
        lst = evidence_map[id(item)]
        if any(e["kind"] == kind and e["description"] == description for e in lst):
            return
        lst.append({
            "kind": kind,
            "description": description,
            "source_url": source_url,
            "timestamp_utc": item.get("checked_at_utc") or now_ts,
            "weight": weight,
        })

    # 1. Keybase verified cryptographic proofs
    kb = enrich.get("keybase") or {}
    kb_proofs = kb.get("verified_proofs") or []
    if kb_proofs:
        kb_url = f"https://keybase.io/{kb.get('username') or ''}"
        for item in found_items:
            p_low = item["platform"].lower()
            h_low = item["username"].lower()
            if p_low == "keybase":
                _add_ev(item, "keybase_proof", f"Keybase verified public proof(s): {len(kb_proofs)}", kb_url, 3)
            else:
                for proof in kb_proofs:
                    p_str = str(proof).lower()
                    if (p_low.split()[0] in p_str or p_low in p_str) and h_low in p_str:
                        _add_ev(item, "keybase_proof", f"Cryptographically verified in Keybase proof ({proof})", kb_url, 3)

    # 2. Pairwise corroboration across FOUND profiles
    for i in range(len(found_items)):
        a = found_items[i]
        ma = eff_meta[id(a)]
        a_url = (a.get("final_url") or a.get("url") or "").lower().rstrip("/")

        # rel="me" links pointing to another found profile
        rel_me_links = [x.strip() for x in (ma.get("public_links") or "").split(",") if x.strip()]
        same_as_links = [x.strip() for x in (ma.get("ld_sameAs") or "").split(",") if x.strip()]
        a_web = _normalize_website_url(ma.get("external_website"))
        a_bio = (ma.get("bio") or "").strip().lower()
        a_name = (ma.get("display_name") or ma.get("ld_name") or "").strip().lower()
        a_hash = ma.get("avatar_ahash")

        for j in range(i + 1, len(found_items)):
            b = found_items[j]
            mb = eff_meta[id(b)]
            b_url = (b.get("final_url") or b.get("url") or "").lower().rstrip("/")
            b_rel_me = [x.strip() for x in (mb.get("public_links") or "").split(",") if x.strip()]
            b_same_as = [x.strip() for x in (mb.get("ld_sameAs") or "").split(",") if x.strip()]
            b_web = _normalize_website_url(mb.get("external_website"))
            b_bio = (mb.get("bio") or "").strip().lower()
            b_name = (mb.get("display_name") or mb.get("ld_name") or "").strip().lower()
            b_hash = mb.get("avatar_ahash")

            # Avatar perceptual hash
            if a_hash and b_hash and hamming_distance_hex(a_hash, b_hash) <= 4:
                dist = hamming_distance_hex(a_hash, b_hash)
                _add_ev(a, "avatar_ahash", f"Matching avatar perceptual hash with {b['platform']} (aHash distance {dist})", b.get("final_url", ""), 3)
                _add_ev(b, "avatar_ahash", f"Matching avatar perceptual hash with {a['platform']} (aHash distance {dist})", a.get("final_url", ""), 3)

            # Same bio text
            if len(a_bio) >= 18 and len(b_bio) >= 18 and (a_bio == b_bio or a_bio[:32] in b_bio or b_bio[:32] in a_bio):
                _add_ev(a, "shared_bio", f"Matching bio text with {b['platform']}", b.get("final_url", ""), 2)
                _add_ev(b, "shared_bio", f"Matching bio text with {a['platform']}", a.get("final_url", ""), 2)

            # Same linked website
            if a_web and b_web and a_web == b_web:
                _add_ev(a, "shared_website", f"Shares linked website '{a_web}' with {b['platform']}", b.get("final_url", ""), 2)
                _add_ev(b, "shared_website", f"Shares linked website '{b_web}' with {a['platform']}", a.get("final_url", ""), 2)

            # Same display name (non-trivial)
            if len(a_name) >= 3 and a_name == b_name:
                _add_ev(a, "shared_display_name", f"Same display name '{a_name}' on {b['platform']}", b.get("final_url", ""), 1)
                _add_ev(b, "shared_display_name", f"Same display name '{b_name}' on {a['platform']}", a.get("final_url", ""), 1)

            # rel="me" backlinks
            if any(b_url and b_url in link.lower() for link in rel_me_links):
                _add_ev(a, "rel_me", f"Links via rel=\"me\" to {b['platform']}", b.get("final_url", ""), 3)
                _add_ev(b, "rel_me", f"Verified via rel=\"me\" link from {a['platform']}", a.get("final_url", ""), 3)
            if any(a_url and a_url in link.lower() for link in b_rel_me):
                _add_ev(b, "rel_me", f"Links via rel=\"me\" to {a['platform']}", a.get("final_url", ""), 3)
                _add_ev(a, "rel_me", f"Verified via rel=\"me\" link from {b['platform']}", b.get("final_url", ""), 3)

            # Direct cross-links (sameAs / bio URL / external_website)
            a_all_links = " ".join(same_as_links + [ma.get("bio") or "", ma.get("external_website") or ""]).lower()
            b_all_links = " ".join(b_same_as + [mb.get("bio") or "", mb.get("external_website") or ""]).lower()
            if b_url and b_url in a_all_links:
                _add_ev(a, "cross_link", f"Cross-links directly to {b['platform']}", b.get("final_url", ""), 3)
                _add_ev(b, "cross_link", f"Cross-linked from {a['platform']}", a.get("final_url", ""), 3)
            if a_url and a_url in b_all_links:
                _add_ev(b, "cross_link", f"Cross-links directly to {a['platform']}", a.get("final_url", ""), 3)
                _add_ev(a, "cross_link", f"Cross-linked from {b['platform']}", b.get("final_url", ""), 3)

    # 3. GitHub twitter_username cross-link
    gh = enrich.get("github") or {}
    gh_tw = (gh.get("twitter_username") or "").strip().lstrip("@").lower()
    if gh_tw:
        gh_item = next((x for x in found_items if x["platform"].lower() == "github"), None)
        tw_item = next((x for x in found_items if "twitter" in x["platform"].lower() and x["username"].lower() == gh_tw), None)
        if gh_item and tw_item:
            _add_ev(gh_item, "cross_link", f"GitHub API twitter_username links to @{gh_tw}", tw_item.get("final_url", ""), 3)
            _add_ev(tw_item, "cross_link", f"Linked from GitHub API twitter_username", gh_item.get("final_url", ""), 3)

    # 4. Finalize score -> confidence & verification_state
    for item in found_items:
        ev_list = evidence_map[id(item)]
        total_weight = sum(int(e.get("weight", 1)) for e in ev_list)
        item["evidence"] = ev_list
        if total_weight == 0:
            item["confidence"] = "LOW"
            item["verification_state"] = "UNVERIFIED"
        elif total_weight == 1:
            item["confidence"] = "LOW"
            item["verification_state"] = "CORROBORATED"
        elif total_weight == 2:
            item["confidence"] = "MEDIUM"
            item["verification_state"] = "CORROBORATED"
        else:
            item["confidence"] = "HIGH"
            item["verification_state"] = "CORROBORATED"

    return username_recon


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


def extract_target_fingerprints(anchor: dict) -> dict:
    """Extract pivotable digital fingerprints from a single locked profile's metadata."""
    meta = anchor.get("metadata") or {}
    anchor_platform = anchor.get("platform", "")
    anchor_handle = (anchor.get("username") or anchor.get("handle") or "").strip()
    anchor_url = (anchor.get("final_url") or anchor.get("url") or "").strip()
    display_name = (meta.get("display_name") or meta.get("ld_name") or "").strip()

    raw_bio = (
        meta.get("bio")
        or meta.get("ld_description")
        or meta.get("og:description")
        or meta.get("description")
        or ""
    ).strip()
    bio_clean = re.sub(r"\s+", " ", raw_bio).strip()
    bio_snippet = bio_clean[:70].strip() if len(bio_clean) >= 16 else ""

    avatar_ahash = (meta.get("avatar_ahash") or "").strip()
    avatar_url = (meta.get("avatar_url") or "").strip()

    links: list[str] = []
    seen_links: set[str] = set()

    def _add_link(raw_u: str) -> None:
        u = (raw_u or "").strip()
        if u.startswith(("http://", "https://")) and u.lower() not in seen_links:
            seen_links.add(u.lower())
            links.append(u)

    for key in ("external_website", "public_links", "ld_sameAs"):
        val = meta.get(key) or ""
        for part in str(val).split(","):
            _add_link(part)
    for found_u in URL_RE.findall(bio_clean):
        _add_link(found_u)

    emails: list[str] = []
    seen_emails: set[str] = set()
    for em_raw in (meta.get("public_mailto") or "").split(","):
        em = em_raw.strip().lower()
        if EMAIL_RE.fullmatch(em) and em not in seen_emails:
            seen_emails.add(em)
            emails.append(em)
    for em in EMAIL_RE.findall(bio_clean):
        em_low = em.strip().lower()
        if em_low not in seen_emails:
            seen_emails.add(em_low)
            emails.append(em_low)

    mentioned_handles: list[str] = []
    seen_handles: set[str] = set()
    anchor_low = anchor_handle.lower()
    for h in MENTION_RE.findall(bio_clean):
        h_low = h.strip().lower()
        if h_low and h_low != anchor_low and h_low not in RESERVED_SOCIAL_SLUGS and h_low not in seen_handles:
            seen_handles.add(h_low)
            mentioned_handles.append(h.strip())

    return {
        "anchor_platform": anchor_platform,
        "anchor_handle": anchor_handle,
        "anchor_url": anchor_url,
        "display_name": display_name,
        "bio_snippet": bio_snippet,
        "avatar_ahash": avatar_ahash,
        "avatar_url": avatar_url,
        "links": links,
        "emails": emails,
        "mentioned_handles": mentioned_handles,
    }


def score_candidate_against_anchor(candidate: dict, fp: dict) -> tuple[int, list[str]]:
    """Score a FOUND candidate (0-100) against a locked anchor's fingerprints with transparent reasons."""
    meta = candidate.get("metadata") or {}
    score = 0
    reasons: list[str] = []

    anchor_url = (fp.get("anchor_url") or "").strip().lower().rstrip("/")
    cand_url = (candidate.get("final_url") or candidate.get("url") or "").strip().lower().rstrip("/")

    # 1. Avatar perceptual hash
    fp_hash = (fp.get("avatar_ahash") or "").strip()
    cand_hash = (meta.get("avatar_ahash") or "").strip()
    if fp_hash and cand_hash:
        dist = hamming_distance_hex(fp_hash, cand_hash)
        if dist <= 4:
            score += 45
            reasons.append(f"Matching avatar perceptual hash (aHash distance {dist}, +45)")
        elif dist <= 10:
            score += 20
            reasons.append(f"Similar avatar perceptual hash (aHash distance {dist}, +20)")

    # 2. Direct backlink to anchor_url
    cand_link_blob = " ".join([
        meta.get("public_links") or "",
        meta.get("ld_sameAs") or "",
        meta.get("external_website") or "",
        meta.get("bio") or "",
        meta.get("ld_description") or "",
    ]).lower()
    if anchor_url and cand_url != anchor_url and anchor_url in cand_link_blob:
        score += 35
        reasons.append(f"Direct backlink to anchor {fp.get('anchor_url')} (+35)")

    # 3. Shared outbound link
    fp_norm_links = {_normalize_website_url(u) for u in (fp.get("links") or [])}
    fp_norm_links.discard("")
    if anchor_url:
        fp_norm_links.discard(_normalize_website_url(anchor_url))
    cand_links_raw = []
    for key in ("public_links", "ld_sameAs", "external_website"):
        cand_links_raw.extend(part.strip() for part in str(meta.get(key) or "").split(",") if part.strip())
    cand_links_raw.extend(URL_RE.findall(meta.get("bio") or ""))
    cand_norm_links = {_normalize_website_url(u) for u in cand_links_raw}
    cand_norm_links.discard("")
    shared_links = sorted(fp_norm_links & cand_norm_links)
    if shared_links:
        score += 25
        reasons.append(f"Shared outbound link: {', '.join(shared_links[:2])} (+25)")

    # 4. Shared public email
    fp_emails = {e.strip().lower() for e in (fp.get("emails") or []) if e.strip()}
    cand_emails = {
        e.strip().lower()
        for e in (meta.get("public_mailto") or "").split(",")
        if EMAIL_RE.fullmatch(e.strip())
    }
    cand_emails.update(e.lower() for e in EMAIL_RE.findall(meta.get("bio") or ""))
    shared_emails = sorted(fp_emails & cand_emails)
    if shared_emails:
        score += 40
        reasons.append(f"Shared public email: {', '.join(shared_emails[:2])} (+40)")

    # 5. Bio phrase overlap
    fp_bio = re.sub(r"\s+", " ", (fp.get("bio_snippet") or "").strip()).lower()
    cand_bio = re.sub(r"\s+", " ", (meta.get("bio") or meta.get("ld_description") or "").strip()).lower()
    if len(fp_bio) >= 16 and len(cand_bio) >= 16:
        fp_words = {w for w in re.findall(r"[a-z0-9]{3,}", fp_bio)}
        cand_words = {w for w in re.findall(r"[a-z0-9]{3,}", cand_bio)}
        if fp_bio[:28] in cand_bio or cand_bio[:28] in fp_bio or len(fp_words & cand_words) >= 4:
            score += 25
            reasons.append("Bio phrase overlap (+25)")

    # 6. Exact display name match
    fp_name = (fp.get("display_name") or "").strip().lower()
    cand_name = (meta.get("display_name") or meta.get("ld_name") or "").strip().lower()
    if len(fp_name) >= 3 and cand_name == fp_name:
        score += 15
        reasons.append(f"Exact display name match '{fp.get('display_name')}' (+15)")

    return min(100, score), reasons


async def _run_fingerprint_google_dorks(
    fp: dict,
    timeout: int,
    proxy: str | None = None,
) -> list[dict]:
    """Query Google Custom Search API (when configured) for extracted target fingerprints."""
    if not GOOGLE_API_KEY or not GOOGLE_CX:
        return []

    queries: list[tuple[str, str]] = []
    handle = (fp.get("anchor_handle") or "").strip()
    display_name = (fp.get("display_name") or "").strip()
    bio_snippet = (fp.get("bio_snippet") or "").strip()

    if handle:
        queries.append(("Exact Handle Mention", f'"{handle}"'))
    if display_name and handle and display_name.lower() != handle.lower():
        queries.append(("Name + Handle", f'"{display_name}" "{handle}"'))
    if bio_snippet:
        queries.append(("Bio Snippet", f'"{bio_snippet}"'))
    for em in (fp.get("emails") or [])[:2]:
        queries.append(("Extracted Email", f'"{em}"'))

    if not queries:
        return []

    results: list[dict] = []
    endpoint = "https://www.googleapis.com/customsearch/v1"
    client_timeout = aiohttp.ClientTimeout(total=timeout)
    async with aiohttp.ClientSession() as session:
        for category, query in queries:
            params = {"key": GOOGLE_API_KEY, "cx": GOOGLE_CX, "q": query, "num": 5}
            try:
                async with session.get(endpoint, params=params, timeout=client_timeout, proxy=proxy) as resp:
                    if resp.status != 200:
                        continue
                    payload = await resp.json()
                    for item in payload.get("items", []):
                        results.append({
                            "category": category,
                            "query": query,
                            "title": item.get("title", ""),
                            "link": item.get("link", ""),
                            "snippet": item.get("snippet", "").replace("\n", " ").strip(),
                        })
            except Exception:
                pass
    return results


async def pivot_on_fingerprints(
    fingerprints: dict,
    all_candidates: list[dict],
    sites: dict,
    concurrency: int = 6,
    timeout: int = 12,
    proxy: str | None = None,
) -> dict:
    """Score existing FOUND candidates, scan up to 3 bio @handles, and run fingerprint Google dorks."""
    found_candidates = [c for c in all_candidates if c.get("status") == "FOUND"]
    scored_matches: list[dict] = []
    for cand in found_candidates:
        score, reasons = score_candidate_against_anchor(cand, fingerprints)
        scored_matches.append({
            "platform": cand.get("platform", ""),
            "username": cand.get("username") or cand.get("handle") or "",
            "final_url": cand.get("final_url") or cand.get("url") or "",
            "status": cand.get("status", "FOUND"),
            "match_score": score,
            "match_reasons": reasons,
            "is_anchor": (
                (cand.get("final_url") or cand.get("url") or "").strip().lower().rstrip("/")
                == (fingerprints.get("anchor_url") or "").strip().lower().rstrip("/")
                and cand.get("platform", "").lower() == (fingerprints.get("anchor_platform") or "").lower()
            ),
            "checked_at_utc": cand.get("checked_at_utc") or datetime.now(dt_timezone.utc).isoformat(),
            "metadata": cand.get("metadata") or {},
        })
    scored_matches.sort(key=lambda x: (x["is_anchor"], x["match_score"]), reverse=True)

    already_checked = {
        str(c.get("username") or c.get("handle") or "").strip().lower()
        for c in all_candidates
    }
    if fingerprints.get("anchor_handle"):
        already_checked.add(fingerprints["anchor_handle"].strip().lower())

    secondary_handles = [
        h for h in (fingerprints.get("mentioned_handles") or [])
        if h.strip() and h.strip().lower() not in already_checked
    ][:3]

    secondary_recon: list[dict] = []
    if secondary_handles and sites:
        secondary_recon = await run_username_recon(
            usernames=secondary_handles,
            sites=sites,
            concurrency=concurrency,
            timeout=timeout,
            extract_meta=True,
            proxy=proxy,
            seed_sources={h.lower(): "pivoted" for h in secondary_handles},
            depth=1,
        )
        for sec in secondary_recon:
            if sec.get("status") == "FOUND":
                s_score, s_reasons = score_candidate_against_anchor(sec, fingerprints)
                sec["match_score"] = s_score
                sec["match_reasons"] = s_reasons

    fingerprint_dorks = await _run_fingerprint_google_dorks(fingerprints, timeout=timeout, proxy=proxy)

    return {
        "fingerprints": fingerprints,
        "scored_matches": scored_matches,
        "secondary_handle_recon": secondary_recon,
        "fingerprint_dorks": fingerprint_dorks,
    }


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
        if item.get("status") != "FOUND":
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
            ig = enrich.get("instagram_business_discovery") or {}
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


def build_phone_manual_dorks(e164: str, intl: str, national: str) -> list[dict]:
    """Generate Google dork queries in multiple formats as manual-review links (no scraping)."""
    digits_national = re.sub(r"\D", "", national)
    digits_e164 = re.sub(r"\D", "", e164)
    queries = [
        ("E.164 Exact", f'"{e164}"'),
        ("International Format", f'"{intl}"'),
        ("National Format", f'"{national}"'),
        ("Digits Only", f'"{digits_national}"' if digits_national else f'"{digits_e164}"'),
        ("Multi-Format Social & Paste", f'("{e164}" OR "{intl}" OR "{national}") (site:github.com OR site:linkedin.com OR site:x.com OR site:pastebin.com)'),
    ]
    out: list[dict] = []
    seen_q: set[str] = set()
    for label, q in queries:
        if not q.strip() or q in seen_q:
            continue
        seen_q.add(q)
        out.append({
            "label": label,
            "query": q,
            "url": f"https://www.google.com/search?q={quote_plus(q)}",
            "manual_review": True,
        })
    return out


def run_phone_recon(raw_phone: str) -> dict:
    """Parse and inspect public numbering metadata for an E.164 phone number."""
    try:
        parsed = phonenumbers.parse(raw_phone, None)
        is_valid = phonenumbers.is_valid_number(parsed)
        is_possible = phonenumbers.is_possible_number(parsed)
        if not is_valid:
            return {
                "raw_input": raw_phone,
                "valid": False,
                "possible": is_possible,
                "error": "Invalid phone number. Include country code (e.g., +919876543210).",
            }

        e164 = phonenumbers.format_number(parsed, phonenumbers.PhoneNumberFormat.E164)
        intl = phonenumbers.format_number(parsed, phonenumbers.PhoneNumberFormat.INTERNATIONAL)
        national = phonenumbers.format_number(parsed, phonenumbers.PhoneNumberFormat.NATIONAL)
        line_type_code = phonenumbers.number_type(parsed)

        line_type_map = {
            phonenumbers.PhoneNumberType.MOBILE: "Mobile",
            phonenumbers.PhoneNumberType.FIXED_LINE: "Fixed Line",
            phonenumbers.PhoneNumberType.FIXED_LINE_OR_MOBILE: "Fixed Line or Mobile",
            phonenumbers.PhoneNumberType.VOIP: "VoIP",
            phonenumbers.PhoneNumberType.TOLL_FREE: "Toll-Free",
            phonenumbers.PhoneNumberType.PREMIUM_RATE: "Premium Rate",
            phonenumbers.PhoneNumberType.SHARED_COST: "Shared Cost",
            phonenumbers.PhoneNumberType.PERSONAL_NUMBER: "Personal Number",
            phonenumbers.PhoneNumberType.UAN: "UAN",
            phonenumbers.PhoneNumberType.PAGER: "Pager",
            phonenumbers.PhoneNumberType.VOICEMAIL: "Voicemail",
        }

        return {
            "raw_input": raw_phone,
            "e164": e164,
            "international": intl,
            "national": national,
            "valid": is_valid,
            "possible": is_possible,
            "region": geocoder.description_for_number(parsed, "en") or "Unknown",
            "carrier": carrier.name_for_number(parsed, "en") or "Unknown / VoIP",
            "line_type": line_type_map.get(line_type_code, "Other / Unknown"),
            "timezones": list(pn_timezone.time_zones_for_number(parsed)),
            "manual_review_dorks": build_phone_manual_dorks(e164, intl, national),
        }
    except phonenumbers.NumberParseException as exc:
        return {"error": str(exc)}


def build_entity_graph(report: dict) -> dict:
    """Build a structured entity graph (person -> accounts -> emails -> domains -> phone) with provenance."""
    target_dict = report.get("target") or {}
    now_ts = report.get("generated_at_utc") or datetime.now(dt_timezone.utc).isoformat()
    names = list(target_dict.get("names") or [])
    usernames = list(target_dict.get("known_usernames") or [])
    person_label = ", ".join(names) if names else (", ".join(usernames) if usernames else "Target")

    found_accounts = [r for r in report.get("username_recon", []) if r.get("status") == "FOUND"]
    accounts_nodes = [
        {
            "platform": a.get("platform", ""),
            "username": a.get("username", ""),
            "confirmed": bool(a.get("confirmed", False)),
            "source_url": a.get("final_url") or a.get("url") or "",
            "timestamp_utc": a.get("checked_at_utc") or now_ts,
            "confidence": a.get("confidence", "LOW"),
            "verification_state": a.get("verification_state", "UNVERIFIED"),
            "evidence": a.get("evidence") or [],
        }
        for a in found_accounts
    ]

    email_nodes: list[dict] = []
    seen_emails: set[str] = set()
    email_r = report.get("email_recon") or {}
    if email_r.get("email"):
        em = email_r["email"].lower()
        seen_emails.add(em)
        email_nodes.append({
            "email": em,
            "source_url": (email_r.get("gravatar_profile") or {}).get("profileUrl") or f"mailto:{em}",
            "timestamp_utc": now_ts,
            "confidence": "HIGH",
            "evidence": [f"Direct email recon (provider: {email_r.get('mail_provider', 'Unknown')})"],
        })
    for em in target_dict.get("emails") or []:
        low = em.lower()
        if low not in seen_emails:
            seen_emails.add(low)
            email_nodes.append({
                "email": low,
                "source_url": f"mailto:{low}",
                "timestamp_utc": now_ts,
                "confidence": "MEDIUM",
                "evidence": ["Extracted from confirmed target profile or GitHub commits"],
            })

    domain_nodes: list[dict] = []
    seen_domains: set[str] = set()
    dom_r = report.get("domain_recon") or {}
    if dom_r.get("domain"):
        d = dom_r["domain"].lower()
        seen_domains.add(d)
        domain_nodes.append({
            "domain": d,
            "source_url": f"https://{d}",
            "timestamp_utc": now_ts,
            "confidence": "HIGH",
            "evidence": ["Direct domain recon (DNS/RDAP/crt.sh)"],
        })
    for d in target_dict.get("domains") or []:
        low = d.lower()
        if low not in seen_domains:
            seen_domains.add(low)
            domain_nodes.append({
                "domain": low,
                "source_url": f"https://{low}",
                "timestamp_utc": now_ts,
                "confidence": "MEDIUM",
                "evidence": ["Extracted from confirmed target profile links/website"],
            })

    phone_nodes: list[dict] = []
    ph = report.get("phone_recon") or {}
    if ph.get("e164"):
        phone_nodes.append({
            "phone": ph["e164"],
            "region": ph.get("region", "Unknown"),
            "carrier": ph.get("carrier", "Unknown"),
            "line_type": ph.get("line_type", "Unknown"),
            "source_url": f"tel:{ph['e164']}",
            "timestamp_utc": now_ts,
            "confidence": "HIGH" if ph.get("valid") else "LOW",
            "evidence": [f"libphonenumber metadata (valid={ph.get('valid')}, region={ph.get('region')})"],
        })

    edges: list[dict] = []
    for acc in accounts_nodes:
        edges.append({"from": person_label, "relation": "owns_account", "to": f"{acc['platform']}:@{acc['username']}"})
    for em in email_nodes:
        edges.append({"from": person_label, "relation": "associated_email", "to": em["email"]})
    for dm in domain_nodes:
        edges.append({"from": person_label, "relation": "associated_domain", "to": dm["domain"]})
    for pn in phone_nodes:
        edges.append({"from": person_label, "relation": "associated_phone", "to": pn["phone"]})

    return {
        "person": {
            "label": person_label,
            "names": names,
            "known_usernames": usernames,
        },
        "accounts": accounts_nodes,
        "emails": email_nodes,
        "domains": domain_nodes,
        "phones": phone_nodes,
        "edges": edges,
    }


def render_console_report(report: dict, show_all: bool = False, accounts_only_used: bool = False) -> None:
    """Render reconnaissance results to the terminal using Rich tables (defaulting to FOUND only)."""
    user_results = report.get("username_recon", [])
    if user_results:
        found_rows = [r for r in user_results if r.get("status") == "FOUND"]
        inconclusive_rows = [r for r in user_results if r.get("status") == "INCONCLUSIVE"]
        failed_rows = [r for r in user_results if r.get("status") in ("NOT_FOUND", "ERROR")]

        console.print(
            f"[bold]Scan Summary:[/bold] [green]{len(found_rows)} FOUND[/green] | "
            f"[yellow]{len(inconclusive_rows)} Needs manual review[/yellow] | "
            f"[dim]{len(failed_rows)} Not found / Error[/dim]"
        )

        rows_to_show = list(found_rows)
        if show_all:
            rows_to_show.extend(failed_rows)

        if rows_to_show:
            table = Table(title="Username Reconnaissance (Confirmed Public Profiles)" if not show_all else "Username Reconnaissance (All Checks)")
            table.add_column("Handle", style="cyan")
            table.add_column("Category", style="magenta")
            table.add_column("Platform", style="bold")
            table.add_column("Status")
            table.add_column("Confidence")
            table.add_column("URL")
            for item in rows_to_show:
                status = item["status"]
                style = "green" if status == "FOUND" else ("red" if status == "ERROR" else "dim")
                conf = item.get("confidence", "LOW")
                vstate = item.get("verification_state", "")
                conf_label = "UNVERIFIED [LOW]" if (status == "FOUND" and vstate == "UNVERIFIED") else conf
                meta = item.get("metadata") or {}
                stats_parts = []
                if meta.get("public_followers"):
                    stats_parts.append(
                        f"Followers: {meta['public_followers']} | Following: {meta.get('public_following', '?')} | Posts: {meta.get('public_posts', '?')}"
                    )
                elif meta.get("bio"):
                    stats_parts.append(meta["bio"][:90])
                ev_list = item.get("evidence") or []
                if ev_list:
                    stats_parts.append("Why: " + "; ".join(e["description"] for e in ev_list[:2]))
                url_col = item["final_url"] + (f"\n[dim]{' | '.join(stats_parts)}[/dim]" if stats_parts else "")
                table.add_row(
                    item.get("username", ""),
                    item.get("category", "General"),
                    item["platform"],
                    f"[{style}]{status}[/{style}]",
                    conf_label,
                    url_col,
                )
            console.print(table)
        else:
            console.print("[dim]No FOUND public profiles matched.[/dim]")

        if inconclusive_rows:
            console.print(
                f"\n[yellow]Needs manual review ({len(inconclusive_rows)} INCONCLUSIVE — not counted as findings):[/yellow]"
            )
            for item in inconclusive_rows:
                console.print(f"  • {item['platform']} (@{item['username']}): {item['final_url']} — [dim]{item.get('reason', 'Manual review')}[/dim]")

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
            em_table.add_row("Seed Usernames", ", ".join(email_r.get("generated_username_seeds", [])) or "None")
            em_table.add_row("Gravatar", json.dumps(email_r.get("gravatar_profile")) if email_r.get("gravatar_profile") else "No public Gravatar profile")
            pgp = email_r.get("pgp_keys") or []
            em_table.add_row("PGP Keyservers", ", ".join(f"{k.get('source')}:{k.get('key_id')}" for k in pgp) or "None found")
            ghm = email_r.get("github_matches") or []
            em_table.add_row("GitHub Email Matches", ", ".join(f"{m.get('login')} ({m.get('kind')})" for m in ghm) or "None found")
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
            for k in ("e164", "international", "national", "valid", "possible", "region", "carrier", "line_type"):
                phone_table.add_row(k, str(phone.get(k, "")))
            phone_table.add_row("timezones", ", ".join(phone.get("timezones", [])))
            for d in phone.get("manual_review_dorks", []):
                phone_table.add_row(f"Manual Dork ({d['label']})", f"{d['query']}\n[dim]{d['url']}[/dim]")
        console.print(phone_table)

    pivot_data = report.get("target_pivot")
    if pivot_data:
        fp = pivot_data.get("fingerprints") or {}
        p_table = Table(title=f"Target-Lock Pivot Dossier (Anchor: {fp.get('anchor_platform', '')} @{fp.get('anchor_handle', '')})")
        p_table.add_column("Platform", style="bold")
        p_table.add_column("Handle", style="cyan")
        p_table.add_column("Score", style="green", justify="right")
        p_table.add_column("Match Reasons")
        p_table.add_column("Source URL")
        for sm in pivot_data.get("scored_matches", []):
            score_txt = "ANCHOR" if sm.get("is_anchor") else f"{sm.get('match_score', 0)}%"
            reasons_txt = "; ".join(sm.get("match_reasons") or []) or "No shared fingerprints"
            p_table.add_row(sm.get("platform", ""), f"@{sm.get('username', '')}", score_txt, reasons_txt, sm.get("final_url", ""))
        console.print(p_table)

        sec_found = [s for s in pivot_data.get("secondary_handle_recon", []) if s.get("status") == "FOUND"]
        if sec_found:
            s_table = Table(title="Secondary @Handle Recon Hits (from Locked Bio)")
            s_table.add_column("Handle", style="cyan")
            s_table.add_column("Platform", style="bold")
            s_table.add_column("Score", justify="right")
            s_table.add_column("URL")
            for s in sec_found:
                s_table.add_row(f"@{s.get('username', '')}", s.get("platform", ""), f"{s.get('match_score', 0)}%", s.get("final_url", ""))
            console.print(s_table)

        fp_dorks = pivot_data.get("fingerprint_dorks") or []
        if fp_dorks:
            fd_table = Table(title="Fingerprint Google Custom Search Dorks")
            fd_table.add_column("Category", style="cyan")
            fd_table.add_column("Title")
            fd_table.add_column("Link")
            for d in fp_dorks:
                fd_table.add_row(d.get("category", ""), d.get("title", ""), d.get("link", ""))
            console.print(fd_table)

    graph = report.get("entity_graph") or build_entity_graph(report)
    person_label = (graph.get("person") or {}).get("label") or "Target"
    tree = Tree(f"[bold cyan]Entity Graph: {person_label}[/bold cyan]")
    acc_branch = tree.add(f"[green]Accounts ({len(graph.get('accounts', []))})[/green]")
    for a in graph.get("accounts", []):
        tag = "CONFIRMED" if a.get("confirmed") else a.get("confidence", "LOW")
        acc_branch.add(f"{a['platform']} (@{a['username']}) [{tag}] — {a['source_url']}")
    em_branch = tree.add(f"[cyan]Emails ({len(graph.get('emails', []))})[/cyan]")
    for em in graph.get("emails", []):
        em_branch.add(f"{em['email']} [{em['confidence']}]")
    dom_branch = tree.add(f"[magenta]Domains ({len(graph.get('domains', []))})[/magenta]")
    for dm in graph.get("domains", []):
        dom_branch.add(f"{dm['domain']} [{dm['confidence']}]")
    ph_branch = tree.add(f"[yellow]Phone ({len(graph.get('phones', []))})[/yellow]")
    for pn in graph.get("phones", []):
        ph_branch.add(f"{pn['phone']} ({pn['region']}, {pn['carrier']}, {pn['line_type']})")
    console.print(tree)

    timeline = report.get("timeline") or []
    if timeline:
        t_table = Table(title="Scan Timeline")
        t_table.add_column("Timestamp (UTC)", style="dim")
        t_table.add_column("Stage", style="cyan")
        t_table.add_column("Detail")
        for ev in timeline:
            t_table.add_row(ev.get("timestamp_utc", ""), ev.get("stage", ""), ev.get("detail", ""))
        console.print(t_table)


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
    """Write JSON and HTML reports to the output directory with provenance, entity graph, timeline, scope & disclaimer."""
    os.makedirs(out_dir, exist_ok=True)
    ts = datetime.now(dt_timezone.utc).strftime("%Y%m%d_%H%M%S")
    safe = "".join(c if c.isalnum() else "_" for c in target_label).strip("_") or "target"

    if "entity_graph" not in report or not report["entity_graph"]:
        report["entity_graph"] = build_entity_graph(report)
    if "disclaimer" not in report:
        report["disclaimer"] = DISCLAIMER_TEXT

    json_path = os.path.join(out_dir, f"osint_{safe}_{ts}.json")
    html_path = os.path.join(out_dir, f"osint_{safe}_{ts}.html")

    with open(json_path, "w", encoding="utf-8") as f:
        json.dump(report, f, indent=2)

    esc = html.escape
    found_items = [r for r in report.get("username_recon", []) if r.get("status") == "FOUND"]
    inconclusive_items = [r for r in report.get("username_recon", []) if r.get("status") == "INCONCLUSIVE"]
    failed_items = [r for r in report.get("username_recon", []) if r.get("status") in ("NOT_FOUND", "ERROR")]

    def _build_rows(items: list[dict]) -> str:
        rows = []
        for item in items:
            status = item.get("status", "")
            status_cls = "found" if status == "FOUND" else ("warn" if status == "INCONCLUSIVE" else "muted")
            conf = item.get("confidence", "LOW")
            vstate = item.get("verification_state", "")
            conf_label = "UNVERIFIED [LOW]" if (status == "FOUND" and vstate == "UNVERIFIED") else conf
            ev_list = item.get("evidence") or []
            ev_html = "<br>".join(
                f"• {esc(e.get('description', ''))} (<a href='{esc(e.get('source_url', ''))}' target='_blank' rel='noopener'>source</a>, {esc(e.get('timestamp_utc', ''))})"
                for e in ev_list
            ) or esc(item.get("reason") or "No corroborating evidence")
            src_url = item.get("final_url") or item.get("url") or ""
            checked_at = item.get("checked_at_utc") or report.get("generated_at_utc", "")
            rows.append(
                f"<tr>"
                f"<td>{esc(item.get('username', ''))} <small class='muted'>({esc(item.get('seed_source', 'seed'))}, d{item.get('depth', 0)})</small></td>"
                f"<td>{esc(item.get('platform', ''))}</td>"
                f"<td class='{status_cls}'>{esc(status)}</td>"
                f"<td>{esc(conf_label)}</td>"
                f"<td><a href='{esc(src_url)}' target='_blank' rel='noopener'>{esc(src_url)}</a></td>"
                f"<td><small>{esc(checked_at)}</small></td>"
                f"<td><small>{ev_html}</small></td>"
                f"</tr>"
            )
        return "".join(rows)

    found_rows_html = _build_rows(found_items)
    inconclusive_rows_html = _build_rows(inconclusive_items)
    failed_rows_html = _build_rows(failed_items)

    graph = report.get("entity_graph") or {}
    graph_html = (
        f"<p><strong>Person:</strong> {esc((graph.get('person') or {}).get('label', target_label))}</p>"
        f"<ul>"
        f"<li><strong>Accounts ({len(graph.get('accounts', []))}):</strong> "
        + (", ".join(f"{esc(a['platform'])} (@{esc(a['username'])}, {esc(a['confidence'])})" for a in graph.get("accounts", [])) or "None")
        + "</li>"
        f"<li><strong>Emails ({len(graph.get('emails', []))}):</strong> "
        + (", ".join(esc(e["email"]) for e in graph.get("emails", [])) or "None")
        + "</li>"
        f"<li><strong>Domains ({len(graph.get('domains', []))}):</strong> "
        + (", ".join(esc(d["domain"]) for d in graph.get("domains", [])) or "None")
        + "</li>"
        f"<li><strong>Phones ({len(graph.get('phones', []))}):</strong> "
        + (", ".join(f"{esc(p['phone'])} ({esc(p['region'])})" for p in graph.get("phones", [])) or "None")
        + "</li>"
        f"</ul>"
    )

    timeline_rows = "".join(
        f"<tr><td><small>{esc(ev.get('timestamp_utc', ''))}</small></td><td>{esc(ev.get('stage', ''))}</td><td>{esc(ev.get('detail', ''))}</td></tr>"
        for ev in report.get("timeline", [])
    )

    scope = report.get("scan_scope") or {}
    scope_html = ", ".join(f"<strong>{esc(k)}:</strong> {esc(str(v))}" for k, v in scope.items() if v not in ("", None)) or esc(target_label)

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

    pivot_data = report.get("target_pivot")
    if pivot_data:
        fp = pivot_data.get("fingerprints") or {}
        pivot_rows = "".join(
            f"<tr><td>{esc(sm.get('platform', ''))}</td><td>@{esc(sm.get('username', ''))}</td>"
            f"<td class='found'>{'ANCHOR' if sm.get('is_anchor') else str(sm.get('match_score', 0)) + '%'}</td>"
            f"<td><small>{esc('; '.join(sm.get('match_reasons') or []) or 'No shared fingerprints')}</small></td>"
            f"<td><a href='{esc(sm.get('final_url', ''))}' target='_blank' rel='noopener'>{esc(sm.get('final_url', ''))}</a></td>"
            f"<td><small>{esc(sm.get('checked_at_utc', ''))}</small></td></tr>"
            for sm in pivot_data.get("scored_matches", [])
        )
        sec_rows = "".join(
            f"<li><strong>{esc(s.get('platform', ''))}</strong> (@{esc(s.get('username', ''))}, {esc(str(s.get('match_score', 0)))}%): "
            f"<a href='{esc(s.get('final_url', ''))}' target='_blank' rel='noopener'>{esc(s.get('final_url', ''))}</a></li>"
            for s in pivot_data.get("secondary_handle_recon", []) if s.get("status") == "FOUND"
        )
        fp_dork_rows = "".join(
            f"<li><strong>[{esc(d.get('category', ''))}]</strong> <a href='{esc(d.get('link', ''))}' target='_blank' rel='noopener'>{esc(d.get('title', ''))}</a></li>"
            for d in pivot_data.get("fingerprint_dorks", [])
        )
        pivot_section_html = (
            f"<section><h2>Target-Lock Pivot Dossier</h2>"
            f"<p><strong>Locked Anchor:</strong> {esc(fp.get('anchor_platform', ''))} (@{esc(fp.get('anchor_handle', ''))}) — "
            f"<a href='{esc(fp.get('anchor_url', ''))}' target='_blank' rel='noopener'>{esc(fp.get('anchor_url', ''))}</a></p>"
            f"<table><thead><tr><th>Platform</th><th>Handle</th><th>Score</th><th>Match Reasons</th><th>Source URL</th><th>Timestamp</th></tr></thead>"
            f"<tbody>{pivot_rows or '<tr><td colspan=\"6\" class=\"muted\">No scored matches.</td></tr>'}</tbody></table>"
            + (f"<h3>Secondary @Handle Hits</h3><ul>{sec_rows}</ul>" if sec_rows else "")
            + (f"<h3>Fingerprint Google Dorks</h3><ul>{fp_dork_rows}</ul>" if fp_dork_rows else "")
            + "</section>"
        )
    else:
        pivot_section_html = ""

    phone = report.get("phone_recon", {})
    if not phone:
        phone_block = "<p class='muted'>No phone target provided.</p>"
    elif "error" in phone:
        phone_block = f"<p class='err'>{esc(phone['error'])}</p>"
    else:
        dork_links = "".join(
            f"<li><a href='{esc(d['url'])}' target='_blank' rel='noopener'>{esc(d['label'])}</a>: <code>{esc(d['query'])}</code></li>"
            for d in phone.get("manual_review_dorks", [])
        )
        phone_block = (
            "<ul>"
            f"<li><strong>E.164:</strong> {esc(phone.get('e164', ''))}</li>"
            f"<li><strong>International:</strong> {esc(phone.get('international', ''))}</li>"
            f"<li><strong>Valid / Possible:</strong> {esc(str(phone.get('valid')))} / {esc(str(phone.get('possible')))}</li>"
            f"<li><strong>Region:</strong> {esc(phone.get('region', ''))}</li>"
            f"<li><strong>Carrier:</strong> {esc(phone.get('carrier', ''))}</li>"
            f"<li><strong>Line Type:</strong> {esc(phone.get('line_type', ''))}</li>"
            f"<li><strong>Timezones:</strong> {esc(', '.join(phone.get('timezones', [])))}</li>"
            "</ul>"
            + (f"<h3>Manual Review Dorks</h3><ul>{dork_links}</ul>" if dork_links else "")
        )

    html_doc = f"""<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="UTF-8">
  <title>OSINT Report - {esc(target_label)}</title>
  <style>
    body {{ font-family: system-ui, -apple-system, sans-serif; background: #0b1120; color: #e2e8f0; margin: 0; padding: 2rem; }}
    h1, h2, h3 {{ color: #38bdf8; margin-top: 0; }}
    section {{ background: #111827; border: 1px solid #1f2937; border-radius: 8px; padding: 1.25rem; margin-bottom: 1.5rem; }}
    table {{ width: 100%; border-collapse: collapse; }}
    th, td {{ padding: 0.65rem 0.75rem; border-bottom: 1px solid #1f2937; text-align: left; vertical-align: top; }}
    th {{ background: #0f172a; color: #93c5fd; }}
    a {{ color: #7dd3fc; text-decoration: none; }}
    pre {{ background: #0f172a; padding: 0.75rem; border-radius: 6px; overflow-x: auto; font-size: 0.85rem; }}
    .found {{ color: #4ade80; font-weight: 700; }}
    .warn {{ color: #facc15; font-weight: 700; }}
    .muted {{ color: #94a3b8; }}
    .err {{ color: #f87171; }}
    .banner {{ border-left: 4px solid #38bdf8; background: #0f172a; padding: 0.9rem 1rem; border-radius: 6px; margin-bottom: 1.25rem; }}
  </style>
</head>
<body>
  <h1>OSINT Report: {esc(target_label)}</h1>
  <p class="muted">Generated (UTC): {esc(report['generated_at_utc'])}</p>
  <div class="banner">
    <div><strong>Disclaimer:</strong> {esc(report.get('disclaimer', DISCLAIMER_TEXT))}</div>
    <div style="margin-top: 0.4rem;"><strong>Scan Scope:</strong> {scope_html}</div>
  </div>

  <section>
    <h2>Entity Graph (Person &rarr; Accounts &rarr; Emails &rarr; Domains &rarr; Phone)</h2>
    {graph_html}
  </section>

  <section>
    <h2>Found Profiles ({len(found_items)})</h2>
    <table>
      <thead><tr><th>Handle</th><th>Platform</th><th>Status</th><th>Confidence</th><th>Source URL</th><th>Timestamp</th><th>Evidence / Reason</th></tr></thead>
      <tbody>{found_rows_html or '<tr><td colspan="7" class="muted">No FOUND profiles.</td></tr>'}</tbody>
    </table>
  </section>

  <section>
    <details>
      <summary><strong>Needs Manual Review ({len(inconclusive_items)} INCONCLUSIVE — not counted as findings)</strong></summary>
      <table style="margin-top:0.75rem;">
        <thead><tr><th>Handle</th><th>Platform</th><th>Status</th><th>Confidence</th><th>Source URL</th><th>Timestamp</th><th>Reason</th></tr></thead>
        <tbody>{inconclusive_rows_html or '<tr><td colspan="7" class="muted">None.</td></tr>'}</tbody>
      </table>
    </details>
  </section>

  <section>
    <details>
      <summary><strong>Not Found / Errors ({len(failed_items)})</strong></summary>
      <table style="margin-top:0.75rem;">
        <thead><tr><th>Handle</th><th>Platform</th><th>Status</th><th>Confidence</th><th>Source URL</th><th>Timestamp</th><th>Reason</th></tr></thead>
        <tbody>{failed_rows_html or '<tr><td colspan="7" class="muted">None.</td></tr>'}</tbody>
      </table>
    </details>
  </section>

  <section>
    <h2>Scan Timeline</h2>
    <table>
      <thead><tr><th>Timestamp (UTC)</th><th>Stage</th><th>Detail</th></tr></thead>
      <tbody>{timeline_rows or '<tr><td colspan="3" class="muted">No timeline events recorded.</td></tr>'}</tbody>
    </table>
  </section>

  <section>
    <h2>Cross-Link Correlations</h2>
    <ul>{corr_rows or '<li class="muted">No cross-link correlations detected.</li>'}</ul>
  </section>
  {pivot_section_html}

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
    parser.add_argument("--lock", action="store_true", help="Lock one FOUND profile as anchor and pivot on its digital fingerprints")
    parser.add_argument("--yes-all", action="store_true", help="Non-interactive mode: auto-confirm all FOUND candidate profiles")
    parser.add_argument("--show-all", action="store_true", help="Also print NOT_FOUND and ERROR checks in console output")
    parser.add_argument("--no-meta", action="store_true", help="Skip HTML metadata and public link extraction")
    parser.add_argument("--no-dorks", action="store_true", help="Skip Google Custom Search API dorks")
    parser.add_argument("--no-export", action="store_true", help="Do not write JSON/HTML report files")
    return parser.parse_args()


def candidate_key(item: dict) -> str:
    return f"{item.get('platform', '').strip().lower()}|{item.get('username', '').strip().lower()}|{item.get('final_url', '').strip().lower()}"


@dataclass
class Target:
    """Confirmed target intelligence collected from user-verified profiles and seeds."""

    confirmed_profiles: list[dict] = field(default_factory=list)
    rejected_keys: list[str] = field(default_factory=list)
    known_usernames: list[str] = field(default_factory=list)
    emails: list[str] = field(default_factory=list)
    domains: list[str] = field(default_factory=list)
    names: list[str] = field(default_factory=list)
    avatar_hashes: list[str] = field(default_factory=list)
    phones: list[str] = field(default_factory=list)

    def _add_unique(self, target_list: list[str], value: str | None, lower: bool = False) -> None:
        if not value:
            return
        cleaned = value.strip()
        if not cleaned:
            return
        norm = cleaned.lower() if lower else cleaned
        existing = {x.lower() for x in target_list}
        if norm.lower() not in existing:
            target_list.append(norm)

    def add_confirmed_profile(self, item: dict) -> None:
        key = candidate_key(item)
        if any(candidate_key(p) == key for p in self.confirmed_profiles):
            return
        item_copy = dict(item)
        item_copy["confirmed"] = True
        self.confirmed_profiles.append(item_copy)
        self._add_unique(self.known_usernames, item.get("username"), lower=True)

        meta = item.get("metadata") or {}
        self._add_unique(self.names, meta.get("display_name") or meta.get("ld_name"))
        self._add_unique(self.avatar_hashes, meta.get("avatar_ahash"), lower=True)

        for field_name in ("public_mailto", "bio", "ld_description", "external_website", "public_links", "ld_sameAs"):
            val = meta.get(field_name) or ""
            for em in EMAIL_RE.findall(val):
                self._add_unique(self.emails, em, lower=True)
            for raw_url in URL_RE.findall(val):
                try:
                    host = urlparse(raw_url).netloc.lower().removeprefix("www.")
                    if host and "." in host:
                        self._add_unique(self.domains, host, lower=True)
                except Exception:
                    pass

    def reject_profile(self, item: dict) -> None:
        key = candidate_key(item)
        if key not in self.rejected_keys:
            self.rejected_keys.append(key)

    def to_dict(self) -> dict:
        return {
            "confirmed_profiles": [
                {
                    "platform": p.get("platform"),
                    "username": p.get("username"),
                    "url": p.get("final_url"),
                    "display_name": (p.get("metadata") or {}).get("display_name") or p.get("username"),
                    "avatar_ahash": (p.get("metadata") or {}).get("avatar_ahash"),
                    "confidence": p.get("confidence"),
                    "seed_source": p.get("seed_source", "seed"),
                    "depth": p.get("depth", 0),
                }
                for p in self.confirmed_profiles
            ],
            "rejected_keys": list(self.rejected_keys),
            "known_usernames": list(self.known_usernames),
            "emails": list(self.emails),
            "domains": list(self.domains),
            "names": list(self.names),
            "avatar_hashes": list(self.avatar_hashes),
            "phones": list(self.phones),
        }


def prompt_candidate_selection(
    found_items: list[dict],
    target: Target,
    yes_all: bool = False,
    input_fn=input,
) -> list[dict]:
    """Interactively confirm which FOUND profiles belong to the target (or auto-confirm with --yes-all)."""
    if not found_items:
        return []

    if yes_all:
        for item in found_items:
            target.add_confirmed_profile(item)
        console.print(f"[green]Auto-confirmed {len(found_items)} FOUND candidate profile(s) (--yes-all).[/green]")
        return list(found_items)

    cand_table = Table(title="Candidate Profiles Found — Confirm Target Ownership")
    cand_table.add_column("#", style="cyan", justify="right")
    cand_table.add_column("Platform", style="bold")
    cand_table.add_column("Handle", style="cyan")
    cand_table.add_column("Display Name")
    cand_table.add_column("Bio Snippet")
    cand_table.add_column("URL")
    for idx, item in enumerate(found_items, start=1):
        meta = item.get("metadata") or {}
        dname = meta.get("display_name") or meta.get("ld_name") or item.get("username", "")
        bio = (meta.get("bio") or meta.get("ld_description") or "").replace("\n", " ")[:70]
        cand_table.add_row(str(idx), item["platform"], f"@{item['username']}", dname, bio, item["final_url"])
    console.print(cand_table)

    try:
        raw = input_fn("Select target profile numbers (e.g. 1,3 or 'all' or 'none') [all]: ").strip().lower()
    except EOFError:
        raw = "none"

    confirmed: list[dict] = []
    if raw in ("", "all", "a", "y", "yes"):
        for item in found_items:
            target.add_confirmed_profile(item)
            confirmed.append(item)
        return confirmed

    if raw in ("none", "n", "0"):
        for item in found_items:
            target.reject_profile(item)
        return []

    chosen_indices: set[int] = set()
    for part in raw.replace(";", ",").split(","):
        tok = part.strip()
        if tok.isdigit():
            val = int(tok)
            if 1 <= val <= len(found_items):
                chosen_indices.add(val)

    for idx, item in enumerate(found_items, start=1):
        if idx in chosen_indices:
            target.add_confirmed_profile(item)
            confirmed.append(item)
        else:
            target.reject_profile(item)
    return confirmed


async def run_pivot_recon_pipeline(
    target: Target,
    initial_seeds: list[tuple[str, str]],
    sites: dict,
    concurrency: int,
    timeout: int,
    extract_meta: bool,
    proxy: str | None = None,
    yes_all: bool = False,
    max_depth: int = MAX_PIVOT_DEPTH,
    include_variants: bool = False,
    interactive_prompt: bool = True,
) -> tuple[list[dict], dict, list[dict]]:
    """Run depth-limited reconnaissance with visited-set deduplication and candidate confirmation."""
    all_results: list[dict] = []
    combined_enrichments: dict = {}
    timeline: list[dict] = []
    visited_handles: set[str] = set()
    visited_checks: set[tuple[str, str]] = set()  # (platform_lower, handle_lower)
    enriched_handles: set[str] = set()

    def _record_event(stage: str, detail: str) -> None:
        timeline.append({
            "timestamp_utc": datetime.now(dt_timezone.utc).isoformat(),
            "stage": stage,
            "detail": detail,
        })

    pending_seeds: list[tuple[str, str]] = []
    for h, src in initial_seeds:
        low = h.strip().lower()
        if low and low not in visited_handles:
            visited_handles.add(low)
            pending_seeds.append((h.strip(), src))

    for depth in range(0, max_depth + 1):
        if not pending_seeds:
            break

        handles_this_round = [h for h, _ in pending_seeds]
        seed_sources = {h.lower(): src for h, src in pending_seeds}
        _record_event(f"depth_{depth}_scan_start", f"Scanning {len(handles_this_round)} handle(s) across {len(sites)} platform(s) at depth {depth}")

        # Filter out (platform, handle) pairs already checked
        filtered_handles = [
            h for h in handles_this_round
            if any((p.lower(), h.lower()) not in visited_checks for p in sites)
        ]
        if not filtered_handles:
            break

        round_results = await run_username_recon(
            usernames=filtered_handles,
            sites=sites,
            concurrency=concurrency,
            timeout=timeout,
            extract_meta=extract_meta,
            proxy=proxy,
            seed_sources=seed_sources,
            depth=depth,
        )
        for item in round_results:
            visited_checks.add((item["platform"].lower(), item["username"].lower()))
        all_results.extend(round_results)

        found_candidates = [r for r in round_results if r.get("status") == "FOUND"]
        _record_event(f"depth_{depth}_scan_done", f"Found {len(found_candidates)} candidate profile(s) at depth {depth}")

        if not found_candidates:
            break

        if interactive_prompt:
            confirmed = prompt_candidate_selection(found_candidates, target, yes_all=yes_all)
        else:
            confirmed = list(found_candidates) if yes_all else []
            for item in confirmed:
                target.add_confirmed_profile(item)

        confirmed_keys = {candidate_key(c) for c in confirmed}
        for item in round_results:
            if item.get("status") == "FOUND":
                item["confirmed"] = candidate_key(item) in confirmed_keys

        _record_event(f"depth_{depth}_confirm", f"Confirmed {len(confirmed)} target profile(s) at depth {depth}")
        if not confirmed:
            break

        # Enrich confirmed handles (GitHub profile + commit emails, Keybase, Reddit, Bluesky, Dev.to)
        for prof in confirmed:
            h_low = prof["username"].strip().lower()
            if h_low not in enriched_handles:
                enriched_handles.add(h_low)
                en = await fetch_public_enrichments(prof["username"], timeout, proxy=proxy)
                for k, v in en.items():
                    if k not in combined_enrichments:
                        combined_enrichments[k] = v
                    elif isinstance(combined_enrichments[k], dict) and isinstance(v, dict):
                        # Keep list of per-handle enrichments under by_handle while preserving top-level primary
                        combined_enrichments.setdefault("_by_handle", {}).setdefault(h_low, {})[k] = v
                _record_event(f"depth_{depth}_enrich", f"Enriched public APIs for @{prof['username']}: {', '.join(en.keys()) or 'none'}")

        if depth >= max_depth:
            break

        # Extract pivot seeds ONLY from confirmed profiles
        pivot = extract_pivot_seeds_from_profiles(confirmed, combined_enrichments)
        for em in pivot["emails"]:
            target._add_unique(target.emails, em, lower=True)
        for dom in pivot["domains"]:
            target._add_unique(target.domains, dom, lower=True)
        for nm in pivot["names"]:
            target._add_unique(target.names, nm)

        next_candidates = generate_candidate_seeds(
            usernames=pivot["usernames"],
            emails=pivot["emails"],
            names=pivot["names"],
            include_variants=include_variants,
            primary_source="pivoted",
            max_generated=8,
        )
        pending_seeds = []
        for h, src in next_candidates:
            low = h.lower()
            if low not in visited_handles:
                visited_handles.add(low)
                pending_seeds.append((h, src))

        if pending_seeds:
            _record_event(
                f"depth_{depth + 1}_pivot_queued",
                f"Queued {len(pending_seeds)} unseen pivot/generated seed(s) for depth {depth + 1}",
            )

    return all_results, combined_enrichments, timeline


async def async_main(args: argparse.Namespace) -> None:
    if args.accounts and not args.email:
        console.print("[red]Error: --accounts requires -e / --email to be specified.[/red]")
        return
    console.print(Panel.fit(DISCLAIMER_TEXT, title="SocialOSINT — Authorised Public Recon", border_style="cyan"))
    if not any([args.username, args.phone, args.domain, args.email, args.ip, args.image]):
        console.print("[red]Provide at least one target (-u, -p, -d, -e, -i, or --image). Use --help for options.[/red]")
        return

    target = Target()
    if args.username:
        target._add_unique(target.known_usernames, args.username, lower=True)
    if args.email:
        target._add_unique(target.emails, args.email, lower=True)
    if args.domain:
        target._add_unique(target.domains, args.domain, lower=True)
    if args.phone:
        target._add_unique(target.phones, args.phone, lower=False)

    report: dict = {
        "generated_at_utc": datetime.now(dt_timezone.utc).isoformat(),
        "disclaimer": DISCLAIMER_TEXT,
        "scan_scope": {
            "username": args.username or "",
            "email": args.email or "",
            "domain": args.domain or "",
            "phone": args.phone or "",
            "ip": args.ip or "",
            "category": args.category or "All",
            "max_pivot_depth": MAX_PIVOT_DEPTH,
        },
        "target": target.to_dict(),
        "timeline": [],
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

    if args.domain:
        target_parts.append(args.domain)
        console.print(f"[cyan]Running public domain recon for {args.domain}...[/cyan]")
        report["domain_recon"] = await run_domain_recon(args.domain, args.timeout, proxy=args.proxy)
        report["timeline"].append({"timestamp_utc": datetime.now(dt_timezone.utc).isoformat(), "stage": "domain_recon", "detail": f"Domain recon for {args.domain}"})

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
        report["timeline"].append({"timestamp_utc": datetime.now(dt_timezone.utc).isoformat(), "stage": "email_recon", "detail": f"Email recon for {args.email}"})

    if args.username or args.email:
        sites = load_sites(args.sites, args.category)
        seed_usernames = [args.username] if args.username else []
        seed_emails = [args.email] if args.email else []
        initial_seeds = generate_candidate_seeds(
            usernames=seed_usernames,
            emails=seed_emails,
            names=[],
            include_variants=args.permutations,
            primary_source="seed",
        )
        if args.username:
            target_parts.append(args.username)
        if initial_seeds:
            console.print(
                f"[cyan]Running public username recon across {len(sites)} platforms ({len(initial_seeds)} seed(s), max pivot depth {MAX_PIVOT_DEPTH})...[/cyan]"
            )
            results, enrichments, pivot_timeline = await run_pivot_recon_pipeline(
                target=target,
                initial_seeds=initial_seeds,
                sites=sites,
                concurrency=args.concurrency,
                timeout=args.timeout,
                extract_meta=not args.no_meta,
                proxy=args.proxy,
                yes_all=args.yes_all,
                max_depth=MAX_PIVOT_DEPTH,
                include_variants=args.permutations,
                interactive_prompt=True,
            )
            report["username_recon"] = score_findings_with_evidence(results, enrichments)
            report["public_enrichments"] = enrichments
            report["timeline"].extend(pivot_timeline)
            report["target"] = target.to_dict()
            report["profile_dossiers"] = build_profile_dossiers(report)
            report["network_signals"] = extract_network_signals(report)
            report["correlations"] = compute_correlations(report)
            if args.lock:
                found_for_lock = [r for r in report["username_recon"] if r.get("status") == "FOUND"]
                if found_for_lock:
                    lock_table = Table(title="Select Anchor Profile to Lock & Trace")
                    lock_table.add_column("#", style="cyan", justify="right")
                    lock_table.add_column("Platform", style="bold")
                    lock_table.add_column("Handle", style="cyan")
                    lock_table.add_column("Display Name")
                    lock_table.add_column("URL")
                    for idx, item in enumerate(found_for_lock, start=1):
                        m = item.get("metadata") or {}
                        lock_table.add_row(
                            str(idx),
                            item["platform"],
                            f"@{item['username']}",
                            m.get("display_name") or m.get("ld_name") or item["username"],
                            item["final_url"],
                        )
                    console.print(lock_table)
                    try:
                        raw_pick = input("Lock profile # (or 0 to skip) [1]: ").strip()
                    except EOFError:
                        raw_pick = "1"
                    pick_idx = 1 if raw_pick == "" else (int(raw_pick) if raw_pick.isdigit() else 0)
                    if 1 <= pick_idx <= len(found_for_lock):
                        anchor_profile = found_for_lock[pick_idx - 1]
                        fp = extract_target_fingerprints(anchor_profile)
                        console.print(
                            f"[cyan]Locking anchor {fp['anchor_platform']} (@{fp['anchor_handle']}) and pivoting on fingerprints...[/cyan]"
                        )
                        report["target_pivot"] = await pivot_on_fingerprints(
                            fingerprints=fp,
                            all_candidates=report["username_recon"],
                            sites=sites,
                            concurrency=args.concurrency,
                            timeout=args.timeout,
                            proxy=args.proxy,
                        )
                        report["timeline"].append({
                            "timestamp_utc": datetime.now(dt_timezone.utc).isoformat(),
                            "stage": "target_lock_pivot",
                            "detail": f"Locked {fp['anchor_platform']} (@{fp['anchor_handle']}) and scored {len(report['target_pivot']['scored_matches'])} candidate(s)",
                        })
            if args.username and not args.no_dorks:
                report["google_dorks"].extend(await run_google_dorks(args.username, is_phone=False, timeout=args.timeout, proxy=args.proxy))
        report["correlations"] = compute_correlations(report)

    if args.ip:
        target_parts.append(args.ip)
        console.print(f"[cyan]Running public IP geolocation & ASN recon for {args.ip}...[/cyan]")
        report["ip_recon"] = await run_ip_recon(args.ip, args.timeout, proxy=args.proxy)
        report["timeline"].append({"timestamp_utc": datetime.now(dt_timezone.utc).isoformat(), "stage": "ip_recon", "detail": f"IP recon for {args.ip}"})

    if args.image:
        target_parts.append(os.path.basename(args.image))
        console.print(f"[cyan]Inspecting local image EXIF for {args.image}...[/cyan]")
        exif_data = inspect_image_exif(args.image)
        if exif_data.get("gps"):
            loc = await reverse_geocode(exif_data["gps"]["lat"], exif_data["gps"]["lon"], args.timeout, proxy=args.proxy)
            if loc:
                exif_data["estimated_location"] = loc
        report["image_exif"] = exif_data
        report["timeline"].append({"timestamp_utc": datetime.now(dt_timezone.utc).isoformat(), "stage": "image_exif", "detail": f"EXIF inspected for {os.path.basename(args.image)}"})

    if args.phone:
        target_parts.append(args.phone)
        console.print("[cyan]Running phone number metadata recon...[/cyan]")
        report["phone_recon"] = run_phone_recon(args.phone)
        if not args.no_dorks:
            report["google_dorks"].extend(await run_google_dorks(args.phone, is_phone=True, timeout=args.timeout, proxy=args.proxy))
        report["timeline"].append({"timestamp_utc": datetime.now(dt_timezone.utc).isoformat(), "stage": "phone_recon", "detail": f"Phone metadata for {args.phone}"})

    report["timeline"].append({
        "timestamp_utc": datetime.now(dt_timezone.utc).isoformat(),
        "stage": "scan_complete",
        "detail": f"Completed recon ({len([r for r in report['username_recon'] if r.get('status') == 'FOUND'])} FOUND)",
    })
    report["entity_graph"] = build_entity_graph(report)

    render_console_report(report, show_all=args.show_all, accounts_only_used=args.accounts_only_used)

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
