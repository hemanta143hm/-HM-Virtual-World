import {
  ACCESS_TOKEN_TTL_MS,
  DEFAULT_ROOM_CAPACITY,
  GUEST_SESSION_TTL_MS,
  OWNER_SESSION_TTL_MS,
  PASSWORD_RESET_TTL_MS,
  REFRESH_TOKEN_TTL_MS,
  SlidingRateLimiter,
  VALID_DISTRICTS,
  buildCorsHeaders,
  generatePublicPlayerId,
  hashPasswordPbkdf2,
  jsonResponse,
  randomBytesHex,
  sanitizeAvatarObject,
  sha256Hex,
  timingSafeEqual,
  validateAndNormalizeEmail,
  validatePasswordStrength,
  validatePlayerName,
  verifyPasswordPbkdf2,
  verifyTotpCode
} from './security.js';
import {
  SERVER_SHOP_ITEMS,
  SERVER_VEHICLES,
  applyServerXpAndCoins,
  missionRewardFor
} from './catalog.js';
export { DistrictRoomDO } from './districtRoomDO.js';
export { GlobalHubDO } from './globalHubDO.js';

const restRateLimiter = new SlidingRateLimiter(60_000, 120);
const authAttemptLimiter = new SlidingRateLimiter(300_000, 15);
const ownerAuthLimiter = new SlidingRateLimiter(300_000, 12);

const MAX_ACTIVE_DEVICES_PER_ACCOUNT = 3;

async function recordBackendError(env, route, message, nowMs) {
  try {
    await env.DB.prepare(
      'INSERT INTO backend_error_logs (id, route, error_message, created_at_ms) VALUES (?, ?, ?, ?)'
    )
      .bind(`ERR-${randomBytesHex(6)}`, String(route).slice(0, 80), String(message).slice(0, 240), nowMs)
      .run();
  } catch {}
}

async function getWorldConfig(env) {
  const row = await env.DB.prepare('SELECT value_json FROM remote_config WHERE key = ?')
    .bind('world_settings')
    .first();
  if (!row || !row.value_json) {
    return {
      maintenanceMode: false,
      motd: 'Welcome to HM City Online!',
      weatherMode: 'AUTO',
      maxChatChars: 180
    };
  }
  try {
    return JSON.parse(row.value_json);
  } catch {
    return { maintenanceMode: false, motd: 'Welcome to HM City Online!', weatherMode: 'AUTO', maxChatChars: 180 };
  }
}

async function getActiveAnnouncements(env, nowMs) {
  const res = await env.DB.prepare(
    'SELECT id, title, body, created_at_ms, expires_at_ms FROM announcements WHERE expires_at_ms > ? ORDER BY created_at_ms DESC LIMIT 10'
  )
    .bind(nowMs)
    .all();
  return res.results || [];
}

async function getActiveEvents(env, nowMs) {
  const res = await env.DB.prepare(
    'SELECT event_id, title, description, district_id, reward_coins, starts_at_ms, ends_at_ms FROM world_events WHERE ends_at_ms > ? ORDER BY starts_at_ms ASC LIMIT 12'
  )
    .bind(nowMs)
    .all();
  return res.results || [];
}

async function allocateRoom(env, districtId, preferredRoomKey = null) {
  const capacity = Math.max(2, Number(env?.MAX_ROOM_CAPACITY || DEFAULT_ROOM_CAPACITY));
  const hub = env.GLOBAL_HUB.get(env.GLOBAL_HUB.idFromName('global_v1'));
  const resp = await hub.fetch('https://global-hub/internal/allocate-room', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ districtId, preferredRoomKey, capacity })
  });
  const data = await resp.json();
  if (!resp.ok || !data.ok) {
    return { ok: false, error: data.error || 'Rooms full', status: resp.status || 503 };
  }
  return data;
}

async function issuePlayerSessionPair(env, playerId, accountType, deviceLabel, nowMs) {
  // Enforce multi-device session cap cleanly (revoke oldest active sessions beyond limit)
  const existing = await env.DB.prepare(
    'SELECT session_id FROM player_sessions WHERE player_id = ? AND revoked = 0 AND expires_at_ms > ? ORDER BY created_at_ms ASC'
  )
    .bind(playerId, nowMs)
    .all();
  const activeRows = existing.results || [];
  if (activeRows.length >= MAX_ACTIVE_DEVICES_PER_ACCOUNT) {
    const excessCount = activeRows.length - MAX_ACTIVE_DEVICES_PER_ACCOUNT + 1;
    for (let i = 0; i < excessCount; i++) {
      const oldSid = activeRows[i].session_id;
      await env.DB.prepare('UPDATE player_sessions SET revoked = 1 WHERE session_id = ?').bind(oldSid).run();
      await env.DB.prepare('UPDATE refresh_tokens SET revoked = 1 WHERE session_id = ?').bind(oldSid).run();
    }
  }

  const sessionId = `SES-${randomBytesHex(10)}`;
  const familyId = `FAM-${randomBytesHex(10)}`;
  const accessToken = randomBytesHex(32);
  const accessHash = await sha256Hex(accessToken);
  const refreshToken = randomBytesHex(36);
  const refreshHash = await sha256Hex(refreshToken);

  const ttl = accountType === 'GUEST' ? GUEST_SESSION_TTL_MS : ACCESS_TOKEN_TTL_MS;
  const expiresAtMs = nowMs + ttl;
  const refreshExpiresMs = nowMs + (accountType === 'GUEST' ? GUEST_SESSION_TTL_MS : REFRESH_TOKEN_TTL_MS);

  await env.DB.prepare(
    `INSERT INTO player_sessions (session_id, player_id, token_hash, account_type, device_label, created_at_ms, expires_at_ms, last_active_ms, revoked)
     VALUES (?, ?, ?, ?, ?, ?, ?, ?, 0)`
  )
    .bind(sessionId, playerId, accessHash, accountType, String(deviceLabel || 'Android').slice(0, 40), nowMs, expiresAtMs, nowMs)
    .run();

  await env.DB.prepare(
    `INSERT INTO refresh_tokens (token_hash, session_id, player_id, family_id, expires_at_ms, revoked, replaced_by_hash, created_at_ms)
     VALUES (?, ?, ?, ?, ?, 0, NULL, ?)`
  )
    .bind(refreshHash, sessionId, playerId, familyId, refreshExpiresMs, nowMs)
    .run();

  return { sessionId, accessToken, refreshToken, expiresAtMs, refreshExpiresMs };
}

async function authenticatePlayerToken(env, rawToken, nowMs = Date.now()) {
  if (!rawToken || typeof rawToken !== 'string' || rawToken.length < 24) return null;
  const tokenHash = await sha256Hex(rawToken);
  const row = await env.DB.prepare(
    `SELECT s.session_id, s.expires_at_ms, s.revoked, s.account_type AS session_account_type,
            p.player_id, p.display_name, p.account_type, p.level, p.xp, p.coins, p.health, p.max_health,
            p.active_district, p.is_banned, p.ban_reason, p.muted_until_ms,
            a.gender, a.skin_tone_index, a.hair_style_index, a.hair_color_hex, a.outfit_id,
            a.outfit_primary_color, a.outfit_secondary_color, a.shoe_style_index, a.accessory_id,
            a.body_type, a.facial_expression, a.face_style_index, a.eye_color_hex
     FROM player_sessions s
     JOIN player_profiles p ON p.player_id = s.player_id
     LEFT JOIN avatar_settings a ON a.player_id = p.player_id
     WHERE s.token_hash = ?`
  )
    .bind(tokenHash)
    .first();

  if (!row || row.revoked === 1 || row.expires_at_ms <= nowMs) return null;
  return row;
}

async function loadFullPlayerSnapshot(env, playerId) {
  const [profile, avatar, inv, vehs, stats, missions, achievements, rewards, settings, userRow] = await Promise.all([
    env.DB.prepare('SELECT * FROM player_profiles WHERE player_id = ?').bind(playerId).first(),
    env.DB.prepare('SELECT * FROM avatar_settings WHERE player_id = ?').bind(playerId).first(),
    env.DB.prepare('SELECT item_id, category, quantity, is_equipped FROM player_inventory WHERE player_id = ?').bind(playerId).all(),
    env.DB.prepare('SELECT vehicle_id, vehicle_type, primary_color, engine_level, armor_level, is_owned FROM player_vehicles WHERE player_id = ?').bind(playerId).all(),
    env.DB.prepare('SELECT * FROM player_statistics WHERE player_id = ?').bind(playerId).first(),
    env.DB.prepare('SELECT mission_id, status, current_step, progress_count, completed_count, best_time_seconds FROM player_missions WHERE player_id = ?').bind(playerId).all(),
    env.DB.prepare('SELECT achievement_id, progress, is_unlocked, unlocked_at_ms FROM player_achievements WHERE player_id = ?').bind(playerId).all(),
    env.DB.prepare('SELECT last_daily_epoch_day, daily_streak, total_claimed_coins FROM player_rewards WHERE player_id = ?').bind(playerId).first(),
    env.DB.prepare('SELECT graphics_quality, language, show_minimap, camera_sensitivity FROM game_settings WHERE player_id = ?').bind(playerId).first(),
    env.DB.prepare('SELECT email_raw, role FROM users WHERE player_id = ?').bind(playerId).first()
  ]);

  return {
    profile: profile || null,
    email: userRow?.email_raw || null,
    role: userRow?.role || 'PLAYER',
    avatar: avatar || {},
    inventory: inv.results || [],
    vehicles: vehs.results || [],
    statistics: stats || {},
    missions: missions.results || [],
    achievements: achievements.results || [],
    rewards: rewards || { last_daily_epoch_day: -1, daily_streak: 0, total_claimed_coins: 0 },
    settings: settings || { graphics_quality: 'MEDIUM', language: 'ENGLISH', show_minimap: 1, camera_sensitivity: 1.0 }
  };
}

