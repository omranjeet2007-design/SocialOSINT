import argparse
import asyncio
import html
import json
import os
import random
import re
from datetime import datetime, timezone as dt_timezone
from urllib.parse import quote_plus

import aiohttp
from bs4 import BeautifulSoup
import phonenumbers
from phonenumbers import carrier, geocoder, timezone as pn_timezone
from rich.console import Console
from rich.table import Table

console = Console()

# Optional: Set via environment variables for automated Google Custom Search dorking
GOOGLE_API_KEY = os.getenv("GOOGLE_API_KEY", "")
GOOGLE_CX = os.getenv("GOOGLE_CX", "")

USER_AGENTS = [
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36",
    "Mozilla/5.0 (Macintosh; Intel Mac OS X 14_4_1) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.4.1 Safari/605.1.15",
    "Mozilla/5.0 (X11; Linux x86_64; rv:125.0) Gecko/20100101 Firefox/125.0",
]

BUILTIN_SITES = {
    "Instagram": {
        "url": "https://www.instagram.com/{}/",
        "error_type": "status_code",
        "error_code": 404,
        "redirect_contains": "/accounts/login",
    },
    "Snapchat": {
        "url": "https://www.snapchat.com/add/{}",
        "error_type": "status_code",
        "error_code": 404,
        "redirect_contains": None,
    },
    "GitHub": {
        "url": "https://github.com/{}",
        "error_type": "status_code",
        "error_code": 404,
        "redirect_contains": None,
    },
    "Reddit": {
        "url": "https://www.reddit.com/user/{}",
        "error_type": "text",
        "error_text": "Sorry, nobody on Reddit goes by that name.",
        "redirect_contains": "/login",
    },
    "GitLab": {
        "url": "https://gitlab.com/{}",
        "error_type": "status_code",
        "error_code": 404,
        "redirect_contains": "/users/sign_in",
    },
    "Steam": {
        "url": "https://steamcommunity.com/id/{}",
        "error_type": "text",
        "error_text": "The specified profile could not be found.",
        "redirect_contains": None,
    },
    "Dev.to": {
        "url": "https://dev.to/{}",
        "error_type": "status_code",
        "error_code": 404,
        "redirect_contains": None,
    },
    "Keybase": {
        "url": "https://keybase.io/{}",
        "error_type": "status_code",
        "error_code": 404,
        "redirect_contains": None,
    },
    "PyPI": {
        "url": "https://pypi.org/user/{}/",
        "error_type": "status_code",
        "error_code": 404,
        "redirect_contains": None,
    },
    "HackerNews": {
        "url": "https://news.ycombinator.com/user?id={}",
        "error_type": "text",
        "error_text": "No such user.",
        "redirect_contains": None,
    },
    "Medium": {
        "url": "https://medium.com/@{}",
        "error_type": "status_code",
        "error_code": 404,
        "redirect_contains": None,
    },
    "Linktree": {
        "url": "https://linktr.ee/{}",
        "error_type": "status_code",
        "error_code": 404,
        "redirect_contains": None,
    },
}

EMAIL_RE = re.compile(r"[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}")


def load_sites(sites_path: str | None) -> dict:
    """Load site definitions from an external JSON file or fall back to built-in sites."""
    if sites_path and os.path.exists(sites_path):
        with open(sites_path, "r", encoding="utf-8") as f:
            data = json.load(f)
            if isinstance(data, dict) and data:
                return data
    return BUILTIN_SITES


def generate_username_variants(username: str) -> list[str]:
    """Generate common public handle permutations for broader correlation."""
    base = username.strip()
    candidates = [
        base,
        f"{base}_",
        f"_{base}",
        f"{base}.dev",
        f"the{base}",
    ]
    seen = set()
    variants = []
    for item in candidates:
        low = item.lower()
        if item and low not in seen:
            seen.add(low)
            variants.append(item)
    return variants


def extract_metadata(raw_html: str) -> dict:
    """Extract OpenGraph tags, page title, and publicly listed rel=me / mailto links."""
    soup = BeautifulSoup(raw_html, "html.parser")
    meta = {}

    for prop in ("og:title", "og:description", "og:site_name", "og:image"):
        tag = soup.find("meta", attrs={"property": prop}) or soup.find("meta", attrs={"name": prop})
        if tag and tag.get("content"):
            meta[prop] = tag["content"].strip()[:300]

    desc_tag = soup.find("meta", attrs={"name": "description"})
    if desc_tag and desc_tag.get("content") and "og:description" not in meta:
        meta["description"] = desc_tag["content"].strip()[:300]

    if soup.title and soup.title.string:
        meta["page_title"] = soup.title.string.strip()[:160]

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
    retries: int = 2,
):
    """Fetch a URL with randomized user-agent, jitter, and Retry-After backoff."""
    last_exc = None
    client_timeout = aiohttp.ClientTimeout(total=timeout)

    for attempt in range(retries + 1):
        headers = {
            "User-Agent": random.choice(USER_AGENTS),
            "Accept": "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
            "Accept-Language": "en-US,en;q=0.9",
        }
        try:
            await asyncio.sleep(random.uniform(0.15, 0.6))
            async with session.get(url, headers=headers, timeout=client_timeout, allow_redirects=True) as resp:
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


