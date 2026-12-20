import asyncio
import json
import os
import sys

import pytest

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

import backend_api
import osint_tool

FIXTURES_DIR = os.path.join(os.path.dirname(os.path.abspath(__file__)), "fixtures")


def _read_fixture(name: str) -> str:
    with open(os.path.join(FIXTURES_DIR, name), "r", encoding="utf-8") as f:
        return f.read()


class TestSiteLoading:
    def test_default_sites_json_loads_all_platforms(self):
        sites = osint_tool.load_sites()
        assert len(sites) >= 26
        assert sites["Instagram"]["scrape_disabled"] is True
        assert sites["GitHub"]["e_code"] == 200
        assert sites["GitHub"]["m_code"] == 404

    def test_whatsmyname_and_legacy_formats_supported(self, tmp_path):
        wmn_file = tmp_path / "wmn.json"
        wmn_file.write_text(
            json.dumps({
                "sites": [
                    {
                        "name": "ExampleWMN",
                        "uri_check": "https://example.org/u/{account}",
                        "e_code": 200,
                        "e_string": "Example User",
                        "m_code": 404,
                        "m_string": "Missing User",
                        "cat": "coding",
                        "valid": True,
                    },
                    {
                        "name": "DisabledWMN",
                        "uri_check": "https://disabled.example/{account}",
                        "valid": False,
                    },
                ]
            }),
            encoding="utf-8",
        )
        wmn_sites = osint_tool.load_sites(str(wmn_file), category="Developer")
        assert "ExampleWMN" in wmn_sites
        assert "DisabledWMN" not in wmn_sites
        assert wmn_sites["ExampleWMN"]["url"] == "https://example.org/u/{account}"

        legacy_file = tmp_path / "legacy.json"
        legacy_file.write_text(
            json.dumps({
                "LegacySite": {
                    "url": "https://legacy.example/{}",
                    "category": "Social",
                    "error_type": "text",
                    "error_code": 404,
                    "error_text": "No user",
                    "redirect_contains": "/login",
                }
            }),
            encoding="utf-8",
        )
        legacy_sites = osint_tool.load_sites(str(legacy_file))
        assert "LegacySite" in legacy_sites
        assert "{account}" in legacy_sites["LegacySite"]["url"]
        assert "No user" in legacy_sites["LegacySite"]["m_strings"]
        assert "/login" in legacy_sites["LegacySite"]["login_redirect_contains"]


