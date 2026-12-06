# HM World — Version 3 Verification & Test Report

**Date:** 2026-12-06  
**Target Android Application:** `com.aistudio.hmvirtualworld.kxrqzm` (Kotlin + Jetpack Compose M3 + OpenGL ES 2.0 + Room SQLite v2 + DataStore + Android Keystore AES-256-GCM + OkHttp 4.10)  
**Target Backend:** Cloudflare Workers + Durable Objects (`DistrictRoomDO` multi-room + `GlobalHubDO` with SQLite `new_sqlite_classes` & WebSocket Hibernation) + D1 (`0001_initial_schema.sql`, `0002_v3_accounts_and_rooms.sql`) + Cloudflare Pages Owner Dashboard  

---

## 1. Automated Verification & Build Summary

| Suite / Artifact | Command | Passed | Failed | Skipped | Measured Result |
| :--- | :--- | :---: | :---: | :---: | :--- |
| Cloudflare Worker + D1 v3 + DO + World Time + Seats + Cricket | `node --test cloudflare-backend/test/worker.test.mjs` | 8 | 0 | 0 | **PASS** |
| Android Unit + Robolectric | `gradle :app:testDebugUnitTest` (`ExampleRobolectricTest`: 18, `ExampleUnitTest`: 1) | 19 | 0 | 0 | **PASS** |
| Android Debug APK Build | `gradle :app:assembleDebug` | — | 0 | — | **PASS (`app/build/outputs/apk/debug/app-debug.apk`, `20,771,322` bytes)** |

*Environment note:* This build container does not have a live Android emulator/ADB, live Cloudflare credentials, or two physical Android devices. All backend D1/DO logic, cryptographic auth flows, IST solar calculations, clock anti-spoof, bench locks, team cricket state machine, Keystore token vault encryption, Room restoration, skeletal GLB keyframe deformation, and simulation math are verified by the automated suites above; live emulator/on-device rendering and internet two-device checks remain **MANUAL VERIFICATION REQUIRED** below.

---

## 2. Version 3 & Social Park / Real IST Verification Matrix

