"""The store upload key (signs the Google Play / Galaxy Store build).

Kept encrypted in the project's Supabase Vault (server-only), created once on the first store build. The runner writes
it to a temporary file for the build and deletes it; nothing is printed or committed. Google Play App Signing keeps the
real app-signing key; this upload key can be reset from the Play Console if it is ever lost.
"""
import base64
import os
import secrets
import subprocess
import sys

sys.path.insert(0, os.path.dirname(__file__))
import supabase_setup as S  # noqa: E402

NAME, PW_NAME, ALIAS = "android_upload_keystore", "android_upload_keystore_pw", "lo2ta-upload"


def get(ref, name):
    r = S.sql(ref, f"select decrypted_secret as s from vault.decrypted_secrets where name = '{name}'") or []
    return r[0]["s"] if r else None


def main():
    ref = S.existing_ref()
    out = os.environ["RUNNER_TEMP"] + "/upload.jks"
    b64, pw = get(ref, NAME), get(ref, PW_NAME)
    if not b64 or not pw:
        pw = secrets.token_urlsafe(24)
        subprocess.run(["keytool", "-genkeypair", "-keystore", out, "-storetype", "PKCS12", "-alias", ALIAS, "-keyalg", "RSA",
                        "-keysize", "4096", "-validity", "10000", "-storepass", pw, "-keypass", pw, "-dname", "CN=Lo2ta, O=Lo2ta, C=EG"],
                       check=True, capture_output=True)
        b64 = base64.b64encode(open(out, "rb").read()).decode()
        S.sql(ref, f"select vault.create_secret('{b64}', '{NAME}')")
        S.sql(ref, f"select vault.create_secret('{pw}', '{PW_NAME}')")
        print("upload key: created and stored in the Supabase vault")
    else:
        open(out, "wb").write(base64.b64decode(b64))
        print("upload key: loaded from the Supabase vault")
    print(f"::add-mask::{pw}")
    with open(os.environ["GITHUB_ENV"], "a") as f:
        f.write(f"UPLOAD_KEYSTORE={out}\nUPLOAD_KEYSTORE_PASSWORD={pw}\nUPLOAD_KEY_ALIAS={ALIAS}\n")
    fp = subprocess.run(["keytool", "-list", "-v", "-keystore", out, "-storepass", pw], capture_output=True, text=True).stdout
    print("upload key SHA-256:", next((l.split("SHA256:")[1].strip() for l in fp.splitlines() if "SHA256:" in l), "?"))


if __name__ == "__main__":
    main()
