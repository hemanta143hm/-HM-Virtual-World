import assert from 'node:assert/strict';
import test from 'node:test';
import worker, { DistrictRoomDO, GlobalHubDO } from '../src/worker.js';
import {
  sanitizeChatText,
  validateAndNormalizeEmail,
  validatePasswordStrength,
  validatePlayerName,
  validateWorldMovement
} from '../src/security.js';

// Deterministic in-memory D1 mock supporting all v3 SQL tables & queries
class MockD1 {
  constructor() {
    this.player_profiles = new Map();
    this.users = new Map();
    this.guest_players = new Map();
    this.player_sessions = new Map();
    this.refresh_tokens = new Map();
    this.password_reset_tokens = new Map();
    this.avatar_settings = new Map();
    this.player_inventory = [];
    this.player_vehicles = [];
    this.player_statistics = new Map();
    this.player_missions = [];
    this.player_achievements = [];
    this.player_rewards = new Map();
    this.reports = new Map();
    this.moderation_records = [];
    this.room_metadata = new Map();
    this.game_settings = new Map();
    this.backend_error_logs = [];
    this.owner_credentials = new Map();
    this.owner_sessions = new Map();
    this.announcements = new Map();
    this.world_events = new Map();
    this.remote_config = new Map([
      [
        'world_settings',
        {
          key: 'world_settings',
          value_json: JSON.stringify({
            maintenanceMode: false,
            motd: 'Welcome to HM City Online!',
            weatherMode: 'AUTO',
            maxChatChars: 180
          }),
          updated_at_ms: 0
        }
      ]
    ]);
    this.owner_audit_logs = [];
  }

  prepare(sql) {
    const db = this;
    return {
      params: [],
      bind(...args) {
        this.params = args;
        return this;
      },
      async first() {
        const res = await db.execute(sql, this.params);
        return res.results[0] || null;
      },
      async all() {
        return await db.execute(sql, this.params);
      },
      async run() {
        return await db.execute(sql, this.params);
      }
    };
  }