async function seedInitialServerAccount(env, playerId, displayName, accountType, avatarObj, nowMs) {
  const av = sanitizeAvatarObject(avatarObj);
  await env.DB.prepare(
    `INSERT INTO player_profiles (player_id, display_name, account_type, level, xp, coins, health, max_health, active_district, is_banned, muted_until_ms, created_at_ms, last_seen_ms)
     VALUES (?, ?, ?, 1, 0, 500, 100, 100, 'RESIDENTIAL', 0, 0, ?, ?)`
  )
    .bind(playerId, displayName, accountType, nowMs, nowMs)
    .run();

  await env.DB.prepare(
    `INSERT INTO avatar_settings (player_id, gender, skin_tone_index, hair_style_index, hair_color_hex, outfit_id, outfit_primary_color, outfit_secondary_color, shoe_style_index, accessory_id, body_type, facial_expression, face_style_index, eye_color_hex, updated_at_ms)
     VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`
  )
    .bind(
      playerId,
      av.gender,
      av.skinToneIndex,
      av.hairStyleIndex,
      av.hairColorHex,
      av.outfitId,
      av.outfitPrimaryColor,
      av.outfitSecondaryColor,
      av.shoeStyleIndex,
      av.accessoryId,
      av.bodyType,
      av.facialExpression,
      av.faceStyleIndex,
      av.eyeColorHex,
      nowMs
    )
    .run();

  await env.DB.prepare(
    `INSERT INTO player_vehicles (id, player_id, vehicle_id, vehicle_type, primary_color, engine_level, armor_level, is_owned, updated_at_ms)
     VALUES (?, ?, 'veh_auto_starter', 'AUTO_RICKSHAW', ?, 1, 1, 1, ?)`
  )
    .bind(`PV-${randomBytesHex(8)}`, playerId, SERVER_VEHICLES.veh_auto_starter.color, nowMs)
    .run();

  await env.DB.prepare(
    `INSERT INTO player_statistics (player_id, total_missions_completed, total_deliveries, total_knockouts, duels_won, distance_driven_meters, cricket_high_score, football_high_score, parkour_best_sec, updated_at_ms)
     VALUES (?, 0, 0, 0, 0, 0, 0, 0, NULL, ?)`
  )
    .bind(playerId, nowMs)
    .run();

  await env.DB.prepare(
    `INSERT INTO player_rewards (player_id, last_daily_epoch_day, daily_streak, total_claimed_coins, updated_at_ms)
     VALUES (?, -1, 0, 0, ?)`
  )
    .bind(playerId, nowMs)
    .run();

  await env.DB.prepare(
    `INSERT INTO game_settings (player_id, graphics_quality, language, show_minimap, camera_sensitivity, updated_at_ms)
     VALUES (?, 'MEDIUM', 'ENGLISH', 1, 1.0, ?)`
  )
    .bind(playerId, nowMs)
    .run();
}

async function allocateUniquePlayerId(env, accountType) {
  let pid = generatePublicPlayerId(accountType);
  for (let i = 0; i < 6; i++) {
    const exists = await env.DB.prepare('SELECT player_id FROM player_profiles WHERE player_id = ?')
      .bind(pid)
      .first();
    if (!exists) return pid;
    pid = generatePublicPlayerId(accountType);
  }
  return pid;
}

function formatAvatarFromRow(row) {
  return {
    gender: row.gender || 'MALE',
    skinToneIndex: row.skin_tone_index ?? 2,
    hairStyleIndex: row.hair_style_index ?? 1,
    hairColorHex: row.hair_color_hex ?? 0xFF1E1B18,
    outfitId: row.outfit_id || 'outfit_kurta_saffron',
    outfitPrimaryColor: row.outfit_primary_color ?? 0xFFFF9F1C,
    outfitSecondaryColor: row.outfit_secondary_color ?? 0xFF1E293B,
    shoeStyleIndex: row.shoe_style_index ?? 0,
    accessoryId: row.accessory_id || 'acc_none',
    bodyType: row.body_type || 'ATHLETIC',
    facialExpression: row.facial_expression || 'HAPPY',
    faceStyleIndex: row.face_style_index ?? 0,
    eyeColorHex: row.eye_color_hex ?? 0xFF2E1E16
  };
}

async function authenticateOwnerBearer(request, env, nowMs = Date.now()) {
  const auth = request.headers.get('Authorization') || '';
  if (!auth.startsWith('Bearer ')) return false;
  const rawToken = auth.slice(7).trim();
  if (rawToken.length < 24) return false;
  const tokenHash = await sha256Hex(rawToken);
  const row = await env.DB.prepare(
    'SELECT token_hash, expires_at_ms, revoked FROM owner_sessions WHERE token_hash = ?'
  )
    .bind(tokenHash)
    .first();
  if (!row || row.revoked === 1 || row.expires_at_ms <= nowMs) return false;
  return true;
}

async function resolveOwnerConfiguredState(env) {
  const envSecretConfigured = Boolean(env.OWNER_PASSWORD || env.OWNER_PASSWORD_HASH);
  const dbRow = await env.DB.prepare(
    'SELECT id, password_hash, salt_hex, totp_secret FROM owner_credentials WHERE id = ?'
  )
    .bind('owner')
    .first();
  return {
    envSecretConfigured,
    dbClaimed: Boolean(dbRow),
    canClaimFirstRun: !envSecretConfigured && !dbRow,
    totpEnabled: Boolean(env.OWNER_TOTP_SECRET || dbRow?.totp_secret),
    dbRow
  };
}

async function verifyOwnerSecretAndTotp(env, password, totpCode, nowMs) {
  if (typeof password !== 'string' || password.length < 4) return false;
  const state = await resolveOwnerConfiguredState(env);
  let passwordOk = false;

  if (env.OWNER_PASSWORD_HASH && env.OWNER_PASSWORD_SALT) {
    passwordOk = await verifyPasswordPbkdf2(password, env.OWNER_PASSWORD_SALT, env.OWNER_PASSWORD_HASH);
  } else if (env.OWNER_PASSWORD) {
    passwordOk = timingSafeEqual(password, env.OWNER_PASSWORD);
  } else if (state.dbRow) {
    passwordOk = await verifyPasswordPbkdf2(password, state.dbRow.salt_hex, state.dbRow.password_hash);
  } else {
    return false;
  }

  if (!passwordOk) return false;
  const totpSecret = env.OWNER_TOTP_SECRET || state.dbRow?.totp_secret || '';
  if (totpSecret) {
    return await verifyTotpCode(totpSecret, totpCode, nowMs);
  }
  return true;
}

async function writeAuditLog(env, action, targetId, detailsObj, nowMs) {
  await env.DB.prepare(
    'INSERT INTO owner_audit_logs (id, action, target_id, details_json, created_at_ms) VALUES (?, ?, ?, ?, ?)'
  )
    .bind(randomBytesHex(12), action, targetId || null, JSON.stringify(detailsObj || {}), nowMs)
    .run();
}

