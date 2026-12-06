# HM World — Database Schema, Humanoid Avatars & Real-Time Network Protocol

## 1. Cloudflare D1 & Android Room Schemas
Cloudflare D1 is migrated via `0001_initial_schema.sql` + `0002_v3_accounts_and_rooms.sql` + `0003_v4_human_avatars.sql`, paired with Android Room `version = 3` (`MIGRATION_1_2` + `MIGRATION_2_3`):

- **`player_profiles`**: `player_id` (PK: `HM-G-XXXXXX` guest or `HM-P-XXXXXX` permanent), `display_name`, `account_type` (`GUEST`/`PERMANENT`), `level`, `xp`, `coins`, `health`, `max_health`, `active_district`, `is_banned`, `ban_reason`, `muted_until_ms`, `created_at_ms`, `last_seen_ms`.
- **`users`**: `user_id` (PK), `player_id` (UNIQUE FK), `email_normalized` (UNIQUE), `email_raw`, `password_hash`, `password_salt`, `hash_algorithm` (`pbkdf2-sha256-100k`), `role` (`PLAYER`/`OWNER`), `created_at_ms`, `updated_at_ms`.
- **`guest_players`**: tracks guest lifecycle, `expires_at_ms`, and `converted_user_id` / `converted_at_ms` on guest-to-permanent upgrade.
- **`player_sessions`**: `session_id`, `player_id`, `token_hash` (SHA-256 of access token), `account_type`, `device_label`, `expires_at_ms`, `last_active_ms`, `revoked`. (Max 3 concurrent sessions enforced per account.)
- **`refresh_tokens`**: `token_hash`, `session_id`, `player_id`, `family_id`, `expires_at_ms`, `revoked`, `replaced_by_hash` (for refresh rotation + reuse detection).
- **`password_reset_tokens`**: short-lived single-use reset token hashes.
- **`avatar_settings`** (`avatar_config` in Room): `gender`, `skin_tone_index`, `hair_style_index`, `hair_color_hex`, `outfit_id`, `outfit_primary_color`, `outfit_secondary_color`, `shoe_style_index`, `accessory_id`, `body_type`, `facial_expression`, plus v4 additions `face_style_index` (`0..3`) and `eye_color_hex` (`INTEGER`, default `4281212438` = `0xFF2E1E16`).
- **`player_inventory`**, **`player_vehicles`**, **`player_statistics`**, **`player_missions`**, **`player_achievements`**, **`player_rewards`**, **`game_settings`**: server-authoritative player state restored on login across devices.
- **`room_metadata`**: `room_key` (`city-1:<DISTRICT>:room-N`), `instance_id`, `district_id`, `room_number`, `capacity` (20), `active_players`, `updated_at_ms`.
- **`reports`**, **`moderation_records`**, **`backend_error_logs`**, plus `owner_credentials`, `owner_sessions`, `announcements`, `world_events`, `remote_config`, `owner_audit_logs`.

### 3D Humanoid Avatar Asset Pipeline
- Character geometry uses pre-compiled 19-bone skeletal `.glb` rigs generated via `tools/generate_human_avatars.py` (Python glTF 2.0 sculptor — Blender is not installed in the container): `hm_human_male_lod0.glb` / `lod1.glb`, `hm_human_female_lod0.glb` / `lod1.glb`, plus modular hairstyles `hm_hair_0.glb`..`hm_hair_5.glb`.
- `GlbAssetLoader` parses multi-material primitives (`skin`, `eye_sclera`, `eye_iris`, `eyebrow`, `lips`, `top_garment`, `bottom_garment`, `shoes`) and evaluates live skeletal poses across all 19 bones with animation cross-blending, facial blinking, talking lip modulation, and bone-attached props/accessories.

All Worker queries use D1 `.prepare(...).bind(...)` parameterized bindings exclusively, and `sanitizeAvatarObject` validates avatar payloads across REST and Durable Object WebSockets.

## 2. REST Endpoints (HTTPS JSON)
- **Public & Room Allocation:**
  - `GET /api/health` → D1 health check (`ok`), `maintenanceMode`, `motd`, `serverTimeMs`.
  - `GET /api/world/time` → `{ ok, serverTimeMs, timezone: 'Asia/Kolkata', istOffsetMinutes: 330 }` for authoritative India Standard Time sync (`ServerClockSync`).
  - `GET /api/world/config` → remote config, announcements, active events, `districtCounts`, `connectedRooms`.
  - `POST /api/rooms/allocate` → allocates available `roomKey` (`city-1:<DISTRICT>:room-N`) with capacity spillover.