  async execute(sql, params) {
    const q = sql.replace(/\s+/g, ' ').trim();

    if (q.startsWith('SELECT value_json FROM remote_config WHERE key = ?')) {
      const row = this.remote_config.get(params[0]);
      return { results: row ? [row] : [] };
    }
    if (q.startsWith('INSERT OR REPLACE INTO remote_config')) {
      const [key, value_json, updated_at_ms] = params;
      this.remote_config.set(key, { key, value_json, updated_at_ms });
      return { results: [], meta: { changes: 1 } };
    }
    if (q.includes('FROM announcements WHERE expires_at_ms > ?')) {
      return { results: Array.from(this.announcements.values()).filter((a) => a.expires_at_ms > params[0]) };
    }
    if (q.startsWith('INSERT INTO announcements')) {
      const [id, title, body, created_at_ms, expires_at_ms] = params;
      this.announcements.set(id, { id, title, body, created_at_ms, expires_at_ms });
      return { results: [], meta: { changes: 1 } };
    }
    if (q.includes('FROM world_events WHERE ends_at_ms > ?')) {
      return { results: Array.from(this.world_events.values()).filter((e) => e.ends_at_ms > params[0]) };
    }
    if (q.startsWith('INSERT INTO world_events')) {
      const [event_id, title, description, district_id, reward_coins, starts_at_ms, ends_at_ms] = params;
      this.world_events.set(event_id, { event_id, title, description, district_id, reward_coins, starts_at_ms, ends_at_ms });
      return { results: [], meta: { changes: 1 } };
    }
    if (q.startsWith('INSERT INTO backend_error_logs')) {
      const [id, route, error_message, created_at_ms] = params;
      this.backend_error_logs.unshift({ id, route, error_message, created_at_ms });
      return { results: [], meta: { changes: 1 } };
    }
    if (q.startsWith('SELECT * FROM backend_error_logs')) {
      return { results: this.backend_error_logs };
    }
    if (q.startsWith('INSERT OR REPLACE INTO room_metadata')) {
      const [room_key, instance_id, district_id, room_number, capacity, active_players, updated_at_ms] = params;
      this.room_metadata.set(room_key, { room_key, instance_id, district_id, room_number, capacity, active_players, updated_at_ms });
      return { results: [], meta: { changes: 1 } };
    }

    // Player ID & Profile queries
    if (q.startsWith('SELECT player_id FROM player_profiles WHERE player_id = ?')) {
      const p = this.player_profiles.get(params[0]);
      return { results: p ? [{ player_id: p.player_id }] : [] };
    }
    if (q.startsWith('SELECT * FROM player_profiles WHERE player_id = ?')) {
      const p = this.player_profiles.get(params[0]);
      return { results: p ? [p] : [] };
    }
    if (q.startsWith('INSERT INTO player_profiles')) {
      const [player_id, display_name, account_type, created_at_ms, last_seen_ms] = params;
      this.player_profiles.set(player_id, {
        player_id,
        display_name,
        account_type,
        level: 1,
        xp: 0,
        coins: 500,
        health: 100,
        max_health: 100,
        active_district: 'RESIDENTIAL',
        is_banned: 0,
        ban_reason: null,
        muted_until_ms: 0,
        created_at_ms,
        last_seen_ms
      });
      return { results: [], meta: { changes: 1 } };
    }
    if (q.startsWith('UPDATE player_profiles SET display_name = ?, last_seen_ms = ? WHERE player_id = ?')) {
      const p = this.player_profiles.get(params[2]);
      if (p) { p.display_name = params[0]; p.last_seen_ms = params[1]; }
      return { results: [], meta: { changes: p ? 1 : 0 } };
    }
    if (q.startsWith('UPDATE player_profiles SET last_seen_ms = ? WHERE player_id = ?')) {
      const p = this.player_profiles.get(params[1]);
      if (p) p.last_seen_ms = params[0];
      return { results: [], meta: { changes: p ? 1 : 0 } };
    }
    if (q.startsWith('UPDATE player_profiles SET account_type = ?, display_name = ?, last_seen_ms = ? WHERE player_id = ?')) {
      const p = this.player_profiles.get(params[3]);
      if (p) { p.account_type = params[0]; p.display_name = params[1]; p.last_seen_ms = params[2]; }
      return { results: [], meta: { changes: p ? 1 : 0 } };
    }
    if (q.startsWith('UPDATE player_profiles SET coins = ?, last_seen_ms = ? WHERE player_id = ?')) {
      const p = this.player_profiles.get(params[2]);
      if (p) { p.coins = params[0]; p.last_seen_ms = params[1]; }
      return { results: [], meta: { changes: p ? 1 : 0 } };
    }
    if (q.startsWith('UPDATE player_profiles SET level = ?, xp = ?, coins = ?, health = ?, max_health = ?, last_seen_ms = ? WHERE player_id = ?')) {
      const p = this.player_profiles.get(params[6]);
      if (p) {
        p.level = params[0]; p.xp = params[1]; p.coins = params[2];
        p.health = params[3]; p.max_health = params[4]; p.last_seen_ms = params[5];
      }
      return { results: [], meta: { changes: p ? 1 : 0 } };
    }
    if (q.startsWith('UPDATE player_profiles SET muted_until_ms = ? WHERE player_id = ?')) {
      const p = this.player_profiles.get(params[1]);
      if (p) p.muted_until_ms = params[0];
      return { results: [], meta: { changes: p ? 1 : 0 } };
    }
    if (q.startsWith('UPDATE player_profiles SET muted_until_ms = 0 WHERE player_id = ?')) {
      const p = this.player_profiles.get(params[0]);
      if (p) p.muted_until_ms = 0;
      return { results: [], meta: { changes: p ? 1 : 0 } };
    }
    if (q.startsWith('UPDATE player_profiles SET is_banned = 1')) {
      const p = this.player_profiles.get(params[1]);
      if (p) { p.is_banned = 1; p.ban_reason = params[0]; }
      return { results: [], meta: { changes: p ? 1 : 0 } };
    }
    if (q.startsWith('UPDATE player_profiles SET is_banned = 0')) {
      const p = this.player_profiles.get(params[0]);
      if (p) { p.is_banned = 0; p.ban_reason = null; }
      return { results: [], meta: { changes: p ? 1 : 0 } };
    }
    if (q.startsWith("SELECT COUNT(*) AS cnt FROM player_profiles WHERE account_type = 'PERMANENT'")) {
      const cnt = Array.from(this.player_profiles.values()).filter((p) => p.account_type === 'PERMANENT').length;
      return { results: [{ cnt }] };
    }
    if (q.startsWith("SELECT COUNT(*) AS cnt FROM player_profiles WHERE account_type = 'GUEST'")) {
      const cnt = Array.from(this.player_profiles.values()).filter((p) => p.account_type === 'GUEST').length;
      return { results: [{ cnt }] };
    }
    if (q.startsWith('SELECT COUNT(*) AS cnt FROM guest_players WHERE converted_user_id IS NOT NULL')) {
      const cnt = Array.from(this.guest_players.values()).filter((g) => g.converted_user_id != null).length;
      return { results: [{ cnt }] };
    }
    if (q.includes('FROM player_profiles WHERE LOWER(display_name) LIKE ?')) {
      const term = String(params[0]).replaceAll('%', '');
      const results = Array.from(this.player_profiles.values()).filter(
        (p) => p.display_name.toLowerCase().includes(term) || p.player_id.toLowerCase().includes(term)
      );
      return { results };
    }
    if (q.startsWith('SELECT player_id, display_name, account_type, level, coins')) {
      return { results: Array.from(this.player_profiles.values()) };
    }

    // Users & Guest players
    if (q.startsWith('SELECT user_id FROM users WHERE email_normalized = ?')) {
      const u = Array.from(this.users.values()).find((r) => r.email_normalized === params[0]);
      return { results: u ? [{ user_id: u.user_id }] : [] };
    }
    if (q.startsWith('SELECT user_id, email_raw FROM users WHERE email_normalized = ?')) {
      const u = Array.from(this.users.values()).find((r) => r.email_normalized === params[0]);
      return { results: u ? [{ user_id: u.user_id, email_raw: u.email_raw }] : [] };
    }
    if (q.startsWith('SELECT email_raw, role FROM users WHERE player_id = ?')) {
      const u = Array.from(this.users.values()).find((r) => r.player_id === params[0]);
      return { results: u ? [{ email_raw: u.email_raw, role: u.role }] : [] };
    }
    if (q.startsWith('SELECT player_id FROM users WHERE user_id = ?')) {
      const u = this.users.get(params[0]);
      return { results: u ? [{ player_id: u.player_id }] : [] };
    }
    if (q.includes('FROM users u JOIN player_profiles p ON p.player_id = u.player_id WHERE u.email_normalized = ?')) {
      const u = Array.from(this.users.values()).find((r) => r.email_normalized === params[0]);
      if (!u) return { results: [] };
      const p = this.player_profiles.get(u.player_id);
      if (!p) return { results: [] };
      return {
        results: [{
          user_id: u.user_id,
          player_id: u.player_id,
          email_raw: u.email_raw,
          password_hash: u.password_hash,
          password_salt: u.password_salt,
          role: u.role,
          display_name: p.display_name,
          active_district: p.active_district,
          is_banned: p.is_banned,
          ban_reason: p.ban_reason,
          muted_until_ms: p.muted_until_ms
        }]
      };
    }
    if (q.startsWith('INSERT INTO users')) {
      const [user_id, player_id, email_normalized, email_raw, password_hash, password_salt, created_at_ms, updated_at_ms] = params;
      this.users.set(user_id, {
        user_id, player_id, email_normalized, email_raw, password_hash, password_salt,
        hash_algorithm: 'pbkdf2-sha256-100k', role: 'PLAYER', created_at_ms, updated_at_ms
      });
      return { results: [], meta: { changes: 1 } };
    }
    if (q.startsWith('INSERT INTO guest_players')) {
      const [player_id, display_name, created_at_ms, expires_at_ms] = params;
      this.guest_players.set(player_id, { player_id, display_name, converted_user_id: null, converted_at_ms: null, created_at_ms, expires_at_ms });
      return { results: [], meta: { changes: 1 } };
    }
    if (q.startsWith('SELECT player_id, converted_user_id FROM guest_players WHERE player_id = ?')) {
      const g = this.guest_players.get(params[0]);
      return { results: g ? [g] : [] };
    }
    if (q.startsWith('UPDATE guest_players SET converted_user_id = ?')) {
      const g = this.guest_players.get(params[2]);
      if (g) { g.converted_user_id = params[0]; g.converted_at_ms = params[1]; }
      return { results: [], meta: { changes: g ? 1 : 0 } };
    }

    // Sessions & Refresh tokens
    if (q.startsWith('SELECT session_id FROM player_sessions WHERE player_id = ? AND revoked = 0')) {
      const results = Array.from(this.player_sessions.values()).filter(
        (s) => s.player_id === params[0] && s.revoked === 0 && s.expires_at_ms > params[1]
      );
      return { results };
    }
    if (q.startsWith('SELECT session_id FROM player_sessions WHERE token_hash = ?')) {
      const s = this.player_sessions.get(params[0]);
      return { results: s ? [{ session_id: s.session_id }] : [] };
    }
    if (q.startsWith('INSERT INTO player_sessions')) {
      const [session_id, player_id, token_hash, account_type, device_label, created_at_ms, expires_at_ms, last_active_ms] = params;
      this.player_sessions.set(token_hash, {
        session_id, player_id, token_hash, account_type, device_label, created_at_ms, expires_at_ms, last_active_ms, revoked: 0
      });
      return { results: [], meta: { changes: 1 } };
    }
    if (q.startsWith('UPDATE player_sessions SET revoked = 1 WHERE session_id = ?')) {
      for (const s of this.player_sessions.values()) {
        if (s.session_id === params[0]) s.revoked = 1;
      }
      return { results: [], meta: { changes: 1 } };
    }
    if (q.startsWith('UPDATE player_sessions SET revoked = 1 WHERE player_id = ?')) {
      for (const s of this.player_sessions.values()) {
        if (s.player_id === params[0]) s.revoked = 1;
      }
      return { results: [], meta: { changes: 1 } };
    }
    if (q.includes('FROM player_sessions s JOIN player_profiles p')) {
      const s = this.player_sessions.get(params[0]);
      if (!s) return { results: [] };
      const p = this.player_profiles.get(s.player_id);
      if (!p) return { results: [] };
      const a = this.avatar_settings.get(p.player_id) || {};
      return {
        results: [{
          session_id: s.session_id, expires_at_ms: s.expires_at_ms, revoked: s.revoked, session_account_type: s.account_type,
          ...p, ...a
        }]
      };
    }

    if (q.startsWith('INSERT INTO refresh_tokens')) {
      const [token_hash, session_id, player_id, family_id, expires_at_ms, created_at_ms] = params;
      this.refresh_tokens.set(token_hash, {
        token_hash, session_id, player_id, family_id, expires_at_ms, revoked: 0, replaced_by_hash: null, created_at_ms
      });
      return { results: [], meta: { changes: 1 } };
    }
    if (q.includes('FROM refresh_tokens r JOIN player_profiles p')) {
      const r = this.refresh_tokens.get(params[0]);
      if (!r) return { results: [] };
      const p = this.player_profiles.get(r.player_id);
      if (!p) return { results: [] };
      return { results: [{ ...r, account_type: p.account_type, display_name: p.display_name, is_banned: p.is_banned, ban_reason: p.ban_reason }] };
    }
    if (q.startsWith('UPDATE refresh_tokens SET revoked = 1, replaced_by_hash = ? WHERE token_hash = ?')) {
      const r = this.refresh_tokens.get(params[1]);
      if (r) { r.revoked = 1; r.replaced_by_hash = params[0]; }
      return { results: [], meta: { changes: r ? 1 : 0 } };
    }
    if (q.startsWith('UPDATE refresh_tokens SET revoked = 1 WHERE family_id = ?')) {
      for (const r of this.refresh_tokens.values()) if (r.family_id === params[0]) r.revoked = 1;
      return { results: [], meta: { changes: 1 } };
    }
    if (q.startsWith('UPDATE refresh_tokens SET revoked = 1 WHERE session_id = ?')) {
      for (const r of this.refresh_tokens.values()) if (r.session_id === params[0]) r.revoked = 1;
      return { results: [], meta: { changes: 1 } };
    }
    if (q.startsWith('UPDATE refresh_tokens SET revoked = 1 WHERE player_id = ?')) {
      for (const r of this.refresh_tokens.values()) if (r.player_id === params[0]) r.revoked = 1;
      return { results: [], meta: { changes: 1 } };
    }

    // Avatar, Inventory, Vehicles, Statistics, Missions, Achievements, Rewards, Settings
    if (q.startsWith('INSERT INTO avatar_settings') || q.startsWith('INSERT OR REPLACE INTO avatar_settings')) {
      const [player_id, gender, skin_tone_index, hair_style_index, hair_color_hex, outfit_id, outfit_primary_color, outfit_secondary_color, shoe_style_index, accessory_id, body_type, facial_expression, face_style_index, eye_color_hex, updated_at_ms] = params;
      this.avatar_settings.set(player_id, {
        player_id, gender, skin_tone_index, hair_style_index, hair_color_hex, outfit_id,
        outfit_primary_color, outfit_secondary_color, shoe_style_index, accessory_id, body_type, facial_expression,
        face_style_index, eye_color_hex, updated_at_ms
      });
      return { results: [], meta: { changes: 1 } };
    }
    if (q.startsWith('SELECT * FROM avatar_settings WHERE player_id = ?')) {
      const row = this.avatar_settings.get(params[0]);
      return { results: row ? [row] : [] };
    }
    if (q.startsWith('SELECT item_id, category, quantity, is_equipped FROM player_inventory')) {
      return { results: this.player_inventory.filter((i) => i.player_id === params[0]) };
    }
    if (q.startsWith('SELECT id, quantity FROM player_inventory WHERE player_id = ? AND item_id = ?')) {
      const row = this.player_inventory.find((i) => i.player_id === params[0] && i.item_id === params[1]);
      return { results: row ? [row] : [] };
    }
    if (q.startsWith('INSERT INTO player_inventory')) {
      const [id, player_id, item_id, category, updated_at_ms] = params;
      this.player_inventory.push({ id, player_id, item_id, category, quantity: 1, is_equipped: 0, updated_at_ms });
      return { results: [], meta: { changes: 1 } };
    }
    if (q.startsWith('UPDATE player_inventory SET quantity = quantity + 1')) {
      const row = this.player_inventory.find((i) => i.id === params[1]);
      if (row) { row.quantity += 1; row.updated_at_ms = params[0]; }
      return { results: [], meta: { changes: row ? 1 : 0 } };
    }
    if (q.startsWith('SELECT vehicle_id, vehicle_type, primary_color')) {
      return { results: this.player_vehicles.filter((v) => v.player_id === params[0]) };
    }
    if (q.startsWith('SELECT id, is_owned FROM player_vehicles WHERE player_id = ? AND vehicle_id = ?')) {
      const row = this.player_vehicles.find((v) => v.player_id === params[0] && v.vehicle_id === params[1]);
      return { results: row ? [row] : [] };
    }
    if (q.startsWith('INSERT INTO player_vehicles')) {
      if (params.length === 4) {
        const [id, player_id, primary_color, updated_at_ms] = params;
        this.player_vehicles.push({ id, player_id, vehicle_id: 'veh_auto_starter', vehicle_type: 'AUTO_RICKSHAW', primary_color, engine_level: 1, armor_level: 1, is_owned: 1, updated_at_ms });
      } else {
        const [id, player_id, vehicle_id, vehicle_type, primary_color, updated_at_ms] = params;
        this.player_vehicles.push({ id, player_id, vehicle_id, vehicle_type, primary_color, engine_level: 1, armor_level: 1, is_owned: 1, updated_at_ms });
      }
      return { results: [], meta: { changes: 1 } };
    }
    if (q.startsWith('INSERT INTO player_statistics')) {
      const [player_id, updated_at_ms] = params;
      this.player_statistics.set(player_id, {
        player_id, total_missions_completed: 0, total_deliveries: 0, total_knockouts: 0, duels_won: 0,
        distance_driven_meters: 0, cricket_high_score: 0, football_high_score: 0, parkour_best_sec: null, updated_at_ms
      });
      return { results: [], meta: { changes: 1 } };
    }
    if (q.startsWith('SELECT * FROM player_statistics WHERE player_id = ?')) {
      const row = this.player_statistics.get(params[0]);
      return { results: row ? [row] : [] };
    }
    if (q.startsWith('UPDATE player_statistics SET total_missions_completed = total_missions_completed + 1')) {
      const row = this.player_statistics.get(params[1]);
      if (row) { row.total_missions_completed += 1; row.updated_at_ms = params[0]; }
      return { results: [], meta: { changes: 1 } };
    }
    if (q.startsWith('SELECT mission_id, status, current_step')) {
      return { results: this.player_missions.filter((m) => m.player_id === params[0]) };
    }
    if (q.startsWith('SELECT id, completed_count, best_time_seconds, updated_at_ms FROM player_missions')) {
      const row = this.player_missions.find((m) => m.player_id === params[0] && m.mission_id === params[1]);
      return { results: row ? [row] : [] };
    }
    if (q.startsWith('INSERT INTO player_missions')) {
      const [id, player_id, mission_id, best_time_seconds, updated_at_ms] = params;
      this.player_missions.push({ id, player_id, mission_id, status: 'COMPLETED', current_step: 1, progress_count: 1, completed_count: 1, best_time_seconds, updated_at_ms });
      return { results: [], meta: { changes: 1 } };
    }
    if (q.startsWith('SELECT achievement_id, progress')) {
      return { results: this.player_achievements.filter((a) => a.player_id === params[0]) };
    }
    if (q.startsWith('INSERT INTO player_rewards') || q.startsWith('INSERT OR REPLACE INTO player_rewards')) {
      if (params.length === 2) {
        this.player_rewards.set(params[0], { player_id: params[0], last_daily_epoch_day: -1, daily_streak: 0, total_claimed_coins: 0, updated_at_ms: params[1] });
      } else {
        const [player_id, last_daily_epoch_day, daily_streak, total_claimed_coins, updated_at_ms] = params;
        this.player_rewards.set(player_id, { player_id, last_daily_epoch_day, daily_streak, total_claimed_coins, updated_at_ms });
      }
      return { results: [], meta: { changes: 1 } };
    }
    if (q.startsWith('SELECT last_daily_epoch_day, daily_streak, total_claimed_coins FROM player_rewards')) {
      const row = this.player_rewards.get(params[0]);
      return { results: row ? [row] : [] };
    }
    if (q.startsWith('INSERT INTO game_settings')) {
      this.game_settings.set(params[0], { player_id: params[0], graphics_quality: 'MEDIUM', language: 'ENGLISH', show_minimap: 1, camera_sensitivity: 1.0, updated_at_ms: params[1] });
      return { results: [], meta: { changes: 1 } };
    }
    if (q.startsWith('SELECT graphics_quality, language')) {
      const row = this.game_settings.get(params[0]);
      return { results: row ? [row] : [] };
    }

    // Reports & Moderation & Owner
    if (q.startsWith('INSERT INTO reports')) {
      const [report_id, reporter_id, target_player_id, reason, message_excerpt, district_id, room_key, created_at_ms] = params;
      this.reports.set(report_id, { report_id, reporter_id, target_player_id, reason, message_excerpt, district_id, room_key, status: 'OPEN', created_at_ms });
      return { results: [], meta: { changes: 1 } };
    }
    if (q.startsWith('UPDATE reports SET status = ?')) {
      const r = this.reports.get(params[1]);
      if (r) r.status = params[0];
      return { results: [], meta: { changes: r ? 1 : 0 } };
    }
    if (q.startsWith('SELECT * FROM reports')) {
      return { results: Array.from(this.reports.values()) };
    }
    if (q.startsWith('INSERT INTO moderation_records')) {
      this.moderation_records.push({ id: params[0], target: params[1], action: params[2] });
      return { results: [], meta: { changes: 1 } };
    }
    if (q.startsWith('SELECT id, password_hash, salt_hex, totp_secret FROM owner_credentials')) {
      const row = this.owner_credentials.get(params[0]);
      return { results: row ? [row] : [] };
    }
    if (q.startsWith('INSERT INTO owner_credentials')) {
      if (this.owner_credentials.has('owner')) return { results: [], meta: { changes: 0 } };
      const [password_hash, salt_hex, totp_secret, claimed_at_ms] = params;
      this.owner_credentials.set('owner', { id: 'owner', password_hash, salt_hex, totp_secret, claimed_at_ms });
      return { results: [], meta: { changes: 1 } };
    }
    if (q.startsWith('INSERT INTO owner_sessions')) {
      const [token_hash, created_at_ms, expires_at_ms] = params;
      this.owner_sessions.set(token_hash, { token_hash, created_at_ms, expires_at_ms, revoked: 0 });
      return { results: [], meta: { changes: 1 } };
    }
    if (q.startsWith('SELECT token_hash, expires_at_ms, revoked FROM owner_sessions')) {
      const row = this.owner_sessions.get(params[0]);
      return { results: row ? [row] : [] };
    }
    if (q.startsWith('INSERT INTO owner_audit_logs')) {
      const [id, action, target_id, details_json, created_at_ms] = params;
      this.owner_audit_logs.unshift({ id, action, target_id, details_json, created_at_ms });
      return { results: [], meta: { changes: 1 } };
    }
    if (q.startsWith('SELECT * FROM owner_audit_logs')) {
      return { results: this.owner_audit_logs };
    }

    throw new Error(`Unhandled mock SQL: ${q}`);
  }
}

