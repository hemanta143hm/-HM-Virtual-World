// Security, cryptography, anti-cheat, validation, and rate limiting utilities
// Uses pure Web Crypto API (compatible with both Cloudflare Workers and Node >= 20)

export const WORLD_HALF_SIZE = 285;
export const MAX_WORLD_Y = 65;
export const MIN_WORLD_Y = -5;
export const MAX_SPEED_MPS = 46;
export const CHAT_MAX_CHARS = 180;
export const CHAT_RATE_WINDOW_MS = 10_000;
export const CHAT_RATE_MAX_MSGS = 5;

export const ACCESS_TOKEN_TTL_MS = 60 * 60 * 1000; // 1 hour short-lived access token
export const REFRESH_TOKEN_TTL_MS = 30 * 24 * 60 * 60 * 1000; // 30 day rotating refresh token
export const GUEST_SESSION_TTL_MS = 7 * 24 * 60 * 60 * 1000; // 7 day guest lifetime
export const OWNER_SESSION_TTL_MS = 12 * 60 * 60 * 1000; // 12 hours
export const PASSWORD_RESET_TTL_MS = 30 * 60 * 1000; // 30 minutes
export const DEFAULT_ROOM_CAPACITY = 20;
export const DEFAULT_MAX_INSTANCES = 10;

export const VALID_DISTRICTS = new Set([
  'CITY_CENTRE',
  'RESIDENTIAL',
  'INDIAN_BAZAAR',
  'ENTERTAINMENT',
  'GREEN_PARK',
  'VEHICLE_DISTRICT',
  'COMBAT_ARENA',
  'TRANSIT_HUB',
  'CIVIC_SERVICES',
  'UNIVERSITY_CAMPUS',
  'EAST_SUBURBS',
  'RIVERFRONT'
]);

const RESERVED_NAMES = new Set([
  'admin', 'owner', 'moderator', 'mod', 'system', 'server',
  'hmworld', 'hm_world', 'staff', 'support', 'official', 'developer'
]);

const BLOCKED_TERMS = [
  'fuck', 'shit', 'bitch', 'asshole', 'bastard', 'cunt',
  'madarchod', 'behenchod', 'bhosdike', 'chutiya', 'gandu', 'randi'
];

export function randomBytesHex(byteLength = 32) {
  const bytes = new Uint8Array(byteLength);
  crypto.getRandomValues(bytes);
  return Array.from(bytes, (b) => b.toString(16).padStart(2, '0')).join('');
}

export function generatePublicPlayerId(accountType = 'GUEST') {
  const alphabet = '23456789ABCDEFGHJKLMNPQRSTUVWXYZ';
  const bytes = new Uint8Array(6);
  crypto.getRandomValues(bytes);
  let code = '';
  for (let i = 0; i < 6; i++) {
    code += alphabet[bytes[i] % alphabet.length];
  }
  const prefix = accountType === 'PERMANENT' ? 'HM-P' : 'HM-G';
  return `${prefix}-${code}`;
}

export async function sha256Hex(input) {
  const data = new TextEncoder().encode(input);
  const digest = await crypto.subtle.digest('SHA-256', data);
  return Array.from(new Uint8Array(digest), (b) => b.toString(16).padStart(2, '0')).join('');
}

export function timingSafeEqual(a, b) {
  if (typeof a !== 'string' || typeof b !== 'string') return false;
  const enc = new TextEncoder();
  const ab = enc.encode(a);
  const bb = enc.encode(b);
  if (ab.length !== bb.length) return false;
  let diff = 0;
  for (let i = 0; i < ab.length; i++) {
    diff |= ab[i] ^ bb[i];
  }
  return diff === 0;
}

export async function hashPasswordPbkdf2(password, saltHex) {
  const enc = new TextEncoder();
  const keyMaterial = await crypto.subtle.importKey(
    'raw',
    enc.encode(password),
    { name: 'PBKDF2' },
    false,
    ['deriveBits']
  );
  const saltBytes = hexToBytes(saltHex);
  const derived = await crypto.subtle.deriveBits(
    { name: 'PBKDF2', salt: saltBytes, iterations: 100_000, hash: 'SHA-256' },
    keyMaterial,
    256
  );
  return Array.from(new Uint8Array(derived), (b) => b.toString(16).padStart(2, '0')).join('');
}

export async function verifyPasswordPbkdf2(password, saltHex, expectedHashHex) {
  const computed = await hashPasswordPbkdf2(password, saltHex);
  return timingSafeEqual(computed, expectedHashHex);
}