- **Guest & Account Auth (No OTP / No Email Verification):**
  - `POST /api/guest/enter` → `{ displayName }` → assigns `HM-G-XXXXXX`, creates `GUEST` profile + session + `roomKey` + full `snapshot`.
  - `POST /api/auth/register` → `{ displayName, email, password }` → creates `PERMANENT` `HM-P-XXXXXX` account (returns `409` on duplicate email), access + refresh tokens, `roomKey`, and `snapshot`.
  - `POST /api/auth/login` → `{ email, password }` → verifies PBKDF2-SHA256 password, issues access + refresh tokens, restores full D1 `snapshot`.
  - `POST /api/auth/upgrade-guest` → (`Authorization: Bearer <guestAccessToken>`) `{ email, password, displayName? }` → upgrades `GUEST` to `PERMANENT` preserving the exact `player_id`, coins, XP, avatar, vehicles, inventory, and missions.
  - `POST /api/auth/refresh` → `{ refreshToken }` → validates, rotates refresh token, revokes entire family on reuse.
  - `POST /api/auth/logout` / `POST /api/auth/logout-all` → revokes current or all sessions + refresh tokens.
  - `POST /api/auth/forgot-password` / `POST /api/auth/reset-password` → issues/consumes single-use reset token.
  - `GET /api/auth/me` (and alias `/api/guest/me`), `GET /api/player/state`, `POST /api/player/sync-avatar`.
- **Server-Authoritative Gameplay Sync:**
  - `POST /api/gameplay/shop/buy`
  - `POST /api/gameplay/vehicle/buy`
  - `POST /api/gameplay/mission/complete`
  - `POST /api/gameplay/daily-reward`
  - `POST /api/report`
- **Owner Endpoints (`Authorization: Bearer <ownerToken>` except status/claim/login):**
  - `GET /api/owner/status`, `POST /api/owner/claim`, `POST /api/owner/login`
  - `GET /api/owner/dashboard` → `totalOnline`, `connectedRooms`, `rooms`, `registrationStats`, `d1Health`, `recentErrors`, `openReports`, `players`, `announcements`, `activeEvents`, `config`, `auditLogs`.
  - `GET /api/owner/players?q=...` and `GET /api/owner/players/<playerId>` → search & inspect full profile snapshot.
  - `POST /api/owner/announce`, `/maintenance`, `/config`, `/events`, `/moderate`, `/reports/resolve`.

## 3. WebSocket Protocol (WSS via Durable Objects)
1. **Multi-Room District Socket:** `wss://<worker>/ws/district/<DISTRICT_ID>?token=<accessToken>&roomKey=<roomKey>`
   - Worker resolves room instance from `roomKey` (or allocates `<instanceId>:<DISTRICT_ID>:room-N`), then routes to `env.DISTRICT_ROOM.idFromName(roomKey)`.
   - Handles `player_state`, `chat` (`DISTRICT` | `NEARBY`), `emote` (`GREET`, `LAUGH`, `CLAP`, `DANCE`, `WAVE`, `SIT`, `CHEER`, `MEDITATE`, `PUSHUP`, `SALUTE`), `seat_occupy`, `seat_release`, `cricket_lobby_action` (`join_team`, `start_match`, `play_shot`, `leave_lobby`, `reset_lobby`), `veh_enter`, `veh_exit`, `veh_state`, `veh_horn`, `activity_invite`, and `ping`.
   - Emits `room_snapshot` (includes `serverMs`, `roomKey`, `seats`, `cricket`), `player_join`, `player_leave`, `player_update`, `chat_msg`, `emote_event`, `seat_lock_result`, `seat_update`, `cricket_state`, `veh_lock_result`, `veh_update`, `veh_horn_event`, `activity_invite`, `pong` (includes `serverMs`), `system_notice`, `error`.
2. **Global Hub Socket:** `wss://<worker>/ws/global?token=<accessToken>`
   - Singleton `env.GLOBAL_HUB.idFromName("global_v1")`.
   - Emits `global_hello` (`serverMs`, `totalOnline`, `connectedRooms`, `counts`), `district_counts`, `chat_msg` (`GLOBAL` | `PRIVATE`), `announcement`, `maintenance`, `kicked`, and `pong` (`serverMs`).
