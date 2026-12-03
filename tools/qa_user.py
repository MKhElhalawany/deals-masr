"""Throw-away test account for the automated emulator run (QA build only). New password every run; nothing printed."""
import os
import secrets
import sys

import httpx

sys.path.insert(0, os.path.dirname(__file__))
import supabase_setup as S  # noqa: E402

EMAIL = "qa-bot@lo2ta.app"


def main():
    ref = S.existing_ref()
    url, svc, anon = f"https://{ref}.supabase.co", S.server_key(ref), S.publishable_key(ref)
    print(f"::add-mask::{svc}")
    pw = secrets.token_urlsafe(18)
    h = {"apikey": svc, "Authorization": f"Bearer {svc}"}
    users = httpx.get(f"{url}/auth/v1/admin/users?per_page=1000", headers=h, timeout=30).json().get("users", [])
    u = next((x for x in users if x.get("email") == EMAIL), None)
    if u:
        httpx.put(f"{url}/auth/v1/admin/users/{u['id']}", headers=h, json={"password": pw, "email_confirm": True}, timeout=30).raise_for_status()
    else:
        httpx.post(f"{url}/auth/v1/admin/users", headers=h, json={"email": EMAIL, "password": pw, "email_confirm": True,
                   "user_metadata": {"full_name": "QA bot"}}, timeout=30).raise_for_status()
    top = httpx.get(f"{url}/rest/v1/deals?select=id&active=eq.true&order=deal_pct.desc.nullslast&limit=1",
                    headers=h, timeout=30).json()
    top = top if isinstance(top, list) else []
    print(f"::add-mask::{pw}")
    with open(os.environ["GITHUB_ENV"], "a") as f:
        f.write(f"QA_EMAIL={EMAIL}\nQA_PW={pw}\nQA_DEAL={(top[0].get('id', '') if top else '')}\nSUPABASE_URL={url}\nSUPABASE_ANON_KEY={anon}\n")
    print("QA account ready")


if __name__ == "__main__":
    main()