export function hexToBytes(hex) {
  const clean = hex.replace(/[^0-9a-fA-F]/g, '');
  const out = new Uint8Array(clean.length / 2);
  for (let i = 0; i < out.length; i++) {
    out[i] = parseInt(clean.slice(i * 2, i * 2 + 2), 16);
  }
  return out;
}

function base32Decode(str) {
  const alphabet = 'ABCDEFGHIJKLMNOPQRSTUVWXYZ234567';
  const clean = str.toUpperCase().replace(/=+$/, '').replace(/\s+/g, '');
  let bits = 0;
  let value = 0;
  const out = [];
  for (const ch of clean) {
    const idx = alphabet.indexOf(ch);
    if (idx === -1) continue;
    value = (value << 5) | idx;
    bits += 5;
    if (bits >= 8) {
      out.push((value >>> (bits - 8)) & 0xff);
      bits -= 8;
    }
  }
  return new Uint8Array(out);
}

export async function verifyTotpCode(base32Secret, code, nowMs = Date.now()) {
  if (!base32Secret) return true;
  if (!code || !/^\d{6}$/.test(String(code).trim())) return false;
  const keyBytes = base32Decode(base32Secret);
  if (keyBytes.length === 0) return false;
  const key = await crypto.subtle.importKey(
    'raw',
    keyBytes,
    { name: 'HMAC', hash: 'SHA-1' },
    false,
    ['sign']
  );
  const counter = Math.floor(nowMs / 30_000);
  for (const offset of [-1, 0, 1]) {
    const buf = new ArrayBuffer(8);
    const view = new DataView(buf);
    view.setUint32(4, counter + offset, false);
    const sig = new Uint8Array(await crypto.subtle.sign('HMAC', key, buf));
    const dynOffset = sig[sig.length - 1] & 0x0f;
    const bin =
      ((sig[dynOffset] & 0x7f) << 24) |
      ((sig[dynOffset + 1] & 0xff) << 16) |
      ((sig[dynOffset + 2] & 0xff) << 8) |
      (sig[dynOffset + 3] & 0xff);
    const otp = String(bin % 1_000_000).padStart(6, '0');
    if (timingSafeEqual(otp, String(code).trim())) return true;
  }
  return false;
}

export function validatePlayerName(rawName) {
  const trimmed = String(rawName || '').trim().replace(/\s+/g, ' ');
  if (trimmed.length < 3 || trimmed.length > 18) {
    return { ok: false, error: 'Display name must be 3 to 18 characters.' };
  }
  if (!/^[A-Za-z0-9_ .-]+$/.test(trimmed)) {
    return { ok: false, error: 'Use only letters, numbers, spaces, _, -, or .' };
  }
  const lower = trimmed.toLowerCase();
  const compact = lower.replace(/[^a-z0-9]/g, '');
  if (RESERVED_NAMES.has(lower) || RESERVED_NAMES.has(compact)) {
    return { ok: false, error: 'That display name is reserved.' };
  }
  if (BLOCKED_TERMS.some((term) => lower.includes(term) || compact.includes(term))) {
    return { ok: false, error: 'Please choose an appropriate display name.' };
  }
  return { ok: true, displayName: trimmed, displayNameLower: lower };
}

export function validateAndNormalizeEmail(rawEmail) {
  const raw = String(rawEmail || '').trim();
  const normalized = raw.toLowerCase();
  if (normalized.length < 5 || normalized.length > 120) {
    return { ok: false, error: 'Enter a valid email address.' };
  }
  if (!/^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/.test(normalized)) {
    return { ok: false, error: 'Email address format is invalid.' };
  }
  return { ok: true, emailRaw: raw, emailNormalized: normalized };
}

export function validatePasswordStrength(password) {
  const pw = String(password || '');
  if (pw.length < 8 || pw.length > 128) {
    return { ok: false, error: 'Password must be 8 to 128 characters.' };
  }
  if (!/[A-Za-z]/.test(pw) || !/[0-9]/.test(pw)) {
    return { ok: false, error: 'Password must include at least one letter and one number.' };
  }
  return { ok: true };
}

export function sanitizeChatText(rawText, maxChars = CHAT_MAX_CHARS) {
  const clean = String(rawText || '').replace(/[\u0000-\u001F\u007F]/g, '').trim();
  if (!clean) return { ok: false, error: 'Message cannot be empty.' };
  if (clean.length > maxChars) {
    return { ok: false, error: `Message exceeds ${maxChars} characters.` };
  }
  const lower = clean.toLowerCase();
  if (BLOCKED_TERMS.some((term) => lower.includes(term))) {
    return { ok: false, error: 'Message blocked by chat safety filter.' };
  }
  return { ok: true, text: clean };
}