async def check_username_site(
    session: aiohttp.ClientSession,
    semaphore: asyncio.Semaphore,
    platform: str,
    config: dict,
    username: str,
    timeout: int,
    extract_meta: bool,
) -> dict:
    """Check whether a public profile exists for a username on a given platform."""
    target_url = config["url"].format(quote_plus(username))
    error_type = config.get("error_type", "status_code")
    error_code = config.get("error_code", 404)
    error_text = config.get("error_text", "")
    redirect_guard = config.get("redirect_contains")

    async with semaphore:
        try:
            status, final_url, body = await fetch_with_retry(session, target_url, timeout=timeout)

            if redirect_guard and redirect_guard in final_url:
                return {
                    "username": username,
                    "platform": platform,
                    "url": target_url,
                    "final_url": final_url,
                    "status": "NOT_FOUND (Login Redirect)",
                    "http_status": status,
                    "metadata": {},
                }

            found = False
            if status == 200 and status != error_code:
                if error_type == "status_code":
                    found = True
                elif error_type == "text":
                    found = error_text not in body if error_text else True

            metadata = extract_metadata(body) if (found and extract_meta) else {}

            return {
                "username": username,
                "platform": platform,
                "url": target_url,
                "final_url": final_url,
                "status": "FOUND" if found else "NOT_FOUND",
                "http_status": status,
                "metadata": metadata,
            }
        except Exception as exc:
            return {
                "username": username,
                "platform": platform,
                "url": target_url,
                "final_url": target_url,
                "status": f"ERROR ({type(exc).__name__})",
                "http_status": None,
                "metadata": {},
            }


async def fetch_github_public_profile(username: str, timeout: int) -> dict | None:
    """Fetch publicly listed profile fields from the unauthenticated GitHub Users API."""
    url = f"https://api.github.com/users/{quote_plus(username)}"
    headers = {
        "Accept": "application/vnd.github+json",
        "User-Agent": "SocialOsintTool-PublicRecon",
    }
    client_timeout = aiohttp.ClientTimeout(total=timeout)
    try:
        async with aiohttp.ClientSession() as session:
            async with session.get(url, headers=headers, timeout=client_timeout) as resp:
                if resp.status != 200:
                    return None
                data = await resp.json()
                return {
                    "login": data.get("login"),
                    "name": data.get("name"),
                    "bio": data.get("bio"),
                    "company": data.get("company"),
                    "location": data.get("location"),
                    "blog": data.get("blog"),
                    "twitter_username": data.get("twitter_username"),
                    "email": data.get("email"),
                    "public_repos": data.get("public_repos"),
                    "followers": data.get("followers"),
                    "created_at": data.get("created_at"),
                    "html_url": data.get("html_url"),
                }
    except Exception:
        return None


async def run_username_recon(
    usernames: list[str],
    sites: dict,
    concurrency: int,
    timeout: int,
    extract_meta: bool,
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
            )
            for handle in usernames
            for platform, cfg in sites.items()
        ]
        return await asyncio.gather(*tasks)


