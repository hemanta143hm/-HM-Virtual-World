-- HM World v3 Migration: Permanent Accounts, Refresh Tokens, Server-Authoritative Progression & Multi-Room Metadata
-- Preserves 0001_initial_schema.sql tables while adding full v3 relational tables

CREATE TABLE IF NOT EXISTS player_profiles (
    player_id TEXT PRIMARY KEY,
    display_name TEXT NOT NULL,
    account_type TEXT NOT NULL DEFAULT 'GUEST', -- GUEST | PERMANENT
    level INTEGER NOT NULL DEFAULT 1,
    xp INTEGER NOT NULL DEFAULT 0,
    coins INTEGER NOT NULL DEFAULT 500,
    health INTEGER NOT NULL DEFAULT 100,
    max_health INTEGER NOT NULL DEFAULT 100,
    active_district TEXT NOT NULL DEFAULT 'RESIDENTIAL',
    is_banned INTEGER NOT NULL DEFAULT 0,
    ban_reason TEXT,
    muted_until_ms INTEGER NOT NULL DEFAULT 0,
    created_at_ms INTEGER NOT NULL,
    last_seen_ms INTEGER NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_profiles_account_type ON player_profiles(account_type, last_seen_ms DESC);

CREATE TABLE IF NOT EXISTS users (
    user_id TEXT PRIMARY KEY,
    player_id TEXT NOT NULL UNIQUE,
    email_normalized TEXT NOT NULL UNIQUE,
    email_raw TEXT NOT NULL,
    password_hash TEXT NOT NULL,
    password_salt TEXT NOT NULL,
    hash_algorithm TEXT NOT NULL DEFAULT 'pbkdf2-sha256-100k',
    role TEXT NOT NULL DEFAULT 'PLAYER', -- PLAYER | OWNER
    created_at_ms INTEGER NOT NULL,
    updated_at_ms INTEGER NOT NULL,
    FOREIGN KEY (player_id) REFERENCES player_profiles(player_id)
);

CREATE INDEX IF NOT EXISTS idx_users_email ON users(email_normalized);

CREATE TABLE IF NOT EXISTS guest_players (
    player_id TEXT PRIMARY KEY,
    display_name TEXT NOT NULL,
    converted_user_id TEXT,
    converted_at_ms INTEGER,
    created_at_ms INTEGER NOT NULL,
    expires_at_ms INTEGER NOT NULL,
    FOREIGN KEY (player_id) REFERENCES player_profiles(player_id)
);

CREATE TABLE IF NOT EXISTS player_sessions (
    session_id TEXT PRIMARY KEY,
    player_id TEXT NOT NULL,
    token_hash TEXT NOT NULL UNIQUE,
    account_type TEXT NOT NULL DEFAULT 'GUEST',
    device_label TEXT NOT NULL DEFAULT 'Android',
    created_at_ms INTEGER NOT NULL,
    expires_at_ms INTEGER NOT NULL,
    last_active_ms INTEGER NOT NULL,
    revoked INTEGER NOT NULL DEFAULT 0,
    FOREIGN KEY (player_id) REFERENCES player_profiles(player_id)
);

CREATE INDEX IF NOT EXISTS idx_sessions_player ON player_sessions(player_id, revoked, expires_at_ms);

CREATE TABLE IF NOT EXISTS refresh_tokens (
    token_hash TEXT PRIMARY KEY,
    session_id TEXT NOT NULL,
    player_id TEXT NOT NULL,
    family_id TEXT NOT NULL,
    expires_at_ms INTEGER NOT NULL,
    revoked INTEGER NOT NULL DEFAULT 0,
    replaced_by_hash TEXT,
    created_at_ms INTEGER NOT NULL,
    FOREIGN KEY (session_id) REFERENCES player_sessions(session_id),
    FOREIGN KEY (player_id) REFERENCES player_profiles(player_id)
);

CREATE INDEX IF NOT EXISTS idx_refresh_family ON refresh_tokens(family_id);
CREATE INDEX IF NOT EXISTS idx_refresh_player ON refresh_tokens(player_id);

CREATE TABLE IF NOT EXISTS password_reset_tokens (
    token_hash TEXT PRIMARY KEY,
    user_id TEXT NOT NULL,
    expires_at_ms INTEGER NOT NULL,
    used INTEGER NOT NULL DEFAULT 0,
    created_at_ms INTEGER NOT NULL,
    FOREIGN KEY (user_id) REFERENCES users(user_id)
);

CREATE TABLE IF NOT EXISTS avatar_settings (
    player_id TEXT PRIMARY KEY,
    gender TEXT NOT NULL DEFAULT 'MALE',
    skin_tone_index INTEGER NOT NULL DEFAULT 2,
    hair_style_index INTEGER NOT NULL DEFAULT 1,
    hair_color_hex INTEGER NOT NULL DEFAULT 4280163096,
    outfit_id TEXT NOT NULL DEFAULT 'outfit_kurta_saffron',
    outfit_primary_color INTEGER NOT NULL DEFAULT 4294942492,
    outfit_secondary_color INTEGER NOT NULL DEFAULT 4280166715,
    shoe_style_index INTEGER NOT NULL DEFAULT 0,
    accessory_id TEXT NOT NULL DEFAULT 'acc_none',
    body_type TEXT NOT NULL DEFAULT 'ATHLETIC',
    facial_expression TEXT NOT NULL DEFAULT 'HAPPY',
    updated_at_ms INTEGER NOT NULL,
    FOREIGN KEY (player_id) REFERENCES player_profiles(player_id)
);

CREATE TABLE IF NOT EXISTS player_inventory (
    id TEXT PRIMARY KEY,
    player_id TEXT NOT NULL,
    item_id TEXT NOT NULL,
    category TEXT NOT NULL,
    quantity INTEGER NOT NULL DEFAULT 1,
    is_equipped INTEGER NOT NULL DEFAULT 0,
    updated_at_ms INTEGER NOT NULL,
    UNIQUE(player_id, item_id),
    FOREIGN KEY (player_id) REFERENCES player_profiles(player_id)
);

CREATE TABLE IF NOT EXISTS player_vehicles (
    id TEXT PRIMARY KEY,
    player_id TEXT NOT NULL,
    vehicle_id TEXT NOT NULL,
    vehicle_type TEXT NOT NULL,
    primary_color INTEGER NOT NULL,
    engine_level INTEGER NOT NULL DEFAULT 1,
    armor_level INTEGER NOT NULL DEFAULT 1,
    is_owned INTEGER NOT NULL DEFAULT 1,
    updated_at_ms INTEGER NOT NULL,
    UNIQUE(player_id, vehicle_id),
    FOREIGN KEY (player_id) REFERENCES player_profiles(player_id)
);

CREATE TABLE IF NOT EXISTS player_statistics (
    player_id TEXT PRIMARY KEY,
    total_missions_completed INTEGER NOT NULL DEFAULT 0,
    total_deliveries INTEGER NOT NULL DEFAULT 0,
    total_knockouts INTEGER NOT NULL DEFAULT 0,
    duels_won INTEGER NOT NULL DEFAULT 0,
    distance_driven_meters REAL NOT NULL DEFAULT 0,
    cricket_high_score INTEGER NOT NULL DEFAULT 0,
    football_high_score INTEGER NOT NULL DEFAULT 0,
    parkour_best_sec REAL,
    updated_at_ms INTEGER NOT NULL,
    FOREIGN KEY (player_id) REFERENCES player_profiles(player_id)
);

CREATE TABLE IF NOT EXISTS player_missions (
    id TEXT PRIMARY KEY,
    player_id TEXT NOT NULL,
    mission_id TEXT NOT NULL,
    status TEXT NOT NULL DEFAULT 'AVAILABLE',
    current_step INTEGER NOT NULL DEFAULT 0,
    progress_count INTEGER NOT NULL DEFAULT 0,
    completed_count INTEGER NOT NULL DEFAULT 0,
    best_time_seconds REAL,
    updated_at_ms INTEGER NOT NULL,
    UNIQUE(player_id, mission_id),
    FOREIGN KEY (player_id) REFERENCES player_profiles(player_id)
);

CREATE TABLE IF NOT EXISTS player_achievements (
    id TEXT PRIMARY KEY,
    player_id TEXT NOT NULL,
    achievement_id TEXT NOT NULL,
    progress INTEGER NOT NULL DEFAULT 0,
    is_unlocked INTEGER NOT NULL DEFAULT 0,
    unlocked_at_ms INTEGER,
    UNIQUE(player_id, achievement_id),
    FOREIGN KEY (player_id) REFERENCES player_profiles(player_id)
);

CREATE TABLE IF NOT EXISTS player_rewards (
    player_id TEXT PRIMARY KEY,
    last_daily_epoch_day INTEGER NOT NULL DEFAULT -1,
    daily_streak INTEGER NOT NULL DEFAULT 0,
    total_claimed_coins INTEGER NOT NULL DEFAULT 0,
    updated_at_ms INTEGER NOT NULL,
    FOREIGN KEY (player_id) REFERENCES player_profiles(player_id)
);

CREATE TABLE IF NOT EXISTS reports (
    report_id TEXT PRIMARY KEY,
    reporter_id TEXT NOT NULL,
    target_player_id TEXT NOT NULL,
    reason TEXT NOT NULL,
    message_excerpt TEXT,
    district_id TEXT,
    room_key TEXT,
    status TEXT NOT NULL DEFAULT 'OPEN',
    created_at_ms INTEGER NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_v3_reports_status ON reports(status, created_at_ms DESC);

CREATE TABLE IF NOT EXISTS moderation_records (
    record_id TEXT PRIMARY KEY,
    target_player_id TEXT NOT NULL,
    action TEXT NOT NULL,
    reason TEXT NOT NULL,
    actor_id TEXT NOT NULL,
    expires_at_ms INTEGER,
    created_at_ms INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS room_metadata (
    room_key TEXT PRIMARY KEY,
    instance_id TEXT NOT NULL,
    district_id TEXT NOT NULL,
    room_number INTEGER NOT NULL,
    capacity INTEGER NOT NULL DEFAULT 20,
    active_players INTEGER NOT NULL DEFAULT 0,
    updated_at_ms INTEGER NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_rooms_lookup ON room_metadata(instance_id, district_id, room_number);

CREATE TABLE IF NOT EXISTS game_settings (
    player_id TEXT PRIMARY KEY,
    graphics_quality TEXT NOT NULL DEFAULT 'MEDIUM',
    language TEXT NOT NULL DEFAULT 'ENGLISH',
    show_minimap INTEGER NOT NULL DEFAULT 1,
    camera_sensitivity REAL NOT NULL DEFAULT 1.0,
    updated_at_ms INTEGER NOT NULL,
    FOREIGN KEY (player_id) REFERENCES player_profiles(player_id)
);

CREATE TABLE IF NOT EXISTS backend_error_logs (
    id TEXT PRIMARY KEY,
    route TEXT NOT NULL,
    error_message TEXT NOT NULL,
    created_at_ms INTEGER NOT NULL
);
