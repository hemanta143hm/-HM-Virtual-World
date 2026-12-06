# HM World — Termux (Android-Only) Cloudflare Deployment Guide

You can deploy the entire online backend + Owner Admin Dashboard from an Android phone using **Termux** (`₹0/month` free Cloudflare account, no PC required).

## 1. Install Prerequisites in Termux
```bash
pkg update && pkg upgrade -y
pkg install nodejs-lts git -y
npm install -g wrangler
```

## 2. Log Into Cloudflare (Free Tier)
```bash
wrangler login
```
*(Follow the browser link opened on your Android phone and approve Wrangler.)*

## 3. Create D1 Database & Apply Schema
Inside `cloudflare-backend/`:
```bash
cd cloudflare-backend
wrangler d1 create hm-world-db
```
Copy the returned `database_id` into `cloudflare-backend/wrangler.toml` under `[[d1_databases]]`.
Then run **both** schema migrations on the remote D1 database:
```bash
wrangler d1 migrations apply hm-world-db --remote
```

## 4. Configure Owner Secrets (Zero Hardcoded Passwords)
Run these commands in Termux so your owner password is stored encrypted inside Cloudflare Worker Secrets:
```bash
wrangler secret put OWNER_PASSWORD
# Enter a strong password (10+ characters) when prompted

# Optional: Set an uppercase Base32 TOTP secret for 2FA codes
# wrangler secret put OWNER_TOTP_SECRET
```
*(Note: If you omit `OWNER_PASSWORD` on first deploy, the first person to open `/api/owner/claim` or the Owner Login "First-Run Setup" form can atomically claim ownership once.)*

## 5. Deploy Worker + Durable Objects
```bash
wrangler deploy
```
Note the live URL printed by Wrangler, e.g.:
`https://hm-world-backend.<your-subdomain>.workers.dev`

## 6. Deploy Owner Dashboard to Cloudflare Pages (Free)
From the project root:
```bash
wrangler pages project create hm-world-owner --production-branch=main
wrangler pages deploy cloudflare-pages-owner --project-name=hm-world-owner
```
Open the resulting `https://hm-world-owner.pages.dev` URL, paste your Worker URL (`https://hm-world-backend.<your-subdomain>.workers.dev`), and log in with your Owner password.

## 7. Point the HM World Android Release APK at Your Live Server
Ordinary players never enter a server URL inside the game UI. Set `HM_BACKEND_BASE_URL` when building the APK (via environment variable or Gradle property) so `BuildConfig.PRODUCTION_API_URL` bakes in your deployed Worker URL:
```bash
HM_BACKEND_BASE_URL=https://hm-world-backend.<your-subdomain>.workers.dev gradle :app:assembleDebug
```
*(Owners/maintainers can also temporarily override the URL inside the password-protected **In-App Owner Console** for staging tests without rebuilding.)*
