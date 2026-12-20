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
    return jsonify({
        "status": "ok",
        "service": "SocialOsintTool Backend Proxy",
        "version": osint_tool.APP_VERSION,
    })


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
    yes_all = bool(payload.get("yes_all", True))
    max_depth = min(
        max(0, int(payload.get("max_depth", osint_tool.MAX_PIVOT_DEPTH))),
        osint_tool.MAX_PIVOT_DEPTH,
    )

    if not any([username, domain, email, ip, phone]):
        return jsonify({"error": "Provide at least one target: username, domain, email, ip, or phone."}), 400

    async def _run():
        target = osint_tool.Target()
        if username:
            target._add_unique(target.known_usernames, username, lower=True)
        if email:
            target._add_unique(target.emails, email, lower=True)
        if domain:
            target._add_unique(target.domains, domain, lower=True)
        if phone:
            target._add_unique(target.phones, phone, lower=False)

        report = {
            "generated_at_utc": datetime.now(dt_timezone.utc).isoformat(),
            "disclaimer": osint_tool.DISCLAIMER_TEXT,
            "scan_scope": {
                "username": username,
                "email": email,
                "domain": domain,
                "phone": phone,
                "ip": ip,
                "category": category or "All",
                "max_pivot_depth": max_depth,
                "yes_all": yes_all,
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
            "google_dorks": [],
            "phone_recon": {},
        }

        if domain:
            report["domain_recon"] = await osint_tool.run_domain_recon(domain, 12)
            report["timeline"].append({
                "timestamp_utc": datetime.now(dt_timezone.utc).isoformat(),
                "stage": "domain_recon",
                "detail": f"Domain recon for {domain}",
            })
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
            report["timeline"].append({
                "timestamp_utc": datetime.now(dt_timezone.utc).isoformat(),
                "stage": "email_recon",
                "detail": f"Email recon for {email}",
            })
        if username or email:
            sites = osint_tool.load_sites(None, category)
            initial_seeds = osint_tool.generate_candidate_seeds(
                usernames=[username] if username else [],
                emails=[email] if email else [],
                names=[],
                include_variants=use_perms,
                primary_source="seed",
            )
            if initial_seeds:
                results, enrichments, pivot_timeline = await osint_tool.run_pivot_recon_pipeline(
                    target=target,
                    initial_seeds=initial_seeds,
                    sites=sites,
                    concurrency=8,
                    timeout=12,
                    extract_meta=True,
                    yes_all=yes_all,
                    max_depth=max_depth,
                    include_variants=use_perms,
                    interactive_prompt=False,
                )
                report["username_recon"] = osint_tool.score_findings_with_evidence(results, enrichments)
                report["public_enrichments"] = enrichments
                report["timeline"].extend(pivot_timeline)
                report["target"] = target.to_dict()
                report["profile_dossiers"] = osint_tool.build_profile_dossiers(report)
                report["network_signals"] = osint_tool.extract_network_signals(report)
                report["correlations"] = osint_tool.compute_correlations(report)
            if username:
                report["google_dorks"].extend(await osint_tool.run_google_dorks(username, is_phone=False, timeout=12))
        if ip:
            report["ip_recon"] = await osint_tool.run_ip_recon(ip, 12)
            report["timeline"].append({
                "timestamp_utc": datetime.now(dt_timezone.utc).isoformat(),
                "stage": "ip_recon",
                "detail": f"IP recon for {ip}",
            })
        if phone:
            report["phone_recon"] = osint_tool.run_phone_recon(phone)
            report["google_dorks"].extend(await osint_tool.run_google_dorks(phone, is_phone=True, timeout=12))
            report["timeline"].append({
                "timestamp_utc": datetime.now(dt_timezone.utc).isoformat(),
                "stage": "phone_recon",
                "detail": f"Phone metadata for {phone}",
            })

        report["timeline"].append({
            "timestamp_utc": datetime.now(dt_timezone.utc).isoformat(),
            "stage": "scan_complete",
            "detail": f"Completed recon ({len([r for r in report['username_recon'] if r.get('status') == 'FOUND'])} FOUND)",
        })
        report["entity_graph"] = osint_tool.build_entity_graph(report)
        return report

    result = asyncio.run(_run())
    return jsonify(result)


@app.post("/api/pivot")
def api_pivot():
    """Extract fingerprints from a locked anchor profile and pivot across candidates, @handles, and dorks."""
    payload = request.get_json(silent=True) or {}
    anchor = payload.get("anchor")
    candidates = payload.get("candidates")
    category = payload.get("category") or None

    if not isinstance(anchor, dict) or not (anchor.get("final_url") or "").strip():
        return jsonify({"error": "Provide 'anchor' as an object containing 'final_url'."}), 400

    if not isinstance(candidates, list):
        candidates = []

    sites = osint_tool.load_sites(None, category)
    fp = osint_tool.extract_target_fingerprints(anchor)
    pivot_result = asyncio.run(
        osint_tool.pivot_on_fingerprints(
            fingerprints=fp,
            all_candidates=candidates,
            sites=sites,
            concurrency=6,
            timeout=12,
        )
    )
    return jsonify(pivot_result)


if __name__ == "__main__":
    port = int(os.getenv("PORT", "5000"))
    app.run(host="0.0.0.0", port=port)
