import asyncio
import os
from datetime import datetime, timezone as dt_timezone
from flask import Flask, jsonify, request

import osint_tool

app = Flask(__name__)


@app.get("/health")
def health():
    return jsonify({"status": "ok", "service": "SocialOsintTool Backend Proxy"})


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

    if not any([username, domain, email, ip, phone]):
        return jsonify({"error": "Provide at least one target: username, domain, email, ip, or phone."}), 400

    async def _run():
        report = {
            "generated_at_utc": datetime.now(dt_timezone.utc).isoformat(),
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
        if username:
            sites = osint_tool.load_sites(None, category)
            handles = osint_tool.generate_username_variants(username) if use_perms else [username]
            report["username_recon"] = await osint_tool.run_username_recon(
                usernames=handles, sites=sites, concurrency=8, timeout=12, extract_meta=True
            )
            report["public_enrichments"] = await osint_tool.fetch_public_enrichments(username, 12)
            report["profile_dossiers"] = osint_tool.build_profile_dossiers(report)
            report["network_signals"] = osint_tool.extract_network_signals(report)
            report["correlations"] = osint_tool.compute_correlations(report)
            report["google_dorks"].extend(await osint_tool.run_google_dorks(username, is_phone=False, timeout=12))
        if domain:
            report["domain_recon"] = await osint_tool.run_domain_recon(domain, 12)
        if email:
            report["email_recon"] = await osint_tool.run_email_recon(email, 12)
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
