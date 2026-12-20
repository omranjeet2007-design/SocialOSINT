# Derived from holehe (https://github.com/megadose/holehe) by megadose, GPL-3.0. Modified for SocialOsintTool.
import asyncio
import importlib
import pkgutil
import re
from typing import Any

import httpx

import holehe_engine.modules as modules_pkg

EMAIL_REGEX = re.compile(r"\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Z|a-z]{2,}\b")
PASSWORD_RECOVERY_MODULES = frozenset({"adobe", "mail_ru", "odnoklassniki", "samsung"})


def is_valid_email(email: str) -> bool:
    return bool(EMAIL_REGEX.fullmatch(email.strip()))


def _discover_modules() -> list[tuple[str, str, Any, str]]:
    """Return list of (category, module_name, callable_fn, domain)."""
    discovered: list[tuple[str, str, Any, str]] = []
    for _, pkg_name, is_pkg in pkgutil.walk_packages(
        modules_pkg.__path__, prefix=modules_pkg.__name__ + "."
    ):
        parts = pkg_name.split(".")
        if len(parts) == 4 and not is_pkg:
            category = parts[2]
            mod_name = parts[3]
            mod = importlib.import_module(pkg_name)
            fn = getattr(mod, mod_name, None)
            if callable(fn):
                domain = getattr(mod, "DOMAIN", f"{mod_name}.com")
                discovered.append((category, mod_name, fn, domain))
    return discovered


def list_modules_metadata(no_password_recovery: bool = False) -> list[dict[str, str]]:
    """Return metadata for all discovered modules without executing any checks."""
    items: list[dict[str, str]] = []
    for category, mod_name, _, domain in _discover_modules():
        if no_password_recovery and mod_name in PASSWORD_RECOVERY_MODULES:
            continue
        items.append({
            "name": mod_name,
            "domain": domain,
            "category": category,
            "method": "password recovery" if mod_name in PASSWORD_RECOVERY_MODULES else "other",
        })
    items.sort(key=lambda x: x["name"].lower())
    return items


def _normalize_entry(entry: dict[str, Any], category: str) -> dict[str, Any]:
    rate_limit = bool(entry.get("rateLimit", False))
    error = bool(entry.get("error", False))
    exists = bool(entry.get("exists", False))

    if error:
        status = "ERROR"
    elif rate_limit:
        status = "RATE_LIMITED"
    elif exists:
        status = "FOUND"
    else:
        status = "NOT_FOUND"

    normalized = dict(entry)
    normalized.setdefault("method", "other")
    normalized.setdefault("frequent_rate_limit", False)
    normalized.setdefault("rateLimit", rate_limit)
    normalized.setdefault("exists", exists)
    normalized.setdefault("emailrecovery", None)
    normalized.setdefault("phoneNumber", None)
    normalized.setdefault("others", None)
    normalized["category"] = category
    normalized["status"] = status
    return normalized


async def _run_single_module(
    semaphore: asyncio.Semaphore,
    category: str,
    mod_name: str,
    fn: Any,
    domain: str,
    email: str,
    client: httpx.AsyncClient,
    per_module_timeout: float,
) -> dict[str, Any]:
    out: list[dict[str, Any]] = []
    async with semaphore:
        try:
            await asyncio.wait_for(fn(email, client, out), timeout=per_module_timeout)
            if not out:
                raise RuntimeError("Module returned no output")
            return _normalize_entry(out[0], category)
        except Exception as exc:
            return _normalize_entry(
                {
                    "name": mod_name,
                    "domain": domain,
                    "method": "other",
                    "frequent_rate_limit": False,
                    "rateLimit": False,
                    "error": True,
                    "exists": False,
                    "emailrecovery": None,
                    "phoneNumber": None,
                    "others": {"errorMessage": str(exc) or type(exc).__name__},
                },
                category,
            )


async def run_account_checks(
    email: str,
    timeout: int = 10,
    concurrency: int = 20,
    proxy: str | None = None,
    only_categories: list[str] | set[str] | None = None,
    no_password_recovery: bool = False,
    transport: httpx.AsyncBaseTransport | None = None,
) -> list[dict[str, Any]]:
    """Run holehe-derived registered-account checks concurrently for one email."""
    clean_email = email.strip()
    if not is_valid_email(clean_email):
        raise ValueError(f"Invalid email address: {email}")

    cat_filter = {c.strip().lower() for c in only_categories if c.strip()} if only_categories else None
    discovered = _discover_modules()
    selected = [
        (cat, name, fn, dom)
        for cat, name, fn, dom in discovered
        if (not no_password_recovery or name not in PASSWORD_RECOVERY_MODULES)
        and (cat_filter is None or cat.lower() in cat_filter)
    ]

    semaphore = asyncio.Semaphore(max(1, concurrency))
    client_kwargs: dict[str, Any] = {
        "timeout": httpx.Timeout(timeout),
        "follow_redirects": False,
    }
    if proxy:
        client_kwargs["proxy"] = proxy
    if transport is not None:
        client_kwargs["transport"] = transport

    async with httpx.AsyncClient(**client_kwargs) as client:
        tasks = [
            _run_single_module(
                semaphore=semaphore,
                category=cat,
                mod_name=name,
                fn=fn,
                domain=dom,
                email=clean_email,
                client=client,
                per_module_timeout=float(timeout) + 2.0,
            )
            for cat, name, fn, dom in selected
        ]
        results = await asyncio.gather(*tasks)

    results.sort(key=lambda item: str(item.get("name", "")).lower())
    return results