class TestClassificationRules:
    def setup_method(self):
        self.sites = osint_tool.load_sites()

    def test_found_from_saved_github_fixture(self):
        body = _read_fixture("github_found.html")
        res = osint_tool.classify_site_response(
            platform="GitHub",
            config=self.sites["GitHub"],
            username="octocat",
            target_url="https://github.com/octocat",
            status=200,
            final_url="https://github.com/octocat",
            body=body,
        )
        assert res["status"] == "FOUND"
        assert res["metadata"]["display_name"] == "octocat - Overview"
        assert res["metadata"]["public_mailto"] == "octocat@github.com"
        assert "https://dev.to/octocat" in res["metadata"]["public_links"]

    def test_not_found_404_and_soft_404_fixtures(self):
        gh_404 = _read_fixture("github_not_found.html")
        res_404 = osint_tool.classify_site_response(
            platform="GitHub",
            config=self.sites["GitHub"],
            username="nonexistent_xyz",
            target_url="https://github.com/nonexistent_xyz",
            status=404,
            final_url="https://github.com/nonexistent_xyz",
            body=gh_404,
        )
        assert res_404["status"] == "NOT_FOUND"

        rd_soft = _read_fixture("reddit_soft_404.html")
        res_soft = osint_tool.classify_site_response(
            platform="Reddit",
            config=self.sites["Reddit"],
            username="nonexistent_xyz",
            target_url="https://www.reddit.com/user/nonexistent_xyz",
            status=200,
            final_url="https://www.reddit.com/user/nonexistent_xyz",
            body=rd_soft,
        )
        assert res_soft["status"] == "NOT_FOUND"

    @pytest.mark.parametrize("code", [401, 403, 429, 999])
    def test_inconclusive_on_auth_or_rate_limit_status_codes(self, code):
        res = osint_tool.classify_site_response(
            platform="LinkedIn",
            config=self.sites["LinkedIn"],
            username="octocat",
            target_url="https://www.linkedin.com/in/octocat",
            status=code,
            final_url="https://www.linkedin.com/in/octocat",
            body="",
        )
        assert res["status"] == "INCONCLUSIVE"

    def test_inconclusive_on_login_redirect_login_title_and_captcha(self):
        res_redir = osint_tool.classify_site_response(
            platform="GitLab",
            config=self.sites["GitLab"],
            username="octocat",
            target_url="https://gitlab.com/octocat",
            status=200,
            final_url="https://gitlab.com/users/sign_in",
            body="",
        )
        assert res_redir["status"] == "INCONCLUSIVE"

        login_html = _read_fixture("login_wall.html")
        res_title = osint_tool.classify_site_response(
            platform="X (Twitter)",
            config=self.sites["X (Twitter)"],
            username="octocat",
            target_url="https://x.com/octocat",
            status=200,
            final_url="https://x.com/octocat",
            body=login_html,
        )
        assert res_title["status"] == "INCONCLUSIVE"

        captcha_html = _read_fixture("cloudflare_captcha.html")
        res_cap = osint_tool.classify_site_response(
            platform="CodePen",
            config=self.sites["CodePen"],
            username="octocat",
            target_url="https://codepen.io/octocat",
            status=200,
            final_url="https://codepen.io/octocat",
            body=captcha_html,
        )
        assert res_cap["status"] == "INCONCLUSIVE"

    def test_instagram_scrape_disabled_returns_inconclusive(self):
        res = osint_tool.classify_site_response(
            platform="Instagram",
            config=self.sites["Instagram"],
            username="octocat",
            target_url="https://www.instagram.com/octocat/",
            status=200,
            final_url="https://www.instagram.com/octocat/",
            body="<html></html>",
        )
        assert res["status"] == "INCONCLUSIVE"
        assert "Manual review" in res["reason"]

    def test_error_on_5xx_or_none_status(self):
        res_500 = osint_tool.classify_site_response(
            platform="GitHub",
            config=self.sites["GitHub"],
            username="octocat",
            target_url="https://github.com/octocat",
            status=502,
            final_url="https://github.com/octocat",
            body="Bad Gateway",
        )
        assert res_500["status"] == "ERROR"

        res_none = osint_tool.classify_site_response(
            platform="GitHub",
            config=self.sites["GitHub"],
            username="octocat",
            target_url="https://github.com/octocat",
            status=None,
            final_url="https://github.com/octocat",
            body="",
        )
        assert res_none["status"] == "ERROR"