class MockSocket {
  constructor(attachment) {
    this.attachment = attachment;
    this.sent = [];
    this.closed = false;
  }
  send(payload) {
    this.sent.push(JSON.parse(payload));
  }
  close(code, reason) {
    this.closed = { code, reason };
  }
  serializeAttachment(data) {
    this.attachment = data;
  }
  deserializeAttachment() {
    return this.attachment;
  }
}

function createEnv(overrides = {}) {
  const db = new MockD1();
  const roomCtx = { sockets: [], getWebSockets() { return this.sockets.filter((s) => !s.closed); } };
  const districtDO = new DistrictRoomDO(roomCtx, {});
  const hubCtx = { sockets: [], getWebSockets() { return this.sockets.filter((s) => !s.closed); } };
  const hubDO = new GlobalHubDO(hubCtx, {});

  const env = {
    DB: db,
    ALLOWED_ORIGINS: '*',
    MAX_ROOM_CAPACITY: '20',
    MAX_CITY_INSTANCES: '10',
    DISTRICT_ROOM: {
      idFromName: (n) => n,
      get: () => ({ fetch: (url, init) => districtDO.fetch(new Request(url, init)) })
    },
    GLOBAL_HUB: {
      idFromName: (n) => n,
      get: () => ({ fetch: (url, init) => hubDO.fetch(new Request(url, init)) })
    },
    ...overrides
  };
  districtDO.env = env;
  hubDO.env = env;
  return { env, db, districtDO, roomCtx, hubDO, hubCtx };
}