export function validateWorldMovement(prev, nextX, nextY, nextZ, nowMs) {
  if (!Number.isFinite(nextX) || !Number.isFinite(nextY) || !Number.isFinite(nextZ)) {
    return { ok: false, reason: 'Non-finite coordinates' };
  }
  if (
    Math.abs(nextX) > WORLD_HALF_SIZE ||
    Math.abs(nextZ) > WORLD_HALF_SIZE ||
    nextY < MIN_WORLD_Y ||
    nextY > MAX_WORLD_Y
  ) {
    return { ok: false, reason: 'Out of world bounds' };
  }
  if (prev && prev.lastMoveMs > 0) {
    const dtSec = Math.max((nowMs - prev.lastMoveMs) / 1000, 0.05);
    const dist = Math.hypot(nextX - prev.x, nextZ - prev.z);
    const speed = dist / dtSec;
    if (dist > 14 && speed > MAX_SPEED_MPS) {
      return { ok: false, reason: `Speed limit exceeded (${speed.toFixed(1)} m/s)` };
    }
  }
  return { ok: true };
}

export function sanitizeAvatarObject(raw) {
  const av = raw && typeof raw === 'object' ? raw : {};
  const clampInt = (val, min, max, fallback) => {
    const n = Number(val);
    if (!Number.isFinite(n)) return fallback;
    return Math.max(min, Math.min(max, Math.round(n)));
  };
  const safeColor = (val, fallback) => {
    const n = Number(val);
    return Number.isFinite(n) ? Math.trunc(n) : fallback;
  };
  const validBodies = new Set(['SLIM', 'ATHLETIC', 'HEAVY']);
  const validExpressions = new Set(['HAPPY', 'SMILE', 'NEUTRAL', 'DETERMINED', 'SURPRISED', 'COOL']);
  return {
    gender: av.gender === 'FEMALE' ? 'FEMALE' : 'MALE',
    skinToneIndex: clampInt(av.skinToneIndex, 0, 4, 2),
    hairStyleIndex: clampInt(av.hairStyleIndex, 0, 5, 1),
    hairColorHex: safeColor(av.hairColorHex, 0xFF1E1B18),
    outfitId: String(av.outfitId || 'outfit_kurta_saffron').slice(0, 48),
    outfitPrimaryColor: safeColor(av.outfitPrimaryColor, 0xFFFF9F1C),
    outfitSecondaryColor: safeColor(av.outfitSecondaryColor, 0xFF1E293B),
    shoeStyleIndex: clampInt(av.shoeStyleIndex, 0, 2, 0),
    accessoryId: String(av.accessoryId || 'acc_none').slice(0, 48),
    bodyType: validBodies.has(av.bodyType) ? av.bodyType : 'ATHLETIC',
    facialExpression: validExpressions.has(av.facialExpression) ? av.facialExpression : 'HAPPY',
    faceStyleIndex: clampInt(av.faceStyleIndex, 0, 3, 0),
    eyeColorHex: safeColor(av.eyeColorHex, 0xFF2E1E16)
  };
}

export class SlidingRateLimiter {
  constructor(windowMs = 60_000, maxEvents = 60) {
    this.windowMs = windowMs;
    this.maxEvents = maxEvents;
    this.buckets = new Map();
  }

  allow(key, nowMs = Date.now()) {
    const arr = this.buckets.get(key) || [];
    const cutoff = nowMs - this.windowMs;
    while (arr.length > 0 && arr[0] < cutoff) arr.shift();
    if (arr.length >= this.maxEvents) {
      this.buckets.set(key, arr);
      return false;
    }
    arr.push(nowMs);
    this.buckets.set(key, arr);
    return true;
  }
}

export function buildCorsHeaders(request, env) {
  const origin = request.headers.get('Origin') || '';
  const configured = (env?.ALLOWED_ORIGINS || '*').trim();
  let allowOrigin = '*';
  if (configured !== '*') {
    const allowedList = configured.split(',').map((s) => s.trim()).filter(Boolean);
    allowOrigin = allowedList.includes(origin) ? origin : 'null';
  } else if (origin) {
    allowOrigin = origin;
  }
  return {
    'Access-Control-Allow-Origin': allowOrigin,
    'Access-Control-Allow-Methods': 'GET, POST, OPTIONS',
    'Access-Control-Allow-Headers': 'Content-Type, Authorization',
    'Access-Control-Max-Age': '86400'
  };
}

export function jsonResponse(data, status = 200, corsHeaders = {}) {
  return new Response(JSON.stringify(data), {
    status,
    headers: {
      'Content-Type': 'application/json; charset=utf-8',
      'Cache-Control': 'no-store',
      ...corsHeaders
    }
  });
}
