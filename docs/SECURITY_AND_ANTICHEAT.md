# HM World — Security & Anti-Cheat Architecture (Version 3)

1. **Public Player ID ≠ Auth Secret**
   - Public handles are `HM-G-XXXXXX` (Guest) and `HM-P-XXXXXX` (Permanent).
   - Access tokens (24h TTL) and refresh tokens (30d TTL) are 32-byte CSPRNG secrets; D1 stores only their SHA-256 hashes (`token_hash`).

2. **Password Security (PBKDF2-SHA256)**
   - Permanent account registration, guest upgrades, and logins hash passwords using Web Crypto **PBKDF2-HMAC-SHA256 at 100,000 iterations** with a unique random 16-byte salt (`crypto.getRandomValues`) per user and constant-time digest comparison.
   - Passwords enforce minimum length >= 8 chars; emails are normalized/lowercased and validated; duplicate emails return HTTP `409`.

3. **Token Rotation, Reuse Detection & Android Keystore Vault**
   - `POST /api/auth/refresh` rotates refresh tokens atomically and marks the old token `replaced_by_hash`. Presenting an already-rotated token triggers **reuse detection** and revokes the entire `family_id`.
   - Each player account is capped at **3 concurrent active sessions** (oldest session automatically revoked on overflow).
   - On Android, `SecureTokenStorage` encrypts access tokens, refresh tokens, and session metadata inside **Android Keystore AES-256-GCM** (`hm_world_secure_vault` — never plaintext `SettingsDataStore`). All encrypted tokens are wiped immediately on Logout or Revocation.

4. **Server-Derived Identity & Authoritative Gameplay**
   - Every REST route and WebSocket frame derives `playerId`, `accountType`, and `displayName` strictly from the verified Bearer token on the server.
   - Economy actions (`/api/gameplay/shop/buy`, `/vehicle/buy`, `/mission/complete`, `/daily-reward`) validate prices, cooldowns, and balances server-side inside Cloudflare Worker + D1.

5. **No Hardcoded Owner Secrets or Player Infra Fields**
   - Ordinary players never configure server/Cloudflare URLs (`BuildConfig.PRODUCTION_API_URL` is internal).
   - Owner authentication uses Cloudflare Worker secret (`OWNER_PASSWORD` / `OWNER_PASSWORD_HASH`) or one-time atomic `/api/owner/claim` with PBKDF2-SHA256, and Pages dashboard tokens stay strictly in JS memory.

6. **Real-Time Room Anti-Cheat (`DistrictRoomDO`) & Clock Integrity**
   - **Bounds Check:** X/Z clamped/rejected outside `[-285, 285]`, Y outside `[-5, 65]`.
   - **Speed Guard:** Drops impossible teleport/speed spikes exceeding `46 m/s`.
   - **Chat Rate Limiting & Filtering:** Sliding window (max 5 messages / 10s), max 180 chars, duplicate spam throttling, profanity blocklist.
   - **Authoritative Vehicle & Bench Seat Locks:** Prevents concurrent driver hijacking and duplicate seat occupation (`seat_occupy` / auto-release on move or disconnect).
   - **Authoritative IST Time Sync (`ServerClockSync`):** Online rooms anchor server UTC epoch (`/api/world/time` + WS `serverMs`) against monotonic `elapsedRealtime()`, preventing device wall-clock spoofing from desynchronizing world lighting/schedules while preserving `Asia/Kolkata` offline fallback.
   - **Live Moderation:** Owner mutes/bans enforce instant WebSocket termination and D1 session revocation.
