# AGENTS.md — KosherPlay Shield / מגן כשר (repo KosherPlay-Shield)

Handover to ChatGPT / OpenAI Codex, 13 Dec 2026. Claude no longer develops this project; Codex is the lead developer.

Android kosher filter/shield app `pro.kosherplay.shield`. **This is the owner's company product**: do not delete or remove anything without telling him first. Customers are on the company's Google Play app Kosher Play (`com.smart.kp`) — do not touch that app.

## ⚠️ Security
This repository is **PUBLIC** on GitHub. The owner was asked to make it private. Do not add anything sensitive. Recommend he switches it to private.

## State on 13 Dec 2026
- Branches: `main` (`5cd99c5`, fail-safe when build secrets are missing), `company-merge` (`d00a65c`, newest: owner AI assistant wired), `apk-builds` (outputs).
- Last APK: `KosherPlay_Shield_v2.7.6_TEST-NOT-FOR-CUSTOMERS.apk` (2.7.6, versionCode 276), SHA-256 `b503c3ccd586da6f526255f07fc868899b6db18919e22bcd5599978dc7ad40be`. **TEST only — not for customers.**

## Structure / build
`app/src` (Android, no Gradle — built by `build_apk.py` with aapt/d8/apksigner), `server/` (Node: device signature, unlock/recovery codes, owner assistant), `tools/check_secrets.py` (pre-release check), `release/`.
CI `.github/workflows/build-apk.yml` on `company-merge` / `main`. Secrets: `KEYSTORE_BASE64 KEYSTORE_PASS KEY_ALIAS KEY_PASS DEVICE_API_KEY RECOVERY_SECRET API_BASE_URL`. Server env: `DEVICE_API_KEY RECOVERY_SECRET SUPPORT_KEY ANTHROPIC_API_KEY ASSISTANT_MODEL ASSISTANT_DEVICE_IDS`.

## Project-specific rules
- Only the owner (owner PIN, hashed) can remove blocking. No hard-coded bypass codes (they were removed on purpose — never add them back).

## Hard rules (owner's, binding for every agent)
- The owner is **David Amrani** (GitHub `davidamrani12344-lgtm`). He reads **only simple Hebrew**: every report, question or PR text meant for him is short, simple Hebrew.
- **No production deploy, no change to a live/active version, no publishing (Google Play or elsewhere), no APK distribution, no new charges or paid services** without his explicit written approval.
- **Never delete** a project, branch, release, data or service. Never rewrite git history. Never force-push.
- Work on a new branch `codex/<topic>` and open a pull request. Build only TEST/debug APKs unless he approves a release.
- **Backward compatibility:** keep the `applicationId`, the signing certificate, increasing `versionCode`, saved-data keys and existing features. Never remove a feature without his approval.
- **No secrets** (passwords, API keys, tokens, keystores) in code, commits, issues, logs or chat. They live only in GitHub Secrets / the hosting provider. Check only that a secret exists, never print it.
- **Truth in testing:** mark PASS only for tests that really ran. Keep apart: automated / emulator / real phone (Samsung Galaxy A06 is his test phone). Never hide failures or missing parts; never invent results.
- Make only the changes the task needs. No unnecessary refactors.