async def run_google_dorks(target: str, is_phone: bool, timeout: int) -> list:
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
            params = {
                "key": GOOGLE_API_KEY,
                "cx": GOOGLE_CX,
                "q": query,
                "num": 5,
            }
            try:
                async with session.get(endpoint, params=params, timeout=client_timeout) as resp:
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
        table.add_column("Platform", style="bold")
        table.add_column("Status")
        table.add_column("URL")
        for item in user_results:
            status = item["status"]
            style = "green" if status == "FOUND" else ("red" if status.startswith("ERROR") else "dim")
            table.add_row(
                item.get("username", ""),
                item["platform"],
                f"[{style}]{status}[/{style}]",
                item["final_url"],
            )
        console.print(table)

    gh = report.get("github_public_profile")
    if gh:
        gh_table = Table(title="GitHub Public Profile Enrichment")
        gh_table.add_column("Field", style="cyan")
        gh_table.add_column("Value")
        for key in ("login", "name", "bio", "company", "location", "blog", "twitter_username", "email", "public_repos", "followers", "created_at"):
            val = gh.get(key)
            if val not in (None, ""):
                gh_table.add_row(key, str(val))
        console.print(gh_table)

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
            f"<td>{esc(item['platform'])}</td>"
            f"<td class='{status_cls}'>{esc(item['status'])}</td>"
            f"<td><a href='{esc(item['final_url'])}' target='_blank' rel='noopener'>{esc(item['final_url'])}</a>{meta_str}</td>"
            f"</tr>"
        )

    gh = report.get("github_public_profile")
    if gh:
        gh_items = "".join(
            f"<li><strong>{esc(k)}:</strong> {esc(str(v))}</li>"
            for k, v in gh.items()
            if v not in (None, "")
        )
        gh_block = f"<ul>{gh_items}</ul>"
    else:
        gh_block = "<p class='muted'>No public GitHub profile enrichment available.</p>"

    dork_rows = []
    for d in report.get("google_dorks", []):
        dork_rows.append(
            f"<tr>"
            f"<td>{esc(d['category'])}</td>"
            f"<td><a href='{esc(d['link'])}' target='_blank' rel='noopener'>{esc(d['title'])}</a></td>"
            f"<td>{esc(d['snippet'])}</td>"
            f"</tr>"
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
    a:hover {{ text-decoration: underline; }}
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
      <thead><tr><th>Handle</th><th>Platform</th><th>Status</th><th>Resolved URL &amp; Metadata</th></tr></thead>
      <tbody>{''.join(user_rows) or '<tr><td colspan="4" class="muted">No username reconnaissance run.</td></tr>'}</tbody>
    </table>
  </section>

  <section>
    <h2>GitHub Public Profile Enrichment</h2>
    {gh_block}
  </section>

  <section>
    <h2>Search Engine Dorks</h2>
    <table>
      <thead><tr><th>Category</th><th>Result</th><th>Snippet</th></tr></thead>
      <tbody>{''.join(dork_rows) or '<tr><td colspan="3" class="muted">No dork results returned.</td></tr>'}</tbody>
    </table>
  </section>

  <section>
    <h2>Phone Reconnaissance</h2>
    {phone_block}
  </section>
</body>
</html>"""

    with open(html_path, "w", encoding="utf-8") as f:
        f.write(html_doc)

    return json_path, html_path


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description="Single-File CLI OSINT Reconnaissance Tool (Public Data Only)")
    parser.add_argument("-u", "--username", help="Target username or handle")
    parser.add_argument("-p", "--phone", help="Target phone number in E.164 format (e.g., +919876543210)")
    parser.add_argument("-s", "--sites", default=None, help="Optional external sites.json file to override built-in list")
    parser.add_argument("-o", "--output-dir", default="reports", help="Directory for JSON/HTML reports (default: reports)")
    parser.add_argument("-c", "--concurrency", type=int, default=8, help="Max concurrent requests (default: 8)")
    parser.add_argument("-t", "--timeout", type=int, default=12, help="HTTP request timeout in seconds (default: 12)")
    parser.add_argument("--permutations", action="store_true", help="Also check common handle variations")
    parser.add_argument("--no-meta", action="store_true", help="Skip HTML metadata and public link extraction")
    parser.add_argument("--no-dorks", action="store_true", help="Skip Google Custom Search API dorks")
    parser.add_argument("--no-export", action="store_true", help="Do not write JSON/HTML report files")
    return parser.parse_args()


async def async_main(args: argparse.Namespace) -> None:
    if not args.username and not args.phone:
        console.print("[red]Provide at least --username (-u) or --phone (-p). Use --help for options.[/red]")
        return

    report: dict = {
        "generated_at_utc": datetime.now(dt_timezone.utc).isoformat(),
        "username_recon": [],
        "github_public_profile": None,
        "google_dorks": [],
        "phone_recon": {},
    }

    target_parts = []

    if args.username:
        target_parts.append(args.username)
        sites = load_sites(args.sites)
        handles = generate_username_variants(args.username) if args.permutations else [args.username]
        console.print(f"[cyan]Running public username recon across {len(sites)} platforms ({len(handles)} handle(s))...[/cyan]")
        report["username_recon"] = await run_username_recon(
            usernames=handles,
            sites=sites,
            concurrency=args.concurrency,
            timeout=args.timeout,
            extract_meta=not args.no_meta,
        )
        report["github_public_profile"] = await fetch_github_public_profile(args.username, args.timeout)
        if not args.no_dorks:
            report["google_dorks"].extend(await run_google_dorks(args.username, is_phone=False, timeout=args.timeout))

    if args.phone:
        target_parts.append(args.phone)
        console.print("[cyan]Running phone number metadata recon...[/cyan]")
        report["phone_recon"] = run_phone_recon(args.phone)
        if not args.no_dorks:
            report["google_dorks"].extend(await run_google_dorks(args.phone, is_phone=True, timeout=args.timeout))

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
