import asyncio
import csv
import io
import json
import os
import subprocess
import sys
import tempfile
import unittest
from contextlib import redirect_stdout

import httpx

sys.path.insert(0, os.path.dirname(os.path.dirname(__file__)))

import osint_tool
from holehe_engine.modules.cms.gravatar import gravatar
from holehe_engine.modules.mails.mail_ru import mail_ru
from holehe_engine.modules.productivity.anydo import anydo
from holehe_engine.modules.social_media.facebook import facebook
from holehe_engine.modules.social_media.twitter import twitter
from holehe_engine.runner import _normalize_entry, _run_single_module, list_modules_metadata, run_account_checks


class HolehePortTests(unittest.TestCase):
    def test_discovery_finds_123_and_np_skips_4(self):
        all_mods = list_modules_metadata(no_password_recovery=False)
        np_mods = list_modules_metadata(no_password_recovery=True)
        self.assertEqual(len(all_mods), 123)
        self.assertEqual(len(all_mods) - len(np_mods), 4)

    def test_crashing_module_yields_error_entry(self):
        async def boom(email, client, out):
            raise RuntimeError("boom!")

        async def _run():
            sem = asyncio.Semaphore(5)
            async with httpx.AsyncClient() as client:
                return await _run_single_module(sem, "testcat", "boommod", boom, "boom.example", "a@b.com", client, 5.0)

        res = asyncio.run(_run())
        self.assertEqual(res["status"], "ERROR")
        self.assertTrue(res["error"])
        self.assertEqual(res["domain"], "boom.example")

    def test_normalization_statuses(self):
        self.assertEqual(_normalize_entry({"exists": True, "rateLimit": False}, "c")["status"], "FOUND")
        self.assertEqual(_normalize_entry({"exists": False, "rateLimit": False}, "c")["status"], "NOT_FOUND")
        self.assertEqual(_normalize_entry({"exists": False, "rateLimit": True}, "c")["status"], "RATE_LIMITED")
        self.assertEqual(_normalize_entry({"exists": False, "error": True}, "c")["status"], "ERROR")

    def test_invalid_email_rejected(self):
        with self.assertRaises(ValueError):
            asyncio.run(run_account_checks("not-an-email"))

    def test_cli_accounts_without_email_errors(self):
        proc = subprocess.run(
            [sys.executable, "osint_tool.py", "--accounts"],
            cwd=os.path.dirname(os.path.dirname(__file__)),
            capture_output=True,
            text=True,
        )
        self.assertEqual(proc.returncode, 0)
        self.assertIn("--accounts requires -e / --email", proc.stdout)

    def test_csv_and_report_exports_contain_accounts(self):
        sample_accounts = [
            {
                "name": "github",
                "domain": "github.com",
                "category": "programing",
                "method": "register",
                "status": "FOUND",
                "frequent_rate_limit": False,
                "rateLimit": False,
                "exists": True,
                "emailrecovery": None,
                "phoneNumber": None,
                "others": None,
            }
        ]
        report = {
            "generated_at_utc": "2026-12-20T00:00:00+00:00",
            "username_recon": [],
            "public_enrichments": {},
            "correlations": [],
            "domain_recon": None,
            "email_recon": {
                "email": "test@example.com",
                "mail_provider": "Example",
                "registered_accounts": sample_accounts,
            },
            "ip_recon": None,
            "image_exif": None,
            "google_dorks": [],
            "phone_recon": {},
        }
        with tempfile.TemporaryDirectory() as tmp:
            j_path, h_path = osint_tool.export_reports(report, "test_example", tmp)
            c_path = osint_tool.export_accounts_csv(sample_accounts, j_path)
            with open(j_path, "r", encoding="utf-8") as jf:
                jdata = json.load(jf)
            self.assertIn("registered_accounts", jdata["email_recon"])
            with open(h_path, "r", encoding="utf-8") as hf:
                hdata = hf.read()
            self.assertIn("Registered Accounts", hdata)
            self.assertIn("github.com", hdata)
            with open(c_path, "r", encoding="utf-8") as cf:
                rows = list(csv.DictReader(cf))
            self.assertEqual(rows[0]["category"], "programing")
            self.assertEqual(rows[0]["status"], "FOUND")

    def test_five_representative_modules_mocked(self):
        def handler(request: httpx.Request) -> httpx.Response:
            u = str(request.url)
            if "api.twitter.com" in u:
                return httpx.Response(200, json={"taken": True})
            if "sm-prod2.any.do" in u:
                return httpx.Response(200, json={"user_exists": True})
            if "account.mail.ru" in u:
                return httpx.Response(200, json={"status": 200, "body": {"emails": ["a***@b.com"], "phones": ["+1***99"]}})
            if "en.gravatar.com" in u:
                return httpx.Response(200, json={"entry": [{"displayName": "Test User", "profileUrl": "https://gravatar.com/test"}]})
            if "facebook.com/accounts/emailsignup" in u:
                return httpx.Response(200, text='{"config":{"csrf_token":"tok123"}}')
            if "facebook.com/api/v1/web/accounts/web_create_ajax/attempt" in u:
                return httpx.Response(200, json={"status": "ok", "errors": {"email": [{"code": "email_is_taken"}]}})
            return httpx.Response(404)

        async def _run():
            transport = httpx.MockTransport(handler)
            async with httpx.AsyncClient(transport=transport) as client:
                out = []
                await twitter("test@example.com", client, out)
                await anydo("test@example.com", client, out)
                await mail_ru("test@example.com", client, out)
                await gravatar("test@example.com", client, out)
                await facebook("test@example.com", client, out)
                return out

        results = asyncio.run(_run())
        self.assertEqual(len(results), 5)
        self.assertTrue(all(r["exists"] is True for r in results))
        self.assertEqual(results[2]["emailrecovery"], "a***@b.com")
        self.assertEqual(results[2]["phoneNumber"], "+1***99")


if __name__ == "__main__":
    unittest.main()
