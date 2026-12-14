# Privacy Policy — NodeVigil

**Last updated:** December 14, 2026

**NodeVigil** (formerly Server Monitor) is an open-source, self-hosted server and Docker monitoring app. Your privacy is respected by design:

## 1. Data Collection & Storage
- **No developer servers or analytics:** NodeVigil does **not** collect, transmit, or sell any telemetry, analytics, crash reports, or personal data to the developer or any third party.
- **Local-only storage:** Your server URLs, bearer tokens, SSH credentials (username, password, or private keys), saved profiles, pinned services, and metrics history are stored **strictly locally** on your Android device (encrypted using Android `EncryptedSharedPreferences` / AES-256-GCM and a local Room SQLite database). Optional profile exports can be encrypted with AES-256-GCM using your own passphrase.

## 2. Network Connections
- **Your Server:** The app connects **only** to the server IP/URL or SSH host that you explicitly configure.
- **GitHub Releases (GitHub APK flavor only):** The non-store GitHub release build optionally checks `api.github.com/repos/MGS1994/nodevigil/releases/latest` to notify you of newer open-source releases. The store/F-Droid build disables self-update checks (`ENABLE_SELF_UPDATE=false`).

## 3. Permissions
- `INTERNET`: Required to connect to your self-hosted server agent or SSH host.
- `POST_NOTIFICATIONS` *(optional)*: Used solely for local alerts when a container stops, host CPU/disk usage crosses thresholds, or a background update/deploy job completes.

## 4. Contact
For questions or issues, please open an issue at:  
https://github.com/MGS1994/nodevigil/issues