async function broadcastToGlobalAndDistricts(env, payload) {
  let roomsList = [];
  try {
    const hub = env.GLOBAL_HUB.get(env.GLOBAL_HUB.idFromName('global_v1'));
    await hub.fetch('https://global-hub/internal/broadcast', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(payload)
    });
    const sumResp = await hub.fetch('https://global-hub/internal/summary');
    const sum = await sumResp.json();
    roomsList = sum.rooms || [];
  } catch {}

  if (
    payload.action === 'kick_or_ban' ||
    payload.action === 'mute_update' ||
    payload.action === 'maintenance_kick'
  ) {
    for (const r of roomsList) {
      try {
        const room = env.DISTRICT_ROOM.get(env.DISTRICT_ROOM.idFromName(r.roomKey));
        await room.fetch('https://district-room/internal/control', {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify(payload)
        });
      } catch {}
    }
  }
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    const cors = buildCorsHeaders(request, env);

    if (request.method === 'OPTIONS') {
      return new Response(null, { status: 204, headers: cors });
    }

    const clientIp = request.headers.get('CF-Connecting-IP') || 'local';
    const nowMs = Date.now();

    // --- WebSocket Upgrades ---
    if (url.pathname === '/ws/global' || url.pathname.startsWith('/ws/district/')) {
      const token = url.searchParams.get('token') || '';
      const player = await authenticatePlayerToken(env, token, nowMs);
      if (!player) {
        return jsonResponse({ error: 'Invalid or expired session token.' }, 401, cors);
      }
      if (player.is_banned === 1) {
        return jsonResponse({ error: `Account banned: ${player.ban_reason || 'Policy violation'}` }, 403, cors);
      }
      const config = await getWorldConfig(env);
      if (config.maintenanceMode) {
        return jsonResponse({ error: 'HM City Online is in maintenance mode.', maintenanceMode: true }, 503, cors);
      }

      if (url.pathname === '/ws/global') {
        const hub = env.GLOBAL_HUB.get(env.GLOBAL_HUB.idFromName('global_v1'));
        const forwardUrl = new URL('https://global-hub/ws');
        forwardUrl.searchParams.set('playerId', player.player_id);
        forwardUrl.searchParams.set('displayName', player.display_name);
        forwardUrl.searchParams.set('accountType', player.account_type || 'GUEST');
        forwardUrl.searchParams.set('districtId', player.active_district || 'RESIDENTIAL');
        forwardUrl.searchParams.set('roomKey', url.searchParams.get('roomKey') || `city-1:${player.active_district || 'RESIDENTIAL'}:room-1`);
        forwardUrl.searchParams.set('mutedUntilMs', String(player.muted_until_ms || 0));
        return hub.fetch(new Request(forwardUrl.toString(), request));
      }

      const districtId = url.pathname.replace('/ws/district/', '').trim();
      if (!VALID_DISTRICTS.has(districtId)) {
        return jsonResponse({ error: 'Unknown district.' }, 400, cors);
      }

      const requestedRoomKey = url.searchParams.get('roomKey');
      const alloc = await allocateRoom(env, districtId, requestedRoomKey);
      if (!alloc.ok) {
        return jsonResponse({ error: alloc.error, atCapacity: true }, alloc.status || 503, cors);
      }

      const roomStub = env.DISTRICT_ROOM.get(env.DISTRICT_ROOM.idFromName(alloc.roomKey));
      const forwardUrl = new URL('https://district-room/ws');
      forwardUrl.searchParams.set('roomKey', alloc.roomKey);
      forwardUrl.searchParams.set('instanceId', alloc.instanceId);
      forwardUrl.searchParams.set('districtId', alloc.districtId);
      forwardUrl.searchParams.set('roomNumber', String(alloc.roomNumber));
      forwardUrl.searchParams.set('capacity', String(alloc.capacity));
      forwardUrl.searchParams.set('playerId', player.player_id);
      forwardUrl.searchParams.set('displayName', player.display_name);
      forwardUrl.searchParams.set('accountType', player.account_type || 'GUEST');
      forwardUrl.searchParams.set('avatar', JSON.stringify(formatAvatarFromRow(player)));
      forwardUrl.searchParams.set('mutedUntilMs', String(player.muted_until_ms || 0));

      const roomResp = await roomStub.fetch(new Request(forwardUrl.toString(), request));
      // If a race filled that room, allocate next open room automatically
      if (roomResp.status === 409) {
        const retryAlloc = await allocateRoom(env, districtId, null);
        if (!retryAlloc.ok) {
          return jsonResponse({ error: retryAlloc.error, atCapacity: true }, 503, cors);
        }
        const retryStub = env.DISTRICT_ROOM.get(env.DISTRICT_ROOM.idFromName(retryAlloc.roomKey));
        forwardUrl.searchParams.set('roomKey', retryAlloc.roomKey);
        forwardUrl.searchParams.set('instanceId', retryAlloc.instanceId);
        forwardUrl.searchParams.set('roomNumber', String(retryAlloc.roomNumber));
        return retryStub.fetch(new Request(forwardUrl.toString(), request));
      }
      return roomResp;
    }

    if (!restRateLimiter.allow(clientIp, nowMs)) {
      return jsonResponse({ error: 'Too many requests. Please slow down.' }, 429, cors);
    }

    try {
      // 1. Health & World Info
      if (url.pathname === '/api/health' && request.method === 'GET') {
        const config = await getWorldConfig(env);
        const passwordResetAvailable = Boolean(env.RESEND_API_KEY && env.RESET_FROM_EMAIL);
        return jsonResponse(
          {
            ok: true,
            service: 'hm-world-cloudflare-backend',
            version: 3,
            serverTimeMs: nowMs,
            maintenanceMode: Boolean(config.maintenanceMode),
            motd: config.motd || '',
            passwordResetAvailable,
            roomCapacity: Number(env?.MAX_ROOM_CAPACITY || DEFAULT_ROOM_CAPACITY)
          },
          200,
          cors
        );
      }

      if (url.pathname === '/api/world/time' && request.method === 'GET') {
        return jsonResponse(
          {
            ok: true,
            serverTimeMs: nowMs,
            timezone: 'Asia/Kolkata',
            istOffsetMinutes: 330
          },
          200,
          cors
        );
      }

      if (url.pathname === '/api/world/config' && request.method === 'GET') {
        const [config, announcements, events] = await Promise.all([
          getWorldConfig(env),
          getActiveAnnouncements(env, nowMs),
          getActiveEvents(env, nowMs)
        ]);
        let globalSummary = { totalOnline: 0, connectedRoomCount: 0, districtCounts: {} };
        try {
          const hub = env.GLOBAL_HUB.get(env.GLOBAL_HUB.idFromName('global_v1'));
          const resp = await hub.fetch('https://global-hub/internal/summary');
          globalSummary = await resp.json();
        } catch {}
        return jsonResponse({ ok: true, serverTimeMs: nowMs, config, announcements, events, ...globalSummary }, 200, cors);
      }

      // 2. Room Allocation Endpoint
      if (url.pathname === '/api/rooms/allocate' && request.method === 'POST') {
        const auth = request.headers.get('Authorization') || '';
        const token = auth.startsWith('Bearer ') ? auth.slice(7).trim() : '';
        const player = await authenticatePlayerToken(env, token, nowMs);
        if (!player) return jsonResponse({ error: 'Unauthorized' }, 401, cors);
        const body = await request.json();
        const districtId = VALID_DISTRICTS.has(body.districtId) ? body.districtId : 'RESIDENTIAL';
        const alloc = await allocateRoom(env, districtId, body.preferredRoomKey || null);
        if (!alloc.ok) return jsonResponse({ error: alloc.error }, alloc.status || 503, cors);
        await env.DB.prepare(
          `INSERT OR REPLACE INTO room_metadata (room_key, instance_id, district_id, room_number, capacity, active_players, updated_at_ms)
           VALUES (?, ?, ?, ?, ?, 1, ?)`
        )
          .bind(alloc.roomKey, alloc.instanceId, alloc.districtId, alloc.roomNumber, alloc.capacity, nowMs)
          .run();
        return jsonResponse(alloc, 200, cors);
      }

      // 3. Guest Play — Instant Entry (Name only -> HM-G-XXXXXX)
      if (url.pathname === '/api/guest/enter' && request.method === 'POST') {
        if (!authAttemptLimiter.allow(`guest:${clientIp}`, nowMs)) {
          return jsonResponse({ error: 'Too many guest entry attempts. Wait a moment.' }, 429, cors);
        }
        const body = await request.json();
        const config = await getWorldConfig(env);
        if (config.maintenanceMode) {
          return jsonResponse({ error: 'Server is currently in maintenance mode.', maintenanceMode: true }, 503, cors);
        }

        const nameCheck = validatePlayerName(body.displayName);
        if (!nameCheck.ok) {
          return jsonResponse({ error: nameCheck.error }, 400, cors);
        }

        // Resume active guest session if valid token provided
        if (body.existingToken) {
          const existing = await authenticatePlayerToken(env, body.existingToken, nowMs);
          if (existing && existing.account_type === 'GUEST') {
            if (existing.is_banned === 1) {
              return jsonResponse({ error: `Account banned: ${existing.ban_reason || 'Moderation ban'}` }, 403, cors);
            }
            await env.DB.prepare('UPDATE player_profiles SET display_name = ?, last_seen_ms = ? WHERE player_id = ?')
              .bind(nameCheck.displayName, nowMs, existing.player_id)
              .run();
            const [snapshot, alloc, announcements, events] = await Promise.all([
              loadFullPlayerSnapshot(env, existing.player_id),
              allocateRoom(env, existing.active_district || 'RESIDENTIAL', body.preferredRoomKey),
              getActiveAnnouncements(env, nowMs),
              getActiveEvents(env, nowMs)
            ]);
            if (!alloc.ok) return jsonResponse({ error: alloc.error }, 503, cors);
            return jsonResponse(
              {
                ok: true,
                accountType: 'GUEST',
                playerId: existing.player_id,
                displayName: nameCheck.displayName,
                accessToken: body.existingToken,
                sessionToken: body.existingToken,
                refreshToken: body.existingRefreshToken || null,
                expiresAtMs: existing.expires_at_ms,
                mutedUntilMs: existing.muted_until_ms || 0,
                assignedRoom: alloc,
                ...snapshot,
                config,
                announcements,
                events
              },
              200,
              cors
            );
          }
        }

        const playerId = await allocateUniquePlayerId(env, 'GUEST');
        await seedInitialServerAccount(env, playerId, nameCheck.displayName, 'GUEST', body.avatar, nowMs);
        await env.DB.prepare(
          `INSERT INTO guest_players (player_id, display_name, converted_user_id, converted_at_ms, created_at_ms, expires_at_ms)
           VALUES (?, ?, NULL, NULL, ?, ?)`
        )
          .bind(playerId, nameCheck.displayName, nowMs, nowMs + GUEST_SESSION_TTL_MS)
          .run();

        const tokens = await issuePlayerSessionPair(env, playerId, 'GUEST', body.deviceLabel || 'Android', nowMs);
        const [snapshot, alloc, announcements, events] = await Promise.all([
          loadFullPlayerSnapshot(env, playerId),
          allocateRoom(env, 'RESIDENTIAL'),
          getActiveAnnouncements(env, nowMs),
          getActiveEvents(env, nowMs)
        ]);
        if (!alloc.ok) return jsonResponse({ error: alloc.error }, 503, cors);

        return jsonResponse(
          {
            ok: true,
            accountType: 'GUEST',
            playerId,
            displayName: nameCheck.displayName,
            accessToken: tokens.accessToken,
            sessionToken: tokens.accessToken,
            refreshToken: tokens.refreshToken,
            expiresAtMs: tokens.expiresAtMs,
            mutedUntilMs: 0,
            assignedRoom: alloc,
            ...snapshot,
            config,
            announcements,
            events
          },
          201,
          cors
        );
      }

      // 4. Create Permanent Account (Email + Password, NO OTP)
      if (url.pathname === '/api/auth/register' && request.method === 'POST') {
        if (!authAttemptLimiter.allow(`reg:${clientIp}`, nowMs)) {
          return jsonResponse({ error: 'Too many registration attempts. Try again later.' }, 429, cors);
        }
        const config = await getWorldConfig(env);
        if (config.maintenanceMode) {
          return jsonResponse({ error: 'Server is currently in maintenance mode.', maintenanceMode: true }, 503, cors);
        }

        const body = await request.json();
        const nameCheck = validatePlayerName(body.displayName);
        if (!nameCheck.ok) return jsonResponse({ error: nameCheck.error }, 400, cors);

        const emailCheck = validateAndNormalizeEmail(body.email);
        if (!emailCheck.ok) return jsonResponse({ error: emailCheck.error }, 400, cors);

        const password = String(body.password || '');
        const confirm = String(body.confirmPassword || '');
        if (password !== confirm) {
          return jsonResponse({ error: 'Passwords do not match.' }, 400, cors);
        }
        const pwCheck = validatePasswordStrength(password);
        if (!pwCheck.ok) return jsonResponse({ error: pwCheck.error }, 400, cors);

        const existingEmail = await env.DB.prepare('SELECT user_id FROM users WHERE email_normalized = ?')
          .bind(emailCheck.emailNormalized)
          .first();
        if (existingEmail) {
          return jsonResponse({ error: 'An account with this email already exists.' }, 409, cors);
        }

        const playerId = await allocateUniquePlayerId(env, 'PERMANENT');
        const userId = `USR-${randomBytesHex(10)}`;
        const saltHex = randomBytesHex(16);
        const pwHash = await hashPasswordPbkdf2(password, saltHex);

        await seedInitialServerAccount(env, playerId, nameCheck.displayName, 'PERMANENT', body.avatar, nowMs);
        await env.DB.prepare(
          `INSERT INTO users (user_id, player_id, email_normalized, email_raw, password_hash, password_salt, hash_algorithm, role, created_at_ms, updated_at_ms)
           VALUES (?, ?, ?, ?, ?, ?, 'pbkdf2-sha256-100k', 'PLAYER', ?, ?)`
        )
          .bind(userId, playerId, emailCheck.emailNormalized, emailCheck.emailRaw, pwHash, saltHex, nowMs, nowMs)
          .run();

        const tokens = await issuePlayerSessionPair(env, playerId, 'PERMANENT', body.deviceLabel || 'Android', nowMs);
        const [snapshot, alloc, announcements, events] = await Promise.all([
          loadFullPlayerSnapshot(env, playerId),
          allocateRoom(env, 'RESIDENTIAL'),
          getActiveAnnouncements(env, nowMs),
          getActiveEvents(env, nowMs)
        ]);
        if (!alloc.ok) return jsonResponse({ error: alloc.error }, 503, cors);

        return jsonResponse(
          {
            ok: true,
            accountType: 'PERMANENT',
            playerId,
            displayName: nameCheck.displayName,
            email: emailCheck.emailRaw,
            accessToken: tokens.accessToken,
            sessionToken: tokens.accessToken,
            refreshToken: tokens.refreshToken,
            expiresAtMs: tokens.expiresAtMs,
            mutedUntilMs: 0,
            assignedRoom: alloc,
            ...snapshot,
            config,
            announcements,
            events
          },
          201,
          cors
        );
      }

      // 5. Email + Password Login (NO OTP)
      if (url.pathname === '/api/auth/login' && request.method === 'POST') {
        const body = await request.json();
        const emailCheck = validateAndNormalizeEmail(body.email);
        if (!emailCheck.ok) return jsonResponse({ error: 'Invalid email or password.' }, 400, cors);

        if (!authAttemptLimiter.allow(`login:${clientIp}:${emailCheck.emailNormalized}`, nowMs)) {
          return jsonResponse({ error: 'Too many login attempts. Please wait 5 minutes.' }, 429, cors);
        }
        const config = await getWorldConfig(env);
        if (config.maintenanceMode) {
          return jsonResponse({ error: 'Server is currently in maintenance mode.', maintenanceMode: true }, 503, cors);
        }

        const password = String(body.password || '');
        const user = await env.DB.prepare(
          `SELECT u.user_id, u.player_id, u.email_raw, u.password_hash, u.password_salt, u.role,
                  p.display_name, p.active_district, p.is_banned, p.ban_reason, p.muted_until_ms
           FROM users u
           JOIN player_profiles p ON p.player_id = u.player_id
           WHERE u.email_normalized = ?`
        )
          .bind(emailCheck.emailNormalized)
          .first();

        if (!user) {
          return jsonResponse({ error: 'Invalid email or password.' }, 401, cors);
        }

        const validPw = await verifyPasswordPbkdf2(password, user.password_salt, user.password_hash);
        if (!validPw) {
          return jsonResponse({ error: 'Invalid email or password.' }, 401, cors);
        }
        if (user.is_banned === 1) {
          return jsonResponse({ error: `Account banned: ${user.ban_reason || 'Policy violation'}` }, 403, cors);
        }

        await env.DB.prepare('UPDATE player_profiles SET last_seen_ms = ? WHERE player_id = ?')
          .bind(nowMs, user.player_id)
          .run();

        const tokens = await issuePlayerSessionPair(env, user.player_id, 'PERMANENT', body.deviceLabel || 'Android', nowMs);
        const [snapshot, alloc, announcements, events] = await Promise.all([
          loadFullPlayerSnapshot(env, user.player_id),
          allocateRoom(env, user.active_district || 'RESIDENTIAL', body.preferredRoomKey),
          getActiveAnnouncements(env, nowMs),
          getActiveEvents(env, nowMs)
        ]);
        if (!alloc.ok) return jsonResponse({ error: alloc.error }, 503, cors);

        return jsonResponse(
          {
            ok: true,
            accountType: 'PERMANENT',
            playerId: user.player_id,
            displayName: user.display_name,
            email: user.email_raw,
            role: user.role || 'PLAYER',
            accessToken: tokens.accessToken,
            sessionToken: tokens.accessToken,
            refreshToken: tokens.refreshToken,
            expiresAtMs: tokens.expiresAtMs,
            mutedUntilMs: user.muted_until_ms || 0,
            assignedRoom: alloc,
            ...snapshot,
            config,
            announcements,
            events
          },
          200,
          cors
        );
      }

      // 6. Upgrade Guest Account -> Permanent Email Account (Preserves Player ID & all progress)
      if (url.pathname === '/api/auth/upgrade-guest' && request.method === 'POST') {
        const auth = request.headers.get('Authorization') || '';
        const token = auth.startsWith('Bearer ') ? auth.slice(7).trim() : '';
        const player = await authenticatePlayerToken(env, token, nowMs);
        if (!player) {
          return jsonResponse(
            { error: 'Guest session is missing or expired. Unconverted guest sessions expire after 7 days and cannot be recovered if lost.' },
            401,
            cors
          );
        }
        if (player.account_type !== 'GUEST') {
          return jsonResponse({ error: 'This account is already a permanent account.' }, 409, cors);
        }

        const guestRec = await env.DB.prepare(
          'SELECT player_id, converted_user_id FROM guest_players WHERE player_id = ?'
        )
          .bind(player.player_id)
          .first();
        if (guestRec?.converted_user_id) {
          return jsonResponse({ error: 'Guest account has already been upgraded.' }, 409, cors);
        }

        const body = await request.json();
        const emailCheck = validateAndNormalizeEmail(body.email);
        if (!emailCheck.ok) return jsonResponse({ error: emailCheck.error }, 400, cors);

        const password = String(body.password || '');
        const confirm = String(body.confirmPassword || '');
        if (password !== confirm) return jsonResponse({ error: 'Passwords do not match.' }, 400, cors);

        const pwCheck = validatePasswordStrength(password);
        if (!pwCheck.ok) return jsonResponse({ error: pwCheck.error }, 400, cors);

        const dupEmail = await env.DB.prepare('SELECT user_id FROM users WHERE email_normalized = ?')
          .bind(emailCheck.emailNormalized)
          .first();
        if (dupEmail) {
          return jsonResponse({ error: 'Email is already registered to another account.' }, 409, cors);
        }

        let finalDisplayName = player.display_name;
        if (body.displayName && String(body.displayName).trim().length > 0) {
          const nc = validatePlayerName(body.displayName);
          if (!nc.ok) return jsonResponse({ error: nc.error }, 400, cors);
          finalDisplayName = nc.displayName;
        }

        const userId = `USR-${randomBytesHex(10)}`;
        const saltHex = randomBytesHex(16);
        const pwHash = await hashPasswordPbkdf2(password, saltHex);

        await env.DB.prepare(
          `INSERT INTO users (user_id, player_id, email_normalized, email_raw, password_hash, password_salt, hash_algorithm, role, created_at_ms, updated_at_ms)
           VALUES (?, ?, ?, ?, ?, ?, 'pbkdf2-sha256-100k', 'PLAYER', ?, ?)`
        )
          .bind(userId, player.player_id, emailCheck.emailNormalized, emailCheck.emailRaw, pwHash, saltHex, nowMs, nowMs)
          .run();

        await env.DB.prepare(
          'UPDATE player_profiles SET account_type = ?, display_name = ?, last_seen_ms = ? WHERE player_id = ?'
        )
          .bind('PERMANENT', finalDisplayName, nowMs, player.player_id)
          .run();

        await env.DB.prepare(
          'UPDATE guest_players SET converted_user_id = ?, converted_at_ms = ? WHERE player_id = ?'
        )
          .bind(userId, nowMs, player.player_id)
          .run();

        // Revoke old guest-only session & issue fresh permanent session pair
        await env.DB.prepare('UPDATE player_sessions SET revoked = 1 WHERE player_id = ?').bind(player.player_id).run();
        await env.DB.prepare('UPDATE refresh_tokens SET revoked = 1 WHERE player_id = ?').bind(player.player_id).run();

        const tokens = await issuePlayerSessionPair(env, player.player_id, 'PERMANENT', body.deviceLabel || 'Android', nowMs);
        const snapshot = await loadFullPlayerSnapshot(env, player.player_id);

        return jsonResponse(
          {
            ok: true,
            upgraded: true,
            accountType: 'PERMANENT',
            playerId: player.player_id,
            displayName: finalDisplayName,
            email: emailCheck.emailRaw,
            accessToken: tokens.accessToken,
            sessionToken: tokens.accessToken,
            refreshToken: tokens.refreshToken,
            expiresAtMs: tokens.expiresAtMs,
            ...snapshot
          },
          200,
          cors
        );
      }

      // 7. Refresh Token Rotation (with Reuse Detection)
      if (url.pathname === '/api/auth/refresh' && request.method === 'POST') {
        const body = await request.json();
        const rawRefresh = String(body.refreshToken || '').trim();
        if (rawRefresh.length < 24) return jsonResponse({ error: 'Invalid refresh token.' }, 401, cors);
        const refreshHash = await sha256Hex(rawRefresh);
        const row = await env.DB.prepare(
          `SELECT r.*, p.account_type, p.display_name, p.is_banned, p.ban_reason
           FROM refresh_tokens r
           JOIN player_profiles p ON p.player_id = r.player_id
           WHERE r.token_hash = ?`
        )
          .bind(refreshHash)
          .first();

        if (!row) return jsonResponse({ error: 'Invalid refresh token.' }, 401, cors);

        // Reuse detection: if already revoked or already rotated, revoke entire family
        if (row.revoked === 1 || row.replaced_by_hash) {
          await env.DB.prepare('UPDATE refresh_tokens SET revoked = 1 WHERE family_id = ?').bind(row.family_id).run();
          await env.DB.prepare('UPDATE player_sessions SET revoked = 1 WHERE player_id = ?').bind(row.player_id).run();
          return jsonResponse({ error: 'Refresh token reuse detected. Please log in again.' }, 401, cors);
        }
        if (row.expires_at_ms <= nowMs) {
          return jsonResponse({ error: 'Session expired. Please log in again.' }, 401, cors);
        }
        if (row.is_banned === 1) {
          return jsonResponse({ error: `Account banned: ${row.ban_reason || 'Policy violation'}` }, 403, cors);
        }

        const newAccess = randomBytesHex(32);
        const newAccessHash = await sha256Hex(newAccess);
        const newRefresh = randomBytesHex(36);
        const newRefreshHash = await sha256Hex(newRefresh);
        const newSessionId = `SES-${randomBytesHex(10)}`;
        const ttl = row.account_type === 'GUEST' ? GUEST_SESSION_TTL_MS : ACCESS_TOKEN_TTL_MS;
        const expiresAtMs = nowMs + ttl;
        const refreshExpiresMs = nowMs + (row.account_type === 'GUEST' ? GUEST_SESSION_TTL_MS : REFRESH_TOKEN_TTL_MS);

        await env.DB.prepare('UPDATE refresh_tokens SET revoked = 1, replaced_by_hash = ? WHERE token_hash = ?')
          .bind(newRefreshHash, refreshHash)
          .run();
        await env.DB.prepare('UPDATE player_sessions SET revoked = 1 WHERE session_id = ?')
          .bind(row.session_id)
          .run();

        await env.DB.prepare(
          `INSERT INTO player_sessions (session_id, player_id, token_hash, account_type, device_label, created_at_ms, expires_at_ms, last_active_ms, revoked)
           VALUES (?, ?, ?, ?, 'Android', ?, ?, ?, 0)`
        )
          .bind(newSessionId, row.player_id, newAccessHash, row.account_type, nowMs, expiresAtMs, nowMs)
          .run();

        await env.DB.prepare(
          `INSERT INTO refresh_tokens (token_hash, session_id, player_id, family_id, expires_at_ms, revoked, replaced_by_hash, created_at_ms)
           VALUES (?, ?, ?, ?, ?, 0, NULL, ?)`
        )
          .bind(newRefreshHash, newSessionId, row.player_id, row.family_id, refreshExpiresMs, nowMs)
          .run();

        return jsonResponse(
          {
            ok: true,
            playerId: row.player_id,
            displayName: row.display_name,
            accountType: row.account_type,
            accessToken: newAccess,
            sessionToken: newAccess,
            refreshToken: newRefresh,
            expiresAtMs
          },
          200,
          cors
        );
      }

      // 8. Logout & Session Revocation
      if (url.pathname === '/api/auth/logout' && request.method === 'POST') {
        const auth = request.headers.get('Authorization') || '';
        const token = auth.startsWith('Bearer ') ? auth.slice(7).trim() : '';
        if (token.length >= 24) {
          const tokenHash = await sha256Hex(token);
          const session = await env.DB.prepare('SELECT session_id FROM player_sessions WHERE token_hash = ?')
            .bind(tokenHash)
            .first();
          if (session) {
            await env.DB.prepare('UPDATE player_sessions SET revoked = 1 WHERE session_id = ?').bind(session.session_id).run();
            await env.DB.prepare('UPDATE refresh_tokens SET revoked = 1 WHERE session_id = ?').bind(session.session_id).run();
          }
        }
        return jsonResponse({ ok: true }, 200, cors);
      }

      if (url.pathname === '/api/auth/logout-all' && request.method === 'POST') {
        const auth = request.headers.get('Authorization') || '';
        const token = auth.startsWith('Bearer ') ? auth.slice(7).trim() : '';
        const player = await authenticatePlayerToken(env, token, nowMs);
        if (!player) return jsonResponse({ error: 'Unauthorized' }, 401, cors);
        await env.DB.prepare('UPDATE player_sessions SET revoked = 1 WHERE player_id = ?').bind(player.player_id).run();
        await env.DB.prepare('UPDATE refresh_tokens SET revoked = 1 WHERE player_id = ?').bind(player.player_id).run();
        return jsonResponse({ ok: true }, 200, cors);
      }

      // 9. Forgot Password (Honest Email Dispatch Check — Never Fakes Sent Emails)
      if (url.pathname === '/api/auth/forgot-password' && request.method === 'POST') {
        if (!env.RESEND_API_KEY || !env.RESET_FROM_EMAIL) {
          return jsonResponse(
            {
              ok: false,
              available: false,
              error: 'Password recovery email service is not configured on this server. Password reset emails cannot be sent.'
            },
            501,
            cors
          );
        }
        if (!authAttemptLimiter.allow(`forgot:${clientIp}`, nowMs)) {
          return jsonResponse({ error: 'Too many recovery attempts. Please wait.' }, 429, cors);
        }
        const body = await request.json();
        const emailCheck = validateAndNormalizeEmail(body.email);
        if (!emailCheck.ok) return jsonResponse({ error: emailCheck.error }, 400, cors);

        const user = await env.DB.prepare('SELECT user_id, email_raw FROM users WHERE email_normalized = ?')
          .bind(emailCheck.emailNormalized)
          .first();
        if (user) {
          const rawResetToken = randomBytesHex(24);
          const resetHash = await sha256Hex(rawResetToken);
          await env.DB.prepare(
            'INSERT INTO password_reset_tokens (token_hash, user_id, expires_at_ms, used, created_at_ms) VALUES (?, ?, ?, 0, ?)'
          )
            .bind(resetHash, user.user_id, nowMs + PASSWORD_RESET_TTL_MS, nowMs)
            .run();
          const resetLink = `${url.origin}/reset-password?token=${rawResetToken}`;
          const emailResp = await fetch('https://api.resend.com/emails', {
            method: 'POST',
            headers: {
              Authorization: `Bearer ${env.RESEND_API_KEY}`,
              'Content-Type': 'application/json'
            },
            body: JSON.stringify({
              from: env.RESET_FROM_EMAIL,
              to: [user.email_raw],
              subject: 'HM World Password Reset Link',
              text: `Use this secure link within 30 minutes to reset your HM World password: ${resetLink}\n\nToken: ${rawResetToken}`
            })
          });
          if (!emailResp.ok) {
            return jsonResponse({ ok: false, error: 'Failed to deliver recovery email.' }, 502, cors);
          }
        }
        return jsonResponse({ ok: true, available: true, message: 'If that email is registered, a password reset link was sent.' }, 200, cors);
      }

      if (url.pathname === '/api/auth/reset-password' && request.method === 'POST') {
        const body = await request.json();
        const rawToken = String(body.resetToken || '').trim();
        const password = String(body.newPassword || '');
        const confirm = String(body.confirmPassword || '');
        if (rawToken.length < 24) return jsonResponse({ error: 'Invalid reset token.' }, 400, cors);
        if (password !== confirm) return jsonResponse({ error: 'Passwords do not match.' }, 400, cors);
        const pwCheck = validatePasswordStrength(password);
        if (!pwCheck.ok) return jsonResponse({ error: pwCheck.error }, 400, cors);

        const tokenHash = await sha256Hex(rawToken);
        const tok = await env.DB.prepare('SELECT * FROM password_reset_tokens WHERE token_hash = ?')
          .bind(tokenHash)
          .first();
        if (!tok || tok.used === 1 || tok.expires_at_ms <= nowMs) {
          return jsonResponse({ error: 'Reset token is invalid or expired.' }, 400, cors);
        }

        const saltHex = randomBytesHex(16);
        const pwHash = await hashPasswordPbkdf2(password, saltHex);
        await env.DB.prepare('UPDATE users SET password_hash = ?, password_salt = ?, updated_at_ms = ? WHERE user_id = ?')
          .bind(pwHash, saltHex, nowMs, tok.user_id)
          .run();
        await env.DB.prepare('UPDATE password_reset_tokens SET used = 1 WHERE token_hash = ?').bind(tokenHash).run();
        const user = await env.DB.prepare('SELECT player_id FROM users WHERE user_id = ?').bind(tok.user_id).first();
        if (user) {
          await env.DB.prepare('UPDATE player_sessions SET revoked = 1 WHERE player_id = ?').bind(user.player_id).run();
          await env.DB.prepare('UPDATE refresh_tokens SET revoked = 1 WHERE player_id = ?').bind(user.player_id).run();
        }
        return jsonResponse({ ok: true, message: 'Password updated. Please log in with your new password.' }, 200, cors);
      }

      // 10. Current Session & Authoritative State
      if ((url.pathname === '/api/auth/me' || url.pathname === '/api/guest/me') && request.method === 'GET') {
        const auth = request.headers.get('Authorization') || '';
        const token = auth.startsWith('Bearer ') ? auth.slice(7).trim() : '';
        const player = await authenticatePlayerToken(env, token, nowMs);
        if (!player) return jsonResponse({ error: 'Invalid session token.' }, 401, cors);
        return jsonResponse(
          {
            ok: true,
            playerId: player.player_id,
            displayName: player.display_name,
            accountType: player.account_type || 'GUEST',
            isBanned: player.is_banned === 1,
            banReason: player.ban_reason,
            mutedUntilMs: player.muted_until_ms || 0
          },
          200,
          cors
        );
      }

      if (url.pathname === '/api/player/state' && request.method === 'GET') {
        const auth = request.headers.get('Authorization') || '';
        const token = auth.startsWith('Bearer ') ? auth.slice(7).trim() : '';
        const player = await authenticatePlayerToken(env, token, nowMs);
        if (!player) return jsonResponse({ error: 'Unauthorized' }, 401, cors);
        const snapshot = await loadFullPlayerSnapshot(env, player.player_id);
        return jsonResponse({ ok: true, ...snapshot }, 200, cors);
      }

      if (url.pathname === '/api/player/sync-avatar' && request.method === 'POST') {
        const auth = request.headers.get('Authorization') || '';
        const token = auth.startsWith('Bearer ') ? auth.slice(7).trim() : '';
        const player = await authenticatePlayerToken(env, token, nowMs);
        if (!player) return jsonResponse({ error: 'Unauthorized' }, 401, cors);
        const body = await request.json();
        const av = sanitizeAvatarObject(body.avatar);
        await env.DB.prepare(
          `INSERT OR REPLACE INTO avatar_settings (player_id, gender, skin_tone_index, hair_style_index, hair_color_hex, outfit_id, outfit_primary_color, outfit_secondary_color, shoe_style_index, accessory_id, body_type, facial_expression, face_style_index, eye_color_hex, updated_at_ms)
           VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`
        )
          .bind(
            player.player_id,
            av.gender,
            av.skinToneIndex,
            av.hairStyleIndex,
            av.hairColorHex,
            av.outfitId,
            av.outfitPrimaryColor,
            av.outfitSecondaryColor,
            av.shoeStyleIndex,
            av.accessoryId,
            av.bodyType,
            av.facialExpression,
            av.faceStyleIndex,
            av.eyeColorHex,
            nowMs
          )
          .run();
        return jsonResponse({ ok: true, avatar: av }, 200, cors);
      }

      // 11. Server-Authoritative Gameplay Rewards, Purchases & Missions (Never trust client amounts)
      if (url.pathname === '/api/gameplay/shop/buy' && request.method === 'POST') {
        const auth = request.headers.get('Authorization') || '';
        const token = auth.startsWith('Bearer ') ? auth.slice(7).trim() : '';
        const player = await authenticatePlayerToken(env, token, nowMs);
        if (!player) return jsonResponse({ error: 'Unauthorized' }, 401, cors);
        const body = await request.json();
        const itemId = String(body.itemId || '').trim();
        const def = SERVER_SHOP_ITEMS[itemId];
        if (!def) return jsonResponse({ error: 'Unknown shop item.' }, 400, cors);

        const existing = await env.DB.prepare('SELECT id, quantity FROM player_inventory WHERE player_id = ? AND item_id = ?')
          .bind(player.player_id, itemId)
          .first();
        if ((def.category === 'OUTFIT' || def.category === 'ACCESSORY') && existing && existing.quantity > 0) {
          return jsonResponse({ error: 'Item already owned.' }, 409, cors);
        }
        if (player.coins < def.price) {
          return jsonResponse({ error: `Insufficient coins. Need ${def.price} coins.` }, 400, cors);
        }

        const newCoins = player.coins - def.price;
        await env.DB.prepare('UPDATE player_profiles SET coins = ?, last_seen_ms = ? WHERE player_id = ?')
          .bind(newCoins, nowMs, player.player_id)
          .run();

        if (existing) {
          await env.DB.prepare('UPDATE player_inventory SET quantity = quantity + 1, updated_at_ms = ? WHERE id = ?')
            .bind(nowMs, existing.id)
            .run();
        } else {
          await env.DB.prepare(
            'INSERT INTO player_inventory (id, player_id, item_id, category, quantity, is_equipped, updated_at_ms) VALUES (?, ?, ?, ?, 1, 0, ?)'
          )
            .bind(`INV-${randomBytesHex(8)}`, player.player_id, itemId, def.category, nowMs)
            .run();
        }
        return jsonResponse({ ok: true, coins: newCoins, itemId }, 200, cors);
      }

      if (url.pathname === '/api/gameplay/vehicle/buy' && request.method === 'POST') {
        const auth = request.headers.get('Authorization') || '';
        const token = auth.startsWith('Bearer ') ? auth.slice(7).trim() : '';
        const player = await authenticatePlayerToken(env, token, nowMs);
        if (!player) return jsonResponse({ error: 'Unauthorized' }, 401, cors);
        const body = await request.json();
        const vehicleId = String(body.vehicleId || '').trim();
        const def = SERVER_VEHICLES[vehicleId];
        if (!def) return jsonResponse({ error: 'Unknown vehicle.' }, 400, cors);

        const existing = await env.DB.prepare('SELECT id, is_owned FROM player_vehicles WHERE player_id = ? AND vehicle_id = ?')
          .bind(player.player_id, vehicleId)
          .first();
        if (existing && existing.is_owned === 1) {
          return jsonResponse({ error: 'Vehicle already owned.' }, 409, cors);
        }
        if (player.coins < def.price) {
          return jsonResponse({ error: `Need ${def.price} coins.` }, 400, cors);
        }
        const newCoins = player.coins - def.price;
        await env.DB.prepare('UPDATE player_profiles SET coins = ?, last_seen_ms = ? WHERE player_id = ?')
          .bind(newCoins, nowMs, player.player_id)
          .run();
        await env.DB.prepare(
          `INSERT INTO player_vehicles (id, player_id, vehicle_id, vehicle_type, primary_color, engine_level, armor_level, is_owned, updated_at_ms)
           VALUES (?, ?, ?, ?, ?, 1, 1, 1, ?)`
        )
          .bind(`PV-${randomBytesHex(8)}`, player.player_id, vehicleId, def.type, def.color, nowMs)
          .run();
        return jsonResponse({ ok: true, coins: newCoins, vehicleId }, 200, cors);
      }

      if (url.pathname === '/api/gameplay/mission/complete' && request.method === 'POST') {
        const auth = request.headers.get('Authorization') || '';
        const token = auth.startsWith('Bearer ') ? auth.slice(7).trim() : '';
        const player = await authenticatePlayerToken(env, token, nowMs);
        if (!player) return jsonResponse({ error: 'Unauthorized' }, 401, cors);
        const body = await request.json();
        const missionId = String(body.missionId || '').trim().slice(0, 48);
        if (!missionId) return jsonResponse({ error: 'missionId required.' }, 400, cors);

        const existing = await env.DB.prepare('SELECT id, completed_count, best_time_seconds, updated_at_ms FROM player_missions WHERE player_id = ? AND mission_id = ?')
          .bind(player.player_id, missionId)
          .first();
        // Server cooldown against reward replay spam
        if (existing && nowMs - existing.updated_at_ms < 5_000) {
          return jsonResponse({ error: 'Mission completion rate-limited.' }, 429, cors);
        }
        const reward = missionRewardFor(missionId, existing?.completed_count || 0);
        const nextStats = applyServerXpAndCoins(player, reward.coins, reward.xp);
        const elapsed = Math.max(1, Number(body.elapsedSeconds || 30));

        await env.DB.prepare(
          'UPDATE player_profiles SET level = ?, xp = ?, coins = ?, health = ?, max_health = ?, last_seen_ms = ? WHERE player_id = ?'
        )
          .bind(nextStats.level, nextStats.xp, nextStats.coins, nextStats.health, nextStats.maxHealth, nowMs, player.player_id)
          .run();

        if (existing) {
          const best = existing.best_time_seconds == null ? elapsed : Math.min(existing.best_time_seconds, elapsed);
          await env.DB.prepare(
            "UPDATE player_missions SET status = 'COMPLETED', completed_count = completed_count + 1, best_time_seconds = ?, updated_at_ms = ? WHERE id = ?"
          )
            .bind(best, nowMs, existing.id)
            .run();
        } else {
          await env.DB.prepare(
            "INSERT INTO player_missions (id, player_id, mission_id, status, current_step, progress_count, completed_count, best_time_seconds, updated_at_ms) VALUES (?, ?, ?, 'COMPLETED', 1, 1, 1, ?, ?)"
          )
            .bind(`PM-${randomBytesHex(8)}`, player.player_id, missionId, elapsed, nowMs)
            .run();
        }

        await env.DB.prepare(
          'UPDATE player_statistics SET total_missions_completed = total_missions_completed + 1, updated_at_ms = ? WHERE player_id = ?'
        )
          .bind(nowMs, player.player_id)
          .run();

        return jsonResponse({ ok: true, rewardCoins: reward.coins, rewardXp: reward.xp, ...nextStats }, 200, cors);
      }

      if (url.pathname === '/api/gameplay/daily-reward' && request.method === 'POST') {
        const auth = request.headers.get('Authorization') || '';
        const token = auth.startsWith('Bearer ') ? auth.slice(7).trim() : '';
        const player = await authenticatePlayerToken(env, token, nowMs);
        if (!player) return jsonResponse({ error: 'Unauthorized' }, 401, cors);

        const epochDay = Math.floor(nowMs / 86_400_000);
        const rw = await env.DB.prepare('SELECT last_daily_epoch_day, daily_streak, total_claimed_coins FROM player_rewards WHERE player_id = ?')
          .bind(player.player_id)
          .first();
        if (rw && Number(rw.last_daily_epoch_day) === epochDay) {
          return jsonResponse({ error: "Today's daily reward was already claimed!" }, 409, cors);
        }
        const streak = rw && Number(rw.last_daily_epoch_day) === epochDay - 1
          ? Math.min(7, Number(rw.daily_streak || 0) + 1)
          : 1;
        const rewardCoins = 150 + (streak - 1) * 50;
        const rewardXp = 60 + streak * 15;
        const nextStats = applyServerXpAndCoins(player, rewardCoins, rewardXp);

        await env.DB.prepare(
          'UPDATE player_profiles SET level = ?, xp = ?, coins = ?, health = ?, max_health = ?, last_seen_ms = ? WHERE player_id = ?'
        )
          .bind(nextStats.level, nextStats.xp, nextStats.coins, nextStats.health, nextStats.maxHealth, nowMs, player.player_id)
          .run();
        await env.DB.prepare(
          'INSERT OR REPLACE INTO player_rewards (player_id, last_daily_epoch_day, daily_streak, total_claimed_coins, updated_at_ms) VALUES (?, ?, ?, ?, ?)'
        )
          .bind(player.player_id, epochDay, streak, Number(rw?.total_claimed_coins || 0) + rewardCoins, nowMs)
          .run();

        return jsonResponse({ ok: true, streak, rewardCoins, rewardXp, ...nextStats }, 200, cors);
      }

      // 12. Player Abuse Report Submission
      if (url.pathname === '/api/report' && request.method === 'POST') {
        const auth = request.headers.get('Authorization') || '';
        const token = auth.startsWith('Bearer ') ? auth.slice(7).trim() : '';
        const reporter = await authenticatePlayerToken(env, token, nowMs);
        if (!reporter) return jsonResponse({ error: 'Unauthorized' }, 401, cors);

        const body = await request.json();
        const targetId = String(body.targetPlayerId || '').trim().slice(0, 32);
        const reason = String(body.reason || '').trim().slice(0, 120);
        const excerpt = String(body.messageExcerpt || '').trim().slice(0, 200);
        const districtId = String(body.districtId || 'CITY_CENTRE').slice(0, 32);
        const roomKey = body.roomKey ? String(body.roomKey).slice(0, 64) : null;
        if (!targetId || reason.length < 3) {
          return jsonResponse({ error: 'Target player ID and reason are required.' }, 400, cors);
        }
        const reportId = `RPT-${randomBytesHex(6).toUpperCase()}`;
        await env.DB.prepare(
          `INSERT INTO reports (report_id, reporter_id, target_player_id, reason, message_excerpt, district_id, room_key, status, created_at_ms)
           VALUES (?, ?, ?, ?, ?, ?, ?, 'OPEN', ?)`
        )
          .bind(reportId, reporter.player_id, targetId, reason, excerpt, districtId, roomKey, nowMs)
          .run();
        return jsonResponse({ ok: true, reportId }, 201, cors);
      }

      // 13. Owner Auth & Administration (Strictly Role-Verified)
      if (url.pathname === '/api/owner/status' && request.method === 'GET') {
        const state = await resolveOwnerConfiguredState(env);
        return jsonResponse(
          {
            ok: true,
            configured: state.envSecretConfigured || state.dbClaimed,
            canClaimFirstRun: state.canClaimFirstRun,
            totpEnabled: state.totpEnabled
          },
          200,
          cors
        );
      }

      if (url.pathname === '/api/owner/claim' && request.method === 'POST') {
        if (!ownerAuthLimiter.allow(`claim:${clientIp}`, nowMs)) {
          return jsonResponse({ error: 'Too many owner auth attempts.' }, 429, cors);
        }
        const state = await resolveOwnerConfiguredState(env);
        if (!state.canClaimFirstRun) {
          return jsonResponse({ error: 'Owner credentials are already configured.' }, 409, cors);
        }
        const body = await request.json();
        const password = String(body.password || '');
        if (password.length < 10) {
          return jsonResponse({ error: 'Owner password must be at least 10 characters.' }, 400, cors);
        }
        const saltHex = randomBytesHex(16);
        const hashHex = await hashPasswordPbkdf2(password, saltHex);
        const totpSecret = body.totpSecret ? String(body.totpSecret).trim().toUpperCase() : null;

        const insertRes = await env.DB.prepare(
          `INSERT INTO owner_credentials (id, password_hash, salt_hex, totp_secret, claimed_at_ms)
           SELECT 'owner', ?, ?, ?, ?
           WHERE NOT EXISTS (SELECT 1 FROM owner_credentials WHERE id = 'owner')`
        )
          .bind(hashHex, saltHex, totpSecret, nowMs)
          .run();

        if (insertRes.meta && insertRes.meta.changes === 0) {
          return jsonResponse({ error: 'Owner was already claimed.' }, 409, cors);
        }

        const ownerToken = randomBytesHex(32);
        const ownerTokenHash = await sha256Hex(ownerToken);
        const expiresAtMs = nowMs + OWNER_SESSION_TTL_MS;
        await env.DB.prepare(
          'INSERT INTO owner_sessions (token_hash, created_at_ms, expires_at_ms, revoked) VALUES (?, ?, ?, 0)'
        )
          .bind(ownerTokenHash, nowMs, expiresAtMs)
          .run();
        await writeAuditLog(env, 'OWNER_CLAIM', 'owner', { ip: clientIp }, nowMs);
        return jsonResponse({ ok: true, ownerToken, expiresAtMs }, 201, cors);
      }

      if (url.pathname === '/api/owner/login' && request.method === 'POST') {
        if (!ownerAuthLimiter.allow(`login:${clientIp}`, nowMs)) {
          return jsonResponse({ error: 'Too many login attempts. Try again later.' }, 429, cors);
        }
        const body = await request.json();
        const valid = await verifyOwnerSecretAndTotp(env, body.password, body.totpCode, nowMs);
        if (!valid) {
          return jsonResponse({ error: 'Invalid owner credentials or 2FA code.' }, 401, cors);
        }
        const ownerToken = randomBytesHex(32);
        const ownerTokenHash = await sha256Hex(ownerToken);
        const expiresAtMs = nowMs + OWNER_SESSION_TTL_MS;
        await env.DB.prepare(
          'INSERT INTO owner_sessions (token_hash, created_at_ms, expires_at_ms, revoked) VALUES (?, ?, ?, 0)'
        )
          .bind(ownerTokenHash, nowMs, expiresAtMs)
          .run();
        await writeAuditLog(env, 'OWNER_LOGIN', 'owner', { ip: clientIp }, nowMs);
        return jsonResponse({ ok: true, ownerToken, expiresAtMs }, 200, cors);
      }

      if (url.pathname.startsWith('/api/owner/')) {
        const isOwner = await authenticateOwnerBearer(request, env, nowMs);
        if (!isOwner) {
          return jsonResponse({ error: 'Owner authentication required.' }, 401, cors);
        }

        if (url.pathname === '/api/owner/dashboard' && request.method === 'GET') {
          let globalSummary = { totalOnline: 0, connectedRoomCount: 0, rooms: [], districtCounts: {}, onlinePlayers: [] };
          try {
            const hub = env.GLOBAL_HUB.get(env.GLOBAL_HUB.idFromName('global_v1'));
            const resp = await hub.fetch('https://global-hub/internal/summary');
            globalSummary = await resp.json();
          } catch {}

          const [config, announcements, events, reports, players, audits, errors, permCount, guestCount, convCount] = await Promise.all([
            getWorldConfig(env),
            getActiveAnnouncements(env, nowMs),
            getActiveEvents(env, nowMs),
            env.DB.prepare('SELECT * FROM reports ORDER BY created_at_ms DESC LIMIT 40').all(),
            env.DB.prepare(
              'SELECT player_id, display_name, account_type, level, coins, is_banned, ban_reason, muted_until_ms, last_seen_ms FROM player_profiles ORDER BY last_seen_ms DESC LIMIT 50'
            ).all(),
            env.DB.prepare('SELECT * FROM owner_audit_logs ORDER BY created_at_ms DESC LIMIT 30').all(),
            env.DB.prepare('SELECT * FROM backend_error_logs ORDER BY created_at_ms DESC LIMIT 20').all(),
            env.DB.prepare("SELECT COUNT(*) AS cnt FROM player_profiles WHERE account_type = 'PERMANENT'").first(),
            env.DB.prepare("SELECT COUNT(*) AS cnt FROM player_profiles WHERE account_type = 'GUEST'").first(),
            env.DB.prepare('SELECT COUNT(*) AS cnt FROM guest_players WHERE converted_user_id IS NOT NULL').first()
          ]);

          return jsonResponse(
            {
              ok: true,
              serverHealth: { ok: true, uptimeMs: nowMs, d1Reachable: true },
              config,
              ...globalSummary,
              registrationStats: {
                permanentAccounts: Number(permCount?.cnt || 0),
                guestAccounts: Number(guestCount?.cnt || 0),
                convertedGuests: Number(convCount?.cnt || 0)
              },
              announcements,
              events,
              reports: reports.results || [],
              recentPlayers: players.results || [],
              auditLogs: audits.results || [],
              recentErrors: errors.results || []
            },
            200,
            cors
          );
        }

        if (url.pathname === '/api/owner/players' && request.method === 'GET') {
          const q = `%${(url.searchParams.get('q') || '').trim().toLowerCase()}%`;
          const rows = await env.DB.prepare(
            `SELECT player_id, display_name, account_type, level, coins, is_banned, ban_reason, muted_until_ms, last_seen_ms
             FROM player_profiles
             WHERE LOWER(display_name) LIKE ? OR LOWER(player_id) LIKE ?
             ORDER BY last_seen_ms DESC LIMIT 50`
          )
            .bind(q, q)
            .all();
          return jsonResponse({ ok: true, players: rows.results || [] }, 200, cors);
        }

        if (url.pathname.startsWith('/api/owner/players/') && request.method === 'GET') {
          const pid = url.pathname.replace('/api/owner/players/', '').trim();
          const snapshot = await loadFullPlayerSnapshot(env, pid);
          if (!snapshot.profile) return jsonResponse({ error: 'Player not found.' }, 404, cors);
          return jsonResponse({ ok: true, ...snapshot }, 200, cors);
        }

        if (url.pathname === '/api/owner/announce' && request.method === 'POST') {
          const body = await request.json();
          const title = String(body.title || '').trim().slice(0, 80);
          const message = String(body.body || '').trim().slice(0, 320);
          const ttlMinutes = Math.max(5, Math.min(10_080, Number(body.ttlMinutes || 120)));
          if (!title || !message) return jsonResponse({ error: 'Title and body required.' }, 400, cors);

          const ann = {
            id: `ANN-${randomBytesHex(6)}`,
            title,
            body: message,
            created_at_ms: nowMs,
            expires_at_ms: nowMs + ttlMinutes * 60_000
          };
          await env.DB.prepare(
            'INSERT INTO announcements (id, title, body, created_at_ms, expires_at_ms) VALUES (?, ?, ?, ?, ?)'
          )
            .bind(ann.id, ann.title, ann.body, ann.created_at_ms, ann.expires_at_ms)
            .run();
          await writeAuditLog(env, 'PUBLISH_ANNOUNCEMENT', ann.id, { title }, nowMs);
          await broadcastToGlobalAndDistricts(env, { action: 'announcement', announcement: ann });
          return jsonResponse({ ok: true, announcement: ann }, 201, cors);
        }

        if (url.pathname === '/api/owner/maintenance' && request.method === 'POST') {
          const body = await request.json();
          const enabled = Boolean(body.enabled);
          const current = await getWorldConfig(env);
          const next = {
            ...current,
            maintenanceMode: enabled,
            motd: body.motd ? String(body.motd).slice(0, 200) : current.motd
          };
          await env.DB.prepare(
            'INSERT OR REPLACE INTO remote_config (key, value_json, updated_at_ms) VALUES (?, ?, ?)'
          )
            .bind('world_settings', JSON.stringify(next), nowMs)
            .run();
          await writeAuditLog(env, 'SET_MAINTENANCE', 'world_settings', { enabled }, nowMs);
          if (enabled) {
            await broadcastToGlobalAndDistricts(env, {
              action: 'maintenance_kick',
              message: 'HM City Online is entering maintenance mode.'
            });
          } else {
            await broadcastToGlobalAndDistricts(env, { action: 'config_updated', config: next });
          }
          return jsonResponse({ ok: true, config: next }, 200, cors);
        }

        if (url.pathname === '/api/owner/config' && request.method === 'POST') {
          const body = await request.json();
          const current = await getWorldConfig(env);
          const next = {
            maintenanceMode: body.maintenanceMode !== undefined ? Boolean(body.maintenanceMode) : current.maintenanceMode,
            motd: body.motd !== undefined ? String(body.motd).slice(0, 200) : current.motd,
            weatherMode: ['AUTO', 'CLEAR', 'RAIN'].includes(body.weatherMode) ? body.weatherMode : current.weatherMode,
            maxChatChars: Number(body.maxChatChars || current.maxChatChars || 180)
          };
          await env.DB.prepare(
            'INSERT OR REPLACE INTO remote_config (key, value_json, updated_at_ms) VALUES (?, ?, ?)'
          )
            .bind('world_settings', JSON.stringify(next), nowMs)
            .run();
          await writeAuditLog(env, 'UPDATE_REMOTE_CONFIG', 'world_settings', next, nowMs);
          await broadcastToGlobalAndDistricts(env, { action: 'config_updated', config: next });
          return jsonResponse({ ok: true, config: next }, 200, cors);
        }

        if (url.pathname === '/api/owner/events' && request.method === 'POST') {
          const body = await request.json();
          const title = String(body.title || '').trim().slice(0, 80);
          const description = String(body.description || '').trim().slice(0, 240);
          const districtId = VALID_DISTRICTS.has(body.districtId) ? body.districtId : 'CITY_CENTRE';
          const rewardCoins = Math.max(0, Math.min(2000, Number(body.rewardCoins || 150)));
          const durationMin = Math.max(5, Math.min(1440, Number(body.durationMinutes || 60)));
          if (!title || !description) return jsonResponse({ error: 'Event title & description required.' }, 400, cors);

          const evt = {
            event_id: `EVT-${randomBytesHex(6)}`,
            title,
            description,
            district_id: districtId,
            reward_coins: rewardCoins,
            starts_at_ms: nowMs,
            ends_at_ms: nowMs + durationMin * 60_000
          };
          await env.DB.prepare(
            `INSERT INTO world_events (event_id, title, description, district_id, reward_coins, starts_at_ms, ends_at_ms)
             VALUES (?, ?, ?, ?, ?, ?, ?)`
          )
            .bind(evt.event_id, evt.title, evt.description, evt.district_id, evt.reward_coins, evt.starts_at_ms, evt.ends_at_ms)
            .run();
          await writeAuditLog(env, 'SCHEDULE_EVENT', evt.event_id, evt, nowMs);
          await broadcastToGlobalAndDistricts(env, { action: 'world_event', event: evt });
          return jsonResponse({ ok: true, event: evt }, 201, cors);
        }

        if (url.pathname === '/api/owner/moderate' && request.method === 'POST') {
          const body = await request.json();
          const targetId = String(body.targetPlayerId || '').trim();
          const action = String(body.action || '').trim();
          const reason = String(body.reason || 'Server moderation').slice(0, 140);
          const durationMin = Math.max(1, Math.min(43_200, Number(body.durationMinutes || 60)));
          if (!targetId) return jsonResponse({ error: 'targetPlayerId required.' }, 400, cors);

          if (action === 'mute') {
            const mutedUntilMs = nowMs + durationMin * 60_000;
            await env.DB.prepare('UPDATE player_profiles SET muted_until_ms = ? WHERE player_id = ?')
              .bind(mutedUntilMs, targetId)
              .run();
            await env.DB.prepare(
              'INSERT INTO moderation_records (record_id, target_player_id, action, reason, actor_id, expires_at_ms, created_at_ms) VALUES (?, ?, ?, ?, ?, ?, ?)'
            )
              .bind(`MOD-${randomBytesHex(6)}`, targetId, 'MUTE', reason, 'owner', mutedUntilMs, nowMs)
              .run();
            await writeAuditLog(env, 'MUTE_PLAYER', targetId, { mutedUntilMs, reason }, nowMs);
            await broadcastToGlobalAndDistricts(env, { action: 'mute_update', targetPlayerId: targetId, mutedUntilMs });
            return jsonResponse({ ok: true, action, targetPlayerId: targetId, mutedUntilMs }, 200, cors);
          }

          if (action === 'unmute') {
            await env.DB.prepare('UPDATE player_profiles SET muted_until_ms = 0 WHERE player_id = ?')
              .bind(targetId)
              .run();
            await writeAuditLog(env, 'UNMUTE_PLAYER', targetId, {}, nowMs);
            await broadcastToGlobalAndDistricts(env, { action: 'mute_update', targetPlayerId: targetId, mutedUntilMs: 0 });
            return jsonResponse({ ok: true, action, targetPlayerId: targetId }, 200, cors);
          }

          if (action === 'ban') {
            await env.DB.prepare('UPDATE player_profiles SET is_banned = 1, ban_reason = ? WHERE player_id = ?')
              .bind(reason, targetId)
              .run();
            await env.DB.prepare('UPDATE player_sessions SET revoked = 1 WHERE player_id = ?').bind(targetId).run();
            await env.DB.prepare('UPDATE refresh_tokens SET revoked = 1 WHERE player_id = ?').bind(targetId).run();
            await env.DB.prepare(
              'INSERT INTO moderation_records (record_id, target_player_id, action, reason, actor_id, expires_at_ms, created_at_ms) VALUES (?, ?, ?, ?, ?, NULL, ?)'
            )
              .bind(`MOD-${randomBytesHex(6)}`, targetId, 'BAN', reason, 'owner', nowMs)
              .run();
            await writeAuditLog(env, 'BAN_PLAYER', targetId, { reason }, nowMs);
            await broadcastToGlobalAndDistricts(env, { action: 'kick_or_ban', targetPlayerId: targetId, reason });
            return jsonResponse({ ok: true, action, targetPlayerId: targetId }, 200, cors);
          }

          if (action === 'unban') {
            await env.DB.prepare('UPDATE player_profiles SET is_banned = 0, ban_reason = NULL WHERE player_id = ?')
              .bind(targetId)
              .run();
            await writeAuditLog(env, 'UNBAN_PLAYER', targetId, {}, nowMs);
            return jsonResponse({ ok: true, action, targetPlayerId: targetId }, 200, cors);
          }

          if (action === 'kick') {
            await writeAuditLog(env, 'KICK_PLAYER', targetId, { reason }, nowMs);
            await broadcastToGlobalAndDistricts(env, { action: 'kick_or_ban', targetPlayerId: targetId, reason });
            return jsonResponse({ ok: true, action, targetPlayerId: targetId }, 200, cors);
          }

          return jsonResponse({ error: 'Unknown moderation action.' }, 400, cors);
        }

        if (url.pathname === '/api/owner/reports/resolve' && request.method === 'POST') {
          const body = await request.json();
          const reportId = String(body.reportId || '').trim();
          const status = body.status === 'DISMISSED' ? 'DISMISSED' : 'RESOLVED';
          await env.DB.prepare('UPDATE reports SET status = ? WHERE report_id = ?')
            .bind(status, reportId)
            .run();
          await writeAuditLog(env, 'RESOLVE_REPORT', reportId, { status }, nowMs);
          return jsonResponse({ ok: true, reportId, status }, 200, cors);
        }
      }

      return jsonResponse({ error: 'Route not found' }, 404, cors);
    } catch (err) {
      await recordBackendError(env, url.pathname, String(err?.message || err), nowMs);
      return jsonResponse({ error: 'Internal server error', detail: String(err?.message || err) }, 500, cors);
    }
  }
};