class TestConfidenceScoringAndEvidence:
    def setup_method(self):
        self.sites = osint_tool.load_sites()

    def test_uncorroborated_finding_is_unverified_low(self):
        steam_html = _read_fixture("steam_found_uncorroborated.html")
        steam_res = osint_tool.classify_site_response(
            platform="Steam",
            config=self.sites["Steam"],
            username="unique_unverified_handle",
            target_url="https://steamcommunity.com/id/unique_unverified_handle",
            status=200,
            final_url="https://steamcommunity.com/id/unique_unverified_handle",
            body=steam_html,
        )
        assert steam_res["status"] == "FOUND"
        scored = osint_tool.score_findings_with_evidence([steam_res], {})
        assert scored[0]["confidence"] == "LOW"
        assert scored[0]["verification_state"] == "UNVERIFIED"
        assert scored[0]["evidence"] == []

    def test_corroborated_findings_get_high_medium_low_and_evidence(self):
        gh_html = _read_fixture("github_found.html")
        dev_html = _read_fixture("devto_found.html")
        gh = osint_tool.classify_site_response(
            platform="GitHub",
            config=self.sites["GitHub"],
            username="octocat",
            target_url="https://github.com/octocat",
            status=200,
            final_url="https://github.com/octocat",
            body=gh_html,
        )
        dev = osint_tool.classify_site_response(
            platform="Dev.to",
            config=self.sites["Dev.to"],
            username="octocat",
            target_url="https://dev.to/octocat",
            status=200,
            final_url="https://dev.to/octocat",
            body=dev_html,
        )
        # Bio + rel="me" mutual backlinks -> HIGH confidence & non-empty evidence
        scored = osint_tool.score_findings_with_evidence([gh, dev], {})
        assert scored[0]["confidence"] == "HIGH"
        assert scored[0]["verification_state"] == "CORROBORATED"
        kinds = {e["kind"] for e in scored[0]["evidence"]}
        assert "shared_bio" in kinds
        assert "rel_me" in kinds
        assert all(e["source_url"] and e["timestamp_utc"] for e in scored[0]["evidence"])

    def test_medium_and_avatar_hash_scoring_levels(self):
        a = {
            "platform": "GitHub",
            "username": "alice",
            "final_url": "https://github.com/alice",
            "status": "FOUND",
            "checked_at_utc": "2026-12-16T00:00:00Z",
            "metadata": {"external_website": "https://alice.example.com"},
        }
        b = {
            "platform": "CodePen",
            "username": "alice",
            "final_url": "https://codepen.io/alice",
            "status": "FOUND",
            "checked_at_utc": "2026-12-16T00:00:00Z",
            "metadata": {"external_website": "https://alice.example.com"},
        }
        # Shared website alone (weight 2) -> MEDIUM
        scored_med = osint_tool.score_findings_with_evidence([a, b], {})
        assert scored_med[0]["confidence"] == "MEDIUM"
        assert scored_med[0]["verification_state"] == "CORROBORATED"

        # Shared display name alone (weight 1) -> LOW (CORROBORATED, not UNVERIFIED)
        c = {
            "platform": "PyPI",
            "username": "bob",
            "final_url": "https://pypi.org/user/bob/",
            "status": "FOUND",
            "checked_at_utc": "2026-12-16T00:00:00Z",
            "metadata": {"display_name": "Robert Smith"},
        }
        d = {
            "platform": "npm",
            "username": "bob",
            "final_url": "https://www.npmjs.com/~bob",
            "status": "FOUND",
            "checked_at_utc": "2026-12-16T00:00:00Z",
            "metadata": {"display_name": "Robert Smith"},
        }
        scored_low = osint_tool.score_findings_with_evidence([c, d], {})
        assert scored_low[0]["confidence"] == "LOW"
        assert scored_low[0]["verification_state"] == "CORROBORATED"

        # Matching avatar perceptual hash (weight 3) -> HIGH
        e1 = {
            "platform": "GitHub",
            "username": "carol",
            "final_url": "https://github.com/carol",
            "status": "FOUND",
            "checked_at_utc": "2026-12-16T00:00:00Z",
            "metadata": {"avatar_ahash": "ff00ff00ff00ff00"},
        }
        e2 = {
            "platform": "GitLab",
            "username": "carol",
            "final_url": "https://gitlab.com/carol",
            "status": "FOUND",
            "checked_at_utc": "2026-12-16T00:00:00Z",
            "metadata": {"avatar_ahash": "ff00ff00ff00ff01"},
        }
        scored_ahash = osint_tool.score_findings_with_evidence([e1, e2], {})
        assert scored_ahash[0]["confidence"] == "HIGH"
        assert any(ev["kind"] == "avatar_ahash" for ev in scored_ahash[0]["evidence"])