### A. Entry System, Permanent Accounts & Encrypted Token Vault
| # | Test Case | Expected Behavior | Verification Method | Status |
| :---: | :--- | :--- | :--- | :--- |
| 1 | Instant Guest Entry (`POST /api/guest/enter`) | Accepts display name only, issues unique `HM-G-XXXXXX`, allows duplicate names with distinct IDs, returns `roomKey` + access/refresh tokens | Automated (`worker.test.mjs` #2) | **PASS** |
| 2 | Permanent Account Creation (`POST /api/auth/register`) | Email + Password + Display Name (no OTP), PBKDF2-SHA256 100k hash, `HM-P-XXXXXX` ID, duplicate email rejected (`409`) | Automated (`worker.test.mjs` #3) | **PASS** |
| 3 | Password Login & Full Account Restore | `POST /api/auth/login` verifies password, returns full D1 snapshot; `HmWorldRepository.applyServerAuthoritativeSnapshot` restores profile, coins, inventory, vehicles, missions | Automated (`worker.test.mjs` #3 + `ExampleRobolectricTest`) | **PASS** |
| 4 | Guest-to-Permanent Account Upgrade | `POST /api/auth/upgrade-guest` converts active guest preserving exact `player_id`, coins, XP, vehicles, inventory & missions without duplication | Automated (`worker.test.mjs` #4) | **PASS** |
| 5 | Refresh Token Rotation & Reuse Detection | `POST /api/auth/refresh` rotates refresh token; replaying old token revokes entire session family (`401`) | Automated (`worker.test.mjs` #3) | **PASS** |
| 6 | Android Keystore AES-256-GCM Vault (`SecureTokenStorage`) | Tokens encrypted at rest in `hm_world_secure_vault` (never plaintext), supports rotation update, wipes cleanly on logout | Automated (`ExampleRobolectricTest`) | **PASS** |
| 7 | Zero Player-Facing Infra Settings | `OnlinePreferences.effectiveServerUrl` defaults internally to `BuildConfig.PRODUCTION_API_URL`; player Settings modal exposes no URL fields | Automated (`ExampleRobolectricTest`) + code inspection (`GameModals.kt`) | **PASS** |

### B. Multi-Room Scalability, Sync & 3D Skeletal GLB Assets
| # | Test Case | Expected Behavior | Verification Method | Status |
| :---: | :--- | :--- | :--- | :--- |
| 8 | Room Capacity Spillover & Isolation | `allocateRoomKey` routes overflow above capacity (20) from `room-1` to `room-2` (`city-1:CITY_CENTRE:room-2`) and isolates rooms | Automated (`worker.test.mjs` #5) | **PASS** |
| 9 | District Snapshot, `roomKey` & `connectedRooms` | `CloudflareMultiplayerClient` parses `room_snapshot` (`roomKey`, remote players/vehicles) and `global_hello` (`connectedRooms`) | Automated (`ExampleRobolectricTest`) | **PASS** |
| 10 | Two-Player Live Sync, Vehicle Locks & Anti-Cheat | `DistrictRoomDO` syncs players, prevents driver hijacking, enforces bounds/speed anti-cheat and nearby chat radius | Automated (`worker.test.mjs` #1, #7) | **PASS** |
| 11 | Static & Skeletal Rigged GLB Loading + Keyframe Deformation | `hm_pillar.glb`, `hm_arch_gate.glb`, and `hm_rigged_mascot.glb` parse cleanly; `evaluateSkinnedVertices` deforms mesh across animation keyframes | Automated (`ExampleRobolectricTest` — 2 GLB tests) | **PASS** |
| 12 | Live Multi-Device 3D Visuals & Floating Nameplates/Bubbles | Cross-device live movement, voice-free chat bubbles, projected nameplates, and room switching over internet | Live two-device internet test | **MANUAL VERIFICATION REQUIRED** |

### C. Owner Console, Moderation & Offline Preservation
| # | Test Case | Expected Behavior | Verification Method | Status |
| :---: | :--- | :--- | :--- | :--- |
| 13 | Owner Claim, Player Search/Inspect, Stats & Ban | Atomic first-run claim, `/api/owner/players` search & inspect, `registrationStats`, `d1Health`, and ban revocation | Automated (`worker.test.mjs` #6) | **PASS** |
| 14 | Cloudflare Pages Owner Dashboard Live Auth | Static dashboard renders `connectedRooms`, `rooms`, `registrationStats`, `d1Health`, `recentErrors`, and player inspector safely via `textContent` | Code inspected (`cloudflare-pages-owner/app.js`) + live deploy check | **MANUAL VERIFICATION REQUIRED** |
| 15 | Offline Story Mode, Room `MIGRATION_1_2`, Backup/Restore, Zero Fake Bots | 36+ missions, 5 vehicles, 16 collectibles, SHA-256 backup/restore, chunk frustum culling, fuel burn, and 0 fake players in `LocalOfflineAuthority` | Automated (`ExampleRobolectricTest`) | **PASS** |

### D. Real India Time (`Asia/Kolkata`), Night City & Social Bagh Garden Park
| # | Test Case | Expected Behavior | Verification Method | Status |
| :---: | :--- | :--- | :--- | :--- |
| 16 | Date-Sensitive IST Sunrise/Sunset & Timezone Independence | June 21 vs Dec 21 sunrise/sunset shift naturally in `Asia/Kolkata` regardless of device timezone; night lighting & stars ramp smoothly | Automated (`ExampleRobolectricTest`) | **PASS** |
| 17 | Online IST Sync & Wall-Clock Anti-Spoof | `GET /api/world/time` and WS `serverMs` anchor `ServerClockSync` to monotonic clock; device wall-clock jumps ignored | Automated (`worker.test.mjs` #8 + `ExampleRobolectricTest`) | **PASS** |
| 18 | Bagh Garden Off-Road Cricket, Café & Seat Locking | Cricket pitch moved off asphalt (`-86, 142`), rotated non-blocking benches lock authoritatively via `seat_occupy`/`seat_release` and release on walk/disconnect | Automated (`worker.test.mjs` #8 + `ExampleRobolectricTest`) | **PASS** |
| 19 | Social Emotes (`GREET`/`LAUGH`/`CLAP`) & Team Cricket | Emotes broadcast via DO; Team Saffron vs Team Teal match runs from `LOBBY` to `ACTIVE` to `FINISHED` | Automated (`worker.test.mjs` #8 + `ExampleRobolectricTest`) | **PASS** |
| 20 | Night Sky Stars, Light Pools & Wet Specular Visual Inspection | Visual check of OpenGL ES dusk/night city lighting, speech bubbles, and park café on Android device | Device / Streaming Emulator inspection | **MANUAL VERIFICATION REQUIRED** |