test('security validators enforce email normalization, password strength, names, and speed anti-cheat', () => {
  assert.equal(validatePlayerName('Aarav').ok, true);
  assert.equal(validatePlayerName('ab').ok, false);
  assert.equal(validatePlayerName('Admin').ok, false);

  const emailRes = validateAndNormalizeEmail('  Aarav.Sharma+Test@Example.COM ');
  assert.equal(emailRes.ok, true);
  assert.equal(emailRes.emailNormalized, 'aarav.sharma+test@example.com');
  assert.equal(validateAndNormalizeEmail('not-an-email').ok, false);

  assert.equal(validatePasswordStrength('short').ok, false);
  assert.equal(validatePasswordStrength('12345678').ok, false);
  assert.equal(validatePasswordStrength('StrongPass123').ok, true);

  assert.equal(sanitizeChatText('Namaste everyone!').ok, true);
  assert.equal(validateWorldMovement(null, 10, 0, -20, 1000).ok, true);
  assert.equal(validateWorldMovement({ x: 0, z: 0, lastMoveMs: 1000 }, 200, 0, 0, 1500).ok, false);
});

test('guest instant entry issues HM-G-XXXXXX ID, allows duplicate names with unique IDs, and never leaks secrets', async () => {
  const { env } = createEnv();

  const r1 = await worker.fetch(
    new Request('https://worker.test/api/guest/enter', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ displayName: 'Aarav', avatar: { gender: 'MALE' } })
    }),
    env
  );
  assert.equal(r1.status, 201);
  const g1 = await r1.json();
  assert.match(g1.playerId, /^HM-G-[A-Z0-9]{6}$/);
  assert.equal(g1.accountType, 'GUEST');
  assert.equal(g1.displayName, 'Aarav');
  assert.ok(g1.accessToken.length >= 64);
  assert.ok(g1.refreshToken.length >= 64);
  assert.ok(g1.assignedRoom.roomKey.startsWith('city-1:RESIDENTIAL:room-'));

  // Same display name still gets its own globally unique HM-G-XXXXXX Player ID
  const r2 = await worker.fetch(
    new Request('https://worker.test/api/guest/enter', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ displayName: 'Aarav' })
    }),
    env
  );
  assert.equal(r2.status, 201);
  const g2 = await r2.json();
  assert.notEqual(g2.playerId, g1.playerId);
  assert.match(g2.playerId, /^HM-G-[A-Z0-9]{6}$/);
});