class TestCandidateSelectionPivotingAndReporting:
    def test_candidate_selection_interactive_and_yes_all(self):
        items = [
            {"platform": "GitHub", "username": "octocat", "final_url": "https://github.com/octocat", "status": "FOUND", "metadata": {"display_name": "Octo"}},
            {"platform": "Steam", "username": "octocat", "final_url": "https://steamcommunity.com/id/octocat", "status": "FOUND", "metadata": {}},
        ]
        t_interactive = osint_tool.Target()
        chosen = osint_tool.prompt_candidate_selection(items, t_interactive, yes_all=False, input_fn=lambda _: "1")
        assert len(chosen) == 1
        assert chosen[0]["platform"] == "GitHub"
        assert len(t_interactive.confirmed_profiles) == 1
        assert len(t_interactive.rejected_keys) == 1

        t_auto = osint_tool.Target()
        chosen_all = osint_tool.prompt_candidate_selection(items, t_auto, yes_all=True)
        assert len(chosen_all) == 2
        assert len(t_auto.confirmed_profiles) == 2

    def test_seed_generation_marks_generated(self):
        seeds = osint_tool.generate_candidate_seeds(
            usernames=["octocat"],
            emails=["jane.doe+work@example.com"],
            names=["Jane Doe"],
            include_variants=True,
        )
        seed_map = dict(seeds)
        assert seed_map["octocat"] == "seed"
        assert seed_map["jane.doe"] == "generated"
        assert seed_map["janedoe"] == "generated"
        assert seed_map["octocat_"] == "generated"

    def test_pivot_pipeline_respects_depth_limit_and_visited_set(self, monkeypatch):
        calls = []

        async def fake_run_username_recon(usernames, sites, concurrency, timeout, extract_meta, proxy=None, seed_sources=None, depth=0, rate_limit_sec=1.0):
            calls.append((depth, list(usernames)))
            out = []
            for u in usernames:
                # Emit a cyclic handle reference back to depth 0 handle plus next depth handle
                next_handle = f"hop{depth + 1}"
                out.append({
                    "username": u,
                    "platform": "GitHub",
                    "category": "Developer",
                    "url": f"https://github.com/{u}",
                    "final_url": f"https://github.com/{u}",
                    "status": "FOUND",
                    "confidence": "LOW",
                    "verification_state": "UNVERIFIED",
                    "checked_at_utc": "2026-12-16T00:00:00Z",
                    "seed_source": (seed_sources or {}).get(u.lower(), "seed"),
                    "depth": depth,
                    "evidence": [],
                    "metadata": {"bio": f"Links to @hop0 and @{next_handle}"},
                })
            return out

        async def fake_enrich(username, timeout, proxy=None):
            return {"github": {"login": username, "commit_emails": []}}

        monkeypatch.setattr(osint_tool, "run_username_recon", fake_run_username_recon)
        monkeypatch.setattr(osint_tool, "fetch_public_enrichments", fake_enrich)

        target = osint_tool.Target()
        results, _, timeline = asyncio.run(
            osint_tool.run_pivot_recon_pipeline(
                target=target,
                initial_seeds=[("hop0", "seed")],
                sites={"GitHub": {"url": "https://github.com/{account}", "category": "Developer"}},
                concurrency=2,
                timeout=5,
                extract_meta=True,
                yes_all=True,
                max_depth=2,
                include_variants=False,
                interactive_prompt=False,
            )
        )
        depths_called = [d for d, _ in calls]
        assert depths_called == [0, 1, 2]
        # hop0 must never be re-scanned at depth 1 or 2
        assert calls[1][1] == ["hop1"]
        assert calls[2][1] == ["hop2"]
        assert len(results) == 3
        assert len(timeline) >= 3

    def test_phone_and_backend_api_sync(self):
        ph = osint_tool.run_phone_recon("+14155552671")
        assert ph["valid"] is True
        assert ph["region"]
        assert len(ph["manual_review_dorks"]) >= 4
        assert all(d["url"].startswith("https://www.google.com/search?q=") for d in ph["manual_review_dorks"])

        client = backend_api.app.test_client()
        health_resp = client.get("/health")
        assert health_resp.status_code == 200
        assert health_resp.get_json()["version"] == osint_tool.APP_VERSION

        bad_resp = client.post("/api/recon", json={})
        assert bad_resp.status_code == 400

        ok_resp = client.post("/api/recon", json={"phone": "+14155552671"})
        assert ok_resp.status_code == 200
        data = ok_resp.get_json()
        assert "disclaimer" in data
        assert "entity_graph" in data
        assert "timeline" in data
        assert len(data["entity_graph"]["phones"]) == 1


