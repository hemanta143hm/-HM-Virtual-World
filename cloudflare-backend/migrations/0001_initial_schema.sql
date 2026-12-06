-- HM World Cloudflare D1 Initial Schema
-- Strict parameterized SQL usage only

CREATE TABLE IF NOT EXISTS players (
    player_id TEXT PRIMARY KEY,
    display_name TEXT NOT NULL,
    display_name_lower TEXT NOT NULL UNIQUE,
    avatar_json TEXT NOT NULL DEFAULT '{}',
    is_banned INTEGER NOT NULL DEFAULT 0,
    ban_reason TEXT,
    muted_until_ms INTEGER NOT NULL DEFAULT 0,
    created_at_ms INTEGER NOT NULL,
    last_seen_ms INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS guest_sessions (
    token_hash TEXT PRIMARY KEY,
    player_id TEXT NOT NULL,
    created_at_ms INTEGER NOT NULL,
    expires_at_ms INTEGER NOT NULL,
    revoked INTEGER NOT NULL DEFAULT 0,
    FOREIGN KEY (player_id) REFERENCES players(player_id)
);

CREATE INDEX IF NOT EXISTS idx_guest_sessions_player ON guest_sessions(player_id);

CREATE TABLE IF NOT EXISTS owner_credentials (
    id TEXT PRIMARY KEY,
    password_hash TEXT NOT NULL,
    salt_hex TEXT NOT NULL,
    totp_secret TEXT,
    claimed_at_ms INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS owner_sessions (
    token_hash TEXT PRIMARY KEY,
    created_at_ms INTEGER NOT NULL,
    expires_at_ms INTEGER NOT NULL,
    revoked INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS player_reports (
    report_id TEXT PRIMARY KEY,
    reporter_id TEXT NOT NULL,
    target_player_id TEXT NOT NULL,
    reason TEXT NOT NULL,
    message_excerpt TEXT,
    district_id TEXT,
    status TEXT NOT NULL DEFAULT 'OPEN',
    created_at_ms INTEGER NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_reports_status ON player_reports(status, created_at_ms DESC);

CREATE TABLE IF NOT EXISTS announcements (
    id TEXT PRIMARY KEY,
    title TEXT NOT NULL,
    body TEXT NOT NULL,
    created_at_ms INTEGER NOT NULL,
    expires_at_ms INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS world_events (
    event_id TEXT PRIMARY KEY,
    title TEXT NOT NULL,
    description TEXT NOT NULL,
    district_id TEXT NOT NULL,
    reward_coins INTEGER NOT NULL DEFAULT 100,
    starts_at_ms INTEGER NOT NULL,
    ends_at_ms INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS remote_config (
    key TEXT PRIMARY KEY,
    value_json TEXT NOT NULL,
    updated_at_ms INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS owner_audit_logs (
    id TEXT PRIMARY KEY,
    action TEXT NOT NULL,
    target_id TEXT,
    details_json TEXT NOT NULL,
    created_at_ms INTEGER NOT NULL
);

-- Seed initial non-secret remote config defaults
INSERT OR IGNORE INTO remote_config (key, value_json, updated_at_ms)
VALUES ('world_settings', '{"maintenanceMode":false,"motd":"Welcome to HM City Online! Drive safe & explore all 12 districts.","weatherMode":"AUTO","maxChatChars":180}', 0);
