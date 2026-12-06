# HM World (Android) — Version 3

An Indian 3D open-world Android game built in **Kotlin**, **Jetpack Compose (Material 3)**, **OpenGL ES 2.0**, **Room SQLite (v2)**, **Preferences DataStore**, and a **Cloudflare Workers + Durable Objects + D1 + Pages** online multiplayer backend (`₹0/month` free tier, zero Firebase).

## Key Features Implemented

### 1. User Entry, Guest & Permanent Accounts (Zero Server Config for Players)
- **Three-Tab Launch Entry (`MainMenuScreen`):**
  - **Play as Guest:** Enter display name only → instant globally unique `HM-G-XXXXXX` ID, automatic room assignment (`city-1:<DISTRICT>:room-N`), live world entry.
  - **Create Account:** Display name, Email, Password, Confirm Password (no OTP, no email verification, no Firebase) → `HM-P-XXXXXX` ID with PBKDF2-SHA256 100k password hashing and encrypted token storage.
  - **Login:** Email + Password + Forgot/Reset Password flow → restores profile, coins, level/XP, avatar, inventory, vehicles, and mission progress from D1.
  - **Play Offline:** Full offline story mode with zero fake multiplayer bots (`LocalOfflineAuthority`).
- **Guest-to-Permanent Upgrade:** Active guests can upgrade to a permanent account inside Pause/Settings, preserving the exact `player_id`, coins, XP, avatar, vehicles, inventory, and missions.
- **Internal Production Endpoint:** Players never enter or configure server/Cloudflare URLs (`BuildConfig.PRODUCTION_API_URL`, configurable at build time via `HM_BACKEND_BASE_URL`).

### 2. Expanded HM City (12 Connected Districts)
- **City Centre (Rajpath Chowk):** Rangoli Fountain, HM Heritage Gate, static `.glb` Ashoka Heritage Pillar (`hm_pillar.glb`), Clock Tower, Notice Board.
- **Residential (Shanti Nagar):** Independent houses, apartments, Safehouse interior, floating Parkour Summit platforms.
- **Indian Bazaar (Chandni Bazaar):** Static `.glb` Bazaar Toran Arch (`hm_arch_gate.glb`), Sharma Kirana, Vastra Kendra Boutique, Masala Dhaba, Raju's Tea Stall.
- **Entertainment (Masti Hub):** Skeletal rigged & animated `.glb` Festival Mascot (`hm_rigged_mascot.glb`), Neon Rhythm Arcade, Bhangra Dance Floor, Live Music Stage, Eastern Express Flyover ramp.
- **Social Green Park (Bagh Garden):** 4 organized quadrants off asphalt roads — Friends Seating Plaza, Lotus Lake & Fountain Promenade, Bagh Garden Chai & Snacks Café + Illuminated Gazebo, Open Amphitheatre Stage, and Gully Cricket Pitch (Solo Super Over + Online Team Saffron vs Team Teal).
- **Vehicle District (Raftar Zone):** Raftar Customs Garage, HM Auto Showroom, Bharat Fuel Pump.
- **Combat Arena (Akhaada):** Training ring + isolated 1v1 Duel Sanctuary.
- **HM Junction Transit Hub, Civic Services Hub (Hospital & Police HQ), Nalanda Campus (University Quiz + Football + Parkour), Kaveri East Suburbs, Ganga-Yamuna Riverfront.**

### 3. Real India Time (`Asia/Kolkata`), Night City & 3D Graphics Pipeline
- **Real-World India Time (`IndiaTimeEngine` & `ServerClockSync`):** Live `Asia/Kolkata` time synced online via `GET /api/world/time` and WebSocket `serverMs` (anchored to monotonic `SystemClock.elapsedRealtime()` with seamless offline fallback). Date-sensitive NOAA sunrise/sunset calculations across selectable Indian cities (`DELHI`, `MUMBAI`, `BENGALURU`, `VARANASI`, `JAIPUR`) drive smooth Dawn, Morning, Daytime, Afternoon, Sunset, Evening, and Night sky/sun/moon lighting, twinkling starfield, IST NPC daily routines, and adaptive procedural `AudioTrack` city ambience.
- **Night City Lighting:** Emissive shop/apartment windows, neon district signs, streetlamps, park lamps, glowing lotus fountain/gazebo/flower beds, distance-culled translucent ground light pools, wet road specular reflections (`0.85f` in rain), and zebra crossings.
- **glTF 2.0 Loader (`GlbAssetLoader`):** Loads `.glb` static meshes (`hm_pillar.glb`, `hm_arch_gate.glb`) plus rigged skeletal `nodes`, `skins` (`JOINTS_0`, `WEIGHTS_0`, `inverseBindMatrices`), and keyframe `animations` (`hm_rigged_mascot.glb`) evaluated via CPU linear blend skinning into dynamic `GlMesh` vertex buffers.
- **OpenGL ES 2.0 Engine:** Procedural mipmapped textures, Blinn-Phong specular lighting, distance fog, contact shadows, `WorldChunkManager` 48m×48m frustum culling, and 3-tier LOD.

### 4. Gameplay, Social Interaction, Vehicles & Multi-Room Multiplayer
- **Real Social Interactions:** `GREET` (Namaste), `LAUGH`, `CLAP`, `DANCE`, `WAVE`, `SIT`/`Stand Up` (authoritative DO bench locking), 3D-projected floating speech bubbles above live speakers, and Team Cricket matches.
- **36+ Missions, 5 Upgradeable Vehicles, 16 Collectibles, 13 Achievements.**
- **Multi-Room Cloudflare Scalability:** Isolated `DistrictRoomDO` rooms (`city-1:<DISTRICT>:room-N`, capacity 20 with automatic spillover), `GlobalHubDO` chat/DMs/counts, server-authoritative progression endpoints, and Android Keystore AES-256-GCM vault (`SecureTokenStorage`).
- **Owner Console:** Cloudflare Pages admin console (`/cloudflare-pages-owner/`) + in-app Android Owner Console with Connected Rooms, Active Rooms, Registration Stats, D1 Health, Player Search + Profile Inspector, Backend Errors, and live moderation.

## Verification Snapshot
- **Cloudflare Backend (`node --test cloudflare-backend/test/worker.test.mjs`):** 8 / 8 passing.
- **Android Unit + Robolectric (`gradle :app:testDebugUnitTest`):** 19 / 19 passing (18 Robolectric + 1 JVM unit test).
- **Android Debug APK (`gradle :app:assembleDebug`):** Built cleanly at `app/build/outputs/apk/debug/app-debug.apk` (`20,771,322` bytes).

## Documentation
- `docs/FREE_SERVICE_REPORT.md` — ₹0/month Cloudflare stack & free-tier engineering
- `docs/PRESERVATION_CHECKLIST.md` — Offline v2 features & zero-fake-bot invariants preserved
- `docs/DATABASE_AND_PROTOCOL.md` — D1 v3 schema, REST auth/gameplay routes & WebSocket room protocol
- `docs/SECURITY_AND_ANTICHEAT.md` — PBKDF2-SHA256, Keystore AES-256-GCM vault, refresh rotation & anti-cheat
- `docs/TERMUX_DEPLOYMENT_GUIDE.md` — Android Termux Cloudflare D1 + Worker + Pages deployment guide
- `docs/MULTIPLAYER_TEST_REPORT.md` — Verification matrix & exact test/APK build measurements
