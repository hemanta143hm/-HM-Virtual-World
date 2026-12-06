# HM World — ₹0/Month Free-Tier Architecture Report

This architecture runs **real online multiplayer** for HM World with **₹0 / $0 monthly infrastructure cost** and **no Firebase** dependencies.

## Selected Cloud Stack (Verified Free Tiers)

| Layer | Service | Free Tier Limits | Why Selected & Cost Control |
| :--- | :--- | :--- | :--- |
| **API & WebSocket Edge** | **Cloudflare Workers (Free)** | 100,000 requests/day (resets 00:00 UTC), 10 ms CPU/invocation, 128 MB RAM, 50 subrequests/req | Terminates HTTPS REST + WebSocket upgrades near Indian edge PoPs; zero cold-start VM billing. |
| **Real-Time Rooms** | **Cloudflare Durable Objects (SQLite + WebSocket Hibernation)** | Free tier access via `new_sqlite_classes` (5 GB account storage, 100 classes, 10 GB/DO); hard cutoff on exceed | Provides single-writer authoritative state per district (`DistrictRoomDO`) + global chat/DM hub (`GlobalHubDO`) without idle duration charges via `ctx.acceptWebSocket()`. |
| **Persistent Database** | **Cloudflare D1 (SQLite)** | Up to 10 DBs, 500 MB/DB, 5M rows read/day, 100,000 rows written/day, 50 queries/invocation | Stores guest profiles, hashed session tokens, reports, moderation/bans, announcements, remote config, and owner audit logs. Movement ticks stay in DO memory (0 D1 writes/sec). |
| **Owner Admin Web UI** | **Cloudflare Pages (Free)** | Unlimited static bandwidth, 500 builds/month, 20,000 files/site | Hosts static Owner Dashboard (`cloudflare-pages-owner/`) connecting via CORS + `Authorization: Bearer` to the Worker. |
| **Local Device Save** | **Room SQLite v2 + DataStore** | Unlimited on-device | Preserves offline story mode, 36 missions, inventory, garage, and settings identically when offline. |

## Explicitly Excluded Paid / Non-Compliant Services
- **Zero Firebase:** No `firebase-auth`, `firebase-firestore`, `firebase-ai`, or `google-services.json` reliance.
- **Zero Paid VPS / Containers:** No AWS EC2, Railway paid tier, Render sleep traps, or managed Postgres.
- **No Credit Card Surprise Billing:** Cloudflare Workers/DO/D1 Free plan applies hard daily cutoffs instead of metered overage charges.

## Quota Preservation Engineering
1. **Delta Movement Throttling:** Android client sends movement updates at ~10 Hz only while moving/changing state, plus lightweight keepalive pings.
2. **No Per-Tick D1 Writes:** High-frequency positions, emotes, and vehicle poses live purely in Durable Object memory (`DistrictRoomDO`) and Hibernation attachments. D1 is written only on guest registration, reports, moderation, announcements, events, config edits, and owner login/audit.
3. **Graceful Quota Fallback:** If the Worker returns HTTP 429 / 503 or WebSocket closes under maintenance/quota exhaustion, the Android app switches cleanly into preserved Offline Mode without crashing or fabricating fake bots.