class TestTargetLockPivot:
    def test_extract_fingerprints_and_score_anchor(self):
        anchor = {
            "platform": "GitHub",
            "username": "octocat",
            "final_url": "https://github.com/octocat",
            "status": "FOUND",
            "metadata": {
                "display_name": "The Octocat",
                "bio": "Building open source tools @helper_dev https://octo.dev mailto:octo@octo.dev",
                "avatar_ahash": "ff00ff00ff00ff00",
                "avatar_url": "https://avatars.githubusercontent.com/u/583231?v=4",
                "public_links": "https://octo.dev",
                "public_mailto": "octocat@github.com",
            },
        }
        fp = osint_tool.extract_target_fingerprints(anchor)
        assert fp["anchor_platform"] == "GitHub"
        assert fp["anchor_handle"] == "octocat"
        assert fp["display_name"] == "The Octocat"
        assert "https://octo.dev" in fp["links"]
        assert "octocat@github.com" in fp["emails"]
        assert "helper_dev" in fp["mentioned_handles"]
        assert "octocat" not in fp["mentioned_handles"]

        # Candidate with matching avatar (+45), backlink (+35), shared link (+25), shared email (+40), bio overlap (+25), display name (+15) -> capped at 100
        strong_cand = {
            "platform": "Dev.to",
            "username": "octocat",
            "final_url": "https://dev.to/octocat",
            "status": "FOUND",
            "metadata": {
                "display_name": "The Octocat",
                "bio": "Building open source tools https://github.com/octocat",
                "avatar_ahash": "ff00ff00ff00ff01",
                "external_website": "https://octo.dev",
                "public_mailto": "octocat@github.com",
            },
        }
        score, reasons = osint_tool.score_candidate_against_anchor(strong_cand, fp)
        assert score == 100
        assert len(reasons) >= 5

    def test_pivot_on_fingerprints_and_api_pivot(self, monkeypatch):
        async def fake_run_username_recon(usernames, sites, concurrency, timeout, extract_meta, proxy=None, seed_sources=None, depth=0, rate_limit_sec=1.0):
            return [
                {
                    "username": u,
                    "platform": "GitHub",
                    "category": "Developer",
                    "url": f"https://github.com/{u}",
                    "final_url": f"https://github.com/{u}",
                    "status": "FOUND",
                    "confidence": "LOW",
                    "metadata": {"display_name": "The Octocat"},
                }
                for u in usernames
            ]

        monkeypatch.setattr(osint_tool, "run_username_recon", fake_run_username_recon)

        anchor = {
            "platform": "Instagram",
            "username": "octocat",
            "final_url": "https://www.instagram.com/octocat/",
            "status": "FOUND",
            "metadata": {
                "display_name": "The Octocat",
                "bio": "Security researcher @sec_octo working on https://octo.dev",
                "avatar_ahash": "00ff00ff00ff00ff",
            },
        }
        candidates = [
            anchor,
            {
                "platform": "GitHub",
                "username": "octocat",
                "final_url": "https://github.com/octocat",
                "status": "FOUND",
                "metadata": {
                    "display_name": "The Octocat",
                    "avatar_ahash": "00ff00ff00ff00ff",
                    "external_website": "https://octo.dev",
                },
            },
        ]
        client = backend_api.app.test_client()
        bad = client.post("/api/pivot", json={"anchor": {"platform": "GitHub"}})
        assert bad.status_code == 400

        ok = client.post("/api/pivot", json={"anchor": anchor, "candidates": candidates})
        assert ok.status_code == 200
        body = ok.get_json()
        assert body["fingerprints"]["anchor_platform"] == "Instagram"
        assert len(body["scored_matches"]) == 2
        assert body["scored_matches"][0]["is_anchor"] is True
        assert body["scored_matches"][1]["match_score"] >= 80
        assert len(body["secondary_handle_recon"]) >= 1
        assert body["secondary_handle_recon"][0]["username"] == "sec_octo"