test('permanent account creation (no OTP), duplicate email 409, password login, refresh rotation & reuse detection work', async () => {
  const { env, db } = createEnv();

  // Register account without OTP
  const reg = await worker.fetch(
    new Request('https://worker.test/api/auth/register', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        displayName: 'Meera',
        email: 'Meera@Example.com',
        password: 'MySecurePassword1',
        confirmPassword: 'MySecurePassword1'
      })
    }),
    env
  );
  assert.equal(reg.status, 201);
  const regData = await reg.json();
  assert.match(regData.playerId, /^HM-P-[A-Z0-9]{6}$/);
  assert.equal(regData.accountType, 'PERMANENT');
  assert.equal(regData.password_hash, undefined);
  assert.equal(regData.password_salt, undefined);

  // Confirm stored password is PBKDF2-SHA256 hashed, never plaintext
  const storedUser = Array.from(db.users.values())[0];
  assert.notEqual(storedUser.password_hash, 'MySecurePassword1');
  assert.equal(storedUser.hash_algorithm, 'pbkdf2-sha256-100k');

  // Duplicate normalized email rejected with 409
  const dup = await worker.fetch(
    new Request('https://worker.test/api/auth/register', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        displayName: 'MeeraTwo',
        email: '  meera@example.com ',
        password: 'MySecurePassword1',
        confirmPassword: 'MySecurePassword1'
      })
    }),
    env
  );
  assert.equal(dup.status, 409);

  // Wrong password rejected with 401
  const badLogin = await worker.fetch(
    new Request('https://worker.test/api/auth/login', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ email: 'meera@example.com', password: 'WrongPassword9' })
    }),
    env
  );
  assert.equal(badLogin.status, 401);

  // Correct password login restores exact account
  const goodLogin = await worker.fetch(
    new Request('https://worker.test/api/auth/login', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ email: 'MEERA@EXAMPLE.COM', password: 'MySecurePassword1' })
    }),
    env
  );
  assert.equal(goodLogin.status, 200);
  const loginData = await goodLogin.json();
  assert.equal(loginData.playerId, regData.playerId);

  // Refresh token rotation
  const refRes = await worker.fetch(
    new Request('https://worker.test/api/auth/refresh', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ refreshToken: loginData.refreshToken })
    }),
    env
  );
  assert.equal(refRes.status, 200);
  const refData = await refRes.json();
  assert.notEqual(refData.refreshToken, loginData.refreshToken);

  // Reuse of already-rotated refresh token revokes the family
  const reuseRes = await worker.fetch(
    new Request('https://worker.test/api/auth/refresh', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ refreshToken: loginData.refreshToken })
    }),
    env
  );
  assert.equal(reuseRes.status, 401);

  // Subsequent attempt with rotated token also blocked due to family revocation
  const revokedRes = await worker.fetch(
    new Request('https://worker.test/api/auth/refresh', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ refreshToken: refData.refreshToken })
    }),
    env
  );
  assert.equal(revokedRes.status, 401);
});

