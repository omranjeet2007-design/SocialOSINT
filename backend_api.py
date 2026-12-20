import asyncio
import os
import time
from datetime import datetime, timezone as dt_timezone
from flask import Flask, jsonify, request

import osint_tool
from holehe_engine.runner import is_valid_email, list_modules_metadata, run_account_checks

app = Flask(__name__)


@app.get("/health")
def health():
    return jsonify({"status": "ok", "service": "SocialOsintTool Backend Proxy"})


@app.get("/api/email-accounts/modules")
def api_email_account_modules():
    no_pr = request.args.get("no_password_recovery", "").lower() in ("1", "true", "yes")
    return jsonify({"modules": list_modules_metadata(no_password_recovery=no_pr)})


@app.post("/api/email-accounts")
def api_email_accounts():
    payload = request.get_json(silent=True) or {}
    email = (payload.get("email") or "").strip()
    if not email or not is_valid_email(email):
        return jsonify({"error": "Invalid or missing email address."}), 400

    no_pr = bool(payload.get("no_password_recovery", False))
    cats = payload.get("account_categories") or None
    timeout = int(payload.get("timeout", 10))

    t0 = time.monotonic()
    results = asyncio.run(
        run_account_checks(
            email=email,
            timeout=timeout,
            only_categories=cats,
            no_password_recovery=no_pr,
        )
    )
    elapsed = round(time.monotonic() - t0, 2)
    summary = {
        "checked": len(results),
        "found": sum(1 for r in results if r.get("status") == "FOUND"),
        "not_found": sum(1 for r in results if r.get("status") == "NOT_FOUND"),
        "rate_limited": sum(1 for r in results if r.get("status") == "RATE_LIMITED"),
        "errors": sum(1 for r in results if r.get("status") == "ERROR"),
        "seconds": elapsed,
    }
    return jsonify({"summary": summary, "results": results})


@app.post("/api/recon")
def api_recon():
    """Run public OSINT recon from a server-side endpoint using server environment API keys."""
    payload = request.get_json(silent=True) or {}
    username = (payload.get("username") or "").strip()
    domain = (payload.get("domain") or "").strip()
    email = (payload.get("email") or "").strip()
    ip = (payload.get("ip") or "").strip()
    phone = (payload.get("phone") or "").strip()
    category = payload.get("category") or None
    use_perms = bool(payload.get("permutations", False))
    run_accounts = bool(payload.get("accounts", False))
    no_pr = bool(payload.get("no_password_recovery", False))
    acc_cats = payload.get("account_categories") or None

    if not any([username, domain, email, ip, phone]):
        return jsonify({"error": "Provide at least one target: username, domain, email, ip, or phone."}), 400

    async def _run():
        report = {
            "generated_at_utc": datetime.now(dt_timezone.utc).isoformat(),
            "username_recon": [],
            "public_enrichments": {},
            "correlations": [],
            "domain_recon": None,
            "email_recon": None,
            "ip_recon": None,
            "google_dorks": [],
            "phone_recon": {},
        }
        if username:
            sites = osint_tool.load_sites(None, category)
            handles = osint_tool.generate_username_variants(username) if use_perms else [username]
            report["username_recon"] = await osint_tool.run_username_recon(
                usernames=handles, sites=sites, concurrency=8, timeout=12, extract_meta=True
            )
            report["public_enrichments"] = await osint_tool.fetch_public_enrichments(username, 12)
            report["correlations"] = osint_tool.compute_correlations(report)
            report["google_dorks"].extend(await osint_tool.run_google_dorks(username, is_phone=False, timeout=12))
        if domain:
            report["domain_recon"] = await osint_tool.run_domain_recon(domain, 12)
        if email:
            email_res = await osint_tool.run_email_recon(email, 12)
            if run_accounts and "error" not in email_res:
                t0 = time.monotonic()
                acc_results = await run_account_checks(
                    email=email,
                    timeout=10,
                    only_categories=acc_cats,
                    no_password_recovery=no_pr,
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
            if username:
                report["correlations"] = osint_tool.compute_correlations(report)
        if ip:
            report["ip_recon"] = await osint_tool.run_ip_recon(ip, 12)
        if phone:
            report["phone_recon"] = osint_tool.run_phone_recon(phone)
            report["google_dorks"].extend(await osint_tool.run_google_dorks(phone, is_phone=True, timeout=12))
        return report

    result = asyncio.run(_run())
    return jsonify(result)


if __name__ == "__main__":
    port = int(os.getenv("PORT", "5000"))
    app.run(host="0.0.0.0", port=port)
