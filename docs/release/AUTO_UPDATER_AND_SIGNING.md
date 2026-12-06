# Automatic Updater & Cryptographic Signing Guide (macOS Apple Silicon)

**Application:** Kunj’s Productivity App (`com.dayflow.zero`)  
**Target Platform:** macOS Apple Silicon (`darwin-aarch64`)  
**Update Mechanism:** Official Tauri 2 Updater Plugin (`tauri-plugin-updater`) over HTTPS via GitHub Releases.

---

## 1. Security Architecture
- **HTTPS-Only Endpoints:** Configured to `https://github.com/KunjMaheshwari/DataFlow/releases/latest/download/latest.json`. Non-HTTPS endpoints are rejected at startup in `src-tauri/src/updater.rs`.
- **Mandatory Cryptographic Signature Verification:** Tauri 2 verifies Minisign Ed25519 signatures (`.sig`) against the embedded `plugins.updater.pubkey` before installing any update archive. Signature verification is never bypassed.
- **Private Key Isolation:** Only the **public key** is stored in `apps/desktop/src-tauri/tauri.conf.json` (`plugins.updater.pubkey`). The **private signing key** is NEVER committed to Git or bundled in the application.
- **Zero-Data-Loss Updates:** User data (`~/Library/Application Support/com.dayflow.zero/`) is stored outside the `.app` bundle and is preserved across all updates. Before restarting, `restart_for_update` gracefully shuts down the supervised Java 21 backend so SQLite checkpoints cleanly with zero orphan processes.
- **Offline & Unconfigured Resilience:** Updates are never mandatory for startup. When offline or when `plugins.updater.pubkey` is not yet configured, the app operates 100% normally and displays a clear status in **Settings → About**.

---

## 2. One-Time Key Generation (Repository Owner)
Generate a Tauri Minisign keypair locally (store the private key in a password manager and GitHub Actions Secrets — **never commit it**):

```bash
cd apps/desktop
pnpm tauri signer generate -w ~/.tauri/dayflow-zero.key
```

This outputs:
1. **Private key:** `~/.tauri/dayflow-zero.key` (plus your chosen password).
2. **Public key:** `~/.tauri/dayflow-zero.key.pub` (base64 string).

### Required Configuration Steps Before Publishing Signed Updates
1. Paste the contents of `~/.tauri/dayflow-zero.key.pub` into `apps/desktop/src-tauri/tauri.conf.json`:
   ```json
   "bundle": {
     "createUpdaterArtifacts": true
   },
   "plugins": {
     "updater": {
       "active": true,
       "dialog": false,
       "endpoints": [
         "https://github.com/KunjMaheshwari/DataFlow/releases/latest/download/latest.json"
       ],
       "pubkey": "<YOUR_BASE64_MINISIGN_PUBLIC_KEY>"
     }
   }
   ```
2. Add the following **GitHub Repository Secrets** (`Settings → Secrets and variables → Actions`):
   - `TAURI_SIGNING_PRIVATE_KEY`: full contents of `~/.tauri/dayflow-zero.key`
   - `TAURI_SIGNING_PRIVATE_KEY_PASSWORD`: the password used during key generation *(optional if none set)*
   - *(Optional, recommended for Gatekeeper)* macOS notarization secrets: `APPLE_CERTIFICATE`, `APPLE_CERTIFICATE_PASSWORD`, `APPLE_SIGNING_IDENTITY`, `APPLE_ID`, `APPLE_PASSWORD`, `APPLE_TEAM_ID`.

---

## 3. GitHub Releases `latest.json` Manifest Format (`darwin-aarch64`)
When building with `createUpdaterArtifacts: true` and `TAURI_SIGNING_PRIVATE_KEY` set, Tauri produces:
- `Kunj’s Productivity App.app.tar.gz` (macOS Apple Silicon updater bundle)
- `Kunj’s Productivity App.app.tar.gz.sig` (Minisign signature)

Upload the `.app.tar.gz`, `.app.tar.gz.sig`, `.dmg`, and `latest.json` to the GitHub Release:

```json
{
  "version": "1.0.1",
  "notes": "Bug fixes and performance improvements for macOS Apple Silicon.",
  "pub_date": "2026-12-10T12:00:00Z",
  "platforms": {
    "darwin-aarch64": {
      "signature": "<contents of Kunj's Productivity App.app.tar.gz.sig>",
      "url": "https://github.com/KunjMaheshwari/DataFlow/releases/download/v1.0.1/Kunj.s.Productivity.App_aarch64.app.tar.gz"
    }
  }
}
```

A ready-to-use GitHub Actions workflow template is provided at `.github/workflows/macos-signed-release.yml`.