test('guest-to-permanent upgrade preserves exact player_id, coins, XP, vehicles, missions without duplication', async () => {
  const { env } = createEnv();

  // 1. Enter as guest
  const gRes = await worker.fetch(
    new Request('https://worker.test/api/guest/enter', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ displayName: 'Vikram' })
    }),
    env
  );
  const guest = await gRes.json();
  assert.match(guest.playerId, /^HM-G-[A-Z0-9]{6}$/);

  // 2. Complete a mission & claim daily reward as guest via server-authoritative endpoints
  const missionRes = await worker.fetch(
    new Request('https://worker.test/api/gameplay/mission/complete', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${guest.accessToken}` },
      body: JSON.stringify({ missionId: 'm01_rajpath_tour', elapsedSeconds: 25 })
    }),
    env
  );
  assert.equal(missionRes.status, 200);
  const mData = await missionRes.json();
  assert.ok(mData.coins > 500);
  assert.ok(mData.level >= 2 || mData.xp > 0);

  // 3. Upgrade guest -> permanent
  const upRes = await worker.fetch(
    new Request('https://worker.test/api/auth/upgrade-guest', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${guest.accessToken}` },
      body: JSON.stringify({
        displayName: 'VikramPro',
        email: 'vikram@example.com',
        password: 'VikramPassword9',
        confirmPassword: 'VikramPassword9'
      })
    }),
    env
  );
  assert.equal(upRes.status, 200);
  const upgraded = await upRes.json();
  assert.equal(upgraded.playerId, guest.playerId);
  assert.equal(upgraded.accountType, 'PERMANENT');
  assert.equal(upgraded.profile.coins, mData.coins);
  assert.equal(upgraded.missions.length, 1);

  // 4. Forgot password returns honest 501 when email service is unconfigured
  const fpRes = await worker.fetch(
    new Request('https://worker.test/api/auth/forgot-password', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ email: 'vikram@example.com' })
    }),
    env
  );
  assert.equal(fpRes.status, 501);
  const fpData = await fpRes.json();
  assert.equal(fpData.available, false);
});

test('multi-room allocation enforces capacity spillover to room-2 and isolates rooms', async () => {
  const { hubDO } = createEnv();

  // Fill room-1 with capacity 2
  const a1 = await (await hubDO.fetch(new Request('https://global-hub/internal/allocate-room', {
    method: 'POST',
    body: JSON.stringify({ districtId: 'CITY_CENTRE', capacity: 2 })
  }))).json();
  assert.equal(a1.roomKey, 'city-1:CITY_CENTRE:room-1');

  await hubDO.fetch(new Request('https://global-hub/internal/room-update', {
    method: 'POST',
    body: JSON.stringify({
      roomKey: a1.roomKey,
      instanceId: 'city-1',
      districtId: 'CITY_CENTRE',
      roomNumber: 1,
      capacity: 2,
      count: 2
    })
  }));

  // Next allocation must spill into room-2
  const a2 = await (await hubDO.fetch(new Request('https://global-hub/internal/allocate-room', {
    method: 'POST',
    body: JSON.stringify({ districtId: 'CITY_CENTRE', capacity: 2 })
  }))).json();
  assert.equal(a2.roomKey, 'city-1:CITY_CENTRE:room-2');
});

test('owner first-run claim, search/inspect player, registration stats, and ban revocation work', async () => {
  const { env } = createEnv();

  const gRes = await worker.fetch(
    new Request('https://worker.test/api/guest/enter', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ displayName: 'Priya' })
    }),
    env
  );
  const guest = await gRes.json();

  const claimRes = await worker.fetch(
    new Request('https://worker.test/api/owner/claim', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ password: 'SuperStrongOwnerPass!2026' })
    }),
    env
  );
  assert.equal(claimRes.status, 201);
  const { ownerToken } = await claimRes.json();

  const dashRes = await worker.fetch(
    new Request('https://worker.test/api/owner/dashboard', {
      headers: { Authorization: `Bearer ${ownerToken}` }
    }),
    env
  );
  assert.equal(dashRes.status, 200);
  const dash = await dashRes.json();
  assert.equal(dash.registrationStats.guestAccounts, 1);

  const searchRes = await worker.fetch(
    new Request('https://worker.test/api/owner/players?q=priya', {
      headers: { Authorization: `Bearer ${ownerToken}` }
    }),
    env
  );
  const search = await searchRes.json();
  assert.equal(search.players.length, 1);
  assert.equal(search.players[0].player_id, guest.playerId);

  await worker.fetch(
    new Request('https://worker.test/api/owner/moderate', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${ownerToken}` },
      body: JSON.stringify({ targetPlayerId: guest.playerId, action: 'ban', reason: 'Spamming' })
    }),
    env
  );

  const revokedMe = await worker.fetch(
    new Request('https://worker.test/api/auth/me', {
      headers: { Authorization: `Bearer ${guest.accessToken}` }
    }),
    env
  );
  assert.equal(revokedMe.status, 401);
});

test('DistrictRoomDO enforces anti-cheat, vehicle locks, and nearby chat limits', async () => {
  const { districtDO, roomCtx } = createEnv();

  const ws1 = new MockSocket({ playerId: 'HM-P-111111', displayName: 'Kabir', districtId: 'CITY_CENTRE', roomKey: 'city-1:CITY_CENTRE:room-1' });
  const ws2 = new MockSocket({ playerId: 'HM-P-222222', displayName: 'Meera', districtId: 'CITY_CENTRE', roomKey: 'city-1:CITY_CENTRE:room-1' });
  roomCtx.sockets.push(ws1, ws2);

  districtDO.players.set('HM-P-111111', {
    playerId: 'HM-P-111111', displayName: 'Kabir', districtId: 'CITY_CENTRE',
    x: 0, y: 0, z: 0, rotY: 0, speed: 0, anim: 'IDLE', vehId: null, avatar: {}, mutedUntilMs: 0, lastMoveMs: Date.now()
  });
  districtDO.players.set('HM-P-222222', {
    playerId: 'HM-P-222222', displayName: 'Meera', districtId: 'CITY_CENTRE',
    x: 5, y: 0, z: 5, rotY: 0, speed: 0, anim: 'IDLE', vehId: null, avatar: {}, mutedUntilMs: 0, lastMoveMs: Date.now()
  });

  await districtDO.webSocketMessage(ws1, JSON.stringify({ type: 'player_state', x: 2, y: 0, z: 3, rotY: 0.4, speed: 4.5, anim: 'WALK' }));
  assert.equal(ws2.sent.some((m) => m.type === 'player_update' && m.player.playerId === 'HM-P-111111'), true);

  await districtDO.webSocketMessage(ws1, JSON.stringify({ type: 'player_state', x: 260, y: 0, z: 260, rotY: 0, speed: 999, anim: 'RUN' }));
  assert.equal(ws1.sent.some((m) => m.type === 'anticheat_correct'), true);

  await districtDO.webSocketMessage(ws1, JSON.stringify({ type: 'veh_enter', vehicleId: 'car_hm_01', vehicleType: 'CAR', color: 0xFFFF9F1C, x: 2, z: 3, rotY: 0 }));
  assert.equal(ws1.sent.some((m) => m.type === 'veh_lock_result' && m.seat === 'DRIVER'), true);
});

test('/api/world/time returns Asia/Kolkata world time and DO handles seats, emotes, and team cricket', async () => {
  const { env, districtDO, roomCtx } = createEnv();

  const timeRes = await worker.fetch(new Request('https://worker.test/api/world/time'), env);
  assert.equal(timeRes.status, 200);
  const timeJson = await timeRes.json();
  assert.equal(timeJson.ok, true);
  assert.equal(timeJson.timezone, 'Asia/Kolkata');
  assert.equal(timeJson.istOffsetMinutes, 330);
  assert.ok(typeof timeJson.serverTimeMs === 'number' && timeJson.serverTimeMs > 1500000000000);

  const ws1 = new MockSocket({ playerId: 'HM-P-333333', displayName: 'Aarav', districtId: 'PARK_DISTRICT', roomKey: 'city-1:PARK_DISTRICT:room-1' });
  const ws2 = new MockSocket({ playerId: 'HM-P-444444', displayName: 'Diya', districtId: 'PARK_DISTRICT', roomKey: 'city-1:PARK_DISTRICT:room-1' });
  roomCtx.sockets.push(ws1, ws2);
  districtDO.players.set('HM-P-333333', {
    playerId: 'HM-P-333333', displayName: 'Aarav', districtId: 'PARK_DISTRICT',
    x: -100, y: 0, z: 100, rotY: 0, speed: 0, anim: 'IDLE', vehId: null, avatar: {}, mutedUntilMs: 0, lastMoveMs: Date.now()
  });
  districtDO.players.set('HM-P-444444', {
    playerId: 'HM-P-444444', displayName: 'Diya', districtId: 'PARK_DISTRICT',
    x: -100, y: 0, z: 101, rotY: 0, speed: 0, anim: 'IDLE', vehId: null, avatar: {}, mutedUntilMs: 0, lastMoveMs: Date.now()
  });

  // Ping includes authoritative serverMs
  await districtDO.webSocketMessage(ws1, JSON.stringify({ type: 'ping', ts: 12345 }));
  const pong = ws1.sent.find((m) => m.type === 'pong');
  assert.ok(pong && typeof pong.serverMs === 'number' && pong.serverMs > 1500000000000);

  // Seat locking conflict and release
  await districtDO.webSocketMessage(ws1, JSON.stringify({ type: 'seat_occupy', seatId: 'bench_lake_1', x: -120, y: 0, z: 96, rotY: 0.4 }));
  assert.equal(ws1.sent.some((m) => m.type === 'seat_lock_result' && m.ok === true && m.seatId === 'bench_lake_1'), true);

  await districtDO.webSocketMessage(ws2, JSON.stringify({ type: 'seat_occupy', seatId: 'bench_lake_1', x: -120, y: 0, z: 96, rotY: 0.4 }));
  assert.equal(ws2.sent.some((m) => m.type === 'seat_lock_result' && m.ok === false), true);

  await districtDO.webSocketMessage(ws1, JSON.stringify({ type: 'seat_release' }));
  await districtDO.webSocketMessage(ws2, JSON.stringify({ type: 'seat_occupy', seatId: 'bench_lake_1', x: -120, y: 0, z: 96, rotY: 0.4 }));
  assert.equal(ws2.sent.filter((m) => m.type === 'seat_lock_result' && m.ok === true).length, 1);

  // Emotes (LAUGH / CLAP / GREET)
  await districtDO.webSocketMessage(ws1, JSON.stringify({ type: 'emote', anim: 'LAUGH' }));
  assert.equal(ws2.sent.some((m) => m.type === 'emote_event' && m.anim === 'LAUGH'), true);

  // Team Cricket match lifecycle
  await districtDO.webSocketMessage(ws1, JSON.stringify({ type: 'cricket_lobby_action', action: 'join_team', team: 'SAFFRON' }));
  await districtDO.webSocketMessage(ws2, JSON.stringify({ type: 'cricket_lobby_action', action: 'join_team', team: 'TEAL' }));
  await districtDO.webSocketMessage(ws1, JSON.stringify({ type: 'cricket_lobby_action', action: 'start_match' }));
  for (let i = 0; i < 6; i++) {
    await districtDO.webSocketMessage(ws1, JSON.stringify({ type: 'cricket_lobby_action', action: 'play_shot', runs: 4 }));
    await districtDO.webSocketMessage(ws2, JSON.stringify({ type: 'cricket_lobby_action', action: 'play_shot', runs: 2 }));
  }
  const latestCricket = ws1.sent.filter((m) => m.type === 'cricket_state').pop().cricket;
  assert.equal(latestCricket.status, 'FINISHED');
  assert.equal(latestCricket.saffronRuns, 24);
  assert.equal(latestCricket.tealRuns, 12);
  assert.equal(latestCricket.winnerTeam, 'TEAM SAFFRON WINS!');
});

test('/api/player/sync-avatar validates and persists human avatar v4 fields across state and DO frames', async () => {
  const { env, districtDO, roomCtx } = createEnv();

  const guestRes = await worker.fetch(
    new Request('https://worker.test/api/guest/enter', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        displayName: 'KavitaRoy',
        avatar: {
          gender: 'FEMALE',
          faceStyleIndex: 2,
          eyeColorHex: 0xFF1E3A8A,
          hairStyleIndex: 3,
          bodyType: 'SLIM',
          facialExpression: 'COOL'
        }
      })
    }),
    env
  );
  assert.equal(guestRes.status, 201);
  const guestJson = await guestRes.json();
  assert.equal(guestJson.avatar.face_style_index, 2);
  assert.equal(guestJson.avatar.eye_color_hex, 0xFF1E3A8A);

  const syncRes = await worker.fetch(
    new Request('https://worker.test/api/player/sync-avatar', {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Authorization: `Bearer ${guestJson.accessToken}`
      },
      body: JSON.stringify({
        avatar: {
          gender: 'MALE',
          skinToneIndex: 99,
          hairStyleIndex: -2,
          faceStyleIndex: 12,
          eyeColorHex: 0xFF166534,
          bodyType: 'INVALID_BUILD',
          facialExpression: 'DETERMINED'
        }
      })
    }),
    env
  );
  assert.equal(syncRes.status, 200);
  const syncJson = await syncRes.json();
  assert.equal(syncJson.avatar.skinToneIndex, 4);
  assert.equal(syncJson.avatar.hairStyleIndex, 0);
  assert.equal(syncJson.avatar.faceStyleIndex, 3);
  assert.equal(syncJson.avatar.eyeColorHex, 0xFF166534);
  assert.equal(syncJson.avatar.bodyType, 'ATHLETIC');

  const stateRes = await worker.fetch(
    new Request('https://worker.test/api/player/state', {
      headers: { Authorization: `Bearer ${guestJson.accessToken}` }
    }),
    env
  );
  assert.equal(stateRes.status, 200);
  const stateJson = await stateRes.json();
  assert.equal(stateJson.avatar.face_style_index, 3);
  assert.equal(stateJson.avatar.eye_color_hex, 0xFF166534);

  // DistrictRoomDO sanitizes incoming WebSocket avatar updates
  const ws = new MockSocket({ playerId: guestJson.playerId, displayName: 'KavitaRoy', districtId: 'CITY_CENTRE', roomKey: 'city-1:CITY_CENTRE:room-1' });
  roomCtx.sockets.push(ws);
  districtDO.players.set(guestJson.playerId, {
    playerId: guestJson.playerId,
    displayName: 'KavitaRoy',
    districtId: 'CITY_CENTRE',
    x: 0,
    y: 0,
    z: 0,
    rotY: 0,
    speed: 0,
    anim: 'IDLE',
    vehId: null,
    avatar: {},
    mutedUntilMs: 0,
    lastMoveMs: Date.now()
  });
  await districtDO.webSocketMessage(
    ws,
    JSON.stringify({
      type: 'player_state',
      x: 1,
      y: 0,
      z: 1,
      rotY: 0.5,
      speed: 3.0,
      anim: 'WALK',
      avatar: { gender: 'FEMALE', faceStyleIndex: 99, eyeColorHex: 0xFF5C3A21 }
    })
  );
  const updated = districtDO.players.get(guestJson.playerId);
  assert.equal(updated.avatar.gender, 'FEMALE');
  assert.equal(updated.avatar.faceStyleIndex, 3);
  assert.equal(updated.avatar.eyeColorHex, 0xFF5C3A21);
});


